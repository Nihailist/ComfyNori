package com.fly.comfymobile.model

data class BatchPlan(
    val field: String = "",
    val prompts: List<String> = emptyList(),
    val copies: Int = 1,
    val firstSeed: Long? = null
) {
    val count get() = prompts.size.coerceAtLeast(1) * copies

    // Existing gateways convert integers through Python float before writing node inputs.
    val validSeed get() = firstSeed == null || firstSeed in 0..(9_007_199_254_740_991L - (count - 1))

    fun variants(values: Map<String, String>, seeds: List<String>): List<Map<String, String>> {
        require(copies in 1..32 && count in 1..32)
        require(prompts.isEmpty() || field in values)
        if (firstSeed != null) {
            require(seeds.isNotEmpty() && validSeed)
        }
        return List(count) { index ->
            values.toMutableMap().apply {
                if (prompts.isNotEmpty()) put(field, prompts[index / copies])
                if (firstSeed != null) seeds.forEach { put(it, (firstSeed + index).toString()) }
            }
        }
    }
}
