package com.fredoseep.chaoxinghook.function

import android.app.Activity
import android.app.Instrumentation
import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.Toast
import com.fredoseep.chaoxinghook.BuildConfig
import com.fredoseep.chaoxinghook.xposed.HookRuntime
import com.fredoseep.chaoxinghook.xposed.ModernHookCallback
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.query.FindMethod
import org.luckypray.dexkit.query.matchers.MethodMatcher
import java.lang.ref.WeakReference
import java.lang.reflect.Method
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/** 只在用户点击原签到按钮时接入，原处理器仍拥有每个账号的请求、结果和重试。 */
@SuppressLint("StaticFieldLeak") // context 仅持有进程 Application；Activity 用 WeakReference。
object SignFakerHook {
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val initialized = AtomicBoolean()
    private val nativeHooksInitialized = AtomicBoolean()
    private val scanning = AtomicBoolean()
    private var context: Context? = null
    private var loader: ClassLoader? = null
    private var activity = WeakReference<Activity>(null)
    private var generation = 0L
    private var pending = false
    private var lastRequest = 0L
    private var installed: Method? = null
    private var gestureHookInstalled = false
    private var nativeCodeHookInstalled = false
    private var latestPage: SignFakerGestureAdapter.Page? = null
    @Volatile private var gestureAdapter: SignFakerGestureAdapter? = null
    @Volatile private var originalListRecipe = false

    fun install(packageName: String) {
        HookRuntime.findAndHookMethod(Instrumentation::class.java, "callActivityOnCreate", Activity::class.java, Bundle::class.java,
            object : ModernHookCallback() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    val value = param.args[0] as Activity
                    if (value.packageName == packageName) installNative(value)
                }
            })
        HookRuntime.findAndHookMethod(Instrumentation::class.java, "callActivityOnResume", Activity::class.java,
            object : ModernHookCallback() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    if (param.hasThrowable()) return
                    val value = param.args[0] as Activity
                    if (value.packageName != packageName) return
                    activity = WeakReference(value)
                    generation++
                    if (initialized.compareAndSet(false, true)) {
                        context = value.applicationContext
                        loader = value.javaClass.classLoader
                        HookDiagnostics.initialize(value)
                        installNative(value)
                        scan(false)
                        main.post(poll)
                    }
                }
            })
        HookRuntime.findAndHookMethod(Instrumentation::class.java, "callActivityOnPause", Activity::class.java,
            object : ModernHookCallback() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    if (activity.get() === param.args[0]) { activity.clear(); latestPage = null; generation++ }
                }
            })
    }

    private fun installNative(value: Activity) {
        if (!nativeHooksInitialized.compareAndSet(false, true)) return
        HookDiagnostics.initialize(value)
        try {
            nativeCodeHookInstalled = SignFakerNativeHooks.install(value.applicationContext, checkNotNull(value.javaClass.classLoader))
        } catch (error: Throwable) { failure("新版取码接口", error, "保留手动输入") }
    }

    private val poll = object : Runnable {
        override fun run() {
            worker.execute {
                val host = checkNotNull(context)
                try {
                    if (QrDiagnosticsSettings.refresh(host) && QrDiagnosticsSettings.enabled) {
                        try {
                            DexKitBridge.create(host.applicationInfo.sourceDir).use { bridge ->
                                SignVerificationDiscovery.observe(bridge, checkNotNull(loader), qrOnly = true)
                            }
                        } catch (error: Throwable) {
                            HookDiagnostics.record(QrDiagnosticsPolicy.METHOD_FEATURE, "二维码 DEX 查找", "FAILED", error.javaClass.simpleName)
                        }
                    }
                    if (activity.get() == null) return@execute
                    val preferences = readSettings(host)
                    HookDiagnostics.signFakerSettings(preferences)
                    val request = requireNotNull(host.contentResolver.call(HookReportProvider.URI, "scanRequest", host.packageName, null)).getLong("request")
                    if (request > lastRequest) { lastRequest = request; scan(true) }
                } catch (error: Exception) {
                    failure("模块配置读取", error, "无法读取设置，本次保留原流程")
                }
            }
            main.postDelayed(this, 3000)
        }
    }

    fun rescan() = scan(true)

    private fun scan(force: Boolean) {
        if (!scanning.compareAndSet(false, true)) return
        HookDiagnostics.scanState("正在查找随地大小签批量入口")
        worker.execute {
            try {
                val host = checkNotNull(context)
                val classLoader = checkNotNull(loader)
                val cache = SignDiscoveryCache(host)
                val identity = cache.identify()
                originalListRecipe = host.packageName == HookTarget.SignFakerOriginal.packageName &&
                    identity.split('|')[1] == ORIGINAL_APK_SHA256
                gestureAdapter = when {
                    nativeCodeHookInstalled -> null
                    originalListRecipe -> SignFakerGestureAdapter(classLoader, original = true)
                    host.packageName == HookTarget.SignFakerFork.packageName && identity.split('|')[1] == SignFakerGestureAdapter.APK_SHA256 -> SignFakerGestureAdapter(classLoader)
                    else -> null
                }
                if (gestureAdapter?.original == false) SignFakerCookieSession.install(classLoader, host)
                if (gestureAdapter != null && !gestureHookInstalled) {
                    val adapter = checkNotNull(gestureAdapter)
                    if (adapter.original) {
                        val caller = Class.forName("t5", false, classLoader)
                            .getDeclaredMethod("invoke", Any::class.java, Any::class.java, Any::class.java)
                        if (!HookRuntime.deoptimize(caller)) {
                            HookDiagnostics.record("随地大小签手势页面", HookDiagnostics.signature(caller), "UNSUPPORTED",
                                "框架未确认调用者去优化，需进入页面验证监听器是否触发")
                        }
                    }
                    val captureClass = adapter.captureClass
                    HookRuntime.hookAllConstructors(Class.forName(captureClass, false, classLoader), object : ModernHookCallback() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            if (param.hasThrowable()) return
                            val adapter = checkNotNull(gestureAdapter)
                            try {
                                val page = adapter.page(requireNotNull(param.thisObject)) ?: return
                                main.post { onPageCreated(adapter, page) }
                            } catch (error: Throwable) { failure("手势字段核对", error, "保留手动输入") }
                        }
                    })
                    gestureHookInstalled = true
                }
                if (!nativeCodeHookInstalled) {
                    HookDiagnostics.record("随地大小签手势取码", "代码指纹适配", if (gestureAdapter != null) "FOUND" else "UNSUPPORTED",
                        if (gestureAdapter != null) "已核对当前 APK 的字段映射，进入手势页面后取码校验；提交仍需点击签到" else "此 APK 尚未核对手势字段，保留手动输入；批量匹配独立执行")
                    HookDiagnostics.record("随地大小签签到码取码", "新版取码接口", "UNSUPPORTED", "此 APK 未提供新版接口，保留手动输入签到码")
                }
                val moduleInfo = host.packageManager.getApplicationInfo(BuildConfig.APPLICATION_ID, 0)
                System.load("${moduleInfo.sourceDir}!/lib/arm64-v8a/libdexkit.so")
                DexKitBridge.create(host.applicationInfo.sourceDir).use { bridge ->
                    SignVerificationDiscovery.observe(bridge, classLoader)
                    val saved = if (force) null else try { cache.load() } catch (error: Exception) {
                        failure("签名缓存", error, "缓存不可读，重新查找代码")
                        null
                    }
                    val cached = saved?.singleOrNull()?.let { entry ->
                        try { cache.resolve(entry, classLoader).takeIf(SignFakerMethodRules::matches) }
                        catch (error: ReflectiveOperationException) { failure("签名缓存", error, "缓存签名不可加载，重新查找代码"); null }
                    }
                    val results = bridge.findMethod(FindMethod.create().matcher(if (cached != null) {
                        MethodMatcher.create().declaredClass(cached.declaringClass.name).name(cached.name)
                    } else MethodMatcher.create().usingStrings("请选择要签到的用户", "所有用户均已签到")))
                    val candidates = results.mapNotNull { data ->
                        val method = data.getMethodInstance(classLoader)
                        HookDiagnostics.record("随地大小签批量入口", HookDiagnostics.signature(method), "FOUND", "DEX 字符串与列表签名核对")
                        if (SignFakerMethodRules.matches(method)) data to method else null
                    }
                    if (candidates.size != 1) {
                        HookDiagnostics.record("随地大小签批量入口", "唯一候选检查", "UNSUPPORTED", "匹配 ${candidates.size} 个兼容入口，保留原始勾选流程")
                        HookDiagnostics.scanState("批量入口未唯一匹配", true)
                        return@use
                    }
                    val (data, method) = candidates.single()
                    if (!originalListRecipe) {
                        // 未核对的混淆列表若没有无参构造，无法安全生成独立的本次选择列表。
                        method.parameterTypes[0].getDeclaredConstructor()
                    }
                    // R8 可能把调用内联到点击 lambda；去优化已确认的直接调用者。
                    data.callers.forEach { caller ->
                        if (caller.methodName != "<init>" && caller.methodName != "<clinit>") {
                            val executable = caller.getMethodInstance(classLoader)
                            if (!HookRuntime.deoptimize(executable)) {
                                HookDiagnostics.record("随地大小签调用者去优化", HookDiagnostics.signature(executable), "UNSUPPORTED", "框架未确认去优化，需实际点击验证入口是否触发")
                            }
                        }
                    }
                    if (installed == null) {
                        HookRuntime.hookMethod(method, object : ModernHookCallback() {
                            override fun beforeHookedMethod(param: MethodHookParam) = onClick(param)
                        })
                        installed = method
                    } else check(installed == method) { "同一进程的已安装入口发生变化，需要重启目标应用" }
                    HookDiagnostics.record("随地大小签批量入口", HookDiagnostics.signature(method), "INSTALLED", "按本次点击扩展选择，逐账号结果由原页面处理")
                    cache.save(listOf(CachedSignMethod(method.declaringClass.name, method.name, method.parameterTypes.map { it.name }, false)))
                    HookDiagnostics.scanState(if (cached != null) "已复用同一 APK 的批量入口" else "批量入口查找完成，等待原签到按钮触发", true)
                }
            } catch (error: Throwable) {
                failure("DEX 查找", error, "适配未完成，保留原签到流程")
                HookDiagnostics.scanState("随地大小签查找失败 ${error.javaClass.simpleName}", true)
            } finally { scanning.set(false) }
        }
    }

    private fun onClick(param: ModernHookCallback.MethodHookParam) {
        HookDiagnostics.invoked("随地大小签批量入口", HookDiagnostics.signature(param.method))
        if (pending) { param.setResult(null); return }
        try {
            check(Looper.myLooper() == Looper.getMainLooper())
            val host = checkNotNull(context)
            val preferences = readSettings(host)
            HookDiagnostics.signFakerSettings(preferences)
            if (!preferences.ignoreSelection && !preferences.fetchGesture) return
            val selections = (param.args[0] as List<*>).map { it as Boolean }
            val statuses = param.args[4] as List<*>
            val sessions = param.args[5] as List<*>
            val expanded = SignFakerBatchSelection.expanded(selections, sessions.size, statuses.size)
            val adapter = gestureAdapter
            val page = if (preferences.fetchGesture) adapter?.page(requireNotNull(param.args[6])) else null
            if (page != null && !adapter!!.isVerified(page)) {
                if (adapter.isSigning(page)) { param.setResult(null); return }
                latestPage = page
                if (fetchPage(adapter, page)) param.setResult(null)
                return
            }
            if (preferences.ignoreSelection) replaceSelections(param, expanded)
            HookDiagnostics.record("随地大小签批量执行", "原页面提交流程", "SUBMITTED", "已交给原页面筛选已成功项；各账号结果以应用页面为准")
        } catch (error: Throwable) {
            failure("点击入口", error, "未修改原流程，请按原方式选择账号和输入手势")
        }
    }

    private fun onPageCreated(adapter: SignFakerGestureAdapter, page: SignFakerGestureAdapter.Page) {
        latestPage = page
        val foreground = activity.get() ?: return
        val epoch = generation
        val decor = foreground.window.decorView
        // 等本次 Compose 提交的 AndroidView 挂载；只观察下一帧，不轮询或重试网络。
        decor.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                if (decor.viewTreeObserver.isAlive) decor.viewTreeObserver.removeOnPreDrawListener(this)
                if (generation == epoch && latestPage?.text === page.text) {
                    try {
                        if (!pending && readSettings(checkNotNull(context)).fetchGesture && !adapter.isVerified(page) && !adapter.isSigning(page)) {
                            fetchPage(adapter, page)
                        }
                    } catch (error: Throwable) { failure("手势页面识别", error, "保留手动输入") }
                }
                return true
            }
        })
    }

    private fun fetchPage(adapter: SignFakerGestureAdapter, page: SignFakerGestureAdapter.Page): Boolean {
        val foreground = activity.get() ?: return false
        val pattern = findPattern(foreground.window.decorView) ?: return false
        val epoch = generation
        val originalText = adapter.text(page)
        pending = true
        Toast.makeText(foreground, "正在取码并校验手势", Toast.LENGTH_SHORT).show()
        worker.execute {
            val result = runCatching { adapter.fetchAndValidate(page) }
            val settings = runCatching { readSettings(checkNotNull(context)) }
            main.post {
                pending = false
                val unchanged = generation == epoch && activity.get() === foreground && pattern.isAttachedToWindow &&
                    pattern.isShown && !foreground.isFinishing && !foreground.isDestroyed && latestPage?.text === page.text
                if (!unchanged || settings.getOrNull()?.fetchGesture != true) {
                    HookDiagnostics.record("随地大小签手势取码", "当前点击批次", "CANCELLED", "页面、账号选择或配置已变化，本次未提交")
                    return@post
                }
                try {
                    if (adapter.text(page) != originalText || adapter.isVerified(page) || adapter.isSigning(page)) {
                        HookDiagnostics.record("随地大小签手势取码", "当前点击批次", "CANCELLED", "用户已输入或发起签到，本次未提交")
                        return@post
                    }
                    val code = result.getOrThrow()
                    adapter.apply(page, code)
                    HookDiagnostics.record("随地大小签手势取码", "真实接口校验", "VERIFIED", "手势校验通过，请点击原签到按钮；尚未提交任何账号")
                    Toast.makeText(foreground, "手势校验通过，请点击签到", Toast.LENGTH_LONG).show()
                } catch (error: Throwable) {
                    failure("手势取码", error, "无法自动完成取码或校验，请手动输入；未伪造签到结果")
                    Toast.makeText(foreground, "自动取码或校验失败，请手动输入手势", Toast.LENGTH_LONG).show()
                }
            }
        }
        return true
    }

    /** 创建宿主类型的临时选择列表，仅替换本次同步筛选参数，避免改写页面持有的选择状态。 */
    private fun replaceSelections(param: ModernHookCallback.MethodHookParam, selections: List<Boolean>) {
        @Suppress("UNCHECKED_CAST")
        val copy = if (originalListRecipe && param.method.parameterTypes[0].name == "qt4") {
            // 原版 clear() 使用 as4.b 空向量；直接从空向量创建列表，避免读取页面的 Snapshot 记录。
            val emptyField = Class.forName("as4", false, checkNotNull(loader)).getDeclaredField("b")
            emptyField.isAccessible = true
            val vector = requireNotNull(emptyField.get(null))
            HookRuntime.newInstance(param.method.parameterTypes[0], vector)
        } else HookRuntime.newInstance(param.method.parameterTypes[0])
        @Suppress("UNCHECKED_CAST")
        val list = copy as MutableList<Boolean>
        list.clear()
        list.addAll(selections)
        param.args[0] = list
    }

    private fun findPattern(view: View): View? {
        if (view.javaClass.name == gestureAdapter?.patternView) return view
        if (view is ViewGroup) for (index in 0 until view.childCount) findPattern(view.getChildAt(index))?.let { return it }
        return null
    }

    private fun readSettings(host: Context): SignFakerPreferences {
        val values = requireNotNull(host.contentResolver.call(HookReportProvider.URI, "signFakerSettings", null, null))
        require(values.get("ignoreSelection") is Boolean && values.get("fetchGesture") is Boolean && values.get("fetchCode") is Boolean)
        if (values.containsKey("qrDiagnostics")) require(values.get("qrDiagnostics") is Boolean)
        return SignFakerPreferences(values.getBoolean("ignoreSelection"), values.getBoolean("fetchGesture"),
            values.getBoolean("fetchCode"), values.getBoolean("qrDiagnostics", false))
    }

    private fun failure(target: String, error: Throwable, recovery: String) {
        // 宿主异常消息可能含 URL、账号或手势，只发布异常类型和固定恢复说明。
        HookDiagnostics.record("实验性适配", target, "FAILED", "${error.javaClass.simpleName}：$recovery")
    }

    private const val ORIGINAL_APK_SHA256 = "99f1c791e65dc89abb8c5df2579653240ed0538fce5ff5e8b4802381c70c5885"
}
