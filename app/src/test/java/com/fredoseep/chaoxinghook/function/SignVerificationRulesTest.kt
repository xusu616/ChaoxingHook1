package com.fredoseep.chaoxinghook.function

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SignVerificationRulesTest {
    @Test fun fieldClueCannotMatchVideoEncoderSubstring() {
        assertFalse(SignVerificationRules.matchesLiteral("SurfaceEncoder", "faceEnc"))
        assertFalse(SignVerificationRules.matchesLiteral("AVCodecSurfaceEncoder", "faceEnc"))
        assertTrue(SignVerificationRules.matchesLiteral("faceEnc", "faceEnc"))
    }

    @Test fun endpointMayAppearInFullStaticUrl() {
        assertTrue(SignVerificationRules.matchesLiteral("https://mobilelearn.chaoxing.com/widget/sign/pcStuSignController/checkSignCode", "/widget/sign/pcStuSignController/checkSignCode"))
        assertFalse(SignVerificationRules.matchesLiteral("https://example.com/check", "/widget/sign/pcStuSignController/checkSignCode"))
    }
}
