package com.fredoseep.chaoxinghook.function

import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebView
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.lang.ref.WeakReference
import java.util.WeakHashMap

/** 观察教师端的正常刷新请求；令牌仅在当前页面内存中比较，不输出值。 */
object TeacherQrDiagnostics {
    private val attached = WeakHashMap<WebView, Boolean>()
    private val main = Handler(Looper.getMainLooper())
    private const val FEATURE = QrDiagnosticsPolicy.TEACHER_FEATURE
    private val flags = setOf("usesDateNow", "usesGetTime", "referencesEnc", "referencesMd5",
        "referencesRefreshQRCode", "referencesSignCode", "timeNearClientMilliseconds",
        "timeNearClientSeconds", "encChanged", "signCodeChanged", "encHexadecimal", "tokensChangedTogether")
    private val measurements = setOf("requestIntervalMilliseconds", "requestTimeDigits", "requestTimeStep",
        "encChangeIntervalMilliseconds", "signCodeChangeIntervalMilliseconds", "signCodeLength",
        "encChangeCount", "signCodeChangeCount")
    private val fields = setOf("id", "activeId", "courseId", "classId", "puid", "uid", "c", "code",
        "enc", "t", "time", "timestamp", "_", "data", "result", "status", "msg", "signCode", "ewm")

    @JvmStatic
    fun attach(view: WebView) {
        if (attached.put(view, true) == null) {
            // 接口在下一次加载才对 JS 可见，预先挂载惰性接口以支持当前页面开关；关闭时拒绝所有报告。
            view.addJavascriptInterface(ReportBridge(view), "__cxTeacherQrDiagnostics")
        }
    }

    @JvmStatic
    fun inspect(view: WebView) {
        if (!QrDiagnosticsSettings.enabled) return
        attach(view)
        val page = Uri.parse(view.url ?: return)
        if (!isOfficialPage(page)) return
        view.evaluateJavascript(SCRIPT.replace("__CX_QR_GENERATION__", QrDiagnosticsSettings.generation.toString()), null)
    }

    fun settingsChanged(generation: Long) {
        main.post {
            if (QrDiagnosticsSettings.generation != generation) return@post
            for (view in attached.keys.toList()) {
                if (QrDiagnosticsSettings.enabled) inspect(view)
                else view.evaluateJavascript("window.__cxTeacherQrCleanup && window.__cxTeacherQrCleanup();", null)
            }
        }
    }

    private fun isOfficialPage(page: Uri): Boolean =
        page.scheme in setOf("https", "http") &&
            (page.host == "chaoxing.com" || page.host?.endsWith(".chaoxing.com") == true)

    class ReportBridge(view: WebView) {
        private val reference = WeakReference(view)

        @JavascriptInterface
        fun publish(generationValue: String, stage: String, raw: String) {
            val generation = generationValue.toLongOrNull() ?: return
            if (!QrDiagnosticsSettings.accepts(generation)) return
            if (stage !in setOf("source", "refresh") || raw.length > 16384) return
            val clean = try {
                val value = JSONObject(raw)
                JSONObject().apply {
                    for (name in flags) {
                        if (value.has(name)) put(name, value.getBoolean(name))
                    }
                    for (name in listOf("requestFields", "responseFields")) {
                        value.optJSONArray(name)?.let { array ->
                            val accepted = JSONArray()
                            for (index in 0 until array.length()) {
                                val field = array.getString(index)
                                if (field in fields) accepted.put(field)
                            }
                            put(name, accepted)
                        }
                    }
                    for (name in listOf("scripts", "requestPath")) {
                        val paths = if (name == "requestPath" && value.has(name)) {
                            JSONArray().put(value.getString(name))
                        } else value.optJSONArray(name) ?: continue
                        val accepted = JSONArray()
                        for (index in 0 until paths.length()) {
                            val url = Uri.parse(paths.getString(index))
                            if (isOfficialPage(url)) accepted.put("${url.host}${url.path.orEmpty()}")
                        }
                        put(name, accepted)
                    }
                    for (name in listOf("literalTimerMilliseconds", "encLengths")) {
                        value.optJSONArray(name)?.let { array ->
                            val accepted = JSONArray()
                            for (index in 0 until array.length()) accepted.put(array.getLong(index))
                            put(name, accepted)
                        }
                    }
                    for (name in measurements) {
                        if (value.has(name)) put(name, value.getLong(name))
                    }
                    val format = value.optString("responseFormat")
                    if (format in setOf("json", "non-json", "unavailable", "too-large")) put("responseFormat", format)
                }
            } catch (_: JSONException) {
                reference.get()?.post {
                    if (QrDiagnosticsSettings.accepts(generation)) {
                        HookDiagnostics.record(FEATURE, "观察报告", "FAILED", "页面返回的诊断结构无效")
                    }
                }
                return
            }
            val view = reference.get() ?: return
            view.post {
                if (!QrDiagnosticsSettings.accepts(generation)) return@post
                val page = Uri.parse(view.url ?: return@post)
                if (!isOfficialPage(page)) return@post
                val target = if (stage == "source") "${page.host}${page.path.orEmpty()} · 页面脚本"
                    else clean.optJSONArray("requestPath")?.optString(0)?.takeIf { it.isNotEmpty() } ?: return@post
                HookDiagnostics.record(FEATURE, target,
                    if (stage == "source") "FOUND" else "OBSERVED", clean.toString())
            }
        }
    }

    private val SCRIPT = """
        (function () {
            var generation = __CX_QR_GENERATION__;
            var text = document.body ? document.body.innerText : '';
            if (text.indexOf('二维码签到') < 0 || text.indexOf('签到率') < 0) return 'not-teacher-qr';
            if (window.__cxTeacherQrObserved === generation) return 'already-observing';
            if (window.__cxTeacherQrCleanup) window.__cxTeacherQrCleanup();
            window.__cxTeacherQrObserved = generation;
            var active = true;
            var allowed = ['id','activeId','courseId','classId','puid','uid','c','code','enc','t','time','timestamp','_','data','result','status','msg','signCode','ewm'];
            function publish(stage, value) {
                if (!active) return;
                window.__cxTeacherQrDiagnostics.publish(String(generation), stage, JSON.stringify(value));
            }
            function official(url) {
                return (url.protocol === 'https:' || url.protocol === 'http:') &&
                    (url.hostname === 'chaoxing.com' || url.hostname.endsWith('.chaoxing.com'));
            }
            var source = '', scripts = [];
            Array.from(document.scripts).forEach(function (script) {
                if (!script.src) { source += script.textContent + '\n'; return; }
                var url = new URL(script.src, location.href);
                if (official(url)) scripts.push(url.origin + url.pathname);
            });
            var timers = Array.from(source.matchAll(/set(?:Interval|Timeout)\s*\([\s\S]{0,1200}?,\s*(\d+)\s*\)/g), function (match) { return Number(match[1]); });
            publish('source', {scripts: scripts, literalTimerMilliseconds: timers,
                usesDateNow: /Date\.now\s*\(/.test(source), usesGetTime: /\.getTime\s*\(/.test(source),
                referencesEnc: /\benc\b/.test(source), referencesMd5: /\bmd5\b/i.test(source),
                referencesRefreshQRCode: /refreshQRCode/.test(source), referencesSignCode: /\bsignCode\b/.test(source)});
            var previous = Object.create(null);
            function requestMetadata(rawUrl) {
                if (!active) return null;
                var url;
                try { url = new URL(rawUrl, location.href); } catch (error) { return null; }
                if (!official(url) || !/sign|qrcode|ewm/i.test(url.pathname)) return null;
                var path = url.origin + url.pathname, now = performance.now();
                // 同一路径的不同活动不能混在一起比较；活动 ID 不进入报告。
                var groupKey = path + '\n' + (url.searchParams.get('activeId') || '');
                var group = previous[groupKey];
                if (!group) group = previous[groupKey] = {sequence: 0, lastResponseSequence: 0, tokens: Object.create(null)};
                var value = {requestPath: path, requestFields: Array.from(url.searchParams.keys()).filter(function (key) { return allowed.indexOf(key) >= 0; })};
                if (group.requestedAt !== undefined) value.requestIntervalMilliseconds = Math.round(now - group.requestedAt);
                group.requestedAt = now;
                if (url.pathname === '/v2/apis/sign/refreshQRCode') {
                    var time = url.searchParams.get('time');
                    if (time !== null && /^\d+$/.test(time)) {
                        value.requestTimeDigits = time.length;
                        var number = Number(time);
                        if (Number.isSafeInteger(number)) {
                            var clientNow = Date.now();
                            // 只判定是否处于请求发起前后一秒内，不输出绝对时间。
                            value.timeNearClientMilliseconds = Math.abs(number - clientNow) <= 1000;
                            value.timeNearClientSeconds = Math.abs(number - Math.floor(clientNow / 1000)) <= 1;
                            if (group.timeNumber !== undefined) value.requestTimeStep = number - group.timeNumber;
                            group.timeNumber = number;
                        } else delete group.timeNumber;
                    } else delete group.timeNumber;
                }
                return {value: value, group: group, requestedAt: now, sequence: ++group.sequence,
                    isQrRefresh: url.pathname === '/v2/apis/sign/refreshQRCode'};
            }
            function compareToken(request, name, token) {
                var state = request.group.tokens[name], value = request.value;
                if (!state) {
                    state = request.group.tokens[name] = {value: token, changedAt: request.requestedAt, changes: 0};
                } else {
                    value[name + 'Changed'] = state.value !== token;
                    if (value[name + 'Changed']) {
                        // 首次变化的间隔只有下界，从第二次变化起才是完整的轮换间隔。
                        if (state.changes > 0) state.interval = Math.round(request.requestedAt - state.changedAt);
                        state.value = token; state.changedAt = request.requestedAt; state.changes++;
                    }
                }
                value[name + 'ChangeCount'] = state.changes;
                if (state.interval !== undefined) value[name + 'ChangeIntervalMilliseconds'] = state.interval;
            }
            function responseMetadata(request, response) {
                if (!active) return;
                var value = request.value, keys = [], lengths = [], tokens = {enc: [], signCode: []};
                function visit(object, depth) {
                    if (!object || typeof object !== 'object' || Array.isArray(object) || depth > 2) return;
                    Object.keys(object).forEach(function (key) {
                        if (allowed.indexOf(key) < 0) return;
                        if (keys.indexOf(key) < 0) keys.push(key);
                        if (key === 'enc' && typeof object[key] === 'string') lengths.push(object[key].length);
                        if (key in tokens && (typeof object[key] === 'string' || typeof object[key] === 'number')) tokens[key].push(String(object[key]));
                        if (key === 'data' || key === 'result' || key === 'ewm') visit(object[key], depth + 1);
                    });
                }
                visit(response, 0);
                // 延迟到达的旧响应不能覆盖新响应的令牌状态。
                if (request.isQrRefresh && request.sequence > request.group.lastResponseSequence) {
                    request.group.lastResponseSequence = request.sequence;
                    if (tokens.enc.length === 1) {
                        compareToken(request, 'enc', tokens.enc[0]);
                        value.encHexadecimal = /^[0-9a-f]+$/i.test(tokens.enc[0]);
                    }
                    if (tokens.signCode.length === 1) {
                        compareToken(request, 'signCode', tokens.signCode[0]);
                        value.signCodeLength = tokens.signCode[0].length;
                    }
                    if ('encChanged' in value && 'signCodeChanged' in value) value.tokensChangedTogether = value.encChanged && value.signCodeChanged;
                }
                value.responseFormat = 'json'; value.responseFields = keys; value.encLengths = lengths;
                publish('refresh', value);
            }
            function responseText(request, raw) {
                if (!active) return;
                var value = request.value;
                if (raw.length > 262144) { value.responseFormat = 'too-large'; publish('refresh', value); return; }
                var response;
                try { response = JSON.parse(raw); } catch (error) { value.responseFormat = 'non-json'; publish('refresh', value); return; }
                responseMetadata(request, response);
            }
            var originalOpen = XMLHttpRequest.prototype.open;
            var observedRequests = new WeakMap();
            function observedOpen(method, url) {
                var returned = originalOpen.apply(this, arguments);
                var previousListener = observedRequests.get(this);
                if (previousListener) this.removeEventListener('load', previousListener);
                observedRequests.delete(this);
                var request = requestMetadata(url);
                if (request) {
                    var listener = function () {
                        observedRequests.delete(this);
                        if (!active) return;
                        if (this.responseType === 'json') responseMetadata(request, this.response);
                        else if (this.responseType === '' || this.responseType === 'text') responseText(request, this.responseText);
                        else { request.value.responseFormat = 'unavailable'; publish('refresh', request.value); }
                    };
                    observedRequests.set(this, listener);
                    this.addEventListener('load', listener, {once: true});
                }
                return returned;
            }
            XMLHttpRequest.prototype.open = observedOpen;
            var originalFetch = window.fetch;
            function observedFetch(input) {
                var request = requestMetadata(input instanceof Request ? input.url : String(input));
                var pending = originalFetch.apply(this, arguments);
                if (request) pending.then(function (response) {
                    if (!active) return;
                    return response.clone().text().then(function (raw) { responseText(request, raw); });
                }).catch(function () {
                    if (!active) return;
                    request.value.responseFormat = 'unavailable'; publish('refresh', request.value);
                });
                return pending;
            }
            if (typeof originalFetch === 'function') window.fetch = observedFetch;
            function cleanup() {
                active = false;
                previous = Object.create(null);
                if (XMLHttpRequest.prototype.open === observedOpen) XMLHttpRequest.prototype.open = originalOpen;
                if (window.fetch === observedFetch) window.fetch = originalFetch;
                window.removeEventListener('pagehide', cleanup);
                delete window.__cxTeacherQrObserved;
                if (window.__cxTeacherQrCleanup === cleanup) delete window.__cxTeacherQrCleanup;
            }
            window.__cxTeacherQrCleanup = cleanup;
            window.addEventListener('pagehide', cleanup, {once: true});
            return 'observing-teacher-qr';
        })();
    """.trimIndent()
}
