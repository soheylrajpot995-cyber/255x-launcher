package com.x255.launcher

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.CalendarContract
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import java.util.TimeZone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class Event(val id: Long, val title: String, val begin: Long, val end: Long, val allDay: Boolean)

/** Events of the next 14 days from the calendars on this device. Needs READ_CALENDAR; call off the main thread. */
fun upcomingEvents(context: Context, max: Int = 6): List<Event> = runCatching {
    val now = System.currentTimeMillis()
    val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
        ContentUris.appendId(it, now)
        ContentUris.appendId(it, now + 14L * 24 * 60 * 60 * 1000)
    }.build()
    val columns = arrayOf(CalendarContract.Instances.EVENT_ID, CalendarContract.Instances.TITLE,
        CalendarContract.Instances.BEGIN, CalendarContract.Instances.END, CalendarContract.Instances.ALL_DAY)
    context.contentResolver.query(uri, columns, "${CalendarContract.Instances.VISIBLE}=1", null,
        "${CalendarContract.Instances.BEGIN} ASC")?.use { cursor ->
        buildList {
            while (size < max && cursor.moveToNext()) {
                add(Event(cursor.getLong(0), cursor.getString(1) ?: "(No title)", cursor.getLong(2),
                    cursor.getLong(3), cursor.getInt(4) != 0))
            }
        }
    }.orEmpty()
}.getOrDefault(emptyList())

private fun Context.openOrExplain(intent: Intent) {
    runCatching { startActivity(intent) }
        .onFailure { Toast.makeText(this, "No calendar app can do this", Toast.LENGTH_SHORT).show() }
}

@Composable
fun CalendarSection(resumes: Int) {
    val context = LocalContext.current
    var granted by remember(resumes) {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) ==
            PackageManager.PERMISSION_GRANTED)
    }
    var denied by rememberSaveable { mutableStateOf(false) }
    val request = rememberLauncherForActivityResult(RequestPermission()) { granted = it; denied = !it }
    if (!granted) {
        Text("To list upcoming events, the launcher needs permission to read your calendar. " +
            "Events are shown here and are not saved or sent anywhere.", fontSize = 13.sp)
        TextButton({ request.launch(Manifest.permission.READ_CALENDAR) }) { Text("Allow calendar access") }
        if (denied) {
            Text("Calendar access was not allowed, so events stay hidden. Everything else works. If Android no " +
                "longer asks, allow it under Permissions in the app's settings, or turn this section off.", fontSize = 13.sp)
            TextButton({
                context.openOrExplain(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    android.net.Uri.fromParts("package", context.packageName, null)))
            }) { Text("Open app settings") }
        }
    } else {
        val events by produceState<List<Event>?>(null, resumes) {
            value = withContext(Dispatchers.IO) { upcomingEvents(context.applicationContext) }
        }
        if (events?.isEmpty() == true) Text("Nothing in the next 14 days")
        events.orEmpty().forEach { event ->
            val format = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT)
            val day = java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM)
            // all-day events are stored as midnight UTC
            day.timeZone = TimeZone.getTimeZone("UTC")
            Column(Modifier.fillMaxWidth().clickable {
                context.openOrExplain(Intent(Intent.ACTION_VIEW,
                    ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, event.id))
                    .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, event.begin)
                    .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, event.end))
            }.padding(vertical = 4.dp)) {
                Text(event.title)
                Text(if (event.allDay) day.format(event.begin) + ", all day" else format.format(event.begin), fontSize = 12.sp)
            }
        }
    }
    TextButton({
        context.openOrExplain(Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI))
    }) { Text("New event") }
}
