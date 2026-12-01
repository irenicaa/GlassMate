package pro.irenica.glass.shared.calendar

import java.io.Serializable

class CalendarEventData(
    @JvmField val id: Long,
    @JvmField val title: String,
    @JvmField val location: String?,
    @JvmField val begin: Long,
    @JvmField val end: Long,
    @JvmField val allDay: Boolean
) : Serializable

class CalendarUpdate(events: Array<CalendarEventData>?) : Serializable {
    @JvmField val events: Array<CalendarEventData> = events ?: emptyArray()
}

object CalendarAPI { const val ID = "calendar" }
