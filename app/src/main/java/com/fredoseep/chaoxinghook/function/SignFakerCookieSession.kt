package com.fredoseep.chaoxinghook.function

import android.content.Context
import com.fredoseep.chaoxinghook.xposed.HookRuntime
import com.fredoseep.chaoxinghook.xposed.ModernHookCallback
import java.net.URI
import java.util.WeakHashMap

/** 已核对修改版的 CookieJar 漏掉网页会话；按原版的同名合并语义保留，仅存在进程内存。 */
object SignFakerCookieSession {
    private val pages = WeakHashMap<Any, MutableMap<String, List<Any>>>()
    private val hooked = mutableSetOf<Class<*>>()
    private var initialized = false

    fun install(loader: ClassLoader, host: Context) {
        if (initialized) return
        val urlClass = Class.forName("k32", false, loader)
        val bridge = Class.forName("ev", false, loader)
            .getDeclaredMethod("b", Class.forName("j74", false, loader))
        if (!HookRuntime.deoptimize(bridge)) {
            HookDiagnostics.record("随地大小签网页会话", HookDiagnostics.signature(bridge), "UNSUPPORTED",
                "框架未确认去优化，需实际请求验证 CookieJar 是否触发")
        }
        val receiver = Class.forName("i32", false, loader).getDeclaredMethod("b",
            Class.forName("tr0", false, loader), urlClass, Class.forName("w02", false, loader))
        if (!HookRuntime.deoptimize(receiver)) {
            HookDiagnostics.record("随地大小签网页会话", HookDiagnostics.signature(receiver), "UNSUPPORTED",
                "框架未确认响应调用者去优化，需实际请求验证 Cookie 接收是否触发")
        }
        HookRuntime.findAndHookMethod("z64", loader, "d", object : ModernHookCallback() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                try {
                    val client = requireNotNull(HookRuntime.getObjectField(requireNotNull(param.thisObject), "a"))
                    val jar = requireNotNull(HookRuntime.getObjectField(client, "j"))
                    ensureJar(jar.javaClass, urlClass, host)
                } catch (error: Throwable) {
                    failed(error)
                }
            }
        })
        initialized = true
    }

    @Synchronized
    private fun ensureJar(type: Class<*>, urlClass: Class<*>, host: Context) {
        if (type in hooked) return
        val save = type.getDeclaredMethod("e", urlClass, List::class.java)
        val load = type.getDeclaredMethod("k", urlClass)
        HookRuntime.hookMethod(save, object : ModernHookCallback() {
            override fun afterHookedMethod(param: MethodHookParam) {
                if (param.hasThrowable()) return
                try {
                    val url = URI(requireNotNull(param.args[0]).toString())
                    val jar = requireNotNull(param.thisObject)
                    if (url.path == "/fanyalogin" && (url.host == "chaoxing.com" || url.host.endsWith(".chaoxing.com"))) {
                        // reLogin 复用 requester 的 CookieJar，新登录替换了会话，旧网页状态必须同步失效。
                        synchronized(pages) { pages.remove(jar) }
                        return
                    }
                    if (!isSignPage(url)) return
                    @Suppress("UNCHECKED_CAST")
                    val updates = param.args[1] as List<Any>
                    synchronized(pages) {
                        val hosts = pages.getOrPut(jar) { mutableMapOf() }
                        hosts[url.host] = SignFakerCookieRules.merge(hosts[url.host].orEmpty(), updates, ::cookieName)
                    }
                    HookDiagnostics.record("随地大小签网页会话", "服务器响应接收", "OBSERVED",
                        if (updates.isEmpty()) "保留先前网页 Cookie，响应没有新值" else "已接收网页 Cookie，仅记录阶段")
                } catch (error: Throwable) { failed(error) }
            }
        })
        HookRuntime.hookMethod(load, object : ModernHookCallback() {
            override fun afterHookedMethod(param: MethodHookParam) {
                if (param.hasThrowable()) return
                try {
                    val url = URI(requireNotNull(param.args[0]).toString())
                    if (!isSignPage(url)) return
                    val settings = requireNotNull(host.contentResolver.call(HookReportProvider.URI, "signFakerSettings", null, null))
                    if (!settings.getBoolean("fetchGesture")) return
                    val jar = requireNotNull(param.thisObject)
                    val page = synchronized(pages) { pages[jar]?.get(url.host).orEmpty() }
                    @Suppress("UNCHECKED_CAST")
                    val session = param.getResult() as List<Any>
                    val merged = SignFakerCookieRules.merge(session, page, ::cookieName)
                    param.setResult(merged)
                    if (merged != session) {
                        HookDiagnostics.record("随地大小签网页会话", "原请求会话合并", "OBSERVED",
                            "已补入同一 CookieJar 的网页 Cookie；未改变账号、提交参数或结果解析")
                    }
                } catch (error: Throwable) { failed(error) }
            }
        })
        hooked.add(type)
    }

    private fun isSignPage(url: URI): Boolean = url.scheme == "https" && url.host == SignFakerRouteRules.ORIGIN &&
        (url.path.startsWith("/newsign/") || url.path.startsWith("/pptSign/") ||
            url.path == "/widget/sign/pcStuSignController/checkSignCode")

    private fun cookieName(cookie: Any): String = HookRuntime.getObjectField(cookie, "a") as String

    private fun failed(error: Throwable) {
        HookDiagnostics.record("随地大小签网页会话", "CookieJar 适配", "FAILED",
            "${error.javaClass.simpleName}：保留原 CookieJar 返回值")
    }
}
