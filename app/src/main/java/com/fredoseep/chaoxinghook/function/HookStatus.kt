package com.fredoseep.chaoxinghook.function

/** 安装与触发是不同证据；触发过也不能证明服务器接受了签到。 */
data class HookStatus(
    val feature: String,
    val target: String,
    val stage: String,
    val detail: String = "",
    val calls: Long = 0,
)

class HookStatusRegistry {
    private val entries = linkedMapOf<String, HookStatus>()

    @Synchronized
    fun update(feature: String, target: String, stage: String, detail: String = "") {
        val key = "$feature|$target"
        val previous = entries[key]
        // 重扫发现同一方法时，保留本进程已经安装／实际触发的证据。
        if (stage == "FOUND" && previous?.stage in listOf("INSTALLED", "OBSERVED")) return
        entries[key] = HookStatus(feature, target, stage, detail, previous?.calls ?: 0)
    }

    @Synchronized
    fun invoked(feature: String, target: String): Boolean {
        val key = "$feature|$target"
        val previous = entries[key] ?: return false
        if (previous.stage !in listOf("INSTALLED", "OBSERVED")) return false
        entries[key] = previous.copy(stage = "OBSERVED", calls = previous.calls + 1)
        return previous.stage != "OBSERVED"
    }

    @Synchronized
    fun snapshot(): List<HookStatus> = entries.values.toList()

    @Synchronized
    fun removeMatching(predicate: (HookStatus) -> Boolean) {
        entries.entries.removeAll { predicate(it.value) }
    }
}
