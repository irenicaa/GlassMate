package pro.irenica.glass.host.calendar

import android.app.Activity
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import com.google.android.glass.widget.CardBuilder
import com.google.android.glass.widget.CardScrollAdapter
import com.google.android.glass.widget.CardScrollView
import pro.irenica.glass.host.R
import pro.irenica.glass.shared.calendar.CalendarEventData
import java.text.DateFormat
import java.util.Date

class CalendarActivity : Activity() {
    private lateinit var timeline: CardScrollView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        timeline = CardScrollView(this).apply {
            adapter = EventCards(snapshot())
        }
        setContentView(timeline)
    }

    override fun onResume() {
        super.onResume()
        timeline.activate()
    }

    override fun onPause() {
        timeline.deactivate()
        super.onPause()
    }

    private inner class EventCards(private val items: List<CalendarEventData>) : CardScrollAdapter() {
        override fun getCount(): Int = items.size.coerceAtLeast(1)

        override fun getItem(position: Int): Any? = items.getOrNull(position)

        override fun getPosition(item: Any?): Int = items.indexOf(item).coerceAtLeast(0)

        override fun getView(position: Int, recycled: View?, parent: ViewGroup?): View {
            val event = items.getOrNull(position)
                ?: return card(getString(R.string.calendar_empty), null, recycled, parent)
            val time = if (event.allDay) {
                getString(R.string.calendar_all_day)
            } else {
                DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                    .format(Date(event.begin))
            }
            val detail = listOf(time, event.location?.takeIf(String::isNotBlank))
                .filterNotNull()
                .joinToString("\n")
            return card(event.title.orEmpty(), detail, recycled, parent)
        }

        private fun card(text: String, footnote: String?, recycled: View?, parent: ViewGroup?): View {
            val builder = CardBuilder(this@CalendarActivity, CardBuilder.Layout.TEXT).setText(text)
            if (!footnote.isNullOrBlank()) builder.setFootnote(footnote)
            return builder.getView(recycled, parent)
        }
    }

    companion object {
        @Volatile private var latestEvents: List<CalendarEventData> = emptyList()

        @JvmStatic fun update(events: Array<CalendarEventData>?) {
            latestEvents = events?.toList().orEmpty()
        }

        private fun snapshot(): List<CalendarEventData> = latestEvents.toList()
    }
}
