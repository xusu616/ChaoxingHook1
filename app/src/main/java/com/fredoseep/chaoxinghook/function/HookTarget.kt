package com.fredoseep.chaoxinghook.function

enum class HookTarget(val packageName: String, val label: String) {
    Chaoxing("com.chaoxing.mobile", "学习通"),
    SignFakerFork("io.github.rd227.chaoxingsignfaker", "随地大小签 修改版"),
    SignFakerOriginal("org.aquamarine5.brainspark.chaoxingsignfaker", "随地大小签 原版");

    val isSignFaker: Boolean get() = this != Chaoxing

    companion object {
        fun fromPackage(packageName: String): HookTarget? = entries.firstOrNull { it.packageName == packageName }
    }
}
