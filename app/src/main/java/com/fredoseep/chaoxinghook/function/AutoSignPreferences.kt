package com.fredoseep.chaoxinghook.function

data class AutoSignPreferences(val gesture: Boolean, val code: Boolean)

/** 只处理自动签到两个开关，写回时保留其他配置及未知字段。 */
object AutoSignPreferencesCodec {
    const val GESTURE_KEY = "是否开启手势自动签到"
    const val CODE_KEY = "是否开启签到码自动签到"

    fun read(text: String): AutoSignPreferences? {
        var gesture: Boolean? = null
        var code: Boolean? = null
        for (line in text.lineSequence()) {
            val key = line.substringBefore(':').trim()
            if (key != GESTURE_KEY && key != CODE_KEY) continue
            val value = line.substringAfter(':').trim().lowercase().toBooleanStrict()
            if (key == GESTURE_KEY) gesture = value else code = value
        }
        return if (gesture != null && code != null) AutoSignPreferences(gesture, code) else null
    }

    fun replace(text: String, preferences: AutoSignPreferences): String {
        val remaining = mutableSetOf(GESTURE_KEY, CODE_KEY)
        val result = text.lineSequence().map { line ->
            when (val key = line.substringBefore(':').trim()) {
                GESTURE_KEY, CODE_KEY -> {
                    remaining.remove(key)
                    "$key: ${if (key == GESTURE_KEY) preferences.gesture else preferences.code}"
                }
                else -> line
            }
        }.joinToString("\n")
        return buildString {
            append(result)
            if (isNotEmpty() && last() != '\n') append('\n')
            for (key in remaining) {
                append(key).append(": ")
                    .append(if (key == GESTURE_KEY) preferences.gesture else preferences.code).append('\n')
            }
        }
    }
}
