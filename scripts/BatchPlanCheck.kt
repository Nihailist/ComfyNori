import com.fly.comfymobile.model.BatchPlan

fun main() {
    val original = mapOf("1.text" to "original", "2.seed" to "10", "3.noise_seed" to "15", "4.cfg" to "7")
    val seeds = listOf("2.seed", "3.noise_seed")
    check(BatchPlan().variants(original, emptyList()) == listOf(original))
    val plan = BatchPlan("1.text", listOf("A", "B"), 2, 42L)
    val variants = plan.variants(original, seeds)
    check(variants.map { it["1.text"] } == listOf("A", "A", "B", "B"))
    check(variants.map { it["2.seed"] } == listOf("42", "43", "44", "45"))
    check(variants.all { it["2.seed"] == it["3.noise_seed"] && it["4.cfg"] == "7" })
    check(original["1.text"] == "original" && original["2.seed"] == "10")
    check(BatchPlan(copies = 32).variants(original, seeds).size == 32)
    check(runCatching { plan.copy(copies = 17).variants(original, seeds) }.isFailure)
    check(runCatching { plan.copy(field = "missing").variants(original, seeds) }.isFailure)
    check(runCatching { plan.variants(original, emptyList()) }.isFailure)
    check(!plan.copy(firstSeed = -1).validSeed)
    check(!plan.copy(firstSeed = 9007199254740990).validSeed)
    check(plan.copy(firstSeed = 9007199254740988).validSeed)
    println("BatchPlan checks passed")
}
