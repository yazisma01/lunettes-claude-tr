package com.keonyrus.tupovision

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

/**
 * Things the user asked to remember from what the glasses saw. The list the app reads lives in
 * the app's own storage; each note is also written as a text file to Documents/GozlukClaude and
 * its photo to Pictures/GozlukClaude, so they survive the app being removed.
 */
object Notes {
  data class Note(
      val id: Long,
      val time: Long,
      val topic: String,
      val text: String,
      val lat: Double?,
      val lon: Double?,
      val address: String?,
      val photo: String?,
  ) {
    val mapLink: String?
      get() = if (lat != null && lon != null) "https://maps.google.com/?q=$lat,$lon" else null
  }

  data class Outcome(val ok: Boolean, val message: String)

  private const val FOLDER = "GozlukClaude"
  private const val MAX_FOR_CLAUDE = 40

  private fun file(context: Context) = File(context.filesDir, "notes.json")

  private val stamp = SimpleDateFormat("d MMMM yyyy EEEE HH:mm", Locale.forLanguageTag("tr-TR"))

  @Synchronized
  fun list(context: Context): List<Note> {
    val f = file(context)
    if (!f.exists()) return emptyList()
    val array = runCatching { JSONArray(f.readText()) }.getOrDefault(JSONArray())
    return (0 until array.length())
        .mapNotNull { i -> array.optJSONObject(i)?.let { fromJson(it) } }
        .sortedByDescending { it.time }
  }

  @Synchronized
  fun add(context: Context, topic: String, text: String, jpeg: ByteArray?, where: Places.Where?): Outcome {
    if (text.isBlank()) return Outcome(false, "Kaydedilecek bilgi boş.")
    val now = System.currentTimeMillis()
    val name = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(Date(now))
    val photo = jpeg?.let { runCatching { savePhoto(context, "$name.jpg", it) }.getOrNull() }
    val note =
        Note(
            id = now,
            time = now,
            topic = topic.ifBlank { "Not" }.trim(),
            text = text.trim(),
            lat = where?.lat,
            lon = where?.lon,
            address = where?.address,
            photo = photo?.toString(),
        )
    return try {
      val all = list(context).toMutableList()
      all.add(0, note)
      write(context, all)
      runCatching { saveText(context, "$name.txt", describe(note)) }
      val parts = mutableListOf("Not kaydedildi: ${note.topic}.")
      parts += if (where != null) "Konum eklendi." else "Konum eklenemedi (izin yok ya da konum kapalı)."
      if (jpeg != null) parts += if (photo != null) "Fotoğraf galeriye kaydedildi." else "Fotoğraf kaydedilemedi."
      Outcome(true, parts.joinToString(" "))
    } catch (e: Exception) {
      Outcome(false, "Not kaydedilemedi: ${e.message}")
    }
  }

  @Synchronized
  fun delete(context: Context, id: Long) {
    write(context, list(context).filterNot { it.id == id })
  }

  /** The notes as plain text for Claude, newest first. */
  fun forClaude(context: Context): String {
    val notes = list(context).take(MAX_FOR_CLAUDE)
    if (notes.isEmpty()) return "Kayıtlı not yok."
    return notes.joinToString("\n\n") { describe(it) }
  }

  fun describe(note: Note): String = buildString {
    append(stamp.format(Date(note.time))).append(" — ").append(note.topic).append('\n')
    append(note.text)
    if (note.address != null) append("\nAdres: ").append(note.address)
    note.mapLink?.let { append("\nKonum: ").append(it) }
  }

  private fun write(context: Context, notes: List<Note>) {
    val array = JSONArray()
    notes.forEach { array.put(toJson(it)) }
    val f = file(context)
    val tmp = File(f.parentFile, "notes.json.tmp")
    tmp.writeText(array.toString())
    if (!tmp.renameTo(f)) {
      f.writeText(array.toString())
      tmp.delete()
    }
  }

  private fun savePhoto(context: Context, name: String, jpeg: ByteArray): Uri? {
    val values =
        ContentValues().apply {
          put(MediaStore.Images.Media.DISPLAY_NAME, name)
          put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
          put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/$FOLDER")
        }
    val resolver = context.contentResolver
    val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
    resolver.openOutputStream(uri)?.use { it.write(jpeg) }
    return uri
  }

  private fun saveText(context: Context, name: String, text: String) {
    val values =
        ContentValues().apply {
          put(MediaStore.MediaColumns.DISPLAY_NAME, name)
          put(MediaStore.MediaColumns.MIME_TYPE, "text/plain")
          put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DOCUMENTS}/$FOLDER")
        }
    val resolver = context.contentResolver
    val uri = resolver.insert(MediaStore.Files.getContentUri("external"), values) ?: return
    resolver.openOutputStream(uri)?.use { it.write(text.toByteArray(Charsets.UTF_8)) }
  }

  private fun toJson(n: Note): JSONObject =
      JSONObject()
          .put("id", n.id)
          .put("time", n.time)
          .put("topic", n.topic)
          .put("text", n.text)
          .apply {
            n.lat?.let { put("lat", it) }
            n.lon?.let { put("lon", it) }
            n.address?.let { put("address", it) }
            n.photo?.let { put("photo", it) }
          }

  private fun fromJson(o: JSONObject): Note =
      Note(
          id = o.optLong("id"),
          time = o.optLong("time"),
          topic = o.optString("topic"),
          text = o.optString("text"),
          lat = if (o.has("lat")) o.optDouble("lat") else null,
          lon = if (o.has("lon")) o.optDouble("lon") else null,
          address = if (o.has("address")) o.optString("address") else null,
          photo = if (o.has("photo")) o.optString("photo") else null,
      )
}
