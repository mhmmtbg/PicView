package com.mhmmtbg.picview.editor

import android.content.res.AssetManager
import android.graphics.*
import org.json.JSONObject
import java.io.File
import kotlin.math.*

/** Yazı katmanı tarifi; katmanın meta alanında saklanır ve her zaman yeniden düzenlenebilir. rk: çizim ölçeği. */
data class TextSpec(val text: String = "Yazı", val font: String = "Barlow-SemiBold.ttf", val size: Float = 120f, val color: String = "FFFFFF", val align: Int = 1, val ls: Float = 0f, val lh: Float = 100f, val bold: Boolean = false, val italic: Boolean = false, val under: Boolean = false, val bend: Float = 0f, val box: String = "", val pad: Float = 30f, val radius: Float = 20f, val rk: Float = 1f) {
    fun json() = "{\"t\":\"text\"," + JSONObject().put("text", text).put("font", font).put("size", size.toDouble()).put("color", color).put("align", align).put("ls", ls.toDouble()).put("lh", lh.toDouble()).put("bold", bold).put("italic", italic).put("under", under).put("bend", bend.toDouble()).put("box", box).put("pad", pad.toDouble()).put("radius", radius.toDouble()).put("rk", rk.toDouble()).toString().drop(1)
    companion object { fun of(s: String): TextSpec = runCatching { val j = JSONObject(s); fun f(k: String, d: Float) = j.optDouble(k, d.toDouble()).toFloat()
        TextSpec(j.getString("text"), j.optString("font"), f("size", 120f), j.optString("color", "FFFFFF"), j.optInt("align", 1), f("ls", 0f), f("lh", 100f), j.optBoolean("bold"), j.optBoolean("italic"), j.optBoolean("under"), f("bend", 0f), j.optString("box"), f("pad", 30f), f("radius", 20f), f("rk", 1f)) }.getOrDefault(TextSpec()) }
}
data class ShapeSpec(val kind: Int = 0, val w: Float = 400f, val h: Float = 400f, val fill: String = "FF7A3D", val stroke: String = "", val sw: Float = 12f, val radius: Float = 40f, val sides: Float = 5f, val inner: Float = 45f, val dash: Boolean = false, val rk: Float = 1f) {
    fun json() = "{\"t\":\"shape\"," + JSONObject().put("kind", kind).put("w", w.toDouble()).put("h", h.toDouble()).put("fill", fill).put("stroke", stroke).put("sw", sw.toDouble()).put("radius", radius.toDouble()).put("sides", sides.toDouble()).put("inner", inner.toDouble()).put("dash", dash).put("rk", rk.toDouble()).toString().drop(1)
    companion object { val names = listOf("Dikdörtgen", "Elips", "Üçgen", "Yıldız", "Çokgen", "Kalp", "Ok", "Çizgi", "Balon", "Halka", "Damla", "Şimşek"); fun of(s: String): ShapeSpec = runCatching { val j = JSONObject(s); fun f(k: String, d: Float) = j.optDouble(k, d.toDouble()).toFloat()
        ShapeSpec(j.getInt("kind"), f("w", 400f), f("h", 400f), j.optString("fill"), j.optString("stroke"), f("sw", 12f), f("radius", 40f), f("sides", 5f), f("inner", 45f), j.optBoolean("dash"), f("rk", 1f)) }.getOrDefault(ShapeSpec()) }
}
fun hexInt(h: String) = runCatching { Color.parseColor("#" + h.removePrefix("#")) }.getOrDefault(Color.BLACK)

class Renderer(private val assets: AssetManager, private val userFonts: File) {
    private val cache = HashMap<String, Typeface>()
    val bundled: List<String> = (assets.list("fonts") ?: emptyArray()).sorted()
    fun fonts(): List<String> = bundled + (userFonts.list()?.sorted()?.map { "@$it" } ?: emptyList())
    fun face(n: String): Typeface = cache.getOrPut(n) { runCatching { if (n.startsWith("@")) Typeface.createFromFile(File(userFonts, n.drop(1))) else Typeface.createFromAsset(assets, "fonts/$n") }.getOrDefault(Typeface.DEFAULT) }
    fun label(n: String) = n.removePrefix("@").substringBeforeLast('.').substringBefore('-').replace(Regex("([a-z])([A-Z])"), "$1 $2")

    fun text(s: TextSpec): Bitmap {
        var k = s.rk; repeat(4) { val b = textAt(s, k); if (b != null) return b; k /= 2 }
        return Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
    }
    private fun textAt(s: TextSpec, k: Float): Bitmap? {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { typeface = if (s.bold) Typeface.create(face(s.font), Typeface.BOLD) else face(s.font); textSize = s.size * k; color = hexInt(s.color); letterSpacing = s.ls / 100f; isUnderlineText = s.under; if (s.italic) textSkewX = -.22f; if (s.bold && typeface?.isBold != true) isFakeBoldText = true }
        val lines = s.text.ifEmpty { " " }.split("\n"); val fm = p.fontMetrics; val lh = (fm.descent - fm.ascent) * s.lh / 100f; val ws = lines.map { p.measureText(it) }; val tw = max(ws.max(), 4f); val th = lh * lines.size
        val pad = (if (s.box.isNotEmpty()) s.pad * k else 0f) + s.size * k * .22f; val base = pad - (fm.ascent + fm.descent) / 2 + lh / 2 
        if (abs(s.bend) < 1f) {
            val w = ceil(tw + 2 * pad).toInt(); val h = ceil(th + 2 * pad).toInt(); if (w.toLong() * h > 40_000_000L || w > 12000 || h > 12000) return null
            val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val c = Canvas(b)
            if (s.box.isNotEmpty()) c.drawRoundRect(RectF(s.size * k * .22f, s.size * k * .22f, w - s.size * k * .22f, h - s.size * k * .22f), s.radius * k, s.radius * k, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = hexInt(s.box) })
            lines.forEachIndexed { i, t -> c.drawText(t, pad + when (s.align) { 0 -> 0f; 2 -> tw - ws[i]; else -> (tw - ws[i]) / 2 }, base + i * lh, p) }; return b
        }
        // Kavisli yazı: her satır ortak merkezli yaylara dizilir
        val ang = (s.bend / 100f * 2 * PI).toFloat(); val r0 = tw / abs(ang); val up = ang > 0; val ext = th + pad
        val rad = lines.indices.map { i -> max(4f, if (up) r0 + (lines.size - 1 - i) * lh else r0 + i * lh) }
        val R = rad.max() + ext; val side = ceil(2 * R).toInt(); if (side.toLong() * side > 60_000_000L) return null
        val b = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888); val c = Canvas(b)
        lines.forEachIndexed { i, t -> val r = rad[i]; val sweep = Math.toDegrees((ws[i] / r).toDouble()).toFloat().coerceAtMost(359.9f); val path = Path(); val o = RectF(R - r, R - r, R + r, R + r); if (up) path.addArc(o, -90 - sweep / 2, sweep) else path.addArc(o, 90 + sweep / 2, -sweep); c.drawTextOnPath(t, path, 0f, 0f, p) }
        return trim(b)
    }
    private fun trim(b: Bitmap): Bitmap {
        val w = b.width; val h = b.height; val row = IntArray(w); var x0 = w; var x1 = -1; var y0 = h; var y1 = -1
        for (y in 0 until h) { b.getPixels(row, 0, w, 0, y, w, 1); var any = false; for (x in 0 until w) if (row[x] ushr 24 != 0) { any = true; if (x < x0) x0 = x; if (x > x1) x1 = x }; if (any) { if (y < y0) y0 = y; y1 = y } }
        return if (x1 < 0) b else Bitmap.createBitmap(b, x0, y0, x1 - x0 + 1, y1 - y0 + 1)
    }

    fun shape(s: ShapeSpec): Bitmap {
        val k = s.rk; val sw = if (s.stroke.isEmpty() && s.kind != 7) 0f else s.sw * k; val w = max(2f, s.w * k); val h = max(2f, s.h * k); val m = sw / 2 + 2; val f = min(1f, 8000f / max(w, h))
        val b = Bitmap.createBitmap(max(2, ((w + 2 * m) * f).toInt()), max(2, ((h + 2 * m) * f).toInt()), Bitmap.Config.ARGB_8888); val c = Canvas(b); c.scale(f, f); c.translate(m, m); val p = Path()
        fun poly(n: Int, inner: Float?) { val t = if (inner == null) n else 2 * n; for (i in 0 until t) { val a = -PI / 2 + 2 * PI * i / t; val q = if (inner != null && i % 2 == 1) inner else 1f; val x = (w / 2 + cos(a) * w / 2 * q).toFloat(); val y = (h / 2 + sin(a) * h / 2 * q).toFloat(); if (i == 0) p.moveTo(x, y) else p.lineTo(x, y) }; p.close() }
        when (s.kind) {
            0 -> { val r = min(s.radius * k, min(w, h) / 2); p.addRoundRect(RectF(0f, 0f, w, h), r, r, Path.Direction.CW) }
            1 -> p.addOval(RectF(0f, 0f, w, h), Path.Direction.CW)
            2 -> { p.moveTo(w / 2, 0f); p.lineTo(w, h); p.lineTo(0f, h); p.close() }
            3 -> poly(s.sides.toInt().coerceIn(3, 30), s.inner / 100f); 4 -> poly(s.sides.toInt().coerceIn(3, 30), null)
            5 -> { p.moveTo(w / 2, h); p.cubicTo(w * .1f, h * .7f, -w * .12f, h * .3f, w * .12f, h * .1f); p.cubicTo(w * .28f, -h * .05f, w * .45f, h * .04f, w / 2, h * .22f); p.cubicTo(w * .55f, h * .04f, w * .72f, -h * .05f, w * .88f, h * .1f); p.cubicTo(w * 1.12f, h * .3f, w * .9f, h * .7f, w / 2, h); p.close() }
            6 -> { p.moveTo(0f, h * .33f); p.lineTo(w * .6f, h * .33f); p.lineTo(w * .6f, 0f); p.lineTo(w, h / 2); p.lineTo(w * .6f, h); p.lineTo(w * .6f, h * .67f); p.lineTo(0f, h * .67f); p.close() }
            7 -> { p.moveTo(0f, h / 2); p.lineTo(w, h / 2) }
            8 -> { val r = min(w, h) * .2f; p.addRoundRect(RectF(0f, 0f, w, h * .78f), r, r, Path.Direction.CW); val t = Path(); t.moveTo(w * .22f, h * .7f); t.lineTo(w * .2f, h); t.lineTo(w * .46f, h * .7f); t.close(); p.op(t, Path.Op.UNION) }
            9 -> { p.addOval(RectF(0f, 0f, w, h), Path.Direction.CW); val q = 1 - s.inner / 100f; val t = Path(); t.addOval(RectF(w / 2 * q, h / 2 * q, w - w / 2 * q, h - h / 2 * q), Path.Direction.CW); p.op(t, Path.Op.DIFFERENCE) }
            10 -> { p.moveTo(w / 2, 0f); p.cubicTo(w * .6f, h * .25f, w, h * .42f, w, h * .66f); p.cubicTo(w, h * .87f, w * .78f, h, w / 2, h); p.cubicTo(w * .22f, h, 0f, h * .87f, 0f, h * .66f); p.cubicTo(0f, h * .42f, w * .4f, h * .25f, w / 2, 0f); p.close() }
            else -> { p.moveTo(w * .6f, 0f); p.lineTo(w * .1f, h * .58f); p.lineTo(w * .45f, h * .58f); p.lineTo(w * .35f, h); p.lineTo(w * .9f, h * .38f); p.lineTo(w * .55f, h * .38f); p.close() }
        }
        val q = Paint(Paint.ANTI_ALIAS_FLAG); if (s.fill.isNotEmpty() && s.kind != 7) { q.color = hexInt(s.fill); c.drawPath(p, q) }
        if (sw > 0) { q.style = Paint.Style.STROKE; q.strokeWidth = sw; q.strokeJoin = Paint.Join.ROUND; q.strokeCap = Paint.Cap.ROUND; q.color = hexInt(s.stroke.ifEmpty { s.fill.ifEmpty { "FFFFFF" } }); if (s.dash) q.pathEffect = DashPathEffect(floatArrayOf(sw * 2.5f, sw * 2.2f), 0f); c.drawPath(p, q) }
        return b
    }
    fun emoji(e: String): Bitmap { val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 420f }; val b = Bitmap.createBitmap(ceil(p.measureText(e)).toInt() + 40, 560, Bitmap.Config.ARGB_8888); Canvas(b).drawText(e, 20f, 440f, p); return trim(b) }
}
