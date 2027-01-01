package com.tomer.ontheway.domain.sms

import com.tomer.ontheway.domain.model.OpeningHours
import com.tomer.ontheway.domain.model.PickupPointDetails

/** Reads the pickup point's hours, location and last collection day out of Israel Post's "your mail has arrived" page. There is no public API for them. */
object IsraelPostPageParser {
    private val collectByRegex = Regex("עד לתאריך\\s*(\\d{2})/(\\d{2})/(\\d{4})")
    private val locationRegex = Regex("[?&;]ll=(-?\\d{1,3}\\.\\d+)(?:,|%2C)(-?\\d{1,3}\\.\\d+)")
    private val rowRegex = Regex("class=\"[^\"]*\\br-time\\b[^\"]*\"")
    private val dayRegex = Regex("יום ([אבגדהו])|(שבת)")
    private val timeRangeRegex = Regex("(\\d{1,2}):(\\d{2})\\s*[-–]\\s*(\\d{1,2}):(\\d{2})")

    /** Null when the page isn't the expected one for [trackingNumber] (an error or "access denied" page, or a changed layout). */
    fun parse(html: String, trackingNumber: String): PickupPointDetails? {
        if (!html.contains(trackingNumber, ignoreCase = true)) return null
        val collectBy = collectByRegex.find(html)?.destructured?.let { (day, month, year) -> "$year-$month-$day" }
        val location = locationRegex.find(html)?.destructured?.let { (lat, lon) -> lat.toDouble() to lon.toDouble() }
        val hours = parseHours(html)
        if (hours == null && location == null) return null
        return PickupPointDetails(collectBy, location?.first, location?.second, hours)
    }

    private fun parseHours(html: String): OpeningHours? {
        // The page holds the same table twice, for phones and for computers.
        val table = html.substringAfter("id=\"desctopActiveHours\"", html)
        val days = rowRegex.split(table).drop(1).mapNotNull { row ->
            val match = dayRegex.find(row) ?: return@mapNotNull null
            val day = if (match.groupValues[2].isNotEmpty()) 7 else "אבגדהו".indexOf(match.groupValues[1]) + 1
            // The page writes times right to left ("18:00-08:00"), so the earlier one is the opening time.
            val ranges = timeRangeRegex.findAll(row).map {
                val (h1, m1, h2, m2) = it.destructured
                val a = h1.toInt() * 60 + m1.toInt()
                val b = h2.toInt() * 60 + m2.toInt()
                OpeningHours.Range(minOf(a, b), maxOf(a, b))
            }.distinct().sortedBy { it.opensAt }.toList()
            if (ranges.isEmpty() && !row.contains("סגור")) null else day to ranges
        }.toMap()
        return days.takeIf { map -> map.values.any { it.isNotEmpty() } }?.let(::OpeningHours)
    }
}
