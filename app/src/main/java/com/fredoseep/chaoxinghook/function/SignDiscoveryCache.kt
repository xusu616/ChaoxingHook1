package com.fredoseep.chaoxinghook.function

import android.content.Context
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.lang.reflect.Method
import java.security.MessageDigest

data class CachedSignMethod(
    val owner: String,
    val name: String,
    val parameters: List<String>,
    val callback: Boolean,
)

/** 只缓存代码签名。APK 变更使匹配结果失效，旧版网页实现始终保留。 */
class SignDiscoveryCache(private val context: Context) {
    private val file = AtomicFile(File(context.filesDir, "chaoxinghook_sign_dex_cache.json"))
    private var identity = ""

    fun identify(): String {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        val digest = MessageDigest.getInstance("SHA-256")
        // APK 代码指纹包括分包，不依赖可能重复的 versionName。
        val paths = listOf(context.applicationInfo.sourceDir) + context.applicationInfo.splitSourceDirs.orEmpty()
        paths.sorted().forEach { path ->
            File(path).inputStream().use { stream ->
                val bytes = ByteArray(64 * 1024)
                while (true) {
                    val count = stream.read(bytes)
                    if (count < 0) break
                    digest.update(bytes, 0, count)
                }
            }
        }
        identity = "${info.longVersionCode}|${digest.digest().joinToString("") { "%02x".format(it) }}|rules-2"
        return identity
    }

    fun load(): List<CachedSignMethod>? {
        if (!file.baseFile.exists() && !File(file.baseFile.path + ".bak").exists()) return null
        val report = file.openRead().bufferedReader().use { JSONObject(it.readText()) }
        if (report.optString("identity") != identity) return null
        val rows = report.getJSONArray("methods")
        return List(rows.length()) { index ->
            val row = rows.getJSONObject(index)
            val params = row.getJSONArray("parameters")
            CachedSignMethod(row.getString("owner"), row.getString("name"), List(params.length()) { params.getString(it) }, row.getBoolean("callback"))
        }
    }

    fun save(methods: List<CachedSignMethod>) {
        val rows = JSONArray()
        methods.distinct().forEach { method ->
            rows.put(JSONObject().put("owner", method.owner).put("name", method.name)
                .put("parameters", JSONArray(method.parameters)).put("callback", method.callback))
        }
        val text = JSONObject().put("identity", identity).put("methods", rows).toString()
        val stream = file.startWrite()
        try {
            stream.write(text.toByteArray(Charsets.UTF_8))
            file.finishWrite(stream)
        } catch (error: Exception) {
            file.failWrite(stream)
            throw error
        }
    }

    fun resolve(method: CachedSignMethod, loader: ClassLoader): Method {
        val primitives = mapOf("boolean" to Boolean::class.javaPrimitiveType, "byte" to Byte::class.javaPrimitiveType,
            "short" to Short::class.javaPrimitiveType, "char" to Char::class.javaPrimitiveType,
            "int" to Int::class.javaPrimitiveType, "long" to Long::class.javaPrimitiveType,
            "float" to Float::class.javaPrimitiveType, "double" to Double::class.javaPrimitiveType)
        val params = method.parameters.map { primitives[it] ?: Class.forName(it, false, loader) }.toTypedArray()
        return Class.forName(method.owner, false, loader).getDeclaredMethod(method.name, *params)
    }

    fun confirmedCallback(method: Method) {
        // 与扫描保存共用同一工作线程调用，确认列表保持独立，不把观察 Hook 当业务成功。
        val entry = CachedSignMethod(method.declaringClass.name, method.name, method.parameterTypes.map { it.name }, true)
        save(load().orEmpty() + entry)
        context.getSharedPreferences("chaoxinghook_sign_confirmed", Context.MODE_PRIVATE).edit()
            .putString("identity", identity).putString("callback", HookDiagnostics.signature(method)).apply()
    }

    fun preferredCallback(): String? {
        val prefs = context.getSharedPreferences("chaoxinghook_sign_confirmed", Context.MODE_PRIVATE)
        return if (prefs.getString("identity", "") == identity) prefs.getString("callback", null) else null
    }
}
