package com.keonyrus.tupovision

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.TimeZone

/**
 * Reminders asked for by voice, written as events into the phone's own calendar with an alert at
 * the event time. The calendar app shows the notification, so nothing here has to stay running,
 * and the reminder also appears in the user's calendar.
 */
object Reminders {
  data class Outcome(val ok: Boolean, val message: String)

  val PERMISSIONS = arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)

  fun permitted(context: Context): Boolean =
      PERMISSIONS.all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

  fun add(context: Context, time: String, text: String): Outcome {
    if (text.isBlank()) return Outcome(false, "Hatırlatılacak şey belirtilmedi.")
    if (!permitted(context)) {
      return Outcome(
          false,
          "Takvim izni yok. Kullanıcı uygulamada 1. bölümdeki izin düğmesine basıp takvim iznini vermeli.",
      )
    }
    val local =
        runCatching { LocalDateTime.parse(time.trim().take(16)) }.getOrNull()
            ?: return Outcome(false, "Zaman anlaşılamadı: \"$time\". YYYY-MM-DDTHH:MM biçimi gerekli.")
    val zone = ZoneId.systemDefault()
    val start = local.atZone(zone).toInstant().toEpochMilli()
    if (start < System.currentTimeMillis() - 60_000) {
      return Outcome(false, "Bu zaman geçmişte kalıyor: $time.")
    }
    val calendarId =
        primaryCalendar(context) ?: return Outcome(false, "Telefonda yazılabilir bir takvim bulunamadı.")
    return try {
      val resolver = context.contentResolver
      val event =
          ContentValues().apply {
            put(CalendarContract.Events.CALENDAR_ID, calendarId)
            put(CalendarContract.Events.TITLE, text.trim())
            put(CalendarContract.Events.DESCRIPTION, "Gözlük Claude hatırlatıcısı")
            put(CalendarContract.Events.DTSTART, start)
            put(CalendarContract.Events.DTEND, start + 15 * 60_000L)
            put(CalendarContract.Events.EVENT_TIMEZONE, TimeZone.getDefault().id)
            put(CalendarContract.Events.HAS_ALARM, 1)
          }
      val uri =
          resolver.insert(CalendarContract.Events.CONTENT_URI, event)
              ?: return Outcome(false, "Takvim etkinliği eklenemedi.")
      val eventId = uri.lastPathSegment?.toLongOrNull()
      if (eventId != null) {
        val alert =
            ContentValues().apply {
              put(CalendarContract.Reminders.EVENT_ID, eventId)
              put(CalendarContract.Reminders.MINUTES, 0)
              put(CalendarContract.Reminders.METHOD, CalendarContract.Reminders.METHOD_ALERT)
            }
        resolver.insert(CalendarContract.Reminders.CONTENT_URI, alert)
      }
      val spoken =
          local.format(DateTimeFormatter.ofPattern("d MMMM EEEE HH:mm", Locale.forLanguageTag("tr-TR")))
      Outcome(true, "Hatırlatıcı takvime eklendi: $spoken, \"${text.trim()}\".")
    } catch (e: Exception) {
      Outcome(false, "Takvime yazılamadı: ${e.message}")
    }
  }

  /** The primary calendar the user can write to, else any visible writable one. */
  private fun primaryCalendar(context: Context): Long? {
    val projection =
        arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.IS_PRIMARY,
            CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL,
            CalendarContract.Calendars.VISIBLE,
        )
    var fallback: Long? = null
    context.contentResolver
        .query(CalendarContract.Calendars.CONTENT_URI, projection, null, null, null)
        ?.use { cursor ->
          while (cursor.moveToNext()) {
            val id = cursor.getLong(0)
            val primary = cursor.getInt(1) == 1
            val access = cursor.getInt(2)
            val visible = cursor.getInt(3) == 1
            if (access < CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR || !visible) continue
            if (primary) return id
            if (fallback == null) fallback = id
          }
        }
    return fallback
  }
}
