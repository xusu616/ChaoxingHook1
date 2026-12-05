package com.fredoseep.chaoxinghook.function

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.fredoseep.chaoxinghook.BuildConfig
import com.fredoseep.chaoxinghook.function.ModuleLog as Log
import com.fredoseep.chaoxinghook.xposed.HookRuntime
import com.fredoseep.chaoxinghook.xposed.ModernHookCallback
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.query.FindMethod
import org.luckypray.dexkit.query.matchers.MethodMatcher
import java.lang.reflect.Modifier
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/** 在真实前台 ClassLoader 就绪后查找；候选方法仅观察，不猜测返回值和参数含义。 */
object SignDexDiscovery {
    private val worker = Executors.newSingleThreadExecutor()
    private val scanning = AtomicBoolean()
    private val hooked = mutableSetOf<String>()
    private val inspectedNativePages = mutableSetOf<String>()
    private var loader: ClassLoader? = null
    private var webHooks: WebViewHooks? = null
    private var cache: SignDiscoveryCache? = null
    private var application: Context? = null
    private var lastRequest = 0L
    private var loadedBridge: DexKitBridge? = null
    private val main = Handler(Looper.getMainLooper())
    private val requestObserver = object : Runnable {
        override fun run() {
            worker.execute {
                try {
                    val host = checkNotNull(application)
                    if (QrDiagnosticsSettings.refresh(host) && QrDiagnosticsSettings.enabled) {
                        inspectedNativePages.remove(QrDiagnosticsPolicy.SCANNER_ACTIVITY)
                        val classLoader = checkNotNull(loader)
                        try {
                            SignVerificationDiscovery.observe(bridge(classLoader, false), classLoader, qrOnly = true)
                        } catch (error: Throwable) {
                            HookDiagnostics.record(QrDiagnosticsPolicy.METHOD_FEATURE, "二维码 DEX 查找", "FAILED", error.javaClass.simpleName)
                        }
                    }
                    val request = application?.contentResolver?.call(HookReportProvider.URI, "scanRequest", null, null)?.getLong("request") ?: 0
                    if (request > lastRequest) { lastRequest = request; rescan() }
                } catch (error: Exception) { Log.w("CX.SignDex", "模块重扫请求暂时不可读", error) }
            }
            main.postDelayed(this, 3000)
        }
    }

    @JvmStatic
    fun initialize(context: Context, classLoader: ClassLoader, hooks: WebViewHooks) {
        loader = classLoader
        webHooks = hooks
        application = context.applicationContext
        cache = SignDiscoveryCache(context.applicationContext)
        installNativePageObserver()
        main.post(requestObserver)
        scan(true)
    }

    private fun installNativePageObserver() {
        HookRuntime.findAndHookMethod(android.app.Instrumentation::class.java, "callActivityOnResume", android.app.Activity::class.java,
            object : ModernHookCallback() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    val activity = param.args[0] as android.app.Activity
                    if (activity.packageName != "com.chaoxing.mobile") return
                    val name = activity.javaClass.name
                    if (!SignVerificationDiscovery.shouldObserveNativeActivity(name)) return
                    HookDiagnostics.record("签到原生页面", name, "OBSERVED", "最近进入过原生页面；未读取参数或识别结果，此记录不代表当前仍停留在该页")
                    worker.execute {
                        if (!SignVerificationDiscovery.shouldObserveNativeActivity(name)) return@execute
                        if (name in inspectedNativePages) return@execute
                        try {
                            if (SignVerificationDiscovery.inspectNativeActivity(bridge(checkNotNull(loader), true), name)) {
                                inspectedNativePages.add(name)
                            }
                        } catch (error: Throwable) {
                            HookDiagnostics.record("签到原生页面代码结构", name, "FAILED", error.javaClass.simpleName)
                        }
                    }
                }
            })
        HookRuntime.findAndHookMethod(android.app.Activity::class.java, "setResult", Int::class.javaPrimitiveType!!, android.content.Intent::class.java,
            object : ModernHookCallback() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val activity = param.thisObject as android.app.Activity
                    if (!SignVerificationDiscovery.shouldObserveNativeActivity(activity.javaClass.name)) return
                    HookDiagnostics.record("签到原生页面返回", activity.javaClass.name, "OBSERVED",
                        "页面返回 resultCode=${param.args[0]}；不读取 Intent 数据，此值不代表服务器签到成功")
                }
            })
    }

    @JvmStatic
    fun rescan() = scan(false)

    private fun scan(installCore: Boolean) {
        val classLoader = loader ?: return
        val hooks = webHooks ?: return
        if (!scanning.compareAndSet(false, true)) return
        HookDiagnostics.scanState("正在搜索已加载 DEX")
        worker.execute {
            try {
                if (!installCore) inspectedNativePages.clear()
                val moduleInfo = checkNotNull(application).packageManager.getApplicationInfo(BuildConfig.APPLICATION_ID, 0)
                // Vector 更新后可能仍缓存旧 nativeLibrary 路径；包管理器持有当前安装的代码路径。
                // APK 中的 so 未压缩且按页对齐，Android linker 支持直接从 APK 加载。
                System.load("${moduleInfo.sourceDir}!/lib/arm64-v8a/libdexkit.so")
                val store = checkNotNull(cache)
                store.identify()
                val saved = if (installCore) try { store.load() } catch (error: Exception) {
                    Log.w("CX.SignDex", "DEX 缓存损坏，重新扫描", error)
                    null
                } else null
                if (!saved.isNullOrEmpty()) {
                    var reusable = true
                    val preferred = store.preferredCallback()
                    for (entry in saved) {
                        try {
                            val method = store.resolve(entry, classLoader)
                            if (entry.callback) {
                                if (preferred == null || HookDiagnostics.signature(method) == preferred) hooks.observeClientClass(method.declaringClass, classLoader)
                            } else installObserver(method, "已校验 APK 指纹的签名缓存")
                        } catch (error: Throwable) {
                            reusable = false
                            HookDiagnostics.record("签到缓存", "${entry.owner}#${entry.name}", "FAILED", "缓存签名不可加载，重新扫描：${error.javaClass.simpleName}")
                        }
                    }
                    if (reusable) {
                        // 核心非签到功能仍使用自己的 DexKit 匹配流程。
                        installCore(bridge(classLoader, false), classLoader)
                        SignVerificationDiscovery.observe(bridge(classLoader, false), classLoader)
                        HookDiagnostics.scanState("复用同一 APK 的 ${saved.size} 个签到签名；保留原版网页回退", true)
                        return@execute
                    }
                }
                val bridge = bridge(classLoader, !installCore)
                SignVerificationDiscovery.observe(bridge, classLoader)
                run {
                    val found = mutableSetOf<String>()
                    val signatures = mutableListOf<CachedSignMethod>()
                    // 同一字符串可出现在多个方法；记录全部结果，不选任意第一个。
                    for (clue in listOf("stuSignajax", "/newsign/gesture", "gesturepwd", "CLIENT_USER_LOCATION", "手势签到", "签到码")) {
                        val matches = bridge.findMethod(FindMethod.create()
                            .matcher(MethodMatcher.create().usingStrings(clue)))
                        for (data in matches) {
                            if (data.className.startsWith("com.fredoseep.chaoxinghook.")) continue
                            if (data.methodName == "<init>" || data.methodName == "<clinit>") continue
                            if (Modifier.isAbstract(data.modifiers)) continue
                            val descriptor = data.descriptor
                            found.add(descriptor)
                            try {
                                val method = data.getMethodInstance(classLoader)
                                signatures.add(CachedSignMethod(method.declaringClass.name, method.name, method.parameterTypes.map { it.name }, false))
                                val target = HookDiagnostics.signature(method)
                                HookDiagnostics.record("签到 DEX 方法观察", target, "FOUND", "DEX 字符串特征：$clue")
                                installObserver(method, "仅观察调用，业务行为未修改；特征：$clue")
                            } catch (error: Throwable) {
                                HookDiagnostics.record("签到 DEX 方法观察", descriptor, "FAILED", error.javaClass.simpleName)
                            }
                        }
                    }
                    // 页面仍走 WebView 时，预先安装真正声明回调的方法，覆盖早于 setWebViewClient 的实例。
                    val callbacks = bridge.findMethod(FindMethod.create()
                        .matcher(MethodMatcher.create().name("onPageFinished")
                            .paramTypes("android.webkit.WebView", "java.lang.String").returnType("void")))
                    for (data in callbacks) {
                        if (data.className.startsWith("com.fredoseep.chaoxinghook.")) continue
                        try {
                            val method = data.getMethodInstance(classLoader)
                            if (android.webkit.WebViewClient::class.java.isAssignableFrom(method.declaringClass)) {
                                hooks.observeClientClass(method.declaringClass, classLoader)
                                signatures.add(CachedSignMethod(method.declaringClass.name, method.name, method.parameterTypes.map { it.name }, true))
                                found.add(data.descriptor)
                            }
                        } catch (error: Throwable) {
                            HookDiagnostics.record("签到网页入口", data.descriptor, "FAILED", error.javaClass.simpleName)
                        }
                    }
                    if (installCore) {
                        installCore(bridge, classLoader)
                    }
                    if (signatures.isNotEmpty()) store.save(signatures)
                    HookDiagnostics.scanState("DEX 搜索完成：${bridge.getDexNum()} 个 DEX，${found.size} 个匹配；未触发的候选仍需打开签到页验证", true)
                    if (found.isEmpty()) HookDiagnostics.record("签到 DEX 查找", "当前 ClassLoader", "UNSUPPORTED", "未命中签到常量或 WebView 回调；可在签到页重新查找")
                }
            } catch (error: Throwable) {
                Log.e("CX.SignDex", "DEX 搜索失败", error)
                HookDiagnostics.scanState("DEX 搜索失败：${error.javaClass.simpleName}", true)
                HookDiagnostics.record("签到 DEX 查找", "当前 ClassLoader", "FAILED", "${error.javaClass.simpleName}: ${error.message.orEmpty().take(240)}")
            } finally {
                scanning.set(false)
            }
        }
    }

    /** 仅工作线程访问。主动重扫时释放旧桥，读取后来加载的 DEX；平常复用同一个桥。 */
    private fun bridge(classLoader: ClassLoader, refresh: Boolean): DexKitBridge {
        if (refresh) { loadedBridge?.close(); loadedBridge = null }
        return loadedBridge ?: DexKitBridge.create(classLoader, true).also { loadedBridge = it }
    }

    private fun installCore(bridge: DexKitBridge, classLoader: ClassLoader) {
        AdvertisementHook.install(bridge, classLoader)
        HomeFeedHook.install(bridge, classLoader)
        ChatHook.install(bridge, classLoader)
    }

    private fun installObserver(method: java.lang.reflect.Method, detail: String) {
        val target = HookDiagnostics.signature(method)
        if (!hooked.add(target)) return
        try {
            HookRuntime.hookMethod(method, object : ModernHookCallback() {})
            HookDiagnostics.record("签到 DEX 方法观察", target, "INSTALLED", detail)
        } catch (error: Throwable) { hooked.remove(target); throw error }
    }

    @JvmStatic
    fun confirmedPageCallback(method: java.lang.reflect.Executable) {
        if (method is java.lang.reflect.Method) worker.execute { cache?.confirmedCallback(method) }
    }
}
