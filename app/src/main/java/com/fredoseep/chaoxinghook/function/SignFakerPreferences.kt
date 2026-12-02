package com.fredoseep.chaoxinghook.function

data class SignFakerPreferences(val ignoreSelection: Boolean = false, val fetchGesture: Boolean = false)

object SignFakerPreferencesCodec {
    const val BATCH_KEY = "是否开启随地大小签忽略勾选"
    const val GESTURE_KEY = "是否开启随地大小签手势取码"

    fun read(text: String): SignFakerPreferences {
        var batch = false
        var gesture = false
        for (line in text.lineSequence()) {
            val key = line.substringBefore(':').trim()
            if (key != BATCH_KEY && key != GESTURE_KEY) continue
            val value = line.substringAfter(':').trim().lowercase().toBooleanStrict()
            if (key == BATCH_KEY) batch = value else gesture = value
        }
        return SignFakerPreferences(batch, gesture)
    }
}
