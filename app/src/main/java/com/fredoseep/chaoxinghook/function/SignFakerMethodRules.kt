package com.fredoseep.chaoxinghook.function

import java.lang.reflect.Method
import java.lang.reflect.Modifier

/** 字符串命中后核对列表角色；Compose 类本身也可能被混淆，不能依赖其包名。 */
object SignFakerMethodRules {
    fun matches(method: Method): Boolean {
        val p = method.parameterTypes
        return Modifier.isStatic(method.modifiers) && method.returnType == Void.TYPE && p.size == 10 &&
            List::class.java.isAssignableFrom(p[0]) && p[5] == p[0] &&
            p[4] == List::class.java && p[7] == Map::class.java
    }
}
