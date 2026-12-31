package io.github.vijaykumar1e.flightloop.tracking

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import io.github.vijaykumar1e.flightloop.logic.CalendarFlight
import io.github.vijaykumar1e.flightloop.logic.CalendarFlights
import java.time.Duration
import java.time.Instant

/** Reads flights from the calendar events on the phone. Only titles starting "Flight to" are looked at. */
object CalendarReader {
    fun hasPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    /**
     * Flights leaving from half a day ago to [ahead] from now. With [ownOnly], calendars other people share
     * with the user are left out. Blocking; call from a background dispatcher.
     */
    fun read(
        context: Context,
        now: Instant = Instant.now(),
        ahead: Duration = Duration.ofDays(120),
        ownOnly: Boolean = false,
    ): List<CalendarFlight> {
        if (!hasPermission(context)) return emptyList()
        val projection = arrayOf(
            CalendarContract.Events.TITLE,
            CalendarContract.Events.EVENT_LOCATION,
            CalendarContract.Events.DTSTART,
            CalendarContract.Events.EVENT_TIMEZONE,
        )
        val selection = "${CalendarContract.Events.TITLE} LIKE ? AND ${CalendarContract.Events.DTSTART} BETWEEN ? AND ? " +
            "AND ${CalendarContract.Events.DELETED} = 0" +
            if (ownOnly) " AND ${CalendarContract.Events.OWNER_ACCOUNT} = ${CalendarContract.Events.ACCOUNT_NAME}" else ""
        val args = arrayOf(
            "Flight to %",
            now.minus(Duration.ofHours(12)).toEpochMilli().toString(),
            now.plus(ahead).toEpochMilli().toString(),
        )
        val found = mutableListOf<CalendarFlight>()
        context.contentResolver.query(
            CalendarContract.Events.CONTENT_URI,
            projection,
            selection,
            args,
            "${CalendarContract.Events.DTSTART} ASC",
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                CalendarFlights.parse(cursor.getString(0), cursor.getString(1), cursor.getLong(2), cursor.getString(3))
                    ?.let { found += it }
            }
        }
        return found
    }
}
