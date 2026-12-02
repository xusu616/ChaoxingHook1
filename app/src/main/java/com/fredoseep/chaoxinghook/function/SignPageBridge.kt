package com.fredoseep.chaoxinghook.function

import android.net.Uri
import android.webkit.JavascriptInterface
import android.webkit.WebView
import org.json.JSONObject
import java.lang.ref.WeakReference

/** 将异步脚本的明确阶段返回界面；桥接不接受任意日志或页面参数。 */
class SignPageBridge(view: WebView) {
    private val reference = WeakReference(view)

    @JavascriptInterface
    fun structure(kind: String, raw: String) {
        if (kind !in setOf("page", "response") || raw.length > 8192) return
        val value = try { JSONObject(raw) } catch (_: org.json.JSONException) { return }
        // 白名单只包含元素名、事件名和静态资源路径，不接受任意网页内容。
        val clean = JSONObject()
        for (key in listOf("inputs", "functions", "events", "scripts", "jsonKeys", "calls", "selectors", "paths")) {
            val values = value.optJSONArray(key) ?: continue
            val strings = org.json.JSONArray()
            for (index in 0 until minOf(values.length(), 40)) {
                val item = values.optString(index)
                if (item.length <= 160 && item.matches(Regex("[A-Za-z0-9_.$/#:@-]+"))) strings.put(item)
            }
            clean.put(key, strings)
        }
        if (value.has("codeLength")) clean.put("codeLength", value.optInt("codeLength"))
        val view = reference.get() ?: return
        view.post {
            val url = Uri.parse(view.url ?: return@post)
            if (url.host != "mobilelearn.chaoxing.com") return@post
            HookDiagnostics.record(if (kind == "response") "签到取码响应结构" else "签到页面事件结构", url.path.orEmpty(), "FOUND", clean.toString())
        }
    }

    @JavascriptInterface
    fun report(step: String, mode: String) {
        if (step !in setOf("page-found", "fetched", "triggered", "filled", "bad-code", "http-failed", "no-jsbridge", "no-jquery", "no-aid", "not-found", "frame-blocked", "unsupported-code-length")) return
        if (mode !in setOf("gesture", "code", "page")) return
        val view = reference.get() ?: return
        view.post {
            val url = Uri.parse(view.url ?: return@post)
            if (url.host != "mobilelearn.chaoxing.com" || url.scheme !in setOf("https", "http")) return@post
            val stage = when (step) {
                "triggered", "filled" -> "SUBMITTED"
                "page-found", "fetched" -> "OBSERVED"
                "not-found" -> "NO_INPUT"
                "no-jquery", "unsupported-code-length" -> "UNSUPPORTED"
                else -> "FAILED"
            }
            val detail = when (step) {
                "triggered" -> "已发送 hasPasswd 事件；请以页面显示的服务器结果确认签到"
                "filled" -> "已填入页面输入通道；请以页面显示的服务器结果确认签到"
                "bad-code" -> "取码响应缺少 code 字段，或其内容不符合当前手势／签到码规则"
                "http-failed" -> "取码请求失败，未提交签到"
                "no-jquery" -> "手势页未提供预期 jQuery 事件入口"
                "frame-blocked" -> "签到 iframe 跨域，无法读取其 DOM"
                "not-found" -> "本页未检测到手势／签到码输入。结果页、普通页面或新模板都可能没有这些元素，这项检查不代表 Hook 失效。"
                else -> step
            }
            HookDiagnostics.record(if (mode == "gesture") "手势自动签到" else if (mode == "code") "签到码自动签到" else "签到页面识别", url.path.orEmpty(), stage, detail)
        }
    }
}
