package com.mhmmtbg.picview.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mhmmtbg.picview.editor.*
import com.mhmmtbg.picview.engine.enc
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.*

fun hexC(h: String) = Color(hexInt(h))
fun toHex(c: Int) = "%06X".format(c and 0xFFFFFF)

@Composable
fun Swatch(h: String, on: Boolean = false, size: Int = 34, onClick: () -> Unit) = Box(Modifier.size(size.dp).clip(RoundedCornerShape(8.dp)).background(if (h.isEmpty()) C.raised else hexC(h)).border(if (on) 2.dp else 1.dp, if (on) C.accent else C.line, RoundedCornerShape(8.dp)).clickable(onClick = onClick), Alignment.Center) { if (h.isEmpty()) Ic(Ico.Close, "Yok", C.sub, 16.dp) }

@Composable
fun ColorRow(label: String, h: String, vm: EditorVm, none: Boolean = false, set: (String) -> Unit) {
    val back = vm.panel
    Row(Modifier.fillMaxWidth().height(46.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        T(label, Modifier.width(92.dp), 13, C.sub, max = 1); Swatch(h, true) { vm.colorPick(h.ifEmpty { "FFFFFF" }, set, back) }; Spacer(Modifier.width(8.dp))
        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp)) { if (none) Swatch("", h.isEmpty(), 30) { set("") }; (vm.recent.take(6) + listOf("FFFFFF", "000000", "FF3B30", "FFCC00", "34C759", "0A84FF")).distinct().forEach { q -> Swatch(q, q == h, 30) { set(q) } } }
    }
}

@Composable
fun Field(v: String, modifier: Modifier = Modifier, single: Boolean = true, hint: String = "", number: Boolean = false, set: (String) -> Unit) =
    BasicTextField(v, set, modifier.clip(RoundedCornerShape(8.dp)).background(C.raised).padding(horizontal = 12.dp, vertical = 11.dp), textStyle = TextStyle(C.text, 16.sp, fontFamily = UiFont), singleLine = single, cursorBrush = SolidColor(C.accent), keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = if (number) androidx.compose.ui.text.input.KeyboardType.Number else androidx.compose.ui.text.input.KeyboardType.Text), decorationBox = { f -> if (v.isEmpty()) T(hint, color = C.sub); f() })

/** Doygunluk-parlaklık alanı + ton şeridi + onaltılık kod. */
@Composable
fun ColorPanel(vm: EditorVm, p: Panel.ColorP) {
    val hsv = remember { FloatArray(3).also { android.graphics.Color.colorToHSV(hexInt(p.hex), it) } }; var h by remember { mutableFloatStateOf(hsv[0]) }; var s by remember { mutableFloatStateOf(hsv[1]) }; var v by remember { mutableFloatStateOf(hsv[2]) }; var txt by remember { mutableStateOf(p.hex) }
    fun push() { val c = toHex(android.graphics.Color.HSVToColor(floatArrayOf(h, s, v))); txt = c; p.set(c) }
    PanelHead("Renk", null, { vm.useColor(txt.takeIf { it.length == 6 } ?: p.hex); vm.colorDone(p) })
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp).height(150.dp), Arrangement.spacedBy(10.dp)) {
        Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(8.dp)).pointerInput(Unit) { awaitEachGesture { val d = awaitFirstDown(); fun at(o: Offset) { s = (o.x / size.width).coerceIn(0f, 1f); v = 1 - (o.y / size.height).coerceIn(0f, 1f); push() }; at(d.position); drag(d.id) { at(it.position); it.consume() } } }.drawBehind { drawRect(Brush.horizontalGradient(listOf(Color.White, Color.hsv(h.coerceIn(0f, 360f), 1f, 1f)))); drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black))); val o = Offset(s * size.width, (1 - v) * size.height); drawCircle(Color.Black, 9.dp.toPx(), o, style = Stroke(3.dp.toPx())); drawCircle(Color.White, 9.dp.toPx(), o, style = Stroke(1.5.dp.toPx())) })
        Box(Modifier.width(34.dp).fillMaxHeight().clip(RoundedCornerShape(8.dp)).pointerInput(Unit) { awaitEachGesture { val d = awaitFirstDown(); fun at(o: Offset) { h = (o.y / size.height).coerceIn(0f, 1f) * 360; push() }; at(d.position); drag(d.id) { at(it.position); it.consume() } } }.drawBehind { drawRect(Brush.verticalGradient((0..6).map { Color.hsv(it * 60f % 360, 1f, 1f) })); val y = h / 360 * size.height; drawRect(Color.Black, Offset(0f, y - 3.dp.toPx()), Size(size.width, 6.dp.toPx())); drawRect(Color.White, Offset(0f, y - 1.5.dp.toPx()), Size(size.width, 3.dp.toPx())) })
    }
    Spacer(Modifier.height(8.dp))
    HRow { Box(Modifier.size(42.dp).clip(RoundedCornerShape(8.dp)).background(if (txt.length == 6) hexC(txt) else C.raised)); Field(txt, Modifier.width(100.dp)) { t -> txt = t.uppercase().filter { it in "0123456789ABCDEF" }.take(6); if (txt.length == 6) { val q = FloatArray(3); android.graphics.Color.colorToHSV(hexInt(txt), q); h = q[0]; s = q[1]; v = q[2]; p.set(txt) } }
        vm.recent.forEach { q -> Swatch(q, q == txt) { val z = FloatArray(3); android.graphics.Color.colorToHSV(hexInt(q), z); h = z[0]; s = z[1]; v = z[2]; push() } } }
    Spacer(Modifier.height(10.dp))
}

/** Eğri düzenleyici: dokun-ekle, sürükle, dışarı at-sil. */
@Composable
fun CurveBox(pts: List<Pair<Float, Float>>, color: Color, hist: List<Int>, modifier: Modifier, set: (List<Pair<Float, Float>>) -> Unit) {
    val cur by rememberUpdatedState(pts); val cb by rememberUpdatedState(set); val line = C.line; val raised = C.raised; val hc = C.sub
    Box(modifier.clip(RoundedCornerShape(8.dp)).background(C.bg).pointerInput(Unit) {
        awaitEachGesture {
            val d = awaitFirstDown(); d.consume(); val w = size.width.toFloat(); val h = size.height.toFloat(); fun v(o: Offset) = (o.x / w * 255).coerceIn(0f, 255f) to ((1 - o.y / h) * 255).coerceIn(0f, 255f)
            val q = v(d.position); var l = cur.toMutableList(); var i = l.indices.minByOrNull { abs(l[it].first - q.first) + abs(l[it].second - q.second) * .4f }!!
            if (hypot((l[i].first - q.first) / 255 * w, (l[i].second - q.second) / 255 * h) > 30.dp.toPx()) { l.add(q); l.sortBy { it.first }; i = l.indexOf(q); cb(l.toList()) }
            drag(d.id) { c -> c.consume(); val o = c.position; if (l.size > 2 && i in 1 until l.size - 1 && (o.y < -50.dp.toPx() || o.y > h + 50.dp.toPx())) { l = l.toMutableList().also { it.removeAt(i) }; cb(l.toList()); i = -1 }; if (i >= 0) { val p = v(o); val lo = if (i > 0) l[i - 1].first + 2 else 0f; val hi = if (i < l.size - 1) l[i + 1].first - 2 else 255f; l[i] = p.first.coerceIn(lo, max(lo, hi)) to p.second; cb(l.toList()) } }
        }
    }.drawBehind {
        val mx = (hist.drop(2).dropLast(2).maxOrNull() ?: 1).coerceAtLeast(1); if (hist.size == 256) for (i in 0..255) { val z = (sqrt(hist[i].toFloat() / mx)).coerceAtMost(1f) * size.height; drawRect(raised, Offset(i / 256f * size.width, size.height - z), Size(size.width / 256 + 1, z)) }
        for (k in 1..3) { drawLine(line, Offset(size.width * k / 4, 0f), Offset(size.width * k / 4, size.height)); drawLine(line, Offset(0f, size.height * k / 4), Offset(size.width, size.height * k / 4)) }; drawLine(hc, Offset(0f, size.height), Offset(size.width, 0f), 1f)
        val f = spline(pts); val p = Path(); for (x in 0..128) { val X = x / 128f; val Y = f(X * 255) / 255; if (x == 0) p.moveTo(0f, (1 - Y) * size.height) else p.lineTo(X * size.width, (1 - Y) * size.height) }; drawPath(p, color, style = Stroke(2.dp.toPx())); pts.forEach { drawCircle(color, 6.dp.toPx(), Offset(it.first / 255 * size.width, (1 - it.second / 255) * size.height)) }
    })
}
/** Motordakiyle aynı monoton kübik. */
private fun spline(v: List<Pair<Float, Float>>): (Float) -> Float { val n = v.size; if (n < 2) return { it }; val d = FloatArray(n - 1) { (v[it + 1].second - v[it].second) / (v[it + 1].first - v[it].first).coerceAtLeast(.01f) }; val m = FloatArray(n) { if (it == 0) d[0] else if (it == n - 1) d[n - 2] else if (d[it - 1] * d[it] <= 0) 0f else (d[it - 1] + d[it]) / 2 }; for (i in 0 until n - 1) { if (d[i] == 0f) { m[i] = 0f; m[i + 1] = 0f; continue }; val a = m[i] / d[i]; val b = m[i + 1] / d[i]; val s = a * a + b * b; if (s > 9) { val t = 3 / sqrt(s); m[i] = t * a * d[i]; m[i + 1] = t * b * d[i] } }
    return { x -> if (x <= v[0].first) v[0].second else if (x >= v[n - 1].first) v[n - 1].second else { var k = 0; while (x > v[k + 1].first) k++; val h = v[k + 1].first - v[k].first; val t = (x - v[k].first) / h; val t2 = t * t; val t3 = t2 * t; ((2 * t3 - 3 * t2 + 1) * v[k].second + (t3 - 2 * t2 + t) * h * m[k] + (-2 * t3 + 3 * t2) * v[k + 1].second + (t3 - t2) * h * m[k + 1]).coerceIn(0f, 255f) } } }

fun argsOf(cmd: String): Map<String, String> = cmd.split(" ").drop(1).filter { "=" in it }.associate { val v = it.substringAfter("="); it.substringBefore("=") to (runCatching { java.net.URLDecoder.decode(v.replace("+", "%2B"), "UTF-8") }.getOrDefault(v)) }

@Composable
fun ParamList(ps: List<P>, v: Map<String, String>, vm: EditorVm, done: () -> Unit = {}, set: (String, String) -> Unit) = ps.forEach { p ->
    val s = v[p.key] ?: p.defStr()
    when (p.kind) {
        1 -> Sw(p.label, s == "1", Modifier.padding(horizontal = 14.dp)) { set(p.key, if (it) "1" else "0"); done() }
        2 -> ColorRow(p.label, s.removePrefix("#"), vm) { set(p.key, it); done() }
        3 -> HRow(Modifier.padding(vertical = 4.dp)) { p.opts.forEachIndexed { i, o -> Chip(o, s == "$i") { set(p.key, "$i"); done() } } }
        else -> Sl(p.label, s.toFloatOrNull() ?: p.def, p.min, p.max, p.def, p.step, p.curve, done = done) { set(p.key, if (p.step < 1) "%.2f".format(java.util.Locale.ROOT, it) else it.roundToInt().toString()) }
    }
}

@Composable
fun AdjEditPanel(vm: EditorVm, p: Panel.AdjEdit) {
    val l = vm.doc.get(p.id) ?: return; val id = l.adj.substringBefore(" "); val sp = Specs.find(id); var v by remember(p.id) { mutableStateOf(argsOf(l.adj)) }; var hist by remember { mutableStateOf(IntArray(0)) }
    LaunchedEffect(p.id) { if (id == "levels" || id == "curves") hist = vm.hist(p.id) }
    fun put(m: Map<String, String>) { v = m; vm.live("adj", "adjset id=${p.id} cmd=" + enc(id + m.entries.joinToString("") { " ${it.key}=" + enc(it.value) })) }
    fun set(k: String, x: String) = put(v + (k to x))
    PanelHead(sp?.name ?: l.name, { vm.endAdj(false) }, { vm.endAdj(true) }) { IconBtn(Ico.Clip, "Alttaki katmana kırp", l.clip) { vm.run("set id=${p.id} clip=${if (l.clip) 0 else 1}") }; IconBtn(Ico.History, "Sıfırla") { put(if (id == "gradmap") mapOf("stops" to Specs.gradients[0].second) else if (id == "lut") v.filterKeys { it == "file" } else emptyMap()) } }
    Column(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState()).padding(bottom = 10.dp)) {
        when (id) {
            "curves" -> { var ch by remember { mutableStateOf("rgb") }; val col = mapOf("rgb" to C.text, "r" to Color(0xFFFF5A52), "g" to Color(0xFF3CCB5E), "b" to Color(0xFF4C9BFF)); val pts = (v[ch]?.split(",")?.mapNotNull { it.toFloatOrNull() }?.chunked(2)?.filter { it.size == 2 }?.map { it[0] to it[1] } ?: emptyList()).ifEmpty { listOf(0f to 0f, 255f to 255f) }; val off = mapOf("r" to 0, "g" to 256, "b" to 512, "rgb" to 768)[ch]!!
                HRow { listOf("rgb" to "RGB", "r" to "Kırmızı", "g" to "Yeşil", "b" to "Mavi").forEach { Chip(it.second, ch == it.first) { ch = it.first } }; Chip("Kanalı sıfırla", false) { put(v - ch) } }
                key(ch) { CurveBox(pts, col[ch]!!, if (hist.size == 1024) hist.slice(off until off + 256) else emptyList(), Modifier.fillMaxWidth().padding(14.dp, 8.dp).height(200.dp)) { set(ch, it.joinToString(",") { q -> "${q.first.roundToInt()},${q.second.roundToInt()}" }) } } }
            "levels" -> { var ch by remember { mutableStateOf("rgb") }; val q = v[ch]?.split(",")?.mapNotNull { it.toFloatOrNull() }?.takeIf { it.size == 5 } ?: listOf(0f, 1f, 255f, 0f, 255f); fun up(i: Int, x: Float) = set(ch, q.toMutableList().also { it[i] = x }.joinToString(",") { "%.2f".format(java.util.Locale.ROOT, it) })
val off = mapOf("r" to 0, "g" to 256, "b" to 512, "rgb" to 768)[ch]!!; val sub = C.sub; val ac = C.accent
                HRow { listOf("rgb" to "RGB", "r" to "Kırmızı", "g" to "Yeşil", "b" to "Mavi").forEach { Chip(it.second, ch == it.first) { ch = it.first } } }
                Box(Modifier.fillMaxWidth().padding(14.dp, 8.dp).height(64.dp).clip(RoundedCornerShape(8.dp)).background(C.bg).drawBehind { if (hist.size == 1024) { val h = hist.slice(off until off + 256); val mx = h.drop(2).dropLast(2).max().coerceAtLeast(1); for (i in 0..255) { val z = sqrt(h[i].toFloat() / mx).coerceAtMost(1f) * size.height; drawRect(sub, Offset(i / 256f * size.width, size.height - z), Size(size.width / 256 + 1, z)) } }; for (x in listOf(q[0], q[2])) drawLine(ac, Offset(x / 255 * size.width, 0f), Offset(x / 255 * size.width, size.height), 2.dp.toPx()) })
                Sl("Siyah nokta", q[0], 0f, 253f, 0f) { up(0, min(it, q[2] - 2)) }; Sl("Gama", q[1], .1f, 5f, 1f, .05f, 2f) { up(1, it) }; Sl("Beyaz nokta", q[2], 2f, 255f, 255f) { up(2, max(it, q[0] + 2)) }; Sl("Çıkış siyah", q[3], 0f, 255f, 0f) { up(3, it) }; Sl("Çıkış beyaz", q[4], 0f, 255f, 255f) { up(4, it) } }
            "hsl" -> { var b by remember { mutableIntStateOf(0) }; val cs = listOf("E5484D", "F2913D", "EBCB3B", "4CB960", "3FC1C9", "3E7BFA", "8E5BE8", "E04FA3"); HRow(Modifier.padding(vertical = 4.dp), 10.dp) { cs.forEachIndexed { i, c -> Swatch(c, b == i, 38) { b = i } } }; listOf("h" to "Ton", "s" to "Doygunluk", "l" to "Parlaklık").forEach { (k, n) -> Sl(n, v["$k$b"]?.toFloatOrNull() ?: 0f, -100f, 100f) { set("$k$b", it.roundToInt().toString()) } } }
            "balance" -> { var z by remember { mutableStateOf("m") }; val q = v[z]?.split(",")?.mapNotNull { it.toFloatOrNull() }?.takeIf { it.size == 3 } ?: listOf(0f, 0f, 0f); HRow { listOf("s" to "Gölgeler", "m" to "Orta tonlar", "h" to "Vurgular").forEach { Chip(it.second, z == it.first) { z = it.first } } }; listOf("Camg.-Kırmızı", "Mor-Yeşil", "Sarı-Mavi").forEachIndexed { i, n -> Sl(n, q[i], -100f, 100f) { x -> set(z, q.toMutableList().also { it[i] = x }.joinToString(",") { "${it.roundToInt()}" }) } }; Sw("Parlaklığı koru", v["keep"] != "0", Modifier.padding(horizontal = 14.dp)) { set("keep", if (it) "1" else "0") } }
            "mixer" -> { var z by remember { mutableStateOf("r") }; val o = "rgb".indexOf(z); val q = v[z]?.split(",")?.mapNotNull { it.toFloatOrNull() }?.takeIf { it.size == 4 } ?: List(4) { if (it == o) 100f else 0f }; HRow { listOf("r" to "Kırmızı çıkış", "g" to "Yeşil çıkış", "b" to "Mavi çıkış").forEach { Chip(it.second, z == it.first) { z = it.first } } }; listOf("Kırmızı", "Yeşil", "Mavi", "Sabit").forEachIndexed { i, n -> Sl(n, q[i], -200f, 200f, if (i == o) 100f else 0f) { x -> set(z, q.toMutableList().also { it[i] = x }.joinToString(",") { "${it.roundToInt()}" }) } }; Sw("Tek renk", v["mono"] == "1", Modifier.padding(horizontal = 14.dp)) { set("mono", if (it) "1" else "0") } }
            "selective" -> { var z by remember { mutableStateOf("r") }; val q = v[z]?.split(",")?.mapNotNull { it.toFloatOrNull() }?.takeIf { it.size == 4 } ?: List(4) { 0f }; HRow(Modifier.padding(vertical = 4.dp)) { listOf("r" to "Kırmızı", "y" to "Sarı", "g" to "Yeşil", "c" to "Camgöbeği", "b" to "Mavi", "m" to "Macenta", "w" to "Beyaz", "n" to "Nötr", "k" to "Siyah").forEach { Chip(it.second, z == it.first) { z = it.first } } }; listOf("Camgöbeği", "Macenta", "Sarı", "Siyah").forEachIndexed { i, n -> Sl(n, q[i], -100f, 100f) { x -> set(z, q.toMutableList().also { it[i] = x }.joinToString(",") { "${it.roundToInt()}" }) } } }
            "gradmap" -> { val cur = v["stops"] ?: ""; GradRow(cur) { set("stops", it) }; val st = cur.split(",").mapNotNull { val a = it.split(":"); if (a.size == 2) a[0] to a[1].removePrefix("#").uppercase() else null }; st.forEachIndexed { i, (pos, c) -> ColorRow("Renk %" + ((pos.toFloatOrNull() ?: 0f) * 100).roundToInt(), c, vm) { n -> set("stops", st.mapIndexed { j, x -> x.first + ":#" + (if (j == i) n else x.second) }.joinToString(",")) } } }
            "lut" -> { LutPick(vm, v["file"]) { set("file", it) }; ParamList(sp!!.ps, v, vm) { k, x -> set(k, x) } }
            else -> if (sp != null && sp.ps.isNotEmpty()) ParamList(sp.ps, v, vm) { k, x -> set(k, x) } else T("Bu ayarın seçeneği yok. Etkisini katman opaklığıyla azaltabilirsiniz.", Modifier.padding(14.dp), color = C.sub)
        }
    }
}
@Composable
fun GradRow(cur: String, set: (String) -> Unit) = HRow(Modifier.padding(vertical = 6.dp)) { Specs.gradients.forEach { (n, g) -> val cs = g.split(",").map { it.substringBefore(":").toFloat() to hexC(it.substringAfter("#")) }.toTypedArray(); Box(Modifier.size(72.dp, 34.dp).clip(RoundedCornerShape(8.dp)).background(Brush.horizontalGradient(*cs)).border(if (cur == g) 2.dp else 1.dp, if (cur == g) C.accent else C.line, RoundedCornerShape(8.dp)).clickable(onClickLabel = n) { set(g) }) } }

@Composable
fun FilterEditPanel(vm: EditorVm, p: Panel.FilterEdit) {
    val v = vm.fvals; LaunchedEffect(v) { if (!vm.editMask) vm.live("f", "fprev cmd=" + enc(p.spec.cmd(v))) }
    PanelHead(p.spec.name, { vm.run("fcancel"); vm.show(Panel.Filters) }, { vm.applyFilter(p.spec, p.spec.cmd(v)) })
    Column(Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState()).padding(bottom = 10.dp)) { if (vm.editMask) T("Maskeye uygulanacak; sonucu onaydan sonra görürsünüz.", Modifier.padding(14.dp, 2.dp), 13, C.sub); if (p.spec.hint.isNotEmpty()) T(p.spec.hint, Modifier.padding(14.dp, 2.dp), 13, C.sub); ParamList(p.spec.ps, v, vm) { k, x -> vm.fvals = vm.fvals + (k to x) } }
}

private class StyleDef(val key: String, val name: String, val ps: List<P>)
private val styles = listOf(
    StyleDef("shadow", "Gölge", listOf(P("sh_color", "Renk", kind = 2, color = "000000"), P("sh_op", "Opaklık", def = 60f), P("sh_angle", "Açı", -180f, 180f, 120f), P("sh_dist", "Uzaklık", 0f, 300f, 20f, curve = 2f), P("sh_size", "Yumuşaklık", 0f, 250f, 20f, curve = 2f), P("sh_spread", "Yayılma", 0f, 100f, 0f))),
    StyleDef("stroke", "Kontur", listOf(P("st_color", "Renk", kind = 2, color = "FFFFFF"), P("st_size", "Kalınlık", 1f, 200f, 8f, curve = 2f), P("st_op", "Opaklık", def = 100f), P("st_pos", "Konum", kind = 3, opts = listOf("Dışta", "İçte", "Ortada")))),
    StyleDef("glow", "Dış parıltı", listOf(P("gl_color", "Renk", kind = 2, color = "FFE08A"), P("gl_op", "Opaklık", def = 80f), P("gl_size", "Boyut", 1f, 300f, 30f, curve = 2f))),
    StyleDef("ishadow", "İç gölge", listOf(P("is_color", "Renk", kind = 2, color = "000000"), P("is_op", "Opaklık", def = 60f), P("is_angle", "Açı", -180f, 180f, 120f), P("is_dist", "Uzaklık", 0f, 200f, 10f, curve = 2f), P("is_size", "Yumuşaklık", 0f, 200f, 14f, curve = 2f))),
    StyleDef("iglow", "İç parıltı", listOf(P("ig_color", "Renk", kind = 2, color = "FFFFFF"), P("ig_op", "Opaklık", def = 70f), P("ig_size", "Boyut", 1f, 200f, 20f, curve = 2f))),
    StyleDef("bevel", "Kabartma", listOf(P("be_size", "Boyut", 1f, 120f, 12f, curve = 2f), P("be_depth", "Derinlik", 10f, 400f, 100f), P("be_angle", "Işık açısı", -180f, 180f, 120f), P("be_op", "Opaklık", def = 70f))),
    StyleDef("color", "Renk kaplama", listOf(P("co_color", "Renk", kind = 2, color = "FF3B30"), P("co_op", "Opaklık", def = 100f))),
    StyleDef("grad", "Degrade kaplama", listOf(P("gr_angle", "Açı", -180f, 180f, 90f), P("gr_op", "Opaklık", def = 100f))))

@Composable
fun StylePanel(vm: EditorVm, p: Panel.Style) {
    val l = vm.doc.get(p.id) ?: return; var v by remember(p.id) { mutableStateOf(argsOf(l.fx)) }; var tab by remember(p.id) { mutableIntStateOf(styles.indexOfFirst { v[it.key] == "1" }.coerceAtLeast(0)) }; val s = styles[tab]
    fun put(m: Map<String, String>) { v = m; val on = styles.any { m[it.key] == "1" }; vm.live("fx", "set id=${p.id} fx=" + if (on) enc("fx" + m.entries.joinToString("") { " ${it.key}=" + enc(it.value) }) else "") }
    PanelHead("Katman stili", { vm.show(Panel.Layers); vm.run("drop") }, { vm.show(Panel.Layers); vm.run("state") })
    HRow(Modifier.padding(bottom = 4.dp)) { styles.forEachIndexed { i, x -> Chip(x.name + if (v[x.key] == "1") " •" else "", tab == i) { tab = i } } }
    Column(Modifier.heightIn(max = 250.dp).verticalScroll(rememberScrollState()).padding(bottom = 10.dp)) { Sw(s.name, v[s.key] == "1", Modifier.padding(horizontal = 14.dp)) { put(v + (s.key to if (it) "1" else "0")) }; if (v[s.key] == "1") { if (s.key == "grad") GradRow(v["gr_stops"] ?: "") { put(v + ("gr_stops" to it)) }; ParamList(s.ps, v, vm) { k, x -> put(v + (k to x)) } } }
}

@Composable
fun TextPanel(vm: EditorVm, p: Panel.TextP) {
    val l = vm.doc.get(p.id) ?: return; var s by remember(p.id) { mutableStateOf(TextSpec.of(l.meta)) }; var tab by remember { mutableIntStateOf(0) }; val fm = LocalFocusManager.current
    fun up(n: TextSpec) { val o = s; s = n; vm.setText(p.id, n, o) }
    val pick = rememberPicker("*/*") { u -> val n = com.mhmmtbg.picview.data.Img.name(vm.getApplication(), u) ?: "yazi.ttf"; val f = java.io.File(vm.store.fonts, n.replace(" ", "_")); if (n.endsWith(".ttf", true) || n.endsWith(".otf", true)) { if (com.mhmmtbg.picview.data.Img.copy(vm.getApplication(), u, f)) up(s.copy(font = "@" + f.name)) } else vm.toast = "TTF veya OTF dosyası seçin" }
    PanelHead("Yazı", null, { fm.clearFocus(); vm.show(null); if (s.text.isBlank()) vm.run("del id=${p.id}") else vm.run("set id=${p.id} name=" + enc(s.text.lineSequence().first().take(24).ifBlank { "Yazı" })) }) { IconBtn(Ico.Transform, "Dönüştür") { fm.clearFocus(); vm.pick(Tool.TRANSFORM) }; IconBtn(Ico.Fx, "Katman stili") { fm.clearFocus(); vm.openStyle(p.id) } }
    var fresh by remember(p.id) { mutableStateOf(s.text == "Yazı") }; Field(if (fresh) "" else s.text, Modifier.fillMaxWidth().padding(horizontal = 14.dp).heightIn(max = 96.dp), false, "Yazınızı girin") { fresh = false; up(s.copy(text = it)) }; Spacer(Modifier.height(6.dp))
    HRow { listOf("Yazı tipi", "Biçim", "Renk", "Kavis", "Zemin").forEachIndexed { i, n -> Chip(n, tab == i) { fm.clearFocus(); tab = i } } }
    Column(Modifier.heightIn(max = 190.dp).padding(vertical = 6.dp)) { when (tab) {
        0 -> { val fs = remember(s.font.startsWith("@")) { vm.render.fonts() }; LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) { item { FontCard("+ Ekle", null, false) { pick() } }; items(fs) { f -> val ty = remember(f) { androidx.compose.ui.text.font.FontFamily(vm.render.face(f)) }; FontCard(vm.render.label(f), ty, s.font == f) { up(s.copy(font = f)) } } } }
        1 -> { HRow { Chip("Kalın", s.bold) { up(s.copy(bold = !s.bold)) }; Chip("İtalik", s.italic) { up(s.copy(italic = !s.italic)) }; Chip("Altı çizili", s.under) { up(s.copy(under = !s.under)) }; listOf("Sol", "Orta", "Sağ").forEachIndexed { i, n -> Chip(n, s.align == i) { up(s.copy(align = i)) } } }; Sl("Boyut", s.size, 6f, 1200f, 120f, curve = 2.5f) { up(s.copy(size = it)) }; Sl("Harf aralığı", s.ls, -20f, 100f) { up(s.copy(ls = it)) }; Sl("Satır aralığı", s.lh, 50f, 250f, 100f) { up(s.copy(lh = it)) } }
        2 -> ColorRow("Renk", s.color, vm) { up(s.copy(color = it)) }
        3 -> Sl("Kavis", s.bend, -100f, 100f) { up(s.copy(bend = it)) }
        else -> { ColorRow("Zemin", s.box, vm, true) { up(s.copy(box = it)) }; if (s.box.isNotEmpty()) { Sl("Boşluk", s.pad, 0f, 200f, 30f) { up(s.copy(pad = it)) }; Sl("Köşe", s.radius, 0f, 300f, 20f) { up(s.copy(radius = it)) } } }
    } }
}
@Composable private fun FontCard(n: String, f: androidx.compose.ui.text.font.FontFamily?, on: Boolean, c: () -> Unit) = Box(Modifier.height(56.dp).clip(RoundedCornerShape(8.dp)).background(if (on) C.accent else C.raised).clickable(onClick = c).padding(horizontal = 14.dp), Alignment.Center) { androidx.compose.material3.Text(n, color = if (on) C.onAccent else C.text, fontFamily = f ?: UiFont, fontSize = 19.sp, maxLines = 1) }

@Composable
fun ShapePanel(vm: EditorVm, p: Panel.ShapeP) {
    val l = vm.doc.get(p.id) ?: return; var s by remember(p.id) { mutableStateOf(ShapeSpec.of(l.meta)) }; fun up(n: ShapeSpec) { s = n; vm.setShape(p.id, n) }
    PanelHead(ShapeSpec.names[s.kind], null, { vm.show(null); vm.run("state") }) { IconBtn(Ico.Transform, "Dönüştür") { vm.pick(Tool.TRANSFORM) }; IconBtn(Ico.Fx, "Katman stili") { vm.openStyle(p.id) } }
    Column(Modifier.heightIn(max = 280.dp).verticalScroll(rememberScrollState()).padding(bottom = 10.dp)) {
        HRow(Modifier.padding(bottom = 4.dp)) { ShapeSpec.names.forEachIndexed { i, n -> Chip(n, s.kind == i) { up(s.copy(kind = i)) } } }
        if (s.kind != 7) ColorRow("Dolgu", s.fill, vm, true) { up(s.copy(fill = it)) }; ColorRow(if (s.kind == 7) "Çizgi" else "Kontur", s.stroke, vm, s.kind != 7) { up(s.copy(stroke = it)) }; if (s.stroke.isNotEmpty() || s.kind == 7) { Sl("Kalınlık", s.sw, 1f, 200f, 12f, curve = 2f) { up(s.copy(sw = it)) }; Sw("Kesik çizgi", s.dash, Modifier.padding(horizontal = 14.dp)) { up(s.copy(dash = it)) } }
        Sl("Genişlik", s.w, 4f, 4000f, 400f, curve = 2f) { up(s.copy(w = it)) }; Sl("Yükseklik", s.h, 4f, 4000f, 400f, curve = 2f) { up(s.copy(h = it)) }; if (s.kind == 0) Sl("Köşe", s.radius, 0f, 600f, 40f, curve = 1.6f) { up(s.copy(radius = it)) }; if (s.kind == 3 || s.kind == 4) Sl("Köşe sayısı", s.sides, 3f, 24f, 5f) { up(s.copy(sides = it)) }; if (s.kind == 3 || s.kind == 9) Sl("İç oran", s.inner, 5f, 95f, 45f) { up(s.copy(inner = it)) }
    }
}
