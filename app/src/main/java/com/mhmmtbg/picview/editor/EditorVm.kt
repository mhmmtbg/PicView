package com.mhmmtbg.picview.editor

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import com.mhmmtbg.picview.App
import com.mhmmtbg.picview.data.Img
import com.mhmmtbg.picview.data.Project
import com.mhmmtbg.picview.engine.Eng
import com.mhmmtbg.picview.engine.enc
import kotlinx.coroutines.*
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** Düzenleyici durumu. Motor çağrılarının tümü tek iş parçacığında, sırayla çalışır. */
class EditorVm(a: Application) : AndroidViewModel(a) {
    private val app = a as App; val store get() = app.store; val prefs get() = app.prefs
    private val eng by lazy { Eng() }
    private val pool = Executors.newSingleThreadExecutor { Thread(null, it, "motor", 16L shl 20) }; private val disp = pool.asCoroutineDispatcher()
    val render = Renderer(a.assets, store.fonts)

    var project by mutableStateOf<Project?>(null); private set
    var doc by mutableStateOf(DocS()); private set
    var tool by mutableStateOf(Tool.MOVE); private set
    var panel by mutableStateOf<Panel?>(null); private set
    var busy by mutableStateOf<String?>(null)
    var toast by mutableStateOf<String?>(null)
    var fg by mutableStateOf("FF3B30"); var bgc by mutableStateOf("FFFFFF")
    var recent by mutableStateOf(prefs.colors.split(",").filter { it.length == 6 })
    val brushes = mutableStateMapOf<Tool, BrushCfg>(); fun brush(t: Tool = tool) = brushes[t] ?: defBrush(t)
    var editMask by mutableStateOf(false); private set
    var compare by mutableStateOf(false); private set
    var selOp by mutableStateOf("new"); var selFeather by mutableFloatStateOf(0f); var tol by mutableFloatStateOf(32f); var contiguous by mutableStateOf(true); var sampleAll by mutableStateOf(true)
    var gradType by mutableIntStateOf(0); var gradStops by mutableStateOf(""); var gradTrans by mutableStateOf(false); var gradRev by mutableStateOf(false); var fillOp by mutableFloatStateOf(100f)
    var lqMode by mutableStateOf("push"); var lqSize by mutableFloatStateOf(300f); var lqStr by mutableFloatStateOf(60f)
    var filterCat by mutableIntStateOf(1)
    var fvals by mutableStateOf(emptyMap<String, String>())
    var autoSelect by mutableStateOf(true)
    var cropAspect by mutableStateOf<Float?>(null); var cropAngle by mutableFloatStateOf(0f)
    var freeTransform by mutableStateOf(false)
    val thumbs = mutableStateMapOf<Int, Bitmap>(); val maskThumbs = mutableStateMapOf<Int, Bitmap>()
    var recording by mutableStateOf<List<String>?>(null); private set
    /** Son kayıttan beri değişiklik var mı */
    @Volatile var changed = false; private set
    var sizeHint by mutableFloatStateOf(0f); private set
    fun hint(v: Float) { sizeHint = v; canvas?.invalidate() }
    var styleClip by mutableStateOf("")
    private var prevTool: Tool? = null
    var presets by mutableStateOf(prefs.brushes.lines().mapNotNull { l -> val i = l.lastIndexOf('|'); if (i < 0) null else unpackBrush(l.substring(i + 1))?.let { l.substring(0, i) to it } })
    fun storePresets(l: List<Pair<String, BrushCfg>>) { presets = l; prefs.brushes = l.joinToString("\n") { it.first.replace("\n", " ") + "|" + it.second.pack() } }
    /** Tuval görünümü; motor çizimini ister. */
    var canvas: CanvasView? = null

    init { val am = a.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager; val mi = ActivityManager.MemoryInfo().also(am::getMemoryInfo); val mb = (mi.totalMem / 1048576 / 7).toInt().coerceIn(250, 1600); pool.execute { eng.x("mem mb=$mb") } }

    // ---- motor kuyruğu ----
    private val live = ConcurrentHashMap<String, String>(); private val drawing = AtomicBoolean(false)
    private fun refresh() { val d = DocS.parse(eng.x("state")); val open = panel == Panel.Layers; if (open) loadThumbs(d); viewModelScope.launch { apply(d) } }
    private fun apply(d: DocS) { doc = d; if (editMask && d.cur?.mask != true) setMaskEdit(false); canvas?.docChanged(d) }
    fun redraw() { if (drawing.compareAndSet(false, true)) pool.execute { drawing.set(false); canvas?.renderOn(eng) } }
    /** Komutları sırayla çalıştırır; sonunda durum ve görüntü yenilenir. */
    fun run(vararg c: String, text: String? = null, then: ((String) -> Unit)? = null) {
        val j = text?.let { t -> viewModelScope.launch { delay(220); busy = t } }
        record(c); if (c.any { it != "state" }) changed = true
        viewModelScope.launch {
            val r = withContext(disp) { var o = "ok"; for (x in c) { o = eng.x(x); if (o == "err bellek") break }; refresh(); o }
            j?.cancel(); busy = null; if (r == "err bellek") toast = "Bellek yetmedi. Geçmişi temizleyin veya görüntüyü küçültün."; then?.invoke(r); redraw()
        }
    }
    fun ask(c: String, then: (String) -> Unit) { viewModelScope.launch { then(withContext(disp) { eng.x(c) }) } }
    /** Kaydırıcılar için: aynı anahtarda yalnızca son komut işlenir. */
    fun live(key: String, c: String, state: Boolean = false) { changed = true; if (live.put(key, c) == null) pool.execute { live.remove(key)?.let { eng.x(it); if (state) refresh() } }; redraw() }
    private var pts = ArrayList<Float>()
    fun strokeAdd(v: FloatArray, n: Int) { val first: Boolean; synchronized(pts) { first = pts.isEmpty(); for (i in 0 until n * 3) pts.add(v[i]) }; if (first) pool.execute { val a: FloatArray; synchronized(pts) { a = pts.toFloatArray(); pts.clear() }; if (a.isNotEmpty()) eng.stroke(a, a.size / 3) }; redraw() }
    // ---- gecikmesiz sürükleme ----
    /** Taşınan katman ile altı/üstü ayrı görüntüler; ekranda GPU birleştirir. h: katmana uygulanacak dönüşüm (belge). */
    class Spr(val under: Bitmap, val um: android.graphics.Matrix, val img: Bitmap, val im: android.graphics.Matrix, val over: Bitmap?, val om: android.graphics.Matrix, val mask: Bitmap?, val blend: android.graphics.BlendMode?) { val h = android.graphics.Matrix() }
    private fun blendOf(i: Int): android.graphics.BlendMode? { if (android.os.Build.VERSION.SDK_INT < 29) return null; val b = android.graphics.BlendMode.SRC_OVER; return when (i) { 0 -> b; 2 -> android.graphics.BlendMode.DARKEN; 3 -> android.graphics.BlendMode.MULTIPLY; 4 -> android.graphics.BlendMode.COLOR_BURN; 7 -> android.graphics.BlendMode.LIGHTEN; 8 -> android.graphics.BlendMode.SCREEN; 9 -> android.graphics.BlendMode.COLOR_DODGE; 10 -> android.graphics.BlendMode.PLUS; 12 -> android.graphics.BlendMode.OVERLAY; 13 -> android.graphics.BlendMode.SOFT_LIGHT; 14 -> android.graphics.BlendMode.HARD_LIGHT; 19 -> android.graphics.BlendMode.DIFFERENCE; 20 -> android.graphics.BlendMode.EXCLUSION; 23 -> android.graphics.BlendMode.HUE; 24 -> android.graphics.BlendMode.SATURATION; 25 -> android.graphics.BlendMode.COLOR; 26 -> android.graphics.BlendMode.LUMINOSITY; else -> null } }
    fun sprite(m: android.graphics.Matrix, w: Int, h: Int, bg: Int, done: (Spr?) -> Unit) { pool.execute {
        val s = runCatching {
            val inv = android.graphics.Matrix(); m.invert(inv); val r = android.graphics.RectF(0f, 0f, w.toFloat(), h.toFloat()); inv.mapRect(r)
            val v = eng.x("spr vx=${r.left.toInt()} vy=${r.top.toInt()} vw=${r.width().toInt() + 2} vh=${r.height().toInt() + 2}").split(",").mapNotNull { it.toIntOrNull() }; if (v.size < 13) return@runCatching null
            val bm = blendOf(v[12]); if (v[12] != 0 && bm == null) return@runCatching null
            fun bmp(W: Int, H: Int, k: Int) = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888).also { eng.sprite(it, k) }
            fun mt(x: Int, y: Int, L: Int) = android.graphics.Matrix().apply { setTranslate(x.toFloat(), y.toFloat()); postScale((1 shl L).toFloat(), (1 shl L).toFloat()) }
            val f = FloatArray(9); m.getValues(f); val u = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); if (!eng.under(u, floatArrayOf(f[0], f[3], f[1], f[4], f[2], f[5]), bg)) return@runCatching null
            Spr(u, m, bmp(v[3], v[4], 0), mt(v[1], v[2], v[0]), if (v[10] == 1) bmp(v[8], v[9], 1) else null, mt(v[6], v[7], v[5]), if (v[11] == 1) bmp(v[8], v[9], 2) else null, if (v[12] == 0) null else bm)
        }.getOrNull(); eng.x("sprfree"); viewModelScope.launch { done(s) } } }
    /** Komutları işler, net görüntüyü hazırlar, sonra haber verir: sürükleme görüntüsünden kalıcı görüntüye geçişte titreme olmaz. */
    fun commit(vararg c: String, done: () -> Unit) { changed = true; pool.execute { c.forEach { eng.x(it) }; refresh(); canvas?.renderOn(eng); viewModelScope.launch { done() } } }
    private var pdx = 0; private var pdy = 0; private val mvLock = Any()
    fun moveBy(dx: Int, dy: Int) { val first: Boolean; synchronized(mvLock) { first = pdx == 0 && pdy == 0; pdx += dx; pdy += dy }; if (first) pool.execute { val x: Int; val y: Int; synchronized(mvLock) { x = pdx; y = pdy; pdx = 0; pdy = 0 }; if (x != 0 || y != 0) eng.x("move dx=$x dy=$y") }; redraw() }

    /** Etkin katman boyanamıyorsa (ayar, grup) altındaki görüntü katmanına geçer. */
    private fun pixelBelow(): LayerS? { val l = doc.layers; val i = l.indexOfFirst { it.id == doc.active }; fun ok(x: LayerS) = x.vis && !x.lock && (x.isPixel || x.isSmart && x.meta.isEmpty())
        return l.take(i + 1).lastOrNull(::ok) ?: l.lastOrNull(::ok) }
    fun withPixel(then: () -> Unit) { val c = doc.cur; if (c != null && (c.isPixel || c.isSmart)) { then(); return }; val p = pixelBelow(); if (p == null) { toast = "Önce bir görüntü katmanı ekleyin"; return }; toast = "“${p.name}” katmanına geçildi"; run("active id=${p.id}") { then() } }

    fun fast(c: String) { pool.execute { eng.x(c) }; redraw() }

    private fun loadThumbs(d: DocS) { val m = HashMap<Int, Bitmap>(); val k = HashMap<Int, Bitmap>(); for (l in d.layers) { if (l.kind == 0 || l.kind == 3) { val b = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888); if (eng.thumb(b, l.id, 0)) m[l.id] = b }; if (l.mask) { val b = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888); if (eng.thumb(b, l.id, 1)) k[l.id] = b } }; viewModelScope.launch { thumbs.keys.retainAll(m.keys); thumbs.putAll(m); maskThumbs.keys.retainAll(k.keys); maskThumbs.putAll(k) } }

    // ---- araç ve panel ----
    fun pick(t: Tool) {
        if (tool == Tool.LIQUIFY && t != Tool.LIQUIFY) run("lqend ok=0"); if (tool == Tool.TRANSFORM && t != Tool.TRANSFORM) endTransform(true, false)
        if (t == Tool.PICKER) prevTool = tool.takeIf { it == Tool.BRUSH || it == Tool.BUCKET || it == Tool.GRADIENT }
        if (tool == Tool.WARP) canvas?.warpOff()
        if ((t == Tool.TRANSFORM || t == Tool.WARP || t == Tool.LIQUIFY) && (doc.cur?.isAdj == true || doc.cur?.isGroup == true)) { panel = null; withPixel { pick(t) }; return }
        panel = null; val l = doc.cur
        if (t == Tool.WARP) { if (l?.lock == true) { toast = "Katman kilitli"; return }; tool = t; canvas?.toolChanged(); canvas?.warpStart(); return }
        if (t == Tool.TRANSFORM) { run("tbegin") { q -> if (q.startsWith("err") || q.isEmpty()) { toast = if (l?.lock == true) "Katman kilitli" else "Bu katman dönüştürülemez; bir görüntü, yazı veya şekil katmanı seçin."; tool = Tool.MOVE } else { tool = Tool.TRANSFORM; canvas?.startTransform(q) } }; return }
        if (t == Tool.LIQUIFY) { run("lqbegin") { if (it != "ok") toast = "Sıvılaştırma için bir görüntü katmanı seçin." else tool = t }; return }
        if (t == Tool.CROP) cropAngle = 0f
        tool = t; canvas?.toolChanged()
    }
    fun pickerDone() { useColor(fg); prevTool?.let { pick(it) }; prevTool = null }
    fun show(p: Panel?) { if (tool == Tool.WARP) { canvas?.warpOff(); tool = Tool.MOVE; canvas?.toolChanged() }; if (tool == Tool.TRANSFORM) endTransform(true); if (tool == Tool.LIQUIFY) { run("lqend ok=0"); tool = Tool.MOVE }; if (p is Panel.FilterEdit) fvals = emptyMap(); panel = p; if (p == Panel.Layers) pool.execute { loadThumbs(doc) } }
    fun warpFrom() { run("state") { pick(Tool.WARP) } }
    fun warpDone() { tool = Tool.MOVE; canvas?.toolChanged() }
    fun lqOff() { tool = Tool.MOVE; canvas?.toolChanged() }
    fun openStyle(id: Int) { run("snap label=${enc("Katman stili")}", "active id=$id") { panel = Panel.Style(id) } }
    fun colorPick(h: String, set: (String) -> Unit, back: Panel?) { panel = Panel.ColorP(h, set, back) }
    fun colorDone(p: Panel.ColorP) { run("state") { panel = p.back } }
    fun endTransform(ok: Boolean, reset: Boolean = true) {
        val l = doc.cur; run("tend ok=${if (ok) 1 else 0}") { if (ok && l != null && (l.isText || l.isShape)) sharpen(l) }; if (reset) { tool = Tool.MOVE; canvas?.toolChanged() }
    }
    /** Büyütülen yazı/şekli yeni ölçeğinde yeniden çizer: kenarlar hep net kalır. */
    private fun sharpen(l: LayerS) = ask("quad id=${l.id}") { q ->
        val v = q.split(",").mapNotNull { it.toFloatOrNull() }; if (v.size < 8) return@ask; val dw = hypot(v[2] - v[0], v[3] - v[1])
        viewModelScope.launch { val m = withContext(Dispatchers.Default) { if (l.isText) { val s = TextSpec.of(l.meta); val cur = render.text(s); val r = dw / cur.width; if (r in .75f..1.2f) null else s.rk to s.copy(rk = (s.rk * r).coerceIn(.2f, 12f)).let { it.rk to (render.text(it) to it.json()) } } else { val s = ShapeSpec.of(l.meta); val cur = render.shape(s); val r = dw / cur.width; if (r in .75f..1.2f) null else s.rk to s.copy(rk = (s.rk * r).coerceIn(.2f, 12f)).let { it.rk to (render.shape(it) to it.json()) } } } ?: return@launch
            src(l.id, m.second.second.first, m.second.second.second, m.first / m.second.first, null) }
    }
    private fun src(id: Int, b: Bitmap, meta: String, rs: Float, snap: String?) { viewModelScope.launch { withContext(disp) { eng.stash(b); eng.x("setsrc id=$id rs=$rs meta=${enc(meta)}" + (if (snap != null) " snap=${enc(snap)}" else "")); refresh() }; redraw() } }

    private var keepColors: Pair<String, String>? = null
    fun setMaskEdit(on: Boolean) { if (!on) keepColors?.let { fg = it.first; bgc = it.second; keepColors = null } else if (!editMask && keepColors == null) keepColors = fg to bgc; editMask = on; if (on && (!tool.stroke && tool != Tool.GRADIENT && tool != Tool.BUCKET)) { panel = null; tool = Tool.BRUSH; fg = "000000"; bgc = "FFFFFF" }; redraw() }
    fun activate(id: Int, mask: Boolean = false) { run("active id=$id") { setMaskEdit(mask) } }
    fun swapColors() { val t = fg; fg = bgc; bgc = t }
    fun useColor(h: String) { recent = (listOf(h) + recent.filter { it != h }).take(14); prefs.colors = recent.joinToString(",") }
    fun holdCompare(on: Boolean) { if (compare == on) return; compare = on; fast("cmp on=${if (on) 1 else 0}") }
    fun undo() { if (tool == Tool.S_PEN && canvas?.penUndo() == true) return; if (tool == Tool.WARP) { canvas?.warpReset(); return }; if (panel is Panel.TextP || panel is Panel.ShapeP) panel = null; if (tool == Tool.TRANSFORM) { endTransform(false); return }; if (tool == Tool.LIQUIFY) return; if (panel is Panel.AdjEdit || panel is Panel.Style || panel is Panel.FilterEdit) return; run("undo") }
    fun redo() { if (panel is Panel.TextP || panel is Panel.ShapeP) panel = null; if (tool == Tool.WARP || tool == Tool.TRANSFORM || tool == Tool.LIQUIFY || panel is Panel.AdjEdit || panel is Panel.Style || panel is Panel.FilterEdit) return; run("redo") }

    /** Fırça türü araçlar için motor komutu; katman uygun değilse nedenini söyler. */
    fun strokeCmd(t: Tool, dx: Int = 0, dy: Int = 0, eraserTip: Boolean = false): String? {
        val b = brush(t); var l = doc.cur; val target = if (t == Tool.S_BRUSH) 2 else if (editMask) 1 else 0
        if (target == 0) { if (l == null || l.isAdj || l.isGroup) { val p = pixelBelow(); if (p != null) { fast("active id=${p.id}"); toast = "“${p.name}” katmanına geçildi"; l = p } }; if (l == null) return null; if (l.isSmart && l.meta.isEmpty() && l.vis && !l.lock) { fast("raster id=${l.id}"); l = l.copy(kind = 0) }; if (l.lock) { toast = "Katman kilitli"; return null }; if (l.isAdj || l.isGroup) { toast = if (l.mask) "Bu katmanda yalnızca maske boyanabilir. Katmanlar'da maskeye dokunun." else "Boyamak için bir görüntü katmanı seçin."; return null }; if (l.isSmart) { toast = "Yazı ve şekillere boyamak için önce Katmanlar > Diğer > Pikselleştir deyin ya da yeni katman ekleyin."; return null }; if (!l.vis) { toast = "Katman gizli"; return null } }
        if (target == 1 && t.isRetouch) { toast = "Rötuş araçları maskede çalışmaz"; return null }
        val name = when (t) { Tool.ERASER -> "eraser"; Tool.S_BRUSH -> if (b.alt) "eraser" else "brush"; Tool.SPONGE -> if (b.alt) "desponge" else "sponge"; Tool.BRUSH -> if (eraserTip) "eraser" else "brush"; else -> t.name.lowercase(java.util.Locale.ROOT) }
        val c = if (t == Tool.S_BRUSH) "FFFFFF" else fg; if (t == Tool.BRUSH) useColor(fg)
        return "sbegin tool=$name target=$target size=${b.size} hard=${b.hard} op=${b.op} flow=${b.flow} spacing=${b.spacing} smooth=${b.smooth} scatter=${b.scatter} jsize=${b.jsize} angle=${b.angle} round=${b.round} strength=${b.strength} tip=${b.tip} blend=${b.blend} sym=${b.sym} range=${b.range} all=${if (b.all) 1 else 0} color=$c dx=$dx dy=$dy label=${enc(t.label)}"
    }

    // ---- ayar / filtre / stil ----
    fun newAdj(s: Spec) { val c = when (s.id) { "gradmap" -> "gradmap stops=" + Specs.gradients[3].second; else -> s.cmd(emptyMap()) }; run("adjadd name=${enc(s.name)} cmd=${enc(c)}") { id -> panel = Panel.AdjEdit(id.toIntOrNull() ?: return@run, true) } }
    fun editAdj(id: Int) { run("snap label=${enc("Ayarı düzenle")}", "active id=$id") { panel = Panel.AdjEdit(id, false) } }
    fun endAdj(ok: Boolean) { val p = panel as? Panel.AdjEdit ?: return; panel = null; if (!ok) run("drop") else ask("state") { s -> val l = DocS.parse(s).get(p.id); if (p.isNew && l != null) record(arrayOf("adjadd name=${enc(l.name)} cmd=${enc(l.adj)}")); run("active id=${p.id}") } }
    fun applyFilter(s: Spec, cmd: String) { panel = Panel.Filters; run("fapply label=${enc(s.name)} mask=${if (editMask) 1 else 0} cmd=${enc(cmd)}", text = "${s.name} uygulanıyor") { if (it != "ok") toast = "Filtre için bir görüntü katmanı seçin." } }
    fun looks(i: Int) { val (n, l) = Specs.looks[i]; val before = doc.layers.map { it.id }.toSet(); viewModelScope.launch { withContext(disp) { eng.x("snap label=${enc("Görünüm: $n")}"); val ids = l.mapIndexed { k, c -> eng.x("adjadd ns=1 name=${enc(Specs.find(c.substringBefore(' '))?.name ?: "$n ${k + 1}")} cmd=${enc(c)}") }; eng.x("group ns=1 name=${enc(n)} ids=${ids.joinToString(",")}"); refresh() }; record(l.map { "adjadd name=${enc(n)} cmd=${enc(it)}" }.toTypedArray()); redraw() }; before.size }
    suspend fun lookThumbs(): List<Bitmap> = withContext(disp) { val s = eng.size(); if (s[0] == 0) return@withContext emptyList(); val k = 150f / max(s[0], s[1]); val b = Bitmap.createBitmap(max(8, (s[0] * k).toInt()), max(8, (s[1] * k).toInt()), Bitmap.Config.ARGB_8888); eng.thumb(b, 0, 2); val e = Eng(); try { Specs.looks.map { (_, l) -> e.stash(b); e.x("openimg"); l.forEach { c -> e.x("adjadd cmd=${enc(c)}") }; Bitmap.createBitmap(b.width, b.height, Bitmap.Config.ARGB_8888).also { e.flat(it) } } } finally { e.close() } }
    suspend fun hist(below: Int): IntArray = withContext(disp) { eng.x("hist below=$below").split(',').mapNotNull { it.toIntOrNull() }.toIntArray() }

    // ---- yazı, şekil, çıkartma, resim ----
    private fun place(b: Bitmap, args: String, then: (Int) -> Unit = {}) { if (tool == Tool.TRANSFORM) endTransform(true); viewModelScope.launch { val r = withContext(disp) { eng.stash(b); eng.x("place $args").also { refresh() } }; redraw(); r.toIntOrNull()?.let(then) } }
    fun addText() { val s = TextSpec(size = (min(doc.w, doc.h) / 8f).coerceAtLeast(12f), color = if (fg == "000000") "FFFFFF" else fg); viewModelScope.launch { val b = withContext(Dispatchers.Default) { render.text(s) }; place(b, "scale=1 name=${enc("Yazı")} label=${enc("Yazı ekle")} meta=${enc(s.json())}") { panel = Panel.TextP(it) } } }
    fun addShape(k: Int) { val z = min(doc.w, doc.h) * .45f; val s = ShapeSpec(k, z, if (k == 6 || k == 7) z / 2 else z, fg, if (k == 7) fg else "", z / 30, z / 12); place(render.shape(s), "scale=1 name=${enc(ShapeSpec.names[k])} label=${enc("Şekil ekle")} meta=${enc(s.json())}") { panel = Panel.ShapeP(it) } }
    private var gen = 0
    fun setText(id: Int, s: TextSpec, old: TextSpec) { val g = ++gen; viewModelScope.launch { val b = withContext(Dispatchers.Default) { render.text(s) }; if (g != gen) return@launch; src(id, b, s.json(), old.rk / s.rk, null) } }
    fun setShape(id: Int, s: ShapeSpec) { val g = ++gen; viewModelScope.launch { val b = withContext(Dispatchers.Default) { render.shape(s) }; if (g != gen) return@launch; src(id, b, s.json(), 1f, null) } }
    fun editSmart(l: LayerS) { run("snap label=${enc(l.name + " düzenle")}", "active id=${l.id}") { panel = if (l.isText) Panel.TextP(l.id) else Panel.ShapeP(l.id) } }
    fun addEmoji(e: String) = place(render.emoji(e), "fit=0.35 name=${enc("Çıkartma $e")} label=${enc("Çıkartma ekle")}") { pick(Tool.TRANSFORM) }
    fun addSticker(f: File) { Img.file(f)?.let { b -> place(b, "fit=0.5 name=${enc("Çıkartma")} label=${enc("Çıkartma ekle")}") { pick(Tool.TRANSFORM) } } }
    fun addPhotos(l: List<Uri>) { viewModelScope.launch { busy = "Resim ekleniyor"; var last = 0; for (u in l) { val b = withContext(Dispatchers.IO) { Img.load(app, u, prefs.maxSide) }; if (b == null) { toast = "Resim açılamadı"; continue }; val n = Img.name(app, u)?.substringBeforeLast('.') ?: "Resim"; last = withContext(disp) { eng.stash(b); eng.x("place fit=0.8 name=${enc(n)} label=${enc("Resim ekle")}").toIntOrNull() ?: 0 } }; withContext(disp) { refresh() }; busy = null; redraw(); if (last > 0 && l.size == 1) pick(Tool.TRANSFORM) } }
    /** Etkin katmanı (seçim varsa seçimi) şeffaf çıkartma olarak saklar. */
    fun saveSticker() { viewModelScope.launch { val ok = withContext(disp) { val had = doc.sel; if (had && eng.x("via mode=copy") != "ok") return@withContext false; val id = DocS.parse(eng.x("state")).active; val q = eng.x("bounds id=$id").split(",").map { it.toInt() }; val r = if (q[2] > 0 && q[3] > 0) { val k = min(1f, 1400f / max(q[2], q[3])); val b = Bitmap.createBitmap(max(1, (q[2] * k).toInt()), max(1, (q[3] * k).toInt()), Bitmap.Config.ARGB_8888); eng.thumb(b, id, 3) && runCatching { File(store.stickers, "${System.currentTimeMillis()}.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }.isSuccess } else false; if (had) eng.x("drop"); refresh(); r }; toast = if (ok) "Çıkartmalarıma kaydedildi" else "Kaydedilemedi: katman boş ya da görüntü değil"; redraw() } }

    // ---- yapay zekâ: konu ayırma ----
    fun subject(mode: String) {
        viewModelScope.launch {
            busy = "Konu aranıyor"; val s = withContext(disp) { eng.size() }; val k = min(1f, 1024f / max(s[0], s[1])); val b = Bitmap.createBitmap(max(16, (s[0] * k).toInt()), max(16, (s[1] * k).toInt()), Bitmap.Config.ARGB_8888); withContext(disp) { eng.flat(b) }
            val white = Bitmap.createBitmap(b.width, b.height, Bitmap.Config.ARGB_8888).apply { android.graphics.Canvas(this).apply { drawColor(-1); drawBitmap(b, 0f, 0f, null) } }
            val cl = runCatching { SubjectSegmentation.getClient(SubjectSegmenterOptions.Builder().enableForegroundConfidenceMask().build()) }.getOrNull()
            fun fail(e: Exception?) { busy = null; val m = e?.message ?: ""; toast = if (m.contains("module", true) || m.contains("download", true) || m.contains("optional", true)) "Konu modeli Google Play hizmetlerinden indiriliyor. İnternet açıkken bir dakika sonra yeniden deneyin." else "Konu bulunamadı (Google Play hizmetleri gerekir). Hızlı seçim aracını kullanabilirsiniz." }
            if (cl == null) { fail(null); return@launch }
            cl.process(InputImage.fromBitmap(white, 0)).addOnSuccessListener { r ->
                val m = r.foregroundConfidenceMask; if (m == null) { fail(null); return@addOnSuccessListener }
                val d = java.nio.ByteBuffer.allocateDirect(m.capacity() * 4).order(java.nio.ByteOrder.nativeOrder()); m.rewind(); d.asFloatBuffer().put(m)
                viewModelScope.launch { val o = withContext(disp) { if (!eng.stashMask(d, b.width, b.height)) return@withContext "err"; val e = eng.x("sel type=stash refine=${max(3, max(s[0], s[1]) / 300)} label=${enc("Konuyu seç")}"); if (e != "ok" || eng.x("selbounds").isEmpty()) return@withContext "err"; val r2 = when (mode) { "remove" -> eng.x("maskadd mode=sel"); "layer" -> eng.x("via mode=copy"); "bg" -> eng.x("sel type=invert"); else -> "ok" }; refresh(); r2 }; busy = null; if (o != "ok") toast = "Belirgin bir konu bulunamadı"; redraw() }
            }.addOnFailureListener { fail(it) }
        }
    }

    // ---- makro ----
    private val macroable = setOf("fapply", "adjadd", "resize", "canvas", "rotate", "flip", "fill", "stamp", "flatten", "cafill", "via", "clear", "maskadd", "maskinv")
    private fun record(c: Array<out String>) { val r = recording ?: return; val n = c.filter { it.substringBefore(' ') in macroable || (it.startsWith("sel ") && listOf("type=all", "type=none", "type=invert", "type=feather", "type=grow", "type=skin", "type=tone", "type=range").any(it::contains)) }; if (n.isNotEmpty()) recording = r + n }
    fun startRec() { recording = emptyList(); panel = null; toast = "Kayıt başladı: ayar, filtre ve belge işlemleri kaydedilir" }
    fun stopRec(name: String?) { val r = recording ?: return; recording = null; if (name != null && r.isNotEmpty()) { store.saveMacros(store.macros() + (name to r)); toast = "“$name” kaydedildi (${r.size} adım)" } else if (name != null) toast = "Kaydedilecek adım yok" }
    fun play(steps: List<String>) { panel = null; run(*steps.toTypedArray(), text = "Adımlar uygulanıyor") { toast = "${steps.size} adım uygulandı" } }

    /** Kaydedilmiş adımları çok sayıda fotoğrafa uygular; sonuçlar galeriye JPG olarak yazılır. */
    fun batch(name: String, steps: List<String>, l: List<Uri>) { panel = null; viewModelScope.launch { var ok = 0; l.forEachIndexed { i, u -> busy = "${i + 1}/${l.size} işleniyor"; val b = withContext(Dispatchers.IO) { Img.load(app, u, prefs.maxSide) } ?: return@forEachIndexed
        val o = withContext(disp) { runCatching { val e = Eng(); try { e.x("mem mb=1"); e.stash(b); e.x("openimg"); steps.forEach { e.x(it) }; val z = e.size(); val r = Bitmap.createBitmap(z[0], z[1], Bitmap.Config.ARGB_8888); if (e.flat(r)) r else null } finally { e.close() } }.getOrNull() } ?: return@forEachIndexed
        val n = (Img.name(app, u) ?: "foto_$i").substringBeforeLast('.') + "_" + name.filter { it.isLetterOrDigit() } + ".jpg"; if (withContext(Dispatchers.IO) { Img.toGallery(app, n, "image/jpeg") { s -> r2jpg(o, s) } } != null) ok++ }; busy = null; toast = "$ok fotoğraf galeride PicView albümüne kaydedildi" + if (ok < l.size) ", ${l.size - ok} tanesi işlenemedi" else "" } }
    private fun r2jpg(b: Bitmap, s: java.io.OutputStream): Boolean { val w = Bitmap.createBitmap(b.width, b.height, Bitmap.Config.ARGB_8888); android.graphics.Canvas(w).apply { drawColor(-1); drawBitmap(b, 0f, 0f, null) }; return w.compress(Bitmap.CompressFormat.JPEG, 94, s) }

    // ---- belge ----
    private fun begin(p: Project, load: () -> String) { tool = Tool.MOVE; panel = null; editMask = false; recording = null; brushes.clear(); busy = "Açılıyor"; viewModelScope.launch { val r = withContext(disp) { val o = load(); if (o.startsWith("ok")) { eng.x("mem keep=0"); refresh() }; o }; busy = null; if (!r.startsWith("ok")) { toast = r.removePrefix("err").ifBlank { "Dosya açılamadı" }; store.clean(); return@launch }; val z = r.removePrefix("ok").trim(); if (z.isNotEmpty()) toast = z; project = p; changed = false; canvas?.fit(); redraw(); if (!p.doc.exists()) save() } }
    fun openProject(p: Project) = begin(p) { eng.x("load path=${enc(p.doc.path)}") }
    fun openPhoto(u: Uri) { val n = Img.name(app, u) ?: "Fotoğraf"; if (n.endsWith(".psd", true)) { openPsd(u, n); return }; viewModelScope.launch { busy = "Açılıyor"; val b = withContext(Dispatchers.IO) { Img.load(app, u, prefs.maxSide) }; if (b == null) { busy = null; val t = File(app.cacheDir, "in.psd"); if (withContext(Dispatchers.IO) { Img.copy(app, u, t) && t.inputStream().use { i -> val q = ByteArray(4); i.read(q) == 4 && String(q) == "8BPS" } }) openPsd(u, n) else toast = "Resim açılamadı"; return@launch }; begin(store.create(n.substringBeforeLast('.'))) { eng.stash(b); eng.x("openimg") } } }
    private fun openPsd(u: Uri, n: String) { viewModelScope.launch { busy = "PSD okunuyor"; val t = File(app.cacheDir, "in.psd"); val ok = withContext(Dispatchers.IO) { Img.copy(app, u, t) }; if (!ok) { busy = null; toast = "Dosya okunamadı"; return@launch }; begin(store.create(n.substringBeforeLast('.'))) { eng.x("psdload path=${enc(t.path)}").also { t.delete() } } } }
    fun newDoc(w: Int, h: Int, bg: String, name: String = "Tuval") = begin(store.create(name)) { eng.x("new w=$w h=$h bg=$bg") }
    /** Kolaj: her hücre, maskesi sabit duran ayrı bir resim katmanıdır; resim hücre içinde kaydırılabilir. cells: x,y,w,h (0..1) */
    fun collage(w: Int, h: Int, bg: String, photos: List<Uri>, cells: List<FloatArray>, gap: Float, radius: Float) = viewModelScope.launch {
        busy = "Kolaj hazırlanıyor"; val g = gap * min(w, h) / 2; val bs = withContext(Dispatchers.IO) { cells.indices.map { i -> photos.getOrNull(i)?.let { Img.load(app, it, 2600) } } }
        begin(store.create("Kolaj")) { eng.x("new w=$w h=$h bg=$bg"); val rn = Renderer(app.assets, store.fonts)
            cells.forEachIndexed { i, c -> val b = bs[i] ?: return@forEachIndexed; val x = c[0] * w + g + (if (c[0] < .001f) g else 0f); val y = c[1] * h + g + (if (c[1] < .001f) g else 0f); val x1 = (c[0] + c[2]) * w - g - (if (c[0] + c[2] > .999f) g else 0f); val y1 = (c[1] + c[3]) * h - g - (if (c[1] + c[3] > .999f) g else 0f); val cw = x1 - x; val ch = y1 - y; if (cw < 2 || ch < 2) return@forEachIndexed
                val m = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); android.graphics.Canvas(m).drawRoundRect(x, y, x1, y1, radius * min(cw, ch) / 2, radius * min(cw, ch) / 2, android.graphics.Paint(1).apply { color = -1 }); val k = max(cw / b.width, ch / b.height)
                eng.stash(b); eng.x("place ns=1 scale=$k cx=${x + cw / 2} cy=${y + ch / 2} name=${enc("Hücre ${i + 1}")}"); eng.stash(m); eng.x("sel ns=1 type=stash"); eng.x("maskadd ns=1 mode=sel"); eng.x("set maskLink=0"); m.recycle() }; rn.hashCode(); eng.x("mem keep=0"); "ok" }
    }
    fun save(then: () -> Unit = {}) { val p = project; if (p == null) { then(); return }; changed = false; viewModelScope.launch { val d = withContext(disp) { val s = eng.size(); val ok = eng.x("save path=${enc(p.doc.path)}") == "ok"; if (ok) { val k = 480f / max(s[0], s[1]); val b = Bitmap.createBitmap(max(1, (s[0] * k).toInt()), max(1, (s[1] * k).toInt()), Bitmap.Config.ARGB_8888); eng.thumb(b, 0, 2); runCatching { p.thumb.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }; val q = p.copy(w = s[0], h = s[1], time = System.currentTimeMillis()); store.meta(q); q } else null }; if (d == null) changed = true; if (d == null) toast = "Taslak kaydedilemedi (depolama dolu olabilir)" else { if (project?.id == d.id) project = d }; then() } }
    fun close(then: () -> Unit) { if (tool == Tool.TRANSFORM) endTransform(true); if (tool == Tool.LIQUIFY) run("lqend ok=1"); holdCompare(false); tool = Tool.MOVE; panel = null; busy = "Kaydediliyor"; save { busy = null; project = null; doc = DocS(); thumbs.clear(); maskThumbs.clear(); then() } }
    fun export(fmt: String, quality: Int, scale: Float, share: Boolean, then: (Uri?, String) -> Unit) {
        val p = project ?: return; val name = p.name.replace(Regex("[^\\p{L}\\p{N} ._-]"), "").ifBlank { "PicView" } + "_" + java.text.SimpleDateFormat("MMdd_HHmmss", java.util.Locale.ROOT).format(java.util.Date()) + "." + fmt
        busy = "Dışa aktarılıyor"; viewModelScope.launch {
            val mime = when (fmt) { "jpg" -> "image/jpeg"; "png" -> "image/png"; "webp" -> "image/webp"; else -> "image/vnd.adobe.photoshop" }; val f = File(app.cacheDir, "cikti").apply { deleteRecursively(); mkdirs() }.resolve(name); var note = ""
            val u = withContext(disp) { runCatching {
                if (fmt == "psd") { val n = eng.x("psdsave path=${enc(f.path)}").toInt(); if (n < 0) return@runCatching null; if (n > 0) note = "$n ayar katmanının PSD karşılığı yok; katman olarak yazılmadı, birleşik önizlemede duruyor." }
                else { val s = eng.size(); val b = Bitmap.createBitmap(max(1, (s[0] * scale).toInt()), max(1, (s[1] * scale).toInt()), Bitmap.Config.ARGB_8888); if (!eng.flat(b)) return@runCatching null; val o = if (fmt == "jpg") Bitmap.createBitmap(b.width, b.height, Bitmap.Config.ARGB_8888).also { android.graphics.Canvas(it).apply { drawColor(-1); drawBitmap(b, 0f, 0f, null) }; b.recycle() } else b; @Suppress("DEPRECATION") f.outputStream().use { o.compress(when (fmt) { "jpg" -> Bitmap.CompressFormat.JPEG; "png" -> Bitmap.CompressFormat.PNG; else -> Bitmap.CompressFormat.WEBP }, if (fmt == "webp") min(quality, 99) else quality, it) }; o.recycle() }
                if (share) androidx.core.content.FileProvider.getUriForFile(app, "com.mhmmtbg.picview.files", f) else Img.toGallery(app, name, mime) { o -> f.inputStream().use { it.copyTo(o) }; true } }.getOrElse { if (it is OutOfMemoryError) note = "Bellek yetmedi; daha küçük boyutta deneyin."; null } }
            busy = null; then(u, note)
        }
    }
    fun trim() { pool.execute { eng.x("mem keep=8"); refresh() } }
    override fun onCleared() { pool.execute { eng.close() }; pool.shutdown() }
}
