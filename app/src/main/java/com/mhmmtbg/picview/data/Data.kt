package com.mhmmtbg.picview.data

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.OutputStream

class Prefs(c: Context) {
    private val p = c.getSharedPreferences("pv", 0)
    var light get() = p.getBoolean("light", false); set(v) = p.edit().putBoolean("light", v).apply()
    /** Fotoğraf açılırken uzun kenar sınırı */
    var maxSide get() = p.getInt("maxSide", 4096); set(v) = p.edit().putInt("maxSide", v).apply()
    /** Saklanan fırçalar: her satır ad|değerler */
    var brushes get() = p.getString("brushes", "")!!; set(v) = p.edit().putString("brushes", v).apply()
    var colors get() = p.getString("colors", "")!!; set(v) = p.edit().putString("colors", v).apply()
}

data class Project(val id: String, val name: String, val w: Int, val h: Int, val time: Long, val dir: File) {
    val doc get() = File(dir, "doc.pvw"); val thumb get() = File(dir, "thumb.png")
}

class Store(private val c: Context) {
    private val root = File(c.filesDir, "projects").apply { mkdirs() }
    val stickers = File(c.filesDir, "stickers").apply { mkdirs() }; val fonts = File(c.filesDir, "fonts").apply { mkdirs() }; val luts = File(c.filesDir, "luts").apply { mkdirs() }
    private val macroFile = File(c.filesDir, "macros.json")
    fun list(): List<Project> = (root.listFiles() ?: emptyArray()).mapNotNull { d -> runCatching { val j = JSONObject(File(d, "meta.json").readText()); Project(d.name, j.getString("name"), j.getInt("w"), j.getInt("h"), j.getLong("time"), d) }.getOrNull() }.filter { it.doc.exists() }.sortedByDescending { it.time }
    fun create(name: String): Project { val id = "p" + System.currentTimeMillis(); return Project(id, name, 0, 0, System.currentTimeMillis(), File(root, id).apply { mkdirs() }) }
    fun meta(p: Project) = File(p.dir, "meta.json").writeText(JSONObject().put("name", p.name).put("w", p.w).put("h", p.h).put("time", p.time).toString())
    fun delete(p: Project) { p.dir.deleteRecursively() }
    fun duplicate(p: Project) { val n = create(p.name + " kopya"); p.dir.copyRecursively(n.dir, true); meta(n.copy(w = p.w, h = p.h)) }
    /** Yarım kalmış (kaydedilmemiş) klasörleri temizler. */
    fun clean() { root.listFiles()?.forEach { if (!File(it, "doc.pvw").exists()) it.deleteRecursively() } }

    fun macros(): List<Pair<String, List<String>>> = runCatching { val a = JSONArray(macroFile.readText()); (0 until a.length()).map { val o = a.getJSONObject(it); val s = o.getJSONArray("steps"); o.getString("name") to (0 until s.length()).map(s::getString) } }.getOrDefault(emptyList())
    fun saveMacros(l: List<Pair<String, List<String>>>) = macroFile.writeText(JSONArray().apply { l.forEach { put(JSONObject().put("name", it.first).put("steps", JSONArray(it.second))) } }.toString())
}

object Img {
    fun load(c: Context, u: Uri, max: Int): Bitmap? = runCatching {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(c.contentResolver, u)) { d, info, _ ->
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE; d.isMutableRequired = false; d.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
            val m = maxOf(info.size.width, info.size.height); if (m > max) { val k = max.toFloat() / m; d.setTargetSize(maxOf(1, (info.size.width * k).toInt()), maxOf(1, (info.size.height * k).toInt())) }
        }
    }.getOrNull()?.let { if (it.config == Bitmap.Config.ARGB_8888) it else it.copy(Bitmap.Config.ARGB_8888, false) }

    fun name(c: Context, u: Uri): String? = runCatching { c.contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } }.getOrNull()
    fun copy(c: Context, u: Uri, to: File): Boolean = runCatching { c.contentResolver.openInputStream(u)!!.use { i -> to.outputStream().use { i.copyTo(it) } }; true }.getOrDefault(false)
    fun file(f: File): Bitmap? = BitmapFactory.decodeFile(f.path)

    /** Galeriye (Pictures/PicView) kaydeder. */
    fun toGallery(c: Context, name: String, mime: String, write: (OutputStream) -> Boolean): Uri? {
        val r = c.contentResolver; val image = mime.startsWith("image/") && !mime.contains("photoshop")
        if (Build.VERSION.SDK_INT >= 29) {
            val v = ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, name); put(MediaStore.MediaColumns.MIME_TYPE, mime); put(MediaStore.MediaColumns.RELATIVE_PATH, (if (image) Environment.DIRECTORY_PICTURES else Environment.DIRECTORY_DOWNLOADS) + "/PicView"); put(MediaStore.MediaColumns.IS_PENDING, 1) }
            val u = r.insert(if (image) MediaStore.Images.Media.EXTERNAL_CONTENT_URI else MediaStore.Downloads.EXTERNAL_CONTENT_URI, v) ?: return null
            val ok = runCatching { r.openOutputStream(u)!!.use(write) }.getOrDefault(false); if (!ok) { r.delete(u, null, null); return null }
            r.update(u, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null); return u
        }
        @Suppress("DEPRECATION") val f = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "PicView").apply { mkdirs() }.resolve(name)
        return runCatching { if (!f.outputStream().use(write)) return null; android.media.MediaScannerConnection.scanFile(c, arrayOf(f.path), arrayOf(mime), null); Uri.fromFile(f) }.getOrNull()
    }
}
