package com.fredoseep.chaoxinghook.function

/** 手势最多经过九个节点；数字签到码使用单独的四到八位规则。 */
object SignCodeRules {
    const val GESTURE_PATTERN = "^[1-9]{4,9}$"
    const val CODE_PATTERN = "^[0-9]{4,8}$"

    fun acceptsGesture(value: String): Boolean = Regex(GESTURE_PATTERN).matches(value)
    fun acceptsCode(value: String): Boolean = Regex(CODE_PATTERN).matches(value)
}
