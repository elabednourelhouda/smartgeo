package ma.smartgeo.app.location

import org.json.JSONObject
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.LocalTime

// The tracking schedule, as the GPS service uses it:
// "send positions only on these days, between these hours".
data class ScheduleRule(
    val start: LocalTime,
    val end: LocalTime,
    val days: Set<DayOfWeek>,
    val frequency: Int,      // seconds between two positions
    val enabled: Boolean     // false = no schedule: manual sharing (always send while sharing is on)
) {
    /** Should a position be sent at this moment? */
    fun allowsAt(moment: LocalDateTime): Boolean {
        if (!enabled) return true
        val time = moment.toLocalTime()
        return moment.dayOfWeek in days && !time.isBefore(start) && time.isBefore(end)
    }

    /** "08:00 – 18:00" for the notification */
    fun hoursLabel(): String = "$start – $end"

    companion object {
        /** From one element of GET /api/schedules: { startTime, endTime, days: "MON,TUE", frequency, enabled } */
        fun fromJson(o: JSONObject) = ScheduleRule(
            start = LocalTime.parse(o.getString("startTime")),
            end = LocalTime.parse(o.getString("endTime")),
            days = o.getString("days").split(",")
                .filter { it.isNotBlank() }
                .mapNotNull { code -> DayOfWeek.entries.firstOrNull { it.name.startsWith(code.trim()) } }
                .toSet(),
            frequency = o.getInt("frequency"),
            enabled = o.getBoolean("enabled")
        )
    }
}