package com.fredoseep.chaoxinghook.function

data class SignFakerPreferences(
    val ignoreSelection: Boolean = false,
    val fetchGesture: Boolean = false,
    val fetchCode: Boolean = false,
    val qrDiagnostics: Boolean = false,
)

object SignFakerPreferencesCodec {
    const val BATCH_KEY = "是否开启随地大小签忽略勾选"
    const val GESTURE_KEY = "是否开启随地大小签手势取码"
    const val CODE_KEY = "是否开启随地大小签签到码取码"
    const val QR_DIAGNOSTICS_KEY = "是否开启二维码诊断"

    fun read(text: String): SignFakerPreferences {
        var batch = false
        var gesture = false
        var code = false
        var qrDiagnostics = false
        for (line in text.lineSequence()) {
            val key = line.substringBefore(':').trim()
            if (key !in setOf(BATCH_KEY, GESTURE_KEY, CODE_KEY, QR_DIAGNOSTICS_KEY)) continue
            val value = line.substringAfter(':').trim().lowercase().toBooleanStrict()
            when (key) {
                BATCH_KEY -> batch = value
                GESTURE_KEY -> gesture = value
                CODE_KEY -> code = value
                QR_DIAGNOSTICS_KEY -> qrDiagnostics = value
            }
        }
        return SignFakerPreferences(batch, gesture, code, qrDiagnostics)
    }
}
