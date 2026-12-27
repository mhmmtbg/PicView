package com.mhmmtbg.picview.editor

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.*
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import androidx.compose.ui.graphics.toArgb
import com.mhmmtbg.picview.engine.Eng
import com.mhmmtbg.picview.ui.C
import kotlin.math.*

/**
 * Tuval: motor görünümü arka planda bitmap'e çizer; parmak hareketinde eldeki bitmap anında dönüştürülür,
 * net çizim hemen ardından yetişir. İki parmak: yakınlaştır/döndür/kaydır. İki parmak dokunuş: geri al, üç parmak: yinele.
 */
@SuppressLint("ViewConstructor")
class CanvasView(c: Context, private val vm: EditorVm) : View(c) {
    private val m = Matrix(); private val inv = Matrix(); private var docW = 0; private var docH = 0; private var fitted = true
    private class Buf(val b: Bitmap) { val m = Matrix() }
    private var bufs: Array<Buf> = emptyArray(); @Volatile private var front = -1; @Volatile private var prev = -1; private val lock = Any()
    private val d = resources.displayMetrics.density; private var phase = 0
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.6f * d; color = Color.WHITE }
    private val dark = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 3.2f * d; color = 0x99000000.toInt() }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG); private val shade = Paint().apply { color = 0x99000000.toInt() }; private val bp = Paint(Paint.FILTER_BITMAP_FLAG)
    private val accent get() = C.accent.toArgb()

    init { vm.canvas = this; contentDescription = "Tuval"; isHapticFeedbackEnabled = true }
    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); if (vm.canvas === this) vm.canvas = null }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); vm.canvas = this; docChanged(vm.doc); vm.redraw() }

    // ---- görünüm ----
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { if (w <= 0 || h <= 0) return; synchronized(lock) { bufs = Array(3) { Buf(Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)) }; front = -1; prev = -1 }; if (fitted || ow == 0) fit() else { m.postTranslate((w - ow) / 2f, (h - oh) / 2f); vm.redraw() } }
    fun fit() { if (docW <= 0 || width <= 0) return; fitted = true; val pad = 14 * d; val s = min((width - 2 * pad) / docW, (height - 2 * pad) / docH).coerceAtLeast(.001f); m.reset(); m.postScale(s, s); m.postTranslate((width - docW * s) / 2, (height - docH * s) / 2); changed() }
    fun docChanged(n: DocS) { if (n.w != docW || n.h != docH) { docW = n.w; docH = n.h; fit(); crop = null; pcrop = null }; if (vm.tool == Tool.MOVE) loadQuad(); invalidate(); if (n.sel) ants() }
    private fun changed() { invalidate(); vm.redraw() }
    private var antsOn = false
    private fun ants() { if (antsOn) return; antsOn = true; postDelayed(object : Runnable { override fun run() { if (!vm.doc.sel || !isAttachedToWindow) { antsOn = false; return }; if (!down) { phase = (phase + 3) and 1023; vm.redraw() }; postDelayed(this, 180) } }, 180) }
    fun zoomPct(): Int = (scale() * 100).roundToInt()
    private fun scale(): Float { val v = FloatArray(9); m.getValues(v); return hypot(v[Matrix.MSCALE_X], v[Matrix.MSKEW_Y]) }

    /** Motor iş parçacığında çalışır. */
    fun renderOn(e: Eng) {
        val b: Buf; val i: Int; val v = FloatArray(9)
        synchronized(lock) { if (bufs.isEmpty() || docW == 0) return; i = (0..2).first { it != front && it != prev }; b = bufs[i]; b.m.set(m) }
        b.m.getValues(v); val ov = if (vm.editMask) 2 else if (vm.panel is Panel.AdjEdit || vm.panel is Panel.FilterEdit || vm.panel is Panel.Style) 3 else if ((vm.tool == Tool.S_BRUSH || vm.tool == Tool.S_QUICK) && (vm.panel == null || vm.panel == Panel.SelMod)) 1 else if (vm.compare || down && vm.tool.stroke && !vm.tool.isSel) 3 else 0
        if (!e.view(b.b, floatArrayOf(v[0], v[3], v[1], v[4], v[2], v[5]), C.work.toArgb() and 0xFFFFFF, phase, ov)) return
        synchronized(lock) { if (i < bufs.size && bufs[i] === b) { prev = front; front = i } }; postInvalidate()
    }

    override fun onDraw(c: Canvas) {
        c.drawColor(C.work.toArgb()); val f = synchronized(lock) { if (front >= 0) bufs[front] else null }; val sp = shown
        if (sp != null) drawSpr(c, sp) else if (f != null) { val t = Matrix(); f.m.invert(t); t.postConcat(m); if (t.isIdentity) c.drawBitmap(f.b, 0f, 0f, null) else c.drawBitmap(f.b, t, bp) }
        if (docW == 0 || vm.compare) return
        when (vm.tool) {
            Tool.MOVE -> { quad?.let { q -> val s = map(q); poly(c, s, line, dark, true); if (vm.panel == null || vm.panel is Panel.TextP || vm.panel is Panel.ShapeP) for (i in 0..3) knob(c, s[i * 2], s[i * 2 + 1], 4f) }; guides(c) }
            Tool.TRANSFORM -> tq?.let { q -> val s = map(q); poly(c, s, line, dark, true); for (i in 0..3) { knob(c, s[i * 2], s[i * 2 + 1], 7f); val j = (i + 1) % 4; if (!vm.freeTransform) knob(c, (s[i * 2] + s[j * 2]) / 2, (s[i * 2 + 1] + s[j * 2 + 1]) / 2, 5f) }; val r = rotKnob(s); seg(c, (s[0] + s[2]) / 2, (s[1] + s[3]) / 2, r.x, r.y); knob(c, r.x, r.y, 8f, true); guides(c) }
            Tool.CROP -> drawCrop(c)
            Tool.PCROP -> { val q = pcrop ?: defP().also { pcrop = it }; val s = map(q); val p = path(s); c.save(); c.clipOutPath(p); c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), shade); c.restore(); poly(c, s, line, dark, true); for (i in 0..3) knob(c, s[i * 2], s[i * 2 + 1], 9f) }
            Tool.S_RECT, Tool.S_ELL -> if (down && moved) { val r = selRect(); if (vm.tool == Tool.S_RECT) poly(c, map(floatArrayOf(r.left, r.top, r.right, r.top, r.right, r.bottom, r.left, r.bottom)), line, dark, true) else { val a = FloatArray(128); for (i in 0 until 64) { val t = i * 2 * PI / 64; a[i * 2] = (r.centerX() + cos(t) * r.width() / 2).toFloat(); a[i * 2 + 1] = (r.centerY() + sin(t) * r.height() / 2).toFloat() }; poly(c, map(a), line, dark, true) } }
            Tool.S_LASSO, Tool.S_POLY, Tool.S_QUICK -> if (pts.size >= 4) { val s = map(pts.toFloatArray()); poly(c, s, line, dark, false); if (vm.tool == Tool.S_POLY) { for (i in 0 until s.size / 2) knob(c, s[i * 2], s[i * 2 + 1], if (i == 0) 8f else 4f) } } else if (vm.tool == Tool.S_POLY && pts.size == 2) { val s = map(pts.toFloatArray()); knob(c, s[0], s[1], 8f) }
            Tool.S_PEN -> drawPen(c); Tool.WARP -> drawGrid(c)
            Tool.GRADIENT -> if (down && moved) { seg(c, sx0, sy0, sx, sy); knob(c, sx0, sy0, 6f); knob(c, sx, sy, 6f) }
            else -> {}
        }
        if ((vm.tool == Tool.CLONE || vm.tool == Tool.HEAL)) srcPt?.let { val x = if (strokeOn && cloneOff != null) toDoc(sx, sy).let { p -> map(floatArrayOf(p.x - cloneOff!!.x, p.y - cloneOff!!.y)) } else map(floatArrayOf(it.x, it.y)); val z = 9 * d; for (p in arrayOf(dark, line)) { c.drawLine(x[0] - z, x[1], x[0] + z, x[1], p); c.drawLine(x[0], x[1] - z, x[0], x[1] + z, p); c.drawCircle(x[0], x[1], z * .7f, p) } }
        if (down && (vm.tool.stroke || vm.tool == Tool.LIQUIFY || vm.tool == Tool.S_QUICK)) { val r = (if (vm.tool == Tool.LIQUIFY) vm.lqSize else vm.brush().size) / 2 * scale(); c.drawCircle(sx, sy, r, dark); c.drawCircle(sx, sy, r, line) }
        if (vm.sizeHint > 0) { val r = vm.sizeHint / 2 * scale(); c.drawCircle(width / 2f, height / 2f, r, dark); c.drawCircle(width / 2f, height / 2f, r, line) }
        if (vm.tool == Tool.PICKER && down) { fill.color = hexInt(vm.fg); c.drawCircle(sx, sy - 64 * d, 26 * d, fill); c.drawCircle(sx, sy - 64 * d, 26 * d, line) }
    }
    private fun map(p: FloatArray): FloatArray { val o = p.copyOf(); m.mapPoints(o); return o }
    private fun path(s: FloatArray, close: Boolean = true) = Path().apply { moveTo(s[0], s[1]); for (i in 1 until s.size / 2) lineTo(s[i * 2], s[i * 2 + 1]); if (close) close() }
    private fun poly(c: Canvas, s: FloatArray, a: Paint, b: Paint, close: Boolean) { val p = path(s, close); c.drawPath(p, b); c.drawPath(p, a) }
    private fun seg(c: Canvas, x: Float, y: Float, X: Float, Y: Float) { c.drawLine(x, y, X, Y, dark); c.drawLine(x, y, X, Y, line) }
    private fun knob(c: Canvas, x: Float, y: Float, r: Float, hot: Boolean = false) { fill.color = if (hot) accent else Color.WHITE; c.drawCircle(x, y, r * d, fill); fill.color = 0xFF222222.toInt(); val o = dark.strokeWidth; dark.strokeWidth = 1.2f * d; c.drawCircle(x, y, r * d, dark); dark.strokeWidth = o }

    // ---- gecikmesiz sürükleme ----
    private var cur: EditorVm.Spr? = null; private var shown: EditorVm.Spr? = null; private var grabId = 0; private var grabFail = false
    /** Parmak değer değmez hazırlanır; ilk kıpırdanışta görüntüler hazırdır. */
    private fun grab(ready: () -> Unit = {}) { val g = ++grabId; cur = null; grabFail = false; vm.sprite(Matrix(m), width, height, C.work.toArgb() and 0xFFFFFF) { if (g == grabId) { cur = it; grabFail = it == null; ready() } } }
    private fun settle(vararg c: String) { grabId++; val s = shown; cur = null; vm.commit(*c) { if (shown === s) shown = null; invalidate(); if (vm.tool == Tool.MOVE) loadQuad() } }
    private val sp = Paint(Paint.FILTER_BITMAP_FLAG); private val maskP = Paint(Paint.FILTER_BITMAP_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
    private fun drawSpr(c: Canvas, s: EditorVm.Spr) {
        val t = Matrix(); s.um.invert(t); t.postConcat(m); if (t.isIdentity) c.drawBitmap(s.under, 0f, 0f, null) else c.drawBitmap(s.under, t, bp)
        c.save(); c.clipPath(path(map(floatArrayOf(0f, 0f, docW.toFloat(), 0f, docW.toFloat(), docH.toFloat(), 0f, docH.toFloat())))); sp.blendMode(s.blend); val om = Matrix(s.om).apply { postConcat(m) }
        if (s.mask != null) c.saveLayer(null, sp); val q = if (s.mask != null) bp else sp
        if (vm.tool == Tool.WARP && wp != null) { mesh(s)?.let { c.drawBitmapMesh(s.img, MESH, MESH, it, 0, null, 0, q) } } else c.drawBitmap(s.img, Matrix(s.im).apply { postConcat(s.h); postConcat(m) }, q)
        if (s.mask != null) { c.drawBitmap(s.mask, om, maskP); c.restore() }; s.over?.let { c.drawBitmap(it, om, bp) }; c.restore()
    }
    private fun Paint.blendMode(b: BlendMode?) { if (android.os.Build.VERSION.SDK_INT >= 29) blendMode = b }

    // ---- eğme ızgarası ----
    private val MESH = 24; private var wp: FloatArray? = null; private var wb = FloatArray(4); private var wi = -1; private var w0: FloatArray? = null
    fun warpStart() { vm.ask("bounds") { s -> val b = s.split(",").mapNotNull { it.toFloatOrNull() }; if (b.size < 4 || b[2] < 2 || b[3] < 2) { vm.toast = "Bu katman boş"; vm.pick(Tool.MOVE); return@ask }; wb = b.toFloatArray(); warpReset(); warpGrab() } }
    private fun warpGrab() = grab { shown = cur; if (grabFail) vm.toast = "Canlı önizleme bu katmanda yok; sonuç onayla görünür"; invalidate() }
    fun warpReset() = warpSet { u, v -> u to v }
    fun warpSet(f: (Float, Float) -> Pair<Float, Float>) { wp = FloatArray(32).also { for (j in 0..3) for (i in 0..3) { val (x, y) = f(i / 3f, j / 3f); it[(j * 4 + i) * 2] = wb[0] + x * wb[2]; it[(j * 4 + i) * 2 + 1] = wb[1] + y * wb[3] } }; invalidate() }
    fun warpOff() { wp = null; grabId++; cur = null; shown = null; invalidate() }
    fun warpApply() { val p = wp ?: return; settle("warp p=" + p.joinToString(",") { "%.2f".format(java.util.Locale.ROOT, it) }); vm.warpDone() }
    private fun bz(t: Float) = (t * 3).let { a -> floatArrayOf(-(a - 1) * (a - 2) * (a - 3) / 6, a * (a - 2) * (a - 3) / 2, -a * (a - 1) * (a - 3) / 2, a * (a - 1) * (a - 2) / 6) }
    private fun warpPt(p: FloatArray, u: Float, v: Float, o: FloatArray, k: Int) { val a = bz(u); val b = bz(v); var x = 0f; var y = 0f; for (j in 0..3) for (i in 0..3) { val w = a[i] * b[j]; x += p[(j * 4 + i) * 2] * w; y += p[(j * 4 + i) * 2 + 1] * w }; o[k] = x; o[k + 1] = y }
    private fun mesh(s: EditorVm.Spr): FloatArray? { val p = wp ?: return null; val o = FloatArray((MESH + 1) * (MESH + 1) * 2); val q = FloatArray(2); for (j in 0..MESH) for (i in 0..MESH) { q[0] = s.img.width * i / MESH.toFloat(); q[1] = s.img.height * j / MESH.toFloat(); s.im.mapPoints(q); warpPt(p, (q[0] - wb[0]) / wb[2], (q[1] - wb[1]) / wb[3], o, (j * (MESH + 1) + i) * 2) }; m.mapPoints(o); return o }
    private fun drawGrid(c: Canvas) { val p = wp ?: return; for (k in 0..3) for (h in 0..1) { val a = FloatArray(50); for (i in 0..24) if (h == 0) warpPt(p, i / 24f, k / 3f, a, i * 2) else warpPt(p, k / 3f, i / 24f, a, i * 2); poly(c, map(a), line, dark, false) }; val s = map(p); for (i in 0..15) knob(c, s[i * 2], s[i * 2 + 1], 6f, i == wi && down) }

    // ---- kalem ----
    /** Düğüm: x, y, giriş tutamacı, çıkış tutamacı */
    private val pen = ArrayList<FloatArray>(); private var penClosed = false; private var penSel = -1; private var penPart = 0; private var penNew = false; val penCount get() = pen.size
    private fun penPath(): Path { val p = Path(); if (pen.isEmpty()) return p; p.moveTo(pen[0][0], pen[0][1]); val n = if (penClosed) pen.size else pen.size - 1; for (i in 0 until n) { val a = pen[i]; val b = pen[(i + 1) % pen.size]; p.cubicTo(a[4], a[5], b[2], b[3], b[0], b[1]) }; if (penClosed) p.close(); return p }
    private fun drawPen(c: Canvas) { if (pen.isEmpty()) return; val p = penPath(); p.transform(m); c.drawPath(p, dark); c.drawPath(p, line); pen.forEachIndexed { i, n -> val s = map(n); if (i == penSel) for (k in intArrayOf(2, 4)) if (hypot(s[k] - s[0], s[k + 1] - s[1]) > 2) { seg(c, s[0], s[1], s[k], s[k + 1]); knob(c, s[k], s[k + 1], 5f, true) }; knob(c, s[0], s[1], if (i == 0 && !penClosed) 8f else 6f) } }
    private fun penDown(x: Float, y: Float) { penNew = false; val p = toDoc(x, y); if (penSel in pen.indices) { val s = map(pen[penSel]); for (k in intArrayOf(4, 2)) if (hypot(s[k] - s[0], s[k + 1] - s[1]) > 8 * d && hypot(x - s[k], y - s[k + 1]) < 22 * d) { penPart = k; return } }
        for (i in pen.indices) { val s = map(pen[i]); if (hypot(x - s[0], y - s[1]) < 24 * d) { penSel = i; penPart = 0; return } }; if (penClosed) { penSel = -1; return }; pen.add(floatArrayOf(p.x, p.y, p.x, p.y, p.x, p.y)); penSel = pen.size - 1; penPart = 4; penNew = true; performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }
    private fun penMove(x: Float, y: Float) { val n = pen.getOrNull(penSel) ?: return; val p = toDoc(x, y); if (penPart == 0) { val dx = p.x - n[0]; val dy = p.y - n[1]; for (k in 0..2) { n[k * 2] += dx; n[k * 2 + 1] += dy } } else { n[penPart] = p.x; n[penPart + 1] = p.y; val o = 6 - penPart; n[o] = 2 * n[0] - p.x; n[o + 1] = 2 * n[1] - p.y }; invalidate() }
    private fun penUp() { if (!moved && !penNew && penPart == 0 && penSel == 0 && !penClosed && pen.size > 2) { penClosed = true; vm.toast = "Yol kapandı" }; invalidate() }
    fun penUndo(): Boolean { if (pen.isEmpty()) return false; if (penClosed) penClosed = false else pen.removeAt(pen.size - 1); penSel = pen.size - 1; invalidate(); return true }
    fun penClear() { pen.clear(); penClosed = false; penSel = -1; invalidate() }
    fun penCorner() { pen.getOrNull(penSel)?.let { n -> if (hypot(n[4] - n[0], n[5] - n[1]) > 1) { n[2] = n[0]; n[3] = n[1]; n[4] = n[0]; n[5] = n[1] } else { val a = pen[(penSel + pen.size - 1) % pen.size]; val b = pen[(penSel + 1) % pen.size]; val x = (b[0] - a[0]) / 6; val y = (b[1] - a[1]) / 6; n[2] = n[0] - x; n[3] = n[1] - y; n[4] = n[0] + x; n[5] = n[1] + y }; invalidate() } ?: run { vm.toast = "Önce bir noktaya dokunun" } }
    private fun penFlat(step: Float): List<PointF> { val pm = PathMeasure(penPath(), false); val o = ArrayList<PointF>(); val q = FloatArray(2); val n = (pm.length / step).toInt().coerceIn(2, 6000); for (i in 0..n) { pm.getPosTan(pm.length * i / n, q, null); o.add(PointF(q[0], q[1])) }; return o }
    private fun penOk(min: Int): Boolean { if (pen.size < min) { vm.toast = "En az $min nokta koyun"; return false }; return true }
    private fun penPoly() = penFlat(max(1f, docW / 1500f)).joinToString(",") { "%.1f,%.1f".format(java.util.Locale.ROOT, it.x, it.y) }
    fun penSelect() { if (penOk(3)) { vm.run("sel type=lasso op=${vm.selOp} feather=${vm.selFeather} p=" + penPoly()); penClear() } }
    fun penFill() { if (penOk(3)) vm.withPixel { vm.run("snap label=${com.mhmmtbg.picview.engine.enc("Yolu doldur")}", "sel ns=1 type=lasso p=" + penPoly(), "fill ns=1 color=${vm.fg}", "sel ns=1 type=none") } }
    fun penStroke() { if (!penOk(2)) return; val b = vm.brush(Tool.BRUSH); val c = vm.strokeCmd(Tool.BRUSH) ?: return; vm.run("$c smooth=0", "s p=" + penFlat(max(1f, b.size * .05f)).joinToString(",") { "%.1f,%.1f,1".format(java.util.Locale.ROOT, it.x, it.y) }, "send") }

    // ---- taşıma kılavuzları ----
    private var quad: FloatArray? = null; private var gx: Float? = null; private var gy: Float? = null; private var gl = FloatArray(0)
    private fun loadQuad() { if (down) return; vm.ask("quad") { q -> if (!down) { quad = q.split(",").mapNotNull { it.toFloatOrNull() }.takeIf { it.size == 8 }?.toFloatArray(); invalidate() } } }
    private fun guides(c: Canvas) { val p = Paint().apply { color = accent; strokeWidth = 1.5f * d }; gx?.let { val s = map(floatArrayOf(it, 0f, it, docH.toFloat())); c.drawLine(s[0], s[1], s[2], s[3], p) }; gy?.let { val s = map(floatArrayOf(0f, it, docW.toFloat(), it)); c.drawLine(s[0], s[1], s[2], s[3], p) } }
    /** Kutuyu tuval merkezine/kenarına ve öbür katmanlara mıknatıslar; düzeltme miktarını döndürür. */
    private fun snap(l: Float, t: Float, r: Float, b: Float): PointF {
        val th = 7 * d / scale(); val xs = arrayListOf(0f, docW / 2f, docW.toFloat()); val ys = arrayListOf(0f, docH / 2f, docH.toFloat()); for (i in 0 until gl.size / 4) { val x = gl[i * 4]; val y = gl[i * 4 + 1]; val w = gl[i * 4 + 2]; val h = gl[i * 4 + 3]; xs += x; xs += x + w / 2; xs += x + w; ys += y; ys += y + h / 2; ys += y + h }
        fun best(c: List<Float>, v: List<Float>): Pair<Float, Float?> { var bd = th; var o = 0f; var g: Float? = null; for (a in v) for (q in c) if (abs(q - a) < bd) { bd = abs(q - a); o = q - a; g = q }; return o to g }
        val (dx, a) = best(xs, listOf((l + r) / 2, l, r)); val (dy, e) = best(ys, listOf((t + b) / 2, t, b)); if ((a != null && a != gx) || (e != null && e != gy)) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); gx = a; gy = e; return PointF(dx, dy)
    }

    // ---- dönüşüm ----
    private var tq: FloatArray? = null; private var t0: FloatArray? = null; private var tInit: FloatArray? = null; private var handle = -1; private var ta = 0f; private var td = 0f; private var tcx = 0f; private var tcy = 0f; private var tmx = 0f; private var tmy = 0f
    fun startTransform(s: String) { tq = s.split(",").mapNotNull { it.toFloatOrNull() }.takeIf { it.size == 8 }?.toFloatArray(); tInit = tq?.copyOf(); vm.ask("guides") { gl = it.split(",").mapNotNull { v -> v.toFloatOrNull() }.toFloatArray() }; invalidate() }
    fun resetTransform() { tInit?.let { tq = it.copyOf(); send() } }
    fun quadOp(f: (FloatArray, Float, Float) -> Unit) { val q = tq ?: return; f(q, (q[0] + q[2] + q[4] + q[6]) / 4, (q[1] + q[3] + q[5] + q[7]) / 4); send() }
    private fun send() { shown = null; vm.live("t", "tset q=" + tq!!.joinToString(",")); invalidate() }
    private var tMoved = false
    /** Sürükleme sırasında: katman görüntüsü GPU'da dönüşür; motor yalnızca parmak kalkınca çalışır. */
    private fun sendDrag() { tMoved = true; val s = cur; val a = t0; if (s != null && a != null) { s.h.setPolyToPoly(a, 0, tq!!, 0, 4); shown = s } else if (grabFail) vm.live("t", "tset q=" + tq!!.joinToString(",")); invalidate() }
    private fun endDrag() { if (!tMoved) return; tMoved = false; settle("tset q=" + tq!!.joinToString(",")) }
    private fun rotKnob(s: FloatArray): PointF { val x = (s[0] + s[2]) / 2; val y = (s[1] + s[3]) / 2; val cx = (s[0] + s[2] + s[4] + s[6]) / 4; val cy = (s[1] + s[3] + s[5] + s[7]) / 4; val l = hypot(x - cx, y - cy).coerceAtLeast(1f); return PointF(x + (x - cx) / l * 34 * d, y + (y - cy) / l * 34 * d) }
    private fun hitHandle(x: Float, y: Float): Int { val s = map(tq ?: return -1); val r = rotKnob(s); if (hypot(x - r.x, y - r.y) < 26 * d) return 20; for (i in 0..3) if (hypot(x - s[i * 2], y - s[i * 2 + 1]) < 26 * d) return i; if (!vm.freeTransform) for (i in 0..3) { val j = (i + 1) % 4; if (hypot(x - (s[i * 2] + s[j * 2]) / 2, y - (s[i * 2 + 1] + s[j * 2 + 1]) / 2) < 22 * d) return 10 + i }; return 30 }
    private fun dragTransform(x: Float, y: Float) {
        val o = t0 ?: return; val q = o.copyOf(); val p = toDoc(x, y); val s = toDoc(sx0, sy0); val dx = p.x - s.x; val dy = p.y - s.y; val cx = (o[0] + o[2] + o[4] + o[6]) / 4; val cy = (o[1] + o[3] + o[5] + o[7]) / 4
        when {
            handle == 30 -> { for (i in 0..3) { q[i * 2] += dx; q[i * 2 + 1] += dy }; val f = snap(minOf(q[0], q[2], min(q[4], q[6])), minOf(q[1], q[3], min(q[5], q[7])), maxOf(q[0], q[2], max(q[4], q[6])), maxOf(q[1], q[3], max(q[5], q[7]))); for (i in 0..3) { q[i * 2] += f.x; q[i * 2 + 1] += f.y } }
            handle == 20 -> { var a = atan2(p.y - cy, p.x - cx) - atan2(s.y - cy, s.x - cx); val base = atan2(o[3] - o[1], o[2] - o[0]); val tot = Math.toDegrees((base + a).toDouble()); val near = (tot / 45).roundToInt() * 45.0; if (abs(tot - near) < 3) a = (Math.toRadians(near) - base).toFloat(); rot(q, cx, cy, a) }
            handle in 0..3 && vm.freeTransform -> { q[handle * 2] += dx; q[handle * 2 + 1] += dy }
            handle in 0..3 -> { val h = (handle + 2) % 4; val ax = o[h * 2]; val ay = o[h * 2 + 1]; val vx = o[handle * 2] - ax; val vy = o[handle * 2 + 1] - ay; val k = (((p.x - ax) * vx + (p.y - ay) * vy) / (vx * vx + vy * vy).coerceAtLeast(1e-3f)).let { if (abs(it) < .01f) .01f else it }; for (i in 0..3) { q[i * 2] = ax + (o[i * 2] - ax) * k; q[i * 2 + 1] = ay + (o[i * 2 + 1] - ay) * k } }
            else -> { val i = handle - 10; val j = (i + 1) % 4; val a = (i + 2) % 4; val b = (i + 3) % 4; val nx = (o[i * 2] + o[j * 2] - o[a * 2] - o[b * 2]) / 2; val ny = (o[i * 2 + 1] + o[j * 2 + 1] - o[a * 2 + 1] - o[b * 2 + 1]) / 2; val l2 = (nx * nx + ny * ny).coerceAtLeast(1e-3f); val k = (dx * nx + dy * ny) / l2; for (z in intArrayOf(i, j)) { q[z * 2] += nx * k; q[z * 2 + 1] += ny * k } }
        }
        tq = q; sendDrag()
    }
    private fun rot(q: FloatArray, cx: Float, cy: Float, a: Float) { val c = cos(a); val s = sin(a); for (i in 0..3) { val X = q[i * 2] - cx; val Y = q[i * 2 + 1] - cy; q[i * 2] = cx + X * c - Y * s; q[i * 2 + 1] = cy + X * s + Y * c } }

    // ---- kırpma ----
    private var crop: RectF? = null; private var crop0: RectF? = null; private var pcrop: FloatArray? = null
    private fun defP() = floatArrayOf(docW * .1f, docH * .1f, docW * .9f, docH * .1f, docW * .9f, docH * .9f, docW * .1f, docH * .9f)
    fun cropRect(): RectF = crop ?: RectF(0f, 0f, docW.toFloat(), docH.toFloat()).also { crop = it }
    fun setAspect(a: Float?) { vm.cropAspect = a; if (a != null) { val w = min(docW.toFloat(), docH * a); val h = w / a; crop = RectF((docW - w) / 2, (docH - h) / 2, (docW + w) / 2, (docH + h) / 2) }; invalidate() }
    fun applyCrop() { if (vm.tool == Tool.PCROP) { val q = pcrop ?: return; vm.run("pcrop q=" + q.joinToString(","), text = "Kırpılıyor") { fit() }; pcrop = null } else { val r = cropRect(); val a = vm.cropAngle; vm.run("crop x=${r.left.roundToInt()} y=${r.top.roundToInt()} w=${r.width().roundToInt()} h=${r.height().roundToInt()} angle=$a", text = "Kırpılıyor") { crop = null; vm.cropAngle = 0f; fit() } } }
    private fun cropQuad(): FloatArray { val r = cropRect(); val q = floatArrayOf(r.left, r.top, r.right, r.top, r.right, r.bottom, r.left, r.bottom); rot(q, r.centerX(), r.centerY(), Math.toRadians(vm.cropAngle.toDouble()).toFloat()); return q }
    private fun drawCrop(c: Canvas) { val s = map(cropQuad()); val p = path(s); c.save(); c.clipOutPath(p); c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), shade); c.restore(); val th = Paint(line).apply { alpha = 110; strokeWidth = d }; for (k in 1..2) { val t = k / 3f; fun L(a: Int, b: Int) = PointF(s[a * 2] + (s[b * 2] - s[a * 2]) * t, s[a * 2 + 1] + (s[b * 2 + 1] - s[a * 2 + 1]) * t)
val a = L(0, 1); val b = L(3, 2); c.drawLine(a.x, a.y, b.x, b.y, th); val e = L(0, 3); val f = L(1, 2); c.drawLine(e.x, e.y, f.x, f.y, th) }; poly(c, s, line, dark, true); for (i in 0..3) { knob(c, s[i * 2], s[i * 2 + 1], 8f); val j = (i + 1) % 4; knob(c, (s[i * 2] + s[j * 2]) / 2, (s[i * 2 + 1] + s[j * 2 + 1]) / 2, 5f) } }
    private fun dragCrop(x: Float, y: Float) {
        val o = crop0 ?: return; val p = toDoc(x, y); val s = toDoc(sx0, sy0); val a = -Math.toRadians(vm.cropAngle.toDouble()); val X = p.x - s.x; val Y = p.y - s.y; val dx = (X * cos(a) - Y * sin(a)).toFloat(); val dy = (X * sin(a) + Y * cos(a)).toFloat(); val r = RectF(o); val mn = 8f
        if (handle == 30) r.offset(X, Y) else { val L = handle == 0 || handle == 3 || handle == 13; val R = handle == 1 || handle == 2 || handle == 11; val T = handle == 0 || handle == 1 || handle == 10; val B = handle == 2 || handle == 3 || handle == 12
            if (L) r.left = min(o.left + dx, o.right - mn); if (R) r.right = max(o.right + dx, o.left + mn); if (T) r.top = min(o.top + dy, o.bottom - mn); if (B) r.bottom = max(o.bottom + dy, o.top + mn)
            vm.cropAspect?.let { k -> if (handle < 10) { val w = r.width(); val h = w / k; if (T) r.top = r.bottom - h else r.bottom = r.top + h } else if (handle == 11 || handle == 13) { val h = r.width() / k; r.top = o.centerY() - h / 2; r.bottom = r.top + h } else { val w = r.height() * k; r.left = o.centerX() - w / 2; r.right = r.left + w } } }
        if (vm.cropAngle == 0f) { if (handle == 30) r.offset(max(0f, -r.left) + min(0f, docW - r.right), max(0f, -r.top) + min(0f, docH - r.bottom)) else if (vm.cropAspect == null) { val e = 6 * d / scale(); if (abs(r.left) < e) r.left = 0f; if (abs(r.top) < e) r.top = 0f; if (abs(r.right - docW) < e) r.right = docW.toFloat(); if (abs(r.bottom - docH) < e) r.bottom = docH.toFloat() } }
        crop = r; invalidate()
    }

    // ---- dokunma ----
    private var down = false; private var moved = false; private var strokeOn = false; private var sx0 = 0f; private var sy0 = 0f; private var sx = 0f; private var sy = 0f; private var tDown = 0L; private var multi = false; private var maxP = 0; private var multiMove = false
    private var p1x = 0f; private var p1y = 0f; private var p2x = 0f; private var p2y = 0f; private val pts = ArrayList<Float>(); private val buf = ArrayList<Float>(); private var mdx = 0; private var mdy = 0; private var mb: FloatArray? = null; private var srcPt: PointF? = null; private var cloneOff: PointF? = null; private var lastTap = 0L; private var pend: Runnable? = null; private var stylusEraser = false; private var longP: Runnable? = null
    private fun toDoc(x: Float, y: Float): PointF { m.invert(inv); val p = floatArrayOf(x, y); inv.mapPoints(p); return PointF(p[0], p[1]) }
    private fun selRect(): RectF { val a = toDoc(sx0, sy0); val b = toDoc(sx, sy); return RectF(min(a.x, b.x), min(a.y, b.y), max(a.x, b.x), max(a.y, b.y)) }
    fun toolChanged() { pts.clear(); quad = null; gx = null; gy = null; srcPt = null; cloneOff = null; if (vm.tool == Tool.CROP) crop = null; if (vm.tool == Tool.PCROP) pcrop = null; if (vm.tool == Tool.MOVE) loadQuad(); changed() }
    fun polyDone() { if (pts.size >= 6) selLasso(); pts.clear(); invalidate() }
    private fun selLasso() = vm.run("sel type=lasso op=${vm.selOp} feather=${vm.selFeather} p=" + pts.joinToString(",") { "%.1f".format(java.util.Locale.ROOT, it) })

    private fun add(e: MotionEvent, i: Int) { fun pr(p: Float) = if (e.getToolType(i) == MotionEvent.TOOL_TYPE_STYLUS) p.coerceIn(.05f, 1f) else 1f
for (h in 0 until e.historySize) { val q = toDoc(e.getHistoricalX(i, h), e.getHistoricalY(i, h)); buf.add(q.x); buf.add(q.y); buf.add(pr(e.getHistoricalPressure(i, h))) }; val q = toDoc(e.getX(i), e.getY(i)); buf.add(q.x); buf.add(q.y); buf.add(pr(e.getPressure(i))) }
    private fun flush() { if (buf.isEmpty()) return; val a = buf.toFloatArray(); buf.clear(); vm.strokeAdd(a, a.size / 3) }
    private fun startStroke(): Boolean {
        val t = vm.tool; if (t == Tool.CLONE || t == Tool.HEAL) { val s = srcPt; if (s == null) { vm.toast = "Önce kaynağı seçin: kopyalanacak yere uzun basın."; return false }; if (cloneOff == null) { val p = toDoc(sx0, sy0); cloneOff = PointF(p.x - s.x, p.y - s.y) } }
        val c = vm.strokeCmd(t, cloneOff?.x?.roundToInt() ?: 0, cloneOff?.y?.roundToInt() ?: 0, stylusEraser) ?: return false; vm.fast(c); strokeOn = true; return true
    }
    private fun endStroke(cancel: Boolean) { flush(); strokeOn = false; if (vm.tool == Tool.HEAL || vm.tool == Tool.CLONE) { if (cancel) cloneOff = null }; vm.run("send cancel=${if (cancel) 1 else 0}", text = if (vm.tool == Tool.SPOT) "Siliniyor" else null) { if (it != "ok" && vm.tool == Tool.SPOT && !cancel) vm.toast = "Çevrede yeterli doku yok; daha küçük bir alan boyayın" } }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (docW == 0 || vm.busy != null && !down && e.actionMasked == MotionEvent.ACTION_DOWN) return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { requestUnbufferedDispatch(e); down = true; moved = false; multi = false; multiMove = false; maxP = 1; tDown = e.eventTime; sx0 = e.x; sy0 = e.y; sx = e.x; sy = e.y; stylusEraser = e.getToolType(0) == MotionEvent.TOOL_TYPE_ERASER; begin(e) }
            MotionEvent.ACTION_POINTER_DOWN -> { maxP = max(maxP, e.pointerCount); if (!multi) { multi = true; longP?.let(::removeCallbacks); cancelOne(e) }; if (e.pointerCount >= 2) { p1x = e.getX(0); p1y = e.getY(0); p2x = e.getX(1); p2y = e.getY(1); if (vm.tool == Tool.TRANSFORM && tq != null) { t0 = tq!!.copyOf(); grab(); val a = toDoc(p1x, p1y); val b = toDoc(p2x, p2y); ta = atan2(b.y - a.y, b.x - a.x); td = hypot(b.x - a.x, b.y - a.y); tmx = (a.x + b.x) / 2; tmy = (a.y + b.y) / 2 } } }
            MotionEvent.ACTION_MOVE -> if (multi) { if (e.pointerCount >= 2) pinch(e) } else { sx = e.x; sy = e.y; if (hypot(sx - sx0, sy - sy0) > 6 * d) { if (!moved) { longP?.let(::removeCallbacks); if (vm.tool == Tool.MOVE || vm.tool == Tool.TRANSFORM && handle == 30) { sx0 = sx; sy0 = sy } }; moved = true }; moveOne(e) }
            MotionEvent.ACTION_POINTER_UP -> if (e.pointerCount == 3 || e.pointerCount == 2) { val k = e.actionIndex; val r = (0 until e.pointerCount).filter { it != k }; if (r.size >= 2) { p1x = e.getX(r[0]); p1y = e.getY(r[0]); p2x = e.getX(r[1]); p2y = e.getY(r[1]) } }
            MotionEvent.ACTION_UP -> { longP?.let(::removeCallbacks); down = false; if (multi) { if (!multiMove && e.eventTime - tDown < 320) { if (maxP == 2) vm.undo() else if (maxP == 3) vm.redo() } else { if (vm.tool == Tool.TRANSFORM) endDrag(); if (vm.tool == Tool.WARP) warpGrab(); changed() } } else { sx = e.x; sy = e.y; endOne(e) }; gx = null; gy = null; invalidate(); if (vm.tool == Tool.MOVE) postDelayed({ loadQuad() }, 30) }
            MotionEvent.ACTION_CANCEL -> { longP?.let(::removeCallbacks); down = false; if (!multi) cancelOne(e); invalidate() }
        }
        return true
    }
    private fun pinch(e: MotionEvent) {
        val a1 = e.getX(0); val b1 = e.getY(0); val a2 = e.getX(1); val b2 = e.getY(1); if (!multiMove && hypot(a1 - p1x, b1 - p1y) < 10 * d && hypot(a2 - p2x, b2 - p2y) < 10 * d) return
        if (!multiMove) { multiMove = true; if (vm.tool != Tool.TRANSFORM) { p1x = a1; p1y = b1; p2x = a2; p2y = b2; return } }
        if (vm.tool == Tool.TRANSFORM && t0 != null) { val a = toDoc(a1, b1); val b = toDoc(a2, b2); val k = hypot(b.x - a.x, b.y - a.y) / td.coerceAtLeast(1f); val r = atan2(b.y - a.y, b.x - a.x) - ta; val nx = (a.x + b.x) / 2; val ny = (a.y + b.y) / 2; val q = t0!!.copyOf(); for (i in 0..3) { q[i * 2] = tmx + (q[i * 2] - tmx) * k; q[i * 2 + 1] = tmy + (q[i * 2 + 1] - tmy) * k }; rot(q, tmx, tmy, r); for (i in 0..3) { q[i * 2] += nx - tmx; q[i * 2 + 1] += ny - tmy }; tq = q; sendDrag(); return }
        val s = hypot(a2 - a1, b2 - b1) / hypot(p2x - p1x, p2y - p1y).coerceAtLeast(1f); val cur = scale(); val z = (cur * s).coerceIn(.02f, 60f) / cur; var r = Math.toDegrees((atan2(b2 - b1, a2 - a1) - atan2(p2y - p1y, p2x - p1x)).toDouble()).toFloat(); if (r > 180) r -= 360; if (r < -180) r += 360
        val v = FloatArray(9); m.getValues(v); val ang = Math.toDegrees(atan2(v[Matrix.MSKEW_Y], v[Matrix.MSCALE_X]).toDouble()).toFloat(); rotAcc += r; if (abs(ang) < .01f && abs(rotAcc) < 9) r = 0f else { rotAcc = 0f; if (abs(ang + r) < 3f) r = -ang }
        fitted = false; val mx = (p1x + p2x) / 2; val my = (p1y + p2y) / 2; m.postTranslate((a1 + a2) / 2 - mx, (b1 + b2) / 2 - my); m.postScale(z, z, (a1 + a2) / 2, (b1 + b2) / 2); m.postRotate(r, (a1 + a2) / 2, (b1 + b2) / 2); p1x = a1; p1y = b1; p2x = a2; p2y = b2; changed()
    }
    private var rotAcc = 0f

    private fun begin(e: MotionEvent) {
        val p = toDoc(e.x, e.y); val t = vm.tool; buf.clear()
        when {
            t == Tool.CLONE || t == Tool.HEAL -> { add(e, 0); longP = Runnable { if (!moved && !strokeOn) { srcPt = p; cloneOff = null; buf.clear(); performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); vm.toast = "Kaynak seçildi; şimdi hedefi boyayın"; moved = true; down = false; invalidate() } }.also { postDelayed(it, 420) } }
            t.stroke -> add(e, 0)
            t == Tool.S_LASSO || t == Tool.S_QUICK -> { pts.clear(); pts.add(p.x); pts.add(p.y) }
            t == Tool.MOVE -> { mdx = 0; mdy = 0; mvOn = false; if (vm.doc.cur?.let { !it.lock && !it.isAdj } == true) grab() else { grabId++; cur = null; grabFail = true }; mb = quad?.let { q -> floatArrayOf(min(min(q[0], q[2]), min(q[4], q[6])), min(min(q[1], q[3]), min(q[5], q[7])), max(max(q[0], q[2]), max(q[4], q[6])), max(max(q[1], q[3]), max(q[5], q[7]))) }; vm.ask("guides") { gl = it.split(",").mapNotNull { v -> v.toFloatOrNull() }.toFloatArray() } }
            t == Tool.TRANSFORM -> { handle = hitHandle(e.x, e.y); t0 = tq?.copyOf(); tMoved = false; if (tq != null) grab() }
            t == Tool.S_PEN -> { penDown(e.x, e.y); invalidate() }
            t == Tool.WARP -> wp?.let { p -> val s = map(p); wi = (0..15).minByOrNull { hypot(e.x - s[it * 2], e.y - s[it * 2 + 1]) }!!; if (hypot(e.x - s[wi * 2], e.y - s[wi * 2 + 1]) > 44 * d) wi = -1; w0 = p.copyOf() }
            t == Tool.CROP -> { val s = map(cropQuad()); handle = 30; for (i in 0..3) { val j = (i + 1) % 4; if (hypot(e.x - (s[i * 2] + s[j * 2]) / 2, e.y - (s[i * 2 + 1] + s[j * 2 + 1]) / 2) < 30 * d) handle = 10 + i }; for (i in 0..3) if (hypot(e.x - s[i * 2], e.y - s[i * 2 + 1]) < 32 * d) handle = i; crop0 = RectF(cropRect()) }
            t == Tool.PCROP -> { val s = map(pcrop ?: defP().also { pcrop = it }); handle = (0..3).minByOrNull { hypot(e.x - s[it * 2], e.y - s[it * 2 + 1]) }!!; t0 = pcrop!!.copyOf() }
            t == Tool.PICKER -> pickAt(p)
        }
    }
    private fun pickAt(p: PointF) { vm.ask("pick x=${p.x.toInt()} y=${p.y.toInt()} n=${if (scale() < 1) 3 else 1}") { if (it.length == 7) { vm.fg = it.drop(1); invalidate() } } }
    private fun moveOne(e: MotionEvent) {
        val p = toDoc(e.x, e.y); val t = vm.tool
        when {
            t.stroke -> { if (!down) return; add(e, 0); if (!strokeOn && (moved || e.eventTime - tDown > 90) && !((t == Tool.CLONE || t == Tool.HEAL) && !moved)) { if (!startStroke()) { down = false; buf.clear(); return } }; if (strokeOn) flush(); invalidate() }
            t == Tool.S_LASSO || t == Tool.S_QUICK -> { val n = pts.size; val th = if (t == Tool.S_QUICK) vm.brush().size / 5 else 1.5f / scale(); if (n < 2 || hypot(p.x - pts[n - 2], p.y - pts[n - 1]) > th) { pts.add(p.x); pts.add(p.y) }; invalidate() }
            t == Tool.HAND -> { fitted = false; m.postTranslate(e.x - hx(), e.y - hy()); lastHx = e.x; lastHy = e.y; changed() }
            t == Tool.MOVE && moved -> { val l = vm.doc.cur ?: return; if (l.lock || l.isAdj && !l.mask) { vm.toast = if (l.lock) "Katman kilitli" else "Ayar katmanı taşınmaz; taşınacak görüntüye dokunun"; down = false; moved = false; return }
                val s = toDoc(sx0, sy0); var dx = p.x - s.x; var dy = p.y - s.y; mb?.let { b -> val f = snap(b[0] + dx, b[1] + dy, b[2] + dx, b[3] + dy); dx += f.x; dy += f.y }; val ix = dx.roundToInt(); val iy = dy.roundToInt()
                if (ix != mdx || iy != mdy) { if (grabFail) { if (!mvOn) { vm.fast("snap label=${com.mhmmtbg.picview.engine.enc("Taşı")}"); vm.moveBy(ix, iy) } else vm.moveBy(ix - mdx, iy - mdy) }; mvOn = true; quad?.let { for (i in 0..3) { it[i * 2] += ix - mdx; it[i * 2 + 1] += iy - mdy } }; mdx = ix; mdy = iy }
                cur?.let { it.h.setTranslate(mdx.toFloat(), mdy.toFloat()); shown = it }; invalidate() }
            t == Tool.S_PEN -> if (moved) penMove(e.x, e.y)
            t == Tool.WARP -> { val a = w0; if (a != null && moved) { val s = toDoc(sx0, sy0); wp = a.copyOf().also { for (i in 0..15) if (wi < 0 || i == wi) { it[i * 2] += p.x - s.x; it[i * 2 + 1] += p.y - s.y } }; invalidate() } }
            t == Tool.TRANSFORM && moved -> dragTransform(e.x, e.y)
            t == Tool.CROP && moved -> dragCrop(e.x, e.y)
            t == Tool.PCROP -> { val s = toDoc(sx0, sy0); pcrop = t0!!.copyOf().also { it[handle * 2] = (it[handle * 2] + p.x - s.x).coerceIn(0f, docW.toFloat()); it[handle * 2 + 1] = (it[handle * 2 + 1] + p.y - s.y).coerceIn(0f, docH.toFloat()) }; invalidate() }
            t == Tool.PICKER -> { pickAt(p); invalidate() }
            t == Tool.LIQUIFY -> { if (!lqOn) { lqOn = true; lx = toDoc(sx0, sy0).x; ly = toDoc(sx0, sy0).y; if (vm.lqMode != "push") post(lqTick) }; if (vm.lqMode == "push") { if (hypot(p.x - lx, p.y - ly) > 1.5f / scale()) { lqSend(p.x, p.y, p.x - lx, p.y - ly); lx = p.x; ly = p.y } } else { lx = p.x; ly = p.y }; invalidate() }
            else -> invalidate()
        }
    }
    private var lastHx = 0f; private var lastHy = 0f; private var mvOn = false; private fun hx() = if (lastHx == 0f) sx0 else lastHx
private fun hy() = if (lastHy == 0f) sy0 else lastHy
    private var lqOn = false; private var lx = 0f; private var ly = 0f; private val lqTick = object : Runnable { override fun run() { if (lqOn && down) { lqSend(lx, ly, 0f, 0f); postDelayed(this, 24) } } }
    private fun lqSend(x: Float, y: Float, dx: Float, dy: Float) = vm.fast("lq t=${vm.lqMode} x=$x y=$y dx=$dx dy=$dy size=${vm.lqSize} st=${vm.lqStr / 100}")
    private fun cancelOne(e: MotionEvent) { pend?.let(::removeCallbacks); if (strokeOn) endStroke(e.eventTime - tDown < 300); buf.clear(); endMove(); if (vm.tool == Tool.TRANSFORM) endDrag(); lqOn = false; lastHx = 0f; lastHy = 0f; if (vm.tool != Tool.S_POLY) pts.clear() }

    private fun endMove() { if (!mvOn) return; mvOn = false; if (grabFail) vm.run("state") else settle("snap label=${com.mhmmtbg.picview.engine.enc("Taşı")}", "move dx=$mdx dy=$mdy") }
    private fun endOne(e: MotionEvent) {
        val p = toDoc(e.x, e.y); val t = vm.tool; val ox = "op=${vm.selOp} feather=${vm.selFeather}"; lastHx = 0f; lastHy = 0f
        when {
            t.stroke -> { if (strokeOn) { add(e, 0); endStroke(false) } else if (buf.isNotEmpty()) { val had = moved; if (!had && (t == Tool.CLONE || t == Tool.HEAL) && srcPt == null) vm.toast = "Önce kaynağı seçin: kopyalanacak yere uzun basın." else if (startStroke()) endStroke(false); buf.clear() } }
            t == Tool.S_RECT || t == Tool.S_ELL -> if (moved) { val r = selRect(); vm.run("sel type=${if (t == Tool.S_RECT) "rect" else "ellipse"} $ox x=${r.left.roundToInt()} y=${r.top.roundToInt()} w=${r.width().roundToInt()} h=${r.height().roundToInt()}") } else if (vm.selOp == "new" && vm.doc.sel) vm.run("sel type=none")
            t == Tool.S_LASSO -> { if (pts.size >= 6) selLasso() else if (vm.selOp == "new" && vm.doc.sel) vm.run("sel type=none"); pts.clear() }
            t == Tool.S_POLY -> if (!moved || true) { if (pts.size >= 6 && map(floatArrayOf(pts[0], pts[1])).let { hypot(it[0] - e.x, it[1] - e.y) < 24 * d }) polyDone() else { pts.add(p.x); pts.add(p.y); performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) } }
            t == Tool.S_WAND -> vm.run("sel type=wand $ox x=${p.x.toInt()} y=${p.y.toInt()} tol=${vm.tol.toInt()} cont=${if (vm.contiguous) 1 else 0} all=${if (vm.sampleAll) 1 else 0}")
            t == Tool.S_QUICK -> { vm.run("sel type=quick op=${if (vm.selOp == "new") (if (vm.doc.sel) "add" else "new") else vm.selOp} feather=${vm.selFeather} r=${vm.brush().size} tol=${vm.tol.toInt()} p=" + pts.joinToString(",") { it.roundToInt().toString() }, text = "Seçiliyor"); pts.clear() }
            t == Tool.MOVE -> if (moved) endMove() else tapMove(p, e.eventTime)
            t == Tool.TRANSFORM -> endDrag()
            t == Tool.S_PEN -> penUp()
            t == Tool.BUCKET -> { val tg = if (vm.editMask) 1 else 0; vm.useColor(vm.fg); vm.run("bucket x=${p.x.toInt()} y=${p.y.toInt()} tol=${vm.tol.toInt()} cont=${if (vm.contiguous) 1 else 0} all=${if (vm.sampleAll) 1 else 0} op=${vm.fillOp} color=${vm.fg} target=$tg") { if (it != "ok") vm.toast = "Boyanabilir bir katman seçin" } }
            t == Tool.GRADIENT -> if (moved) { val a = toDoc(sx0, sy0); val st = vm.gradStops.ifEmpty { "0:#${vm.fg},1:#${vm.bgc}" }; vm.run("grad type=${vm.gradType} x0=${a.x} y0=${a.y} x1=${p.x} y1=${p.y} trans=${if (vm.gradTrans) 1 else 0} rev=${if (vm.gradRev) 1 else 0} op=${vm.fillOp} target=${if (vm.editMask) 1 else 0} stops=${com.mhmmtbg.picview.engine.enc(st)}") { if (it != "ok") vm.toast = "Boyanabilir bir katman seçin" } }
            t == Tool.PICKER -> vm.ask("pick x=${p.x.toInt()} y=${p.y.toInt()} n=${if (scale() < 1) 3 else 1}") { if (it.length == 7) vm.fg = it.drop(1); vm.pickerDone() }
            t == Tool.LIQUIFY -> { if (!lqOn && vm.lqMode != "push") repeat(6) { lqSend(p.x, p.y, 0f, 0f) }; lqOn = false }
            t == Tool.HAND -> if (!moved) { if (e.eventTime - lastTap < 320) fit(); lastTap = e.eventTime }
        }
        moved = false
    }
    private fun tapMove(p: PointF, time: Long) {
        val dbl = time - lastTap < 320; lastTap = time
        vm.ask("hit x=${p.x.toInt()} y=${p.y.toInt()}") { s -> val id = s.toIntOrNull() ?: 0; if (id == 0) { if (dbl) fit(); return@ask }; val l = vm.doc.get(id) ?: return@ask; if (dbl && (l.isText || l.isShape)) vm.editSmart(l) else if (dbl) fit() else if (vm.autoSelect && id != vm.doc.active) vm.activate(id) }
    }
}
