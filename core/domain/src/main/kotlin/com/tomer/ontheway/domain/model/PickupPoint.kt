package com.tomer.ontheway.domain.model

/** Where a package is waiting to be collected. Name, address and [shelfCode] come from the courier's text message; [details] from Israel Post's website, when it could be read, or the opening hours out of Parcel Home's message. */
data class PickupPoint(
    val trackingNumberId: Long,
    val trackingNumberValue: String,
    val name: String,
    val address: String?,
    /** What to tell the clerk, e.g. "ג 1234", Cheetah's shelf number, HFD's code, or Parcel Home's "locker-shelf-package-verification" code. */
    val shelfCode: String?,
    val notifiedAtEpochMillis: Long,
    /** The courier's link for reporting that the package was collected; Cheetah's also shows the opening hours, and HFD's only shows details. Opened only by the user, never by the app itself. */
    val confirmUrl: String? = null,
    val details: PickupPointDetails? = null,
    val detailsFetchedAtEpochMillis: Long? = null,
    /** [Carrier.ISRAEL_POST], [Carrier.CHEETAH], [Carrier.HFD] or [Carrier.PARCEL_HOME]. */
    val courier: Carrier = Carrier.ISRAEL_POST,
)

data class PickupPointDetails(
    /** Last day to collect, as "yyyy-MM-dd". */
    val collectBy: String?,
    val latitude: Double?,
    val longitude: Double?,
    val hours: OpeningHours?,
)

/** Weekly hours. Keys are days with Sunday = 1 to Saturday = 7; an empty list means closed that day, a missing day means unknown. */
data class OpeningHours(val rangesByDay: Map<Int, List<Range>>) {
    /** Minutes since midnight. */
    data class Range(val opensAt: Int, val closesAt: Int)

    sealed interface State {
        data class Open(val closesAt: Int) : State
        data class Closed(val nextDay: Int, val opensAt: Int, val daysAhead: Int) : State
    }

    /** Null when nothing is known about the coming week. Holidays are not taken into account. */
    fun stateAt(day: Int, minuteOfDay: Int): State? {
        rangesByDay[day]?.firstOrNull { minuteOfDay >= it.opensAt && minuteOfDay < it.closesAt }?.let { return State.Open(it.closesAt) }
        for (ahead in 0..7) {
            val candidate = (day - 1 + ahead) % 7 + 1
            val next = rangesByDay[candidate].orEmpty().sortedBy { it.opensAt }.firstOrNull { ahead > 0 || it.opensAt > minuteOfDay }
            if (next != null) return State.Closed(candidate, next.opensAt, ahead)
        }
        return null
    }

    /** Compact text form for storage: "1=480-1080;6=420-780;7=". */
    fun encode(): String = rangesByDay.entries.sortedBy { it.key }
        .joinToString(";") { (day, ranges) -> "$day=" + ranges.joinToString(",") { "${it.opensAt}-${it.closesAt}" } }

    companion object {
        fun decode(text: String): OpeningHours? {
            val days = text.split(';').mapNotNull { entry ->
                val day = entry.substringBefore('=').toIntOrNull() ?: return@mapNotNull null
                day to entry.substringAfter('=', "").split(',').mapNotNull { range ->
                    val opens = range.substringBefore('-').toIntOrNull()
                    val closes = range.substringAfter('-', "").toIntOrNull()
                    if (opens != null && closes != null) Range(opens, closes) else null
                }
            }.toMap()
            return days.takeIf { it.isNotEmpty() }?.let(::OpeningHours)
        }
    }
}
