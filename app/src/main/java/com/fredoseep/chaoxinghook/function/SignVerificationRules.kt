package com.fredoseep.chaoxinghook.function

object SignVerificationRules {
    fun matchesLiteral(value: String, clue: String): Boolean =
        if (clue.startsWith('/')) value.contains(clue) else value == clue
}
