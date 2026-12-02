package com.fredoseep.chaoxinghook.function

import org.junit.Assert.*
import org.junit.Test

class AutoSignPreferencesCodecTest {
    @Test fun readsBothExplicitSwitches() {
        assertEquals(AutoSignPreferences(true, false), AutoSignPreferencesCodec.read(
            "是否开启手势自动签到: true\n是否开启签到码自动签到: false\n"))
    }

    @Test fun missingCompanionSwitchDoesNotDisableHostSettings() {
        assertNull(AutoSignPreferencesCodec.read("是否开启手势自动签到: false\n"))
    }

    @Test fun updatePreservesCoordinatesAndUnknownFields() {
        val text = "经度: 123.456\n未知字段: 保留\n是否开启手势自动签到: false\n是否开启签到码自动签到: false\n"
        val result = AutoSignPreferencesCodec.replace(text, AutoSignPreferences(true, true))
        assertEquals("经度: 123.456\n未知字段: 保留\n是否开启手势自动签到: true\n是否开启签到码自动签到: true\n", result)
        assertEquals(AutoSignPreferences(true, true), AutoSignPreferencesCodec.read(result))
    }

    @Test(expected = IllegalArgumentException::class)
    fun invalidSwitchIsReportedInsteadOfTreatedAsFalse() {
        AutoSignPreferencesCodec.read("是否开启手势自动签到: enabled\n是否开启签到码自动签到: false")
    }
}
