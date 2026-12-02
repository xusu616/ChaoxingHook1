package com.fredoseep.chaoxinghook.function

/** 只接受已验证页面中的 code 输入域，不从脚本或任意数字猜测手势。 */
object SignFakerGestureRules {
    private val input = Regex("<input\\b[^>]*>", RegexOption.IGNORE_CASE)
    private val nonElements = Regex("<!--[\\s\\S]*?-->|<(script|style)\\b[^>]*>[\\s\\S]*?</\\1\\s*>", RegexOption.IGNORE_CASE)
    private val attribute = Regex("([a-zA-Z][a-zA-Z0-9_-]*)\\s*=\\s*(['\"])(.*?)\\2", RegexOption.DOT_MATCHES_ALL)

    fun parse(html: String): String? {
        val codes = input.findAll(nonElements.replace(html, "")).mapNotNull { tag ->
            val attributes = attribute.findAll(tag.value).associate { it.groupValues[1].lowercase() to it.groupValues[3] }
            if (attributes["id"] == "code") attributes["value"] else null
        }.toList()
        return codes.singleOrNull()?.takeIf { SignCodeRules.acceptsGesture(it) && it.toSet().size == it.length }
    }
}
