package com.fredoseep.chaoxinghook.function

import java.net.URI

/** 原版显式声明的两个签到主机；保持 HTTPS、端口和具体接口路径校验。 */
object SignFakerRouteRules {
    const val ORIGIN = "mobilelearn.chaoxing.com"
    const val ROUTED = "data-xxt.aichaoxing.com"

    fun acceptsResponse(url: URI, expectedPath: String, routed: Boolean): Boolean =
        url.scheme == "https" && url.userInfo == null && (url.port == -1 || url.port == 443) &&
            url.path == expectedPath && (url.host == ORIGIN || routed && url.host == ROUTED)
}
