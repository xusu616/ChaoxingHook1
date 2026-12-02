package com.fredoseep.chaoxinghook.function

/** 本人占第 0 行；会话和结果行保持原顺序，原页面继续排除已成功的账号。 */
object SignFakerBatchSelection {
    fun expanded(selections: List<Boolean>, otherAccountCount: Int, statusCount: Int): List<Boolean> {
        require(selections.size == otherAccountCount + 1 && statusCount == selections.size) {
            "账号、选择和结果行数量不一致"
        }
        return selections.mapIndexed { index, selected -> index != 0 || selected }
    }
}
