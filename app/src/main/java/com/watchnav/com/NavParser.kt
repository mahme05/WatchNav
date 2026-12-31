package com.watchnav.com

/**
 * Turns the text fields of a Maps/Waze notification into a [NavDirection].
 * Pure Kotlin so it can be unit tested without a device.
 *
 * Only English guidance is recognised. Detection approach inspired by
 * https://github.com/copylandia/WatchNav (MIT).
 */
object NavParser {

    private const val DISTANCE =
        """\d+(?:[.,]\d+)?\s?(?:km|kilomet(?:er|re)s?|miles?|mi|met(?:er|re)s?|m|yards?|yd|feet|ft)\b"""

    private val DISTANCE_REGEX = Regex("""\b$DISTANCE""", RegexOption.IGNORE_CASE)
    private val DISTANCE_PREFIX_REGEX =
        Regex("""^(?:in\s+)?$DISTANCE[\s,:·–—-]*""", RegexOption.IGNORE_CASE)
    private val DISTANCE_SUFFIX_REGEX =
        Regex("""[\s,:·–—-]+(?:in\s+)?$DISTANCE$""", RegexOption.IGNORE_CASE)

    private val MANEUVER_REGEX = Regex(
        """\b(?:""" +
            """(?:turn|keep|bear|stay|slight(?:ly)?|sharp)\s+(?:(?:slight(?:ly)?|sharp(?:ly)?)\s+)?(?:left|right|around)|""" +
            """u[ -]?turn|go straight|roundabout|""" +
            """continue\s+(?:straight|on|onto|for|to|toward|towards)|""" +
            """merge\s+(?:left|right|on|onto|into|to)|""" +
            """take\s+(?:\S+\s+){0,3}(?:exit|ramp)|exit\s+(?:onto|at|\d+)|""" +
            """head\s+(?:towards?|(?:north|south|east|west)\w*)|""" +
            """arrive\s+at|destination""" +
            """)\b""",
        RegexOption.IGNORE_CASE
    )
    private val ARRIVED_REGEX = Regex("""\barrived\b""", RegexOption.IGNORE_CASE)

    // Shown by Maps before the first real direction.
    private val PLACEHOLDER_REGEX = Regex("""^starting navigation\b""", RegexOption.IGNORE_CASE)

    // "Then turn right" previews the step after the current one.
    private val NEXT_STEP_REGEX = Regex("""^then\b""", RegexOption.IGNORE_CASE)

    // Trip totals such as "12 min · 5.4 km · 10:32 ETA", not the next turn.
    private val TRIP_SUMMARY_REGEX =
        Regex("""\b(?:\d+\s?(?:min|mins|hr|hrs|h)|\d{1,2}:\d{2}|eta)\b""", RegexOption.IGNORE_CASE)

    private val STREET_REGEX =
        Regex("""\b(?:onto|to stay on|on|towards?)\s+(?!the\s+(?:left|right)\b)(.+)""", RegexOption.IGNORE_CASE)

    private val STREET_START_REGEX = Regex("""\b(?:onto|towards?)\b""", RegexOption.IGNORE_CASE)
    private val NO_TURN_REGEX = Regex("""^(?:continue|head)\b""", RegexOption.IGNORE_CASE)
    private val SIDE_REGEX =
        Regex("""\b(?:(sharp|slight)(?:ly)?\s+)?(left|right)\b""", RegexOption.IGNORE_CASE)

    /**
     * @param fields notification texts, most important first (title before body)
     * @param isNavigation the app marked the notification as CATEGORY_NAVIGATION
     * @param isLive fallback when the category is missing: the notification is ongoing,
     *   so guidance-looking text can be trusted
     * @return the current direction, or null if this is not guidance or the trip has ended
     */
    fun parse(fields: List<String?>, isNavigation: Boolean, isLive: Boolean): NavDirection? {
        val lines = fields.filterNotNull()
            .flatMap { it.lines() }
            .map { it.replace('\u00A0', ' ').replace('\u202F', ' ').trim() }
            .filter { it.isNotEmpty() && !PLACEHOLDER_REGEX.containsMatchIn(it) }
            .distinct()

        if (lines.isEmpty() || lines.any { ARRIVED_REGEX.containsMatchIn(it) }) return null

        val steps = lines.flatMap(::stepSegments)
            .filterNot { NEXT_STEP_REGEX.containsMatchIn(it) }
        val maneuver = steps.firstOrNull { MANEUVER_REGEX.containsMatchIn(it) }
        val distance = (listOfNotNull(maneuver) + steps)
            .firstNotNullOfOrNull { DISTANCE_REGEX.find(it)?.value }
            .orEmpty()

        if (!isNavigation && !(isLive && (maneuver != null || distance.isNotEmpty()))) return null

        val texts = steps.map(::withoutDistance).filter { it.isNotEmpty() }
        val instruction = maneuver?.let(::withoutDistance)
            ?: texts.firstOrNull()
            ?: "Continue"

        val street = maneuver?.let { STREET_REGEX.find(instruction)?.groupValues?.get(1) }
            ?: texts.firstOrNull { it != instruction && !MANEUVER_REGEX.containsMatchIn(it) }
            ?: ""

        return NavDirection(
            instruction = instruction,
            distance = distance,
            street = street,
            action = if (maneuver != null) turnAction(instruction) else ""
        )
    }

    /** Splits "Main St · 12 min · 5.4 km" and drops the trip totals, keeping "Main St". */
    private fun stepSegments(line: String): List<String> {
        val segments = line.split("·").map { it.trim() }.filter { it.isNotEmpty() }
        if (!TRIP_SUMMARY_REGEX.containsMatchIn(line)) return segments
        return segments.filterNot {
            TRIP_SUMMARY_REGEX.containsMatchIn(it) || withoutDistance(it).isEmpty()
        }
    }

    private fun withoutDistance(line: String) =
        line.replace(DISTANCE_PREFIX_REGEX, "").replace(DISTANCE_SUFFIX_REGEX, "").trim()

    /** Reads the side from the maneuver only, so "onto Left Bank Rd" is not a left turn. */
    private fun turnAction(instruction: String): String {
        if (NO_TURN_REGEX.containsMatchIn(instruction)) return ""
        val maneuver = instruction.split(STREET_START_REGEX, limit = 2).first()
        val match = SIDE_REGEX.find(maneuver) ?: return ""
        return match.groupValues.drop(1).filter { it.isNotEmpty() }
            .joinToString(" ") { it.lowercase().replaceFirstChar(Char::uppercase) }
    }
}
