package pro.irenica.glass.calendar

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import pro.irenica.glass.shared.calendar.CalendarAPI
import pro.irenica.glass.shared.calendar.CalendarEventData
import pro.irenica.glass.shared.calendar.CalendarUpdate
import pro.irenica.glass.shared.rpc.RPCMessage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import pro.irenica.glass.R

class CalendarManager(context: Context, private val send: (RPCMessage) -> Unit) {
    private val appContext=context.applicationContext
    private val _status=MutableStateFlow(appContext.getString(R.string.calendar_not_synced))
    val status:StateFlow<String> = _status

    fun publish() {
        if(ContextCompat.checkSelfPermission(appContext,Manifest.permission.READ_CALENDAR)!=PackageManager.PERMISSION_GRANTED){
            _status.value=appContext.getString(R.string.calendar_permission_missing); return
        }
        val now=System.currentTimeMillis(); val until=now+14L*24*60*60*1000
        val uri=CalendarContract.Instances.CONTENT_URI.buildUpon()
            .appendPath(now.toString()).appendPath(until.toString()).build()
        val result=mutableListOf<CalendarEventData>()
        appContext.contentResolver.query(uri,arrayOf(CalendarContract.Instances.EVENT_ID,CalendarContract.Instances.TITLE,
            CalendarContract.Instances.EVENT_LOCATION,CalendarContract.Instances.BEGIN,CalendarContract.Instances.END,
            CalendarContract.Instances.ALL_DAY),null,null,CalendarContract.Instances.BEGIN+" ASC")?.use { c ->
            while(c.moveToNext() && result.size<30) result += CalendarEventData(c.getLong(0),c.getString(1)?:appContext.getString(R.string.calendar_event),
                c.getString(2),c.getLong(3),c.getLong(4),c.getInt(5)!=0)
        }
        send(RPCMessage(CalendarAPI.ID,CalendarUpdate(result.toTypedArray())))
        _status.value=appContext.getString(R.string.calendar_events_sent, result.size)
    }
}
