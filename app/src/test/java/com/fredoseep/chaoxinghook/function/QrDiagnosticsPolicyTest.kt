package com.fredoseep.chaoxinghook.function

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QrDiagnosticsPolicyTest {
    @Test fun disabledDiagnosticsBlockQrMethodsAndTeacherReports() {
        assertFalse(QrDiagnosticsPolicy.allows(false, QrDiagnosticsPolicy.METHOD_FEATURE, "a#verify()"))
        assertFalse(QrDiagnosticsPolicy.allows(false, QrDiagnosticsPolicy.TEACHER_FEATURE, "页面脚本"))
        assertFalse(QrDiagnosticsPolicy.allows(false, "教师二维码诊断", "android.webkit.WebView"))
        assertTrue(QrDiagnosticsPolicy.allows(true, QrDiagnosticsPolicy.METHOD_FEATURE, "a#verify()"))
    }

    @Test fun scannerPageAndDexDescriptorsBelongToQrDiagnostics() {
        assertFalse(QrDiagnosticsPolicy.allows(false, "签到原生页面返回", QrDiagnosticsPolicy.SCANNER_ACTIVITY))
        assertFalse(QrDiagnosticsPolicy.allows(false, "签到原生页面代码结构",
            "Lcom/chaoxing/android/scan/ScannerActivity;->onCreate(Landroid/os/Bundle;)V"))
    }

    @Test fun faceCodeAndUnrelatedLogsRemainAvailable() {
        assertTrue(QrDiagnosticsPolicy.allows(false, "人脸校验方法观察", "a#verify()"))
        assertTrue(QrDiagnosticsPolicy.allows(false, "签到码校验方法观察", "a#verify()"))
        assertTrue(QrDiagnosticsPolicy.allows(false, "签到原生页面",
            "com.chaoxing.facedetection.compat.FaceDetectorCompatActivity"))
        assertTrue(QrDiagnosticsPolicy.allows(false, "网页入口", "a#onPageFinished()"))
    }
}
