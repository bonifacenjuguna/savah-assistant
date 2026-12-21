package savah.assistant.calendar

import android.Manifest
import android.annotation.SuppressLint
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Instances
import androidx.core.content.ContextCompat
import java.time.ZoneId

/**
 * Roadmap Step 2.4: the phone's own calendar (the same one the Calendar app shows), through Android's calendar provider.
 * Needs the READ_CALENDAR and WRITE_CALENDAR permissions. Every method checks them first and also catches SecurityException,
 * so a missing permission is a normal answer ([CalResult.Denied]), never a crash. Call off the main thread.
 */
@SuppressLint("MissingPermission")
class AndroidCalendarAccess(private val context: Context) : CalendarAccess {
    private val cr get() = context.contentResolver

    private fun granted(p: String) = ContextCompat.checkSelfPermission(context, p) == PackageManager.PERMISSION_GRANTED
    override fun canRead() = granted(Manifest.permission.READ_CALENDAR)
    override fun canWrite() = canRead() && granted(Manifest.permission.WRITE_CALENDAR)

    override fun insert(event: NewEvent): CalResult<Long> {
        if (!canWrite()) return CalResult.Denied
        return try {
            val calendarId = pickCalendar() ?: return CalResult.NoCalendar
            val values = ContentValues().apply {
                put(Events.CALENDAR_ID, calendarId)
                put(Events.TITLE, event.title)
                put(Events.DTSTART, event.startMs)
                put(Events.DTEND, event.endMs)
                put(Events.ALL_DAY, if (event.allDay) 1 else 0)
                put(Events.EVENT_TIMEZONE, if (event.allDay) "UTC" else ZoneId.systemDefault().id)
                if (event.location.isNotEmpty()) put(Events.EVENT_LOCATION, event.location)
                if (event.notes.isNotEmpty()) put(Events.DESCRIPTION, event.notes)
            }
            val uri = cr.insert(Events.CONTENT_URI, values) ?: return CalResult.Failed("the calendar did not accept the event")
            CalResult.Ok(ContentUris.parseId(uri))
        } catch (e: SecurityException) {
            CalResult.Denied
        } catch (e: Exception) {
            CalResult.Failed(e.message ?: e.javaClass.simpleName)
        }
    }

    override fun between(fromMs: Long, toMs: Long): CalResult<List<CalEvent>> {
        if (!canRead()) return CalResult.Denied
        return try {
            val uri = Instances.CONTENT_URI.buildUpon()
            ContentUris.appendId(uri, fromMs - DAY_MS)   // a day of slack: all-day events are stored in UTC
            ContentUris.appendId(uri, toMs + DAY_MS)
            val projection = arrayOf(Instances.EVENT_ID, Instances.TITLE, Instances.BEGIN, Instances.END, Instances.ALL_DAY, Instances.EVENT_LOCATION)
            val cursor = cr.query(uri.build(), projection, null, null, "${Instances.BEGIN} ASC")
                ?: return CalResult.Failed("the phone has no calendar provider")
            val out = mutableListOf<CalEvent>()
            cursor.use { c ->
                while (c.moveToNext()) out.add(row(c.getLong(0), c.getString(1), c.getLong(2), c.getLong(3), c.getInt(4), c.getString(5)))
            }
            CalResult.Ok(out)
        } catch (e: SecurityException) {
            CalResult.Denied
        } catch (e: Exception) {
            CalResult.Failed(e.message ?: e.javaClass.simpleName)
        }
    }

    override fun get(id: Long): CalResult<CalEvent?> {
        if (!canRead()) return CalResult.Denied
        return try {
            val projection = arrayOf(Events._ID, Events.TITLE, Events.DTSTART, Events.DTEND, Events.ALL_DAY, Events.EVENT_LOCATION)
            val cursor = cr.query(ContentUris.withAppendedId(Events.CONTENT_URI, id), projection, null, null, null)
                ?: return CalResult.Failed("the phone has no calendar provider")
            cursor.use { c ->
                CalResult.Ok(if (c.moveToFirst()) row(c.getLong(0), c.getString(1), c.getLong(2), c.getLong(3), c.getInt(4), c.getString(5)) else null)
            }
        } catch (e: SecurityException) {
            CalResult.Denied
        } catch (e: Exception) {
            CalResult.Failed(e.message ?: e.javaClass.simpleName)
        }
    }

    private fun row(id: Long, title: String?, start: Long, end: Long, allDay: Int, place: String?) =
        CalEvent(id, title.orEmpty().ifBlank { "(no title)" }, start, end, allDay == 1, place.orEmpty())

    /** The calendar a new event goes into (rules in [CalendarPicker]); only calendars the person may add events to. */
    private fun pickCalendar(): Long? {
        val projection = arrayOf(Calendars._ID, Calendars.IS_PRIMARY, Calendars.VISIBLE, Calendars.SYNC_EVENTS)
        val rows = mutableListOf<CalendarRow>()
        cr.query(Calendars.CONTENT_URI, projection, "${Calendars.CALENDAR_ACCESS_LEVEL} >= ?", arrayOf(Calendars.CAL_ACCESS_CONTRIBUTOR.toString()), null)?.use { c ->
            while (c.moveToNext()) rows.add(CalendarRow(c.getLong(0), c.getInt(1) == 1, c.getInt(2) == 1, c.getInt(3) == 1))
        }
        return CalendarPicker.choose(rows)
    }

    private companion object { const val DAY_MS = 24L * 60 * 60 * 1000 }
}
