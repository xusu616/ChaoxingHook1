package com.fredoseep.chaoxinghook.function

import com.fredoseep.chaoxinghook.xposed.HookRuntime
import org.json.JSONObject
import java.io.Closeable
import java.net.URI

/** 字段映射来自两款已核对的 APK；代码指纹变化时禁用，避免误改其他 lambda 分支。 */
class SignFakerGestureAdapter(private val loader: ClassLoader, val original: Boolean = false) {
    data class Page(val callback: Any, val signer: Any, val text: Any, val verified: Any, val signing: Any?)
    val patternView: String get() = if (original) "mr3" else PATTERN_VIEW
    val captureClass: String get() = if (original) "wi" else "gv1"

    fun page(callback: Any): Page? {
        if (original) {
            if (callback.javaClass.name != "wi") return null
            val signer = field(callback, "d") ?: return null
            if (signer.javaClass.name != "wc0") return null
            check(requireNotNull(signer.javaClass.superclass).name == "wh0")
            if (field(signer, "f") == true) {
                HookDiagnostics.record("随地大小签手势取码", "旧活动入口", "UNSUPPORTED", "旧活动保留原客户端流程，不请求新版手势接口")
                return null
            }
            return Page(callback, signer, requireNotNull(field(callback, "f")), requireNotNull(field(callback, "a")), null)
        }
        if (callback.javaClass.name != "gv1" || field(callback, "a") != 0.toByte()) return null
        val handler = requireNotNull(field(callback, "d"))
        check(handler.javaClass.name == "me0")
        val otherAction = requireNotNull(field(handler, "b"))
        check(otherAction.javaClass.name == "sv1")
        val signer = requireNotNull(field(otherAction, "o"))
        check(signer.javaClass.name == "ma0" && requireNotNull(signer.javaClass.superclass).name == "hf0")
        return Page(callback, signer, requireNotNull(field(callback, "j")),
            requireNotNull(field(callback, "g")), requireNotNull(field(callback, "c")))
    }

    fun isVerified(page: Page) = value(page.verified) == true
    fun isSigning(page: Page) = page.signing?.let(::value) == true
    fun text(page: Page): String = value(page.text) as String

    /** 两次请求均复用宿主 requester 的 CookieJar 和账号身份，模块不保存凭据或手势。 */
    fun fetchAndValidate(page: Page): String {
        val requester = requireNotNull(field(page.signer, "a"))
        check(Class.forName(if (original) "de0" else "rb0", false, loader).isInstance(requester))
        val activeId = field(page.signer, "b") as Long
        require(activeId > 0)
        val before = if (original) null else sessionCookies(page.signer, requester)
        val html = get(requester, "$BASE/newsign/gesture?activeId=$activeId&type=0", "/newsign/gesture")
        if (before != null) {
            val changed = before != sessionCookies(page.signer, requester)
            HookDiagnostics.record("随地大小签取码会话", "额外手势页面", "OBSERVED",
                if (changed) "原提交页面可见的 Cookie 已变化；仅记录比较结果" else "原提交页面可见的 Cookie 未变化；仅记录比较结果")
        }
        val code = SignFakerGestureRules.parse(html)
        HookDiagnostics.record("随地大小签手势页面", "输入域核对", "OBSERVED",
            if (code != null) "找到唯一的有效 code 输入域" else "响应中没有唯一的有效 code 输入域，保留手动输入")
        if (code == null) throw GestureUnavailable()
        val result = get(requester, "$BASE$CHECK?activeId=$activeId&signCode=$code", CHECK)
        if (JSONObject(result).getInt("result") != 1) throw GestureRejected()
        return code
    }

    private fun sessionCookies(signer: Any, requester: Any): List<*> {
        // 当前修改版 vf3.j 为 CookieJar，tr0.k 为 loadForRequest；只比较不可变 Cookie 对象，不写入报告。
        val client = requireNotNull(field(requester, "a"))
        val jar = requireNotNull(field(client, "j"))
        val origin = requireNotNull(HookRuntime.callMethod(signer, "i"))
        return (HookRuntime.callMethod(jar, "k", origin) as List<*>).toList()
    }

    fun apply(page: Page, code: String) {
        check(SignCodeRules.acceptsGesture(code))
        HookRuntime.callMethod(page.text, "setValue", code)
        HookRuntime.callMethod(page.verified, "setValue", true)
    }

    private fun get(requester: Any, url: String, expectedPath: String): String {
        val builder = HookRuntime.newInstance(Class.forName(if (original) "sb4" else "ba4", false, loader))
        HookRuntime.callMethod(builder, "e", url)
        val request = HookRuntime.newInstance(Class.forName(if (original) "ub4" else "da4", false, loader), builder)
        val call = requireNotNull(HookRuntime.callMethod(requester, if (original) "a" else "b", request))
        val response = requireNotNull(HookRuntime.callMethod(call, "d")) as Closeable
        return response.use {
            val status = field(response, "d") as Int
            val finalRequest = requireNotNull(field(response, "a"))
            val finalUrl = URI(requireNotNull(field(finalRequest, "a")).toString())
            val matched = SignFakerRouteRules.acceptsResponse(finalUrl, expectedPath, original)
            HookDiagnostics.record("随地大小签取码响应", expectedPath, "OBSERVED", "HTTP $status；响应仍在预期页面：$matched")
            if (status != 200 || !matched) {
                throw GestureUnavailable()
            }
            val body = requireNotNull(field(response, "g"))
            HookRuntime.callMethod(body, "d") as String
        }
    }

    private fun value(state: Any) = HookRuntime.callMethod(state, "getValue")
    private fun field(instance: Any, name: String) = HookRuntime.getObjectField(instance, name)

    class GestureUnavailable : Exception()
    class GestureRejected : Exception()

    companion object {
        const val APK_SHA256 = "d006382620bec82f92f6d1790de5edc00a3135b07cd08aa618daa33f9339ef61"
        const val PATTERN_VIEW = "eq3"
        private const val BASE = "https://mobilelearn.chaoxing.com"
        private const val CHECK = "/widget/sign/pcStuSignController/checkSignCode"
    }
}
