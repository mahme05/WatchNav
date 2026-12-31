package com.watchnav.com

/**
 * Decides which updates should buzz the watch: once when a turn is announced and
 * once more when it is close. Everything in between updates silently.
 */
class TurnAlerts {

    private var instruction: String? = null
    private var lastMetres: Double? = null
    private var nearAlerted = false

    /** Returns true if this update should alert. */
    fun shouldAlert(direction: NavDirection): Boolean {
        val metres = metres(direction.distance)
        val previous = lastMetres
        // Two turns in a row can read the same; the distance jumping back up tells them apart.
        val isNewTurn = direction.instruction != instruction ||
            (metres != null && previous != null && metres > previous + NEW_TURN_JUMP_METRES)
        val isNear = metres != null && metres <= NEAR_METRES

        if (metres != null || isNewTurn) lastMetres = metres
        if (isNewTurn) {
            instruction = direction.instruction
            nearAlerted = isNear
            return true
        }
        if (isNear && !nearAlerted) {
            nearAlerted = true
            return true
        }
        return false
    }

    fun reset() {
        instruction = null
        lastMetres = null
        nearAlerted = false
    }

    companion object {
        // Tune on real trips: raise it if the second buzz comes too late at speed.
        private const val NEAR_METRES = 200.0
        private const val NEW_TURN_JUMP_METRES = 150.0

        private val PARTS = Regex("""([\d.,]+)\s*([a-z]+)""", RegexOption.IGNORE_CASE)
        private val THOUSANDS = Regex("""\d{1,3},\d{3}""")

        internal fun metres(distance: String): Double? {
            val (number, unit) = PARTS.find(distance)?.destructured ?: return null
            val factor = when (unit.lowercase()) {
                "m", "meter", "meters", "metre", "metres" -> 1.0
                "km", "kilometer", "kilometers", "kilometre", "kilometres" -> 1000.0
                "mi", "mile", "miles" -> 1609.344
                "yd", "yard", "yards" -> 0.9144
                "ft", "foot", "feet" -> 0.3048
                else -> return null
            }
            // "1,000 ft" groups thousands, "1,5 km" is a decimal comma.
            val normalised = if (factor <= 1.0 && THOUSANDS.matches(number)) number.replace(",", "")
                             else number.replace(',', '.')
            return normalised.toDoubleOrNull()?.times(factor)
        }
    }
}
