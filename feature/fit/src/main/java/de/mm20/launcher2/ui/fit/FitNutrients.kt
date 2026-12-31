package de.mm20.launcher2.ui.fit

import org.json.JSONObject

/** Daily totals in display units (mg unless name ends in Ug). Public NIH adult RDAs, not Cronometer’s table. */
data class NutrientAmounts(
    val vitaminAUg: Float = 0f,
    val vitaminCMg: Float = 0f,
    val vitaminDUg: Float = 0f,
    val vitaminEMg: Float = 0f,
    val vitaminKUg: Float = 0f,
    val b1Mg: Float = 0f,
    val b2Mg: Float = 0f,
    val b6Mg: Float = 0f,
    val folateUg: Float = 0f,
    val b12Ug: Float = 0f,
    val calciumMg: Float = 0f,
    val ironMg: Float = 0f,
    val magnesiumMg: Float = 0f,
    val potassiumMg: Float = 0f,
    val zincMg: Float = 0f,
    val phosphorusMg: Float = 0f,
    val sodiumMg: Float = 0f,
    val cholesterolMg: Float = 0f,
) {
    operator fun plus(o: NutrientAmounts) = NutrientAmounts(
        vitaminAUg + o.vitaminAUg, vitaminCMg + o.vitaminCMg, vitaminDUg + o.vitaminDUg,
        vitaminEMg + o.vitaminEMg, vitaminKUg + o.vitaminKUg, b1Mg + o.b1Mg, b2Mg + o.b2Mg,
        b6Mg + o.b6Mg, folateUg + o.folateUg, b12Ug + o.b12Ug, calciumMg + o.calciumMg,
        ironMg + o.ironMg, magnesiumMg + o.magnesiumMg, potassiumMg + o.potassiumMg,
        zincMg + o.zincMg, phosphorusMg + o.phosphorusMg, sodiumMg + o.sodiumMg,
        cholesterolMg + o.cholesterolMg,
    )

    fun toJson(): JSONObject = JSONObject()
        .put("va", vitaminAUg.toDouble()).put("vc", vitaminCMg.toDouble()).put("vd", vitaminDUg.toDouble())
        .put("ve", vitaminEMg.toDouble()).put("vk", vitaminKUg.toDouble()).put("b1", b1Mg.toDouble())
        .put("b2", b2Mg.toDouble()).put("b6", b6Mg.toDouble()).put("b9", folateUg.toDouble())
        .put("b12", b12Ug.toDouble()).put("ca", calciumMg.toDouble()).put("fe", ironMg.toDouble())
        .put("mg", magnesiumMg.toDouble()).put("k", potassiumMg.toDouble()).put("zn", zincMg.toDouble())
        .put("p", phosphorusMg.toDouble()).put("na", sodiumMg.toDouble()).put("chol", cholesterolMg.toDouble())

    companion object {
        fun fromJson(o: JSONObject?) = NutrientAmounts(
            o?.optDouble("va", 0.0)?.toFloat() ?: 0f, o?.optDouble("vc", 0.0)?.toFloat() ?: 0f,
            o?.optDouble("vd", 0.0)?.toFloat() ?: 0f, o?.optDouble("ve", 0.0)?.toFloat() ?: 0f,
            o?.optDouble("vk", 0.0)?.toFloat() ?: 0f, o?.optDouble("b1", 0.0)?.toFloat() ?: 0f,
            o?.optDouble("b2", 0.0)?.toFloat() ?: 0f, o?.optDouble("b6", 0.0)?.toFloat() ?: 0f,
            o?.optDouble("b9", 0.0)?.toFloat() ?: 0f, o?.optDouble("b12", 0.0)?.toFloat() ?: 0f,
            o?.optDouble("ca", 0.0)?.toFloat() ?: 0f, o?.optDouble("fe", 0.0)?.toFloat() ?: 0f,
            o?.optDouble("mg", 0.0)?.toFloat() ?: 0f, o?.optDouble("k", 0.0)?.toFloat() ?: 0f,
            o?.optDouble("zn", 0.0)?.toFloat() ?: 0f, o?.optDouble("p", 0.0)?.toFloat() ?: 0f,
            o?.optDouble("na", 0.0)?.toFloat() ?: 0f, o?.optDouble("chol", 0.0)?.toFloat() ?: 0f,
        )

        fun fromOff(n: Nutriments?, grams: Int): NutrientAmounts =
            fromFacts(FitNutritionFacts.portion(n, grams))

        internal fun fromFacts(facts: Map<String, Float>): NutrientAmounts {
            fun amount(id: String) = facts[id] ?: 0f
            return NutrientAmounts(
                amount("va"), amount("vc"), amount("vd"), amount("ve"),
                amount("vk"), amount("b1"), amount("b2"), amount("b6"),
                amount("b9"), amount("b12"), amount("ca"), amount("fe"),
                amount("mg"), amount("k"), amount("zn"), amount("p"),
                amount("na"), amount("chol"),
            )
        }
    }
}

data class NutrientTarget(val id: String, val rda: Float, val unit: String, val cap: Boolean = false)

object NutrientTargets {
    val adult = listOf(
        NutrientTarget("va", 900f, "µg"),
        NutrientTarget("vc", 90f, "mg"),
        NutrientTarget("vd", 20f, "µg"),
        NutrientTarget("ve", 15f, "mg"),
        NutrientTarget("vk", 120f, "µg"),
        NutrientTarget("b1", 1.2f, "mg"),
        NutrientTarget("b2", 1.3f, "mg"),
        NutrientTarget("b6", 1.3f, "mg"),
        NutrientTarget("b9", 400f, "µg"),
        NutrientTarget("b12", 2.4f, "µg"),
        NutrientTarget("ca", 1000f, "mg"),
        NutrientTarget("fe", 18f, "mg"),
        NutrientTarget("mg", 400f, "mg"),
        NutrientTarget("k", 3400f, "mg"),
        NutrientTarget("zn", 11f, "mg"),
        NutrientTarget("p", 700f, "mg"),
        NutrientTarget("na", 2300f, "mg", cap = true),
        NutrientTarget("chol", 300f, "mg", cap = true),
    )

    fun amount(n: NutrientAmounts, id: String): Float = when (id) {
        "va" -> n.vitaminAUg
        "vc" -> n.vitaminCMg
        "vd" -> n.vitaminDUg
        "ve" -> n.vitaminEMg
        "vk" -> n.vitaminKUg
        "b1" -> n.b1Mg
        "b2" -> n.b2Mg
        "b6" -> n.b6Mg
        "b9" -> n.folateUg
        "b12" -> n.b12Ug
        "ca" -> n.calciumMg
        "fe" -> n.ironMg
        "mg" -> n.magnesiumMg
        "k" -> n.potassiumMg
        "zn" -> n.zincMg
        "p" -> n.phosphorusMg
        "na" -> n.sodiumMg
        "chol" -> n.cholesterolMg
        else -> 0f
    }
}

data class BioEntry(
    val day: String,
    val glucose: Float? = null,
    val systolic: Int? = null,
    val diastolic: Int? = null,
    val ketones: Float? = null,
    val bodyFat: Float? = null,
    val note: String = "",
)
