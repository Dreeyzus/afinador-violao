package com.afinador.violao

import kotlin.math.abs
import kotlin.math.ln

data class GuitarString(
    val number: Int,
    val letter: String,
    val accidental: String,
    val octave: Int,
    val frequency: Float
) {
    val shortLabel: String get() = letter + accidental
}

data class GuitarTuning(
    val id: String,
    val title: String,
    val chipLabel: String,
    val strings: List<GuitarString>
)

data class PitchMatch(
    val stringIndex: Int,
    val string: GuitarString,
    val cents: Float,
    val frequency: Float
)

object Tunings {
    val ALL: List<GuitarTuning> = listOf(
        GuitarTuning(
            id = "standard",
            title = "Padrão (E A D G B E)",
            chipLabel = "Padrão · E A D G B E",
            strings = listOf(
                GuitarString(6, "E", "", 2, 82.41f),
                GuitarString(5, "A", "", 2, 110.00f),
                GuitarString(4, "D", "", 3, 146.83f),
                GuitarString(3, "G", "", 3, 196.00f),
                GuitarString(2, "B", "", 3, 246.94f),
                GuitarString(1, "E", "", 4, 329.63f)
            )
        ),
        GuitarTuning(
            id = "drop_d",
            title = "Drop D (D A D G B E)",
            chipLabel = "Drop D · D A D G B E",
            strings = listOf(
                GuitarString(6, "D", "", 2, 73.42f),
                GuitarString(5, "A", "", 2, 110.00f),
                GuitarString(4, "D", "", 3, 146.83f),
                GuitarString(3, "G", "", 3, 196.00f),
                GuitarString(2, "B", "", 3, 246.94f),
                GuitarString(1, "E", "", 4, 329.63f)
            )
        ),
        GuitarTuning(
            id = "half_step",
            title = "½ Tom Abaixo (Eb Ab Db Gb Bb Eb)",
            chipLabel = "½ Tom Abaixo · Eb",
            strings = listOf(
                GuitarString(6, "E", "♭", 2, 77.78f),
                GuitarString(5, "A", "♭", 2, 103.83f),
                GuitarString(4, "D", "♭", 3, 138.59f),
                GuitarString(3, "G", "♭", 3, 185.00f),
                GuitarString(2, "B", "♭", 3, 233.08f),
                GuitarString(1, "E", "♭", 4, 311.13f)
            )
        ),
        GuitarTuning(
            id = "full_step",
            title = "1 Tom Abaixo (D G C F A D)",
            chipLabel = "1 Tom Abaixo · D",
            strings = listOf(
                GuitarString(6, "D", "", 2, 73.42f),
                GuitarString(5, "G", "", 2, 98.00f),
                GuitarString(4, "C", "", 3, 130.81f),
                GuitarString(3, "F", "", 3, 174.61f),
                GuitarString(2, "A", "", 3, 220.00f),
                GuitarString(1, "D", "", 4, 293.66f)
            )
        ),
        GuitarTuning(
            id = "open_g",
            title = "Open G (D G D G B D)",
            chipLabel = "Open G · D G D G B D",
            strings = listOf(
                GuitarString(6, "D", "", 2, 73.42f),
                GuitarString(5, "G", "", 2, 98.00f),
                GuitarString(4, "D", "", 3, 146.83f),
                GuitarString(3, "G", "", 3, 196.00f),
                GuitarString(2, "B", "", 3, 246.94f),
                GuitarString(1, "D", "", 4, 293.66f)
            )
        ),
        GuitarTuning(
            id = "open_d",
            title = "Open D (D A D F# A D)",
            chipLabel = "Open D · D A D F♯ A D",
            strings = listOf(
                GuitarString(6, "D", "", 2, 73.42f),
                GuitarString(5, "A", "", 2, 110.00f),
                GuitarString(4, "D", "", 3, 146.83f),
                GuitarString(3, "F", "♯", 3, 185.00f),
                GuitarString(2, "A", "", 3, 220.00f),
                GuitarString(1, "D", "", 4, 293.66f)
            )
        ),
        GuitarTuning(
            id = "dadgad",
            title = "DADGAD (D A D G A D)",
            chipLabel = "DADGAD",
            strings = listOf(
                GuitarString(6, "D", "", 2, 73.42f),
                GuitarString(5, "A", "", 2, 110.00f),
                GuitarString(4, "D", "", 3, 146.83f),
                GuitarString(3, "G", "", 3, 196.00f),
                GuitarString(2, "A", "", 3, 220.00f),
                GuitarString(1, "D", "", 4, 293.66f)
            )
        )
    )

    private const val CENTS_SCALE = 1731.2340490667562 // 1200 / ln(2)

    fun findNearest(tuning: GuitarTuning, frequency: Float): PitchMatch {
        var bestIdx = 0
        var bestAbs = Float.MAX_VALUE
        var bestCents = 0f

        val list = tuning.strings
        for (i in list.indices) {
            val target = list[i].frequency
            val cents = (CENTS_SCALE * ln((frequency / target).toDouble())).toFloat()
            val absCents = abs(cents)
            if (absCents < bestAbs) {
                bestAbs = absCents
                bestCents = cents
                bestIdx = i
            }
        }
        return PitchMatch(bestIdx, list[bestIdx], bestCents, frequency)
    }
}
