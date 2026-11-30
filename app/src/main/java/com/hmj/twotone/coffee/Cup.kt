package com.hmj.twotone.coffee

import app.kohi.Bean
import app.kohi.Brew
import app.kohi.Methods

/**
 * The brew being logged, as plain values the screen can copy and change. Turns into the Coffee
 * app's own Brew (same code as Coffee) for the advice and for saving.
 */
data class Cup(
    val method: String = "",
    val brewer: String = "",
    val temp: String = "",
    val grind: String = "",
    val dose: String = "",
    val ratio: String = "",
    val water: String = "",
    val time: String = "",
    val extras: Map<String, String> = emptyMap(),
    val taste: String = "",
    val strength: String = "",
    val rating: Int = 0,
    val note: String = ""
) {
    // Coffee, ratio and yield stay in step, as in Coffee: change the coffee or the ratio and the
    // water (or yield) follows; type the water and the ratio follows.

    fun withDose(v: String): Cup {
        val d = Bean.firstNumber(v)
        val r = Bean.firstNumber(ratio)
        val w = Bean.firstNumber(water)
        return when {
            d > 0 && r > 0 -> copy(dose = v, water = Methods.number(d * r))
            d > 0 && w > 0 -> copy(dose = v, ratio = Methods.number(w / d))
            else -> copy(dose = v)
        }
    }

    fun withRatio(v: String): Cup {
        val d = Bean.firstNumber(dose)
        val r = Bean.firstNumber(v)
        return if (d > 0 && r > 0) copy(ratio = v, water = Methods.number(d * r)) else copy(ratio = v)
    }

    fun withWater(v: String): Cup {
        val d = Bean.firstNumber(dose)
        val w = Bean.firstNumber(v)
        return if (d > 0 && w > 0) copy(water = v, ratio = Methods.number(w / d)) else copy(water = v)
    }

    fun withExtra(id: String, v: String): Cup = copy(extras = if (v.isBlank()) extras - id else extras + (id to v))

    /** As the Coffee app's Brew: only the extra fields of the chosen method are kept. */
    fun toBrew(): Brew {
        val b = Brew()
        b.method = method
        b.brewer = brewer.trim()
        b.temp = temp.trim()
        b.grind = grind.trim()
        b.dose = dose.trim()
        b.water = water.trim()
        b.time = time.trim()
        val kept = LinkedHashMap(extras)
        Methods.keepOnly(kept, Methods.get(method))
        b.extras = kept
        b.taste = taste
        b.strength = strength
        b.rating = rating
        b.notes = note.trim()
        return b
    }

    companion object {
        fun from(b: Brew): Cup {
            val ratio = b.ratio()
            return Cup(
                method = b.method, brewer = b.brewer, temp = b.temp, grind = b.grind, dose = b.dose,
                ratio = if (ratio.startsWith("1:")) ratio.substring(2) else "", water = b.water, time = b.time,
                extras = LinkedHashMap(b.extras)
            )
        }

        /**
         * Where a new brew of these beans starts, as in Coffee: your last brew of them, else
         * Coffee's recipe for them. Without the direct link, the recipe read from the file.
         */
        fun startingFrom(bean: KohiBean?): Cup {
            val model = bean?.model
            if (model != null) return from(model.startingPoint())
            val r = bean?.recipe.orEmpty()
            return Cup(
                method = Methods.kindOf(r["method"].orEmpty()), temp = r["temp"].orEmpty(), grind = r["grind"].orEmpty(),
                dose = r["dose"].orEmpty(), water = r["water"].orEmpty()
            ).withWater(r["water"].orEmpty())
        }
    }
}
