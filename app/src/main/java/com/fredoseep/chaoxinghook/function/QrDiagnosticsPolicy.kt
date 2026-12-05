package com.fredoseep.chaoxinghook.function

/** 二维码诊断的边界；人脸、数字码和其他功能的日志不属于此开关。 */
object QrDiagnosticsPolicy {
    const val METHOD_FEATURE = "二维码校验方法观察"
    const val TEACHER_FEATURE = "教师二维码生成观察"
    const val SCANNER_ACTIVITY = "com.chaoxing.android.scan.ScannerActivity"

    fun isQrEntry(feature: String, target: String): Boolean =
        feature in setOf(METHOD_FEATURE, TEACHER_FEATURE, "教师二维码诊断") ||
            feature.startsWith("签到原生页面") &&
            (target.contains(SCANNER_ACTIVITY) || target.contains(SCANNER_ACTIVITY.replace('.', '/')))

    fun allows(enabled: Boolean, feature: String, target: String): Boolean =
        enabled || !isQrEntry(feature, target)
}
