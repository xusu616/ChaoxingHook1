package com.fredoseep.chaoxinghook.function

import org.junit.Assert.assertEquals
import org.junit.Test

class SignFakerPreferencesCodecTest {
    @Test fun oldConfigurationKeepsExperimentalFeaturesOff() {
        assertEquals(SignFakerPreferences(), SignFakerPreferencesCodec.read("是否开启手势签到: true"))
    }

    @Test fun independentlyReadsBothSwitches() {
        val text = "${SignFakerPreferencesCodec.BATCH_KEY}: true\n${SignFakerPreferencesCodec.GESTURE_KEY}: false"
        assertEquals(SignFakerPreferences(true, false), SignFakerPreferencesCodec.read(text))
    }

    @Test(expected = IllegalArgumentException::class) fun malformedValuesAreNotSilentlyEnabled() {
        SignFakerPreferencesCodec.read("${SignFakerPreferencesCodec.BATCH_KEY}: yes")
    }

    @Test fun codeCanBeEnabledWithoutGestureOrBatch() {
        assertEquals(SignFakerPreferences(fetchCode = true),
            SignFakerPreferencesCodec.read("${SignFakerPreferencesCodec.CODE_KEY}: true"))
    }

    @Test fun allThreeOptionsRemainIndependent() {
        val text = "${SignFakerPreferencesCodec.BATCH_KEY}: false\n${SignFakerPreferencesCodec.GESTURE_KEY}: true\n${SignFakerPreferencesCodec.CODE_KEY}: true"
        assertEquals(SignFakerPreferences(false, true, true), SignFakerPreferencesCodec.read(text))
    }

    @Test fun existingEnabledOptionsKeepQrDiagnosticsOff() {
        val text = "${SignFakerPreferencesCodec.BATCH_KEY}: true\n${SignFakerPreferencesCodec.GESTURE_KEY}: true\n${SignFakerPreferencesCodec.CODE_KEY}: true"
        assertEquals(SignFakerPreferences(true, true, true, false), SignFakerPreferencesCodec.read(text))
    }

    @Test fun qrDiagnosticsCanBeEnabledWithoutSigningOptions() {
        assertEquals(SignFakerPreferences(qrDiagnostics = true),
            SignFakerPreferencesCodec.read("${SignFakerPreferencesCodec.QR_DIAGNOSTICS_KEY}: true"))
    }

    @Test fun disablingQrDiagnosticsPreservesSigningOptions() {
        val text = "${SignFakerPreferencesCodec.BATCH_KEY}: true\n${SignFakerPreferencesCodec.GESTURE_KEY}: true\n${SignFakerPreferencesCodec.CODE_KEY}: true\n${SignFakerPreferencesCodec.QR_DIAGNOSTICS_KEY}: false"
        assertEquals(SignFakerPreferences(true, true, true, false), SignFakerPreferencesCodec.read(text))
    }

    @Test(expected = IllegalArgumentException::class) fun malformedQrPreferenceIsReported() {
        SignFakerPreferencesCodec.read("${SignFakerPreferencesCodec.QR_DIAGNOSTICS_KEY}: yes")
    }
}
