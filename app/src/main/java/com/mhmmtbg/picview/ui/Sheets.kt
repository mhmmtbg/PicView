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
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.ui.zIndex
import com.mhmmtbg.picview.data.Img
import java.io.File
import kotlin.math.roundToInt

/** Ağaç sırası: üstteki katman listede üstte; grup çocukları içeriden. */
private fun rows(d: DocS): List<Pair<LayerS, Int>> { val o = ArrayList<Pair<LayerS, Int>>(); fun walk(p: Int, k: Int) { d.layers.filter { it.parent == p }.asReversed().forEach { o.add(it to k); if (it.isGroup && it.open) walk(it.id, k + 1) } }; walk(0, 0); return o }

@Composable
fun LayersPanel(vm: EditorVm, tall: Boolean) {
    val d = vm.doc; val cur = d.cur; var multi by remember { mutableStateOf(setOf<Int>()) }; var menu by remember { mutableStateOf("") }; var ren by remember { mutableStateOf<LayerS?>(null) }; val R = rows(d); var drag by remember { mutableIntStateOf(0) }; var dy by remember { mutableFloatStateOf(0f) }
    PanelHead(if (multi.isEmpty()) "Katmanlar" else "${multi.size} katman seçili", null, { if (multi.isEmpty()) vm.show(null) else multi = emptySet() }) { if (multi.size > 1) IconBtn(Ico.Group, "Grupla") { vm.run("group ids=" + multi.joinToString(",")); multi = emptySet() } }
    if (cur != null) { HRow { Chip(Specs.blends[cur.blend], menu == "blend") { menu = if (menu == "blend") "" else "blend" }; IconBtn(if (cur.lock) Ico.Lock else Ico.Unlock, if (cur.lock) "Kilidi aç" else "Kilitle", cur.lock) { vm.run("set snap=Kilit lock=${if (cur.lock) 0 else 1}") }; if (cur.isPixel) Chip("Alfayı kilitle", cur.lockA) { vm.run("set lockA=${if (cur.lockA) 0 else 1}") }; Chip("Alta kırp", cur.clip) { vm.run("set snap=${enc("Kırpma maskesi")} clip=${if (cur.clip) 0 else 1}") }; if (cur.mask) Chip("Maske bağlı", cur.maskLink) { vm.run("set maskLink=${if (cur.maskLink) 0 else 1}") } }
        if (menu == "blend") { val c = cur.id; LazyRow(Modifier.padding(vertical = 4.dp), contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) { items(Specs.blends.size) { i -> if (i != 28 || cur.isGroup) Chip(Specs.blends[i], cur.blend == i) { vm.run("set id=$c snap=${enc("Karışım modu")} blend=$i") } } } }
        var op by remember(cur.id, cur.op) { mutableFloatStateOf(cur.op * 100) }; var snapped by remember(cur.id, d.undo) { mutableStateOf(false) }
        Sl("Opaklık", op, 0f, 100f, 100f, unit = "%", labelW = 60.dp, done = { vm.run("state") }) { if (!snapped) { snapped = true; vm.fast("snap label=${enc("Opaklık")}") }; op = it; vm.live("op", "set id=${cur.id} op=${it / 100}") } }
    val h = 54.dp; val hp = with(androidx.compose.ui.platform.LocalDensity.current) { h.toPx() }
    Column((if (tall) Modifier.weight1() else Modifier.heightIn(max = 230.dp)).verticalScroll(rememberScrollState())) { R.forEachIndexed { idx, (l, dep) -> key(l.id) {
        val on = l.id == d.active; val ro by rememberUpdatedState(R); val ii by rememberUpdatedState(idx)
        Row(Modifier.zIndex(if (drag == l.id) 1f else 0f).offset { androidx.compose.ui.unit.IntOffset(0, if (drag == l.id) dy.roundToInt() else 0) }.fillMaxWidth().height(h).background(if (l.id in multi) C.accent.copy(alpha = .25f) else if (on) C.raised else C.panel).combinedClickable(onLongClick = { multi = if (l.id in multi) multi - l.id else multi + l.id }) { if (multi.isNotEmpty()) multi = if (l.id in multi) multi - l.id else multi + l.id else vm.activate(l.id) }.padding(start = (4 + dep * 16).dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconBtn(if (l.vis) Ico.Eye else Ico.EyeOff, if (l.vis) "Gizle" else "Göster", tint = if (l.vis) C.text else C.sub) { vm.run("set id=${l.id} snap=${enc("Görünürlük")} vis=${if (l.vis) 0 else 1}") }
            if (l.clip) Ic(Ico.Clip, "Kırpılmış", C.sub, 16.dp)
            Box(Modifier.size(42.dp).clip(RoundedCornerShape(6.dp)).background(C.bg).border(if (on && !vm.editMask) 2.dp else 1.dp, if (on && !vm.editMask) C.accent else C.line, RoundedCornerShape(6.dp)).clickable { if (l.isGroup) vm.run("set id=${l.id} open=${if (l.open) 0 else 1}") else if (on && l.isAdj && !vm.editMask) vm.editAdj(l.id) else if (on && !vm.editMask && (l.isText || l.isShape)) vm.editSmart(l) else vm.activate(l.id) }, Alignment.Center) { val b = vm.thumbs[l.id]; if (l.isGroup) Ic(if (l.open) Ico.Down else Ico.Group, if (l.open) "Grubu kapat" else "Grubu aç", C.sub) else if (l.isAdj) Ic(Ico.Adjust, "Ayarı düzenle", C.sub) else if (b != null) Image(b.asImageBitmap(), "Katman resmi", Modifier.fillMaxSize()) }
            if (l.mask) { Spacer(Modifier.width(4.dp)); Box(Modifier.size(42.dp).clip(RoundedCornerShape(6.dp)).background(Color.Black).border(if (on && vm.editMask) 2.dp else 1.dp, if (on && vm.editMask) C.accent else C.line, RoundedCornerShape(6.dp)).clickable { vm.activate(l.id, true) }) { vm.maskThumbs[l.id]?.let { Image(it.asImageBitmap(), "Maskeyi düzenle", Modifier.fillMaxSize(), alpha = if (l.maskOn) 1f else .3f) } } }
            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) { T(l.name, max = 1, w = if (on) FontWeight.SemiBold else FontWeight.Normal); val z = listOfNotNull(if (l.blend != 0 && l.blend != 28) Specs.blends[l.blend] else null, if (l.op < 1) "%" + (l.op * 100).roundToInt() else null, if (l.fx.isNotEmpty()) "stil" else null, if (l.lock) "kilitli" else null).joinToString(" · "); if (z.isNotEmpty()) T(z, size = 12, color = C.sub, max = 1) }
            Box(Modifier.size(40.dp, h).pointerInput(l.id) { detectDragGestures(onDragStart = { drag = l.id; dy = 0f }, onDragCancel = { drag = 0; dy = 0f }, onDragEnd = { val n = (dy / hp).roundToInt(); val t = (ii + n).coerceIn(0, ro.size - 1); if (t != ii) { val ref = ro[t].first; if (ref.isGroup && ref.open && n > 0 && ref.id != l.id) vm.run("order id=${l.id} ref=${ref.id} pos=into") else vm.run("order id=${l.id} ref=${ref.id} pos=${if (n < 0) "above" else "below"}") }; drag = 0; dy = 0f }) { ch, a -> ch.consume(); dy += a.y } }, Alignment.Center) { Column(verticalArrangement = Arrangement.spacedBy(4.dp)) { repeat(3) { Box(Modifier.size(16.dp, 1.5.dp).background(C.sub)) } } }
        } } } }
    Box(Modifier.fillMaxWidth().height(1.dp).background(C.line))
    HRow(gap = 0.dp, pad = 4.dp) {
        IconBtn(Ico.Plus, "Yeni katman") { vm.run("add") }; IconBtn(Ico.Mask, if (cur?.mask == true) "Maske işlemleri" else "Maske ekle", menu == "mask") { if (cur?.mask == true) menu = if (menu == "mask") "" else "mask" else { vm.run("maskadd mode=${if (d.sel) "sel" else "show"}") { vm.setMaskEdit(true); vm.show(Panel.Layers) } } }
        IconBtn(Ico.Adjust, "Ayar katmanı") { vm.show(Panel.Adjust) }; IconBtn(Ico.Fx, "Katman stili", enabled = cur != null && !cur.isAdj && !cur.isGroup) { vm.openStyle(d.active) }; IconBtn(Ico.Group, "Grup") { if (cur?.isGroup == true) vm.run("ungroup") else vm.run("group") }; IconBtn(Ico.Dup, "Çoğalt") { vm.run("dup") }; IconBtn(Ico.Merge, "Alttakiyle birleştir") { vm.run(if (cur?.isGroup == true) "mergegroup" else "mergedown", text = "Birleştiriliyor") { if (it != "ok") vm.toast = "Altta birleştirilecek katman yok" } }; IconBtn(Ico.Trash, "Sil", enabled = d.layers.size > 1) { vm.run("del") }; IconBtn(Ico.More, "Diğer", menu == "more") { menu = if (menu == "more") "" else "more" }
    }
    if (menu == "mask" && cur?.mask == true) HRow(Modifier.padding(bottom = 8.dp)) { Chip(if (cur.maskOn) "Kapat" else "Aç", false) { vm.run("set snap=Maske maskOn=${if (cur.maskOn) 0 else 1}") }; Chip("Ters çevir", false) { vm.run("maskinv") }; Chip("Yumuşat", false) { vm.run("fapply mask=1 label=${enc("Maskeyi yumuşat")} cmd=" + enc("gaussian radius=${(d.w + d.h) / 400f}")) }; Chip("Seçime çevir", false) { vm.run("sel type=mask") }; Chip("Uygula", false) { vm.run("maskapply") { if (it != "ok") vm.toast = "Yalnızca görüntü katmanlarında" } }; Chip("Sil", false) { vm.run("maskdel") } }
    if (menu == "more") HRow(Modifier.padding(bottom = 8.dp)) { Chip("Adı değiştir", false) { ren = cur }; if (cur?.isSmart == true) Chip("Pikselleştir", false) { vm.run("raster") }; if (cur?.fx?.isNotEmpty() == true) Chip("Stili pikselleştir", false) { vm.run("fxraster") }; Chip("Görüneni yeni katmana al", false) { vm.run("stamp", text = "Birleştiriliyor") }; Chip("Tek katman yap", false) { vm.run("flatten", text = "Birleştiriliyor") }; Chip("Katmandan seçim", false) { vm.run("sel type=layer") }; Chip("Çıkartma olarak sakla", false) { vm.saveSticker() } }
    ren?.let { l -> var n by remember { mutableStateOf(l.name) }; Dlg("Katman adı", { ren = null }, "Kaydet", { vm.run("set id=${l.id} name=${enc(n.ifBlank { l.name })}"); ren = null }) { Field(n, Modifier.fillMaxWidth()) { n = it } } }
}
private fun Modifier.weight1() = this.heightIn(max = 560.dp)

@Composable
fun FiltersPanel(vm: EditorVm) { var c by remember { mutableIntStateOf(1) }; PanelHead("Filtreler", null, { vm.show(null) }); HRow { Specs.filters.forEachIndexed { i, f -> Chip(f.first, c == i) { c = i } } }; FlowRow(Modifier.fillMaxWidth().padding(12.dp).heightIn(max = 170.dp).verticalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp), Arrangement.spacedBy(6.dp)) { Specs.filters[c].second.forEach { s -> Chip(s.name, false) { val l = vm.doc.cur; if (l == null || l.isAdj || l.isGroup) vm.toast = "Filtre için bir görüntü katmanı seçin" else if (s.ps.isEmpty()) vm.applyFilter(s, s.id) else vm.show(Panel.FilterEdit(s)) } } } }
@Composable
fun AdjustPanel(vm: EditorVm) { PanelHead("Ayar katmanı ekle", null, { vm.show(null) }); T("Özgün piksellere dokunmaz; Katmanlar panelinden her an değiştirilebilir." + if (vm.doc.sel) " Seçim maskeye dönüşür." else "", Modifier.padding(14.dp, 0.dp), 13, C.sub); FlowRow(Modifier.fillMaxWidth().padding(12.dp).heightIn(max = 220.dp).verticalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp), Arrangement.spacedBy(6.dp)) { Specs.adjust.forEach { s -> Chip(s.name, false) { vm.newAdj(s) } } } }
@Composable
fun LooksPanel(vm: EditorVm) { var th by remember { mutableStateOf<List<android.graphics.Bitmap>>(emptyList()) }; LaunchedEffect(Unit) { th = vm.lookThumbs() }; PanelHead("Görünümler", null, { vm.show(null) }); LazyRow(Modifier.padding(bottom = 12.dp), contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { items(Specs.looks.size) { i -> Column(Modifier.width(84.dp).clickable { vm.looks(i) }, horizontalAlignment = Alignment.CenterHorizontally) { Box(Modifier.size(84.dp).clip(RoundedCornerShape(8.dp)).background(C.raised)) { th.getOrNull(i)?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } }; T(Specs.looks[i].first, Modifier.padding(top = 4.dp), 12, max = 1) } } } }

private val emoji = listOf("Yüzler" to "😀😂🥰😍😎🤩🥳😜🤔😴😭😡🤯🥶👻💀🤖👽", "Eller" to "👍👎👏🙌🙏💪✌️🤞🤟👌👊👋☝️👇👉👈", "Kalpler" to "❤️🧡💛💚💙💜🖤🤍💔💕💖💘💯💢💥💫", "Doğa" to "🐶🐱🦊🐻🐼🦁🐯🐸🦋🐝🌸🌹🌻🌴🍀🍁🌈☀️🌙⭐🔥❄️🌊⚡", "Yemek" to "🍎🍉🍓🍒🍑🥑🍕🍔🍟🌮🍩🍪🎂🍦☕🍵🍻🍷", "Eşya" to "⚽🏀🏆🎮🎧🎸🎨📷💡💎👑🎁🎈🎉🚗✈️🚀⌚📱💻🔑🔔", "İşaret" to "✅❌❗❓➡️⬅️⬆️⬇️♻️🚫⚠️💤💬🎵©️™️")
private fun graphemes(s: String): List<String> { val o = ArrayList<String>(); val b = java.text.BreakIterator.getCharacterInstance(); b.setText(s); var a = b.first(); var e = b.next(); while (e != java.text.BreakIterator.DONE) { val t = s.substring(a, e); if (t.all { it == '\uFE0F' }.not()) o.add(t) else if (o.isNotEmpty()) o[o.size - 1] = o.last() + t; a = e; e = b.next() }; return o }
@Composable
fun StickersPanel(vm: EditorVm) { var c by remember { mutableIntStateOf(0) }; val mine = remember { mutableStateListOf<File>().apply { addAll(vm.store.stickers.listFiles()?.sortedByDescending { it.name } ?: emptyList()) } }; PanelHead("Çıkartmalar", null, { vm.show(null) }); HRow { Chip("Benimkiler", c == 0) { c = 0 }; Chip("Şekiller", c == 1) { c = 1 }; emoji.forEachIndexed { i, e -> Chip(e.first, c == i + 2) { c = i + 2 } } }
    Box(Modifier.fillMaxWidth().height(180.dp).padding(horizontal = 10.dp)) { when (c) { 0 -> if (mine.isEmpty()) T("Henüz çıkartma yok. Bir konuyu seçip Seç > Çıkartma olarak sakla deyin; burada birikir.", Modifier.padding(6.dp, 14.dp), color = C.sub) else LazyVerticalGrid(GridCells.Adaptive(72.dp)) { items(mine) { f -> val b = remember(f) { android.graphics.BitmapFactory.decodeFile(f.path, android.graphics.BitmapFactory.Options().apply { inSampleSize = 4 }) }; Box(Modifier.padding(4.dp).aspectRatio(1f).clip(RoundedCornerShape(8.dp)).background(C.raised).combinedClickable(onLongClick = { f.delete(); mine.remove(f); vm.toast = "Çıkartma silindi" }) { vm.addSticker(f) }) { if (b != null) Image(b.asImageBitmap(), "Çıkartma", Modifier.fillMaxSize().padding(4.dp)) } } }
        1 -> LazyVerticalGrid(GridCells.Adaptive(72.dp)) { items(ShapeSpec.names.size) { i -> val b = remember(i) { vm.render.shape(ShapeSpec(i, 90f, if (i == 6 || i == 7) 45f else 90f, "BDBBB6", if (i == 7) "BDBBB6" else "", 6f, 16f)) }; Column(Modifier.padding(4.dp).clip(RoundedCornerShape(8.dp)).background(C.raised).clickable { vm.addShape(i) }.padding(6.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) { Image(b.asImageBitmap(), null, Modifier.size(34.dp)); T(ShapeSpec.names[i], size = 11, max = 1) } } }
        else -> { val g = remember(c) { graphemes(emoji[c - 2].second) }; LazyVerticalGrid(GridCells.Adaptive(54.dp)) { items(g) { e -> Box(Modifier.aspectRatio(1f).clip(RoundedCornerShape(8.dp)).clickable { vm.addEmoji(e) }, Alignment.Center) { androidx.compose.material3.Text(e, fontSize = 30.sp) } } } } } } }

@Composable
fun SelPanel(vm: EditorVm) { val on = vm.doc.sel; val u = (vm.doc.w + vm.doc.h) / 2000f; var r by remember { mutableFloatStateOf((8 * u).coerceAtLeast(2f)) }; PanelHead("Seçimi düzenle", null, { vm.show(null) })
    if (!on) T("Önce bir seçim yapın.", Modifier.padding(14.dp, 4.dp), color = C.sub)
    Sl("Miktar", r, 1f, 300f, 8f, curve = 2f, unit = " px") { r = it }
    FlowRow(Modifier.padding(12.dp, 4.dp, 12.dp, 14.dp), Arrangement.spacedBy(6.dp), Arrangement.spacedBy(6.dp)) { fun g(n: String, c: String) = n to c; listOf(g("Tüy yumuşat", "sel type=feather r=$r"), g("Genişlet", "sel type=grow r=$r"), g("Daralt", "sel type=grow r=-$r"), g("Pürüzsüzleştir", "sel type=smooth r=$r"), g("Kenar bandı", "sel type=border r=$r"), g("Kenarı iyileştir (saç)", "sel type=refine r=$r")).forEach { (n, c) -> Chip(n, false) { if (on) vm.run(c, text = n) } } }
    HRow(Modifier.padding(bottom = 14.dp)) { Chip("Ten rengi", false) { vm.run("sel type=skin op=${vm.selOp}") }; Chip("Gölgeler", false) { vm.run("sel type=tone range=0 op=${vm.selOp}") }; Chip("Orta tonlar", false) { vm.run("sel type=tone range=1 op=${vm.selOp}") }; Chip("Vurgular", false) { vm.run("sel type=tone range=2 op=${vm.selOp}") }; Chip("Ön rengi ara", false) { vm.run("sel type=range color=${vm.fg} tol=${vm.tol * 1.6f} op=${vm.selOp}") } } }

@Composable
fun AiPanel(vm: EditorVm) { PanelHead("Akıllı araçlar", null, { vm.show(null) }); T("Hepsi telefonunuzda çalışır; fotoğraf hiçbir yere gönderilmez.", Modifier.padding(horizontal = 14.dp), 13, C.sub)
    Column(Modifier.padding(6.dp, 6.dp, 6.dp, 12.dp)) { Item(Ico.Person, "Arka planı kaldır", "Konu kalır, zemin maskelenir; maskeyi sonradan düzeltebilirsiniz") { val l = vm.doc.cur; if (l == null || l.isAdj || l.isGroup) vm.toast = "Fotoğraf katmanını seçin" else { vm.show(null); vm.subject("remove") } }; Item(Ico.Select, "Konuyu seç", "İnsan, hayvan veya nesne") { vm.show(null); vm.subject("select") }; Item(Ico.Layers, "Konuyu yeni katmana al", "Arkasına yazı veya efekt koymak için") { vm.show(null); vm.subject("layer") }; Item(Ico.Invert, "Arka planı seç", "Zemini bulanıklaştırmak veya renklendirmek için") { vm.show(null); vm.subject("bg") }; Item(Ico.Spot, "Nesne sil", "Üstünü boyayın, çevreye göre doldurulsun") { vm.pick(Tool.SPOT) }; Item(Ico.Heal, "Seçimi doldur", if (vm.doc.sel) "Seçili alan çevredeki dokuyla dolar" else "Önce silinecek alanı seçin") { if (vm.doc.sel) { vm.show(null); vm.run("cafill", text = "Dolduruluyor") { if (it != "ok") vm.toast = "Doldurulamadı: görüntü katmanı seçili olmalı" } } } } }
@Composable
fun Item(i: androidx.compose.ui.graphics.vector.ImageVector, t: String, s: String = "", on: Boolean = false, c: () -> Unit) = Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(onClick = c).padding(10.dp, 9.dp), verticalAlignment = Alignment.CenterVertically) { Ic(i, null, if (on) C.accent else C.text); Spacer(Modifier.width(14.dp)); Column { T(t, size = 15); if (s.isNotEmpty()) T(s, size = 12, color = C.sub) } }

@Composable
fun HistoryPanel(vm: EditorVm) { PanelHead("Geçmiş", null, { vm.show(null) }); val d = vm.doc; Column(Modifier.heightIn(max = 280.dp).verticalScroll(rememberScrollState(Int.MAX_VALUE)).padding(horizontal = 6.dp)) { Row(Modifier.fillMaxWidth().clickable(enabled = d.undo > 0) { vm.run("undo n=${d.undo}") }.padding(10.dp)) { T("Başlangıç", color = if (d.undo == 0) C.accent else C.text) }; d.hist.forEachIndexed { i, n -> Row(Modifier.fillMaxWidth().clickable(enabled = i < d.undo - 1) { vm.run("undo n=${d.undo - 1 - i}") }.padding(10.dp)) { T(n, color = if (i == d.undo - 1) C.accent else C.text) } }; d.redoHist.forEachIndexed { i, n -> Row(Modifier.fillMaxWidth().clickable { vm.run("redo n=${i + 1}") }.padding(10.dp)) { T(n, color = C.sub) } } } }

@Composable
fun MacroPanel(vm: EditorVm) { var l by remember { mutableStateOf(vm.store.macros()) }; PanelHead("Adım kaydı", null, { vm.show(null) }); T("Yaptığınız ayar ve filtreleri kaydedin, başka fotoğrafa tek dokunuşla uygulayın.", Modifier.padding(horizontal = 14.dp), 13, C.sub); Row(Modifier.padding(14.dp, 10.dp)) { Btn("Yeni kayıt başlat", true, icon = Ico.Rec) { vm.startRec() } }
    Column(Modifier.heightIn(max = 200.dp).verticalScroll(rememberScrollState()).padding(horizontal = 6.dp)) { if (l.isEmpty()) T("Henüz kayıt yok.", Modifier.padding(8.dp), color = C.sub); l.forEachIndexed { i, m -> Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { vm.play(m.second) }.padding(start = 10.dp), verticalAlignment = Alignment.CenterVertically) { Ic(Ico.Play, null, C.accent); Column(Modifier.weight(1f).padding(12.dp, 6.dp)) { T(m.first); T("${m.second.size} adım", size = 12, color = C.sub) }; IconBtn(Ico.Trash, "Kaydı sil", tint = C.sub) { l = l.filterIndexed { j, _ -> j != i }; vm.store.saveMacros(l) } } } } }

@Composable
fun SizePanel(vm: EditorVm) { val d = vm.doc; var w by remember { mutableStateOf("${d.w}") }; var h by remember { mutableStateOf("${d.h}") }; var canvas by remember { mutableStateOf(false) }; var lock by remember { mutableStateOf(true) }; var a by remember { mutableIntStateOf(4) }; val W = w.toIntOrNull() ?: 0; val H = h.toIntOrNull() ?: 0; val ok = W in 1..12000 && H in 1..12000 && W.toLong() * H <= 80_000_000L
    PanelHead(if (canvas) "Tuval boyutu" else "Görüntü boyutu", { vm.show(null) }, if (ok) ({ vm.show(null); vm.run(if (canvas) "canvas w=$W h=$H ax=${a % 3 / 2f} ay=${a / 3 / 2f}" else "resize w=$W h=$H", text = "Boyutlandırılıyor") }) else null)
    HRow { Chip("Görüntü", !canvas) { canvas = false }; Chip("Tuval", canvas) { canvas = true }; if (!canvas) Chip("Oranı koru", lock) { lock = !lock } }
    Row(Modifier.padding(14.dp, 10.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { Field(w, Modifier.width(96.dp), number = true) { t -> w = t.filter(Char::isDigit).take(5); if (lock && !canvas) w.toIntOrNull()?.let { h = "${(it.toLong() * d.h / d.w).coerceAtLeast(1)}" } }; T("×"); Field(h, Modifier.width(96.dp), number = true) { t -> h = t.filter(Char::isDigit).take(5); if (lock && !canvas) h.toIntOrNull()?.let { w = "${(it.toLong() * d.w / d.h).coerceAtLeast(1)}" } }; T("piksel", color = C.sub); if (canvas) Column { for (y in 0..2) Row { for (x in 0..2) Box(Modifier.padding(1.dp).size(22.dp).background(if (a == y * 3 + x) C.accent else C.raised).clickable { a = y * 3 + x }) } } }
    if (!ok) T("En çok 12000 piksel kenar ve 80 megapiksel.", Modifier.padding(14.dp, 0.dp, 14.dp, 8.dp), 13, C.danger)
    HRow(Modifier.padding(bottom = 14.dp)) { if (!canvas) listOf(25, 50, 75, 150, 200).forEach { p -> Chip("%$p", false) { w = "${d.w * p / 100}"; h = "${d.h * p / 100}" } } else listOf("Kare" to 1f, "4:5" to .8f, "9:16" to .5625f, "16:9" to 1.7778f).forEach { (n, r) -> Chip("Sığdır $n", false) { val m = if (d.w / d.h.toFloat() > r) d.w to (d.w / r).roundToInt() else (d.h * r).roundToInt() to d.h; w = "${m.first}"; h = "${m.second}" } } } }

@Composable
fun ExportPanel(vm: EditorVm) { val c = LocalContext.current; var f by remember { mutableStateOf("jpg") }; var q by remember { mutableFloatStateOf(92f) }; var s by remember { mutableFloatStateOf(100f) }; var done by remember { mutableStateOf("") }; val d = vm.doc; PanelHead("Dışa aktar", { vm.show(null) }, null)
    HRow { listOf("jpg" to "JPG", "png" to "PNG (şeffaf)", "webp" to "WebP", "psd" to "PSD (katmanlı)").forEach { Chip(it.second, f == it.first) { f = it.first; done = "" } } }; if (f == "jpg" || f == "webp") Sl("Kalite", q, 10f, 100f, 92f) { q = it; done = "" }; if (f != "psd") Sl("Boyut", s, 10f, 200f, 100f, unit = "%") { s = it; done = "" }
    T(if (f == "psd") "${d.w} × ${d.h}, ${d.layers.size} katman. Photoshop ve benzeri programlarda açılır." else "${(d.w * s / 100).toInt()} × ${(d.h * s / 100).toInt()} piksel", Modifier.padding(14.dp, 4.dp), 13, C.sub); if (done.isNotEmpty()) T(done, Modifier.padding(14.dp, 4.dp), 14, C.accent)
    Row(Modifier.padding(14.dp, 8.dp, 14.dp, 16.dp), Arrangement.spacedBy(10.dp)) { val ok = s / 100 * d.w * (s / 100 * d.h) < 90_000_000f || f == "psd"; Btn("Kaydet", true, Modifier.weight(1f), Ico.Export, enabled = ok) { vm.export(f, q.roundToInt(), if (f == "psd") 1f else s / 100, false) { u, n -> done = if (u == null) "Kaydedilemedi. $n" else (if (f == "psd") "İndirilenler/PicView klasörüne kaydedildi. " else "Galeride PicView albümüne kaydedildi. ") + n } }; Btn("Paylaş", false, Modifier.weight(1f), Ico.Share, enabled = ok) { vm.export(f, q.roundToInt(), if (f == "psd") 1f else s / 100, true) { u, n -> if (u == null) done = "Hazırlanamadı. $n" else c.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND).setType(if (f == "psd") "application/octet-stream" else "image/*").putExtra(android.content.Intent.EXTRA_STREAM, u).addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION), "Paylaş")) } } } }

@Composable
fun LutPick(vm: EditorVm, cur: String?, set: (String) -> Unit) { var n by remember { mutableIntStateOf(0) }; val fs = remember(n) { vm.store.luts.listFiles()?.sortedBy { it.name } ?: emptyList() }; val pick = rememberPicker("*/*") { u -> val nm = Img.name(vm.getApplication(), u) ?: "x.cube"; if (!nm.endsWith(".cube", true)) vm.toast = ".cube dosyası seçin" else { val f = File(vm.store.luts, nm); if (Img.copy(vm.getApplication(), u, f)) { n++; vm.ask("adjtest cmd=" + enc("lut file=" + enc(f.path))) { if (it == "ok") set(f.path) else { f.delete(); n++; vm.toast = "Bu LUT okunamadı (3B .cube olmalı)" } } } } }; HRow(Modifier.padding(vertical = 6.dp)) { Chip("+ .cube ekle", false) { pick() }; fs.forEach { f -> Chip(f.nameWithoutExtension, cur == f.path) { set(f.path) } } } }

@Composable
fun rememberPicker(mime: String, got: (android.net.Uri) -> Unit): () -> Unit { val g by rememberUpdatedState(got); val l = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.GetContent()) { u -> if (u != null) g(u) }; return { runCatching { l.launch(mime) } } }

/** Düz iletişim kutusu */
@Composable
fun Dlg(title: String, close: () -> Unit, ok: String, onOk: () -> Unit, danger: Boolean = false, content: @Composable ColumnScope.() -> Unit) = androidx.compose.ui.window.Dialog(close) { Column(Modifier.widthIn(max = 420.dp).clip(RoundedCornerShape(12.dp)).background(C.panel).padding(18.dp)) { T(title, size = 17, w = FontWeight.SemiBold); Spacer(Modifier.height(12.dp)); content(); Spacer(Modifier.height(16.dp)); Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp, Alignment.End)) { Btn("Vazgeç", onClick = close); Btn(ok, !danger, danger = danger, onClick = onOk) } } }
