package com.fredoseep.chaoxinghook.function

/** 登录会话保留原顺序，同名网页 Cookie 使用服务器最后返回的值。 */
object SignFakerCookieRules {
    fun <T> merge(session: List<T>, page: List<T>, name: (T) -> String): List<T> {
        val merged = linkedMapOf<String, T>()
        session.forEach { merged[name(it)] = it }
        page.forEach { merged[name(it)] = it }
        return merged.values.toList()
    }
}
