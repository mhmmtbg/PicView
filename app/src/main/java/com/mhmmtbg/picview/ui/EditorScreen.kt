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
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.viewinterop.AndroidView
import kotlin.math.roundToInt

@Composable
fun EditorScreen(vm: EditorVm, exit: () -> Unit) {
    val cfg = LocalConfiguration.current; val wide = cfg.screenWidthDp >= 720; var menu by remember { mutableStateOf(false) }; val p = vm.panel
    BackHandler { when { menu -> menu = false; vm.compare -> vm.holdCompare(false); p is Panel.AdjEdit -> vm.endAdj(false); p is Panel.FilterEdit -> { vm.run("fcancel"); vm.show(Panel.Filters) }; p is Panel.Style -> { vm.show(Panel.Layers); vm.run("drop") }; p is Panel.ColorP -> vm.colorDone(p); p != null -> vm.show(null); vm.tool == Tool.TRANSFORM -> vm.endTransform(false); vm.tool == Tool.LIQUIFY -> { vm.run("lqend ok=0"); vm.lqOff() }; vm.tool != Tool.MOVE -> vm.pick(Tool.MOVE); else -> vm.close(exit) } }
    Column(Modifier.fillMaxSize().background(C.panel).systemBarsPadding().imePadding()) {
        TopBar(vm, menu, { menu = it }) { vm.close(exit) }
        Row(Modifier.weight(1f)) {
            Column(Modifier.weight(1f)) {
                Box(Modifier.weight(1f).fillMaxWidth().clip(androidx.compose.ui.graphics.RectangleShape)) {
                    AndroidView({ CanvasView(it, vm) }, Modifier.fillMaxSize()); val lt = C.light; LaunchedEffect(lt) { vm.redraw() }
                    vm.recording?.let { r -> Row(Modifier.align(Alignment.TopCenter).padding(top = 8.dp).clip(RoundedCornerShape(8.dp)).background(C.panel).padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) { var ask by remember { mutableStateOf(false) }; Box(Modifier.size(10.dp).clip(CircleShape).background(C.danger)); T("  Kaydediliyor: ${r.size} adım", size = 13); IconBtn(Ico.Check, "Kaydı bitir") { ask = true }; if (ask) { var n by remember { mutableStateOf("Kaydım") }; Dlg("Kaydın adı", { ask = false; vm.stopRec(null) }, "Kaydet", { ask = false; vm.stopRec(n.ifBlank { "Kaydım" }) }) { Field(n, Modifier.fillMaxWidth()) { n = it } } } } }
                    if (vm.editMask) Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp).clip(RoundedCornerShape(8.dp)).background(C.panel).padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) { T("Maske: siyah gizler, beyaz gösterir", size = 13); IconBtn(Ico.Swap, "Siyah-beyaz değiştir") { vm.swapColors() }; IconBtn(Ico.Check, "Maskeyi bitir", tint = C.accent) { vm.setMaskEdit(false) } }
                    vm.busy?.let { Row(Modifier.align(Alignment.Center).clip(RoundedCornerShape(8.dp)).background(C.panel).padding(16.dp, 12.dp), verticalAlignment = Alignment.CenterVertically) { androidx.compose.material3.CircularProgressIndicator(Modifier.size(20.dp), C.accent, 2.dp); Spacer(Modifier.width(12.dp)); T(it) } }
                }
                if (!wide && p != null) Sheet { PanelBody(vm, p, false) } else if (p == null) ToolOptions(vm)
                if (p == null || wide) Rail(vm)
            }
            if (wide && p != null) Column(Modifier.width(360.dp).fillMaxHeight().background(C.panel).border(1.dp, C.line)) { PanelBody(vm, p, true) }
        }
    }
}
@Composable private fun Sheet(c: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxWidth().background(C.panel)) { Box(Modifier.fillMaxWidth().height(1.dp).background(C.line)); c() }

@Composable
private fun ColumnScope.PanelBody(vm: EditorVm, p: Panel, tall: Boolean) { when (p) { Panel.Layers -> LayersPanel(vm, tall); Panel.Adjust -> AdjustPanel(vm); is Panel.AdjEdit -> key(p.id) { AdjEditPanel(vm, p) }; Panel.Filters -> FiltersPanel(vm); is Panel.FilterEdit -> FilterEditPanel(vm, p); Panel.Looks -> LooksPanel(vm); is Panel.TextP -> TextPanel(vm, p); is Panel.ShapeP -> ShapePanel(vm, p); Panel.Stickers -> StickersPanel(vm); Panel.Export -> ExportPanel(vm); Panel.Size -> SizePanel(vm); is Panel.Style -> StylePanel(vm, p); Panel.SelMod -> SelPanel(vm); Panel.Ai -> AiPanel(vm); Panel.HistoryP -> HistoryPanel(vm); Panel.Macros -> MacroPanel(vm); is Panel.ColorP -> ColorPanel(vm, p) } }

@Composable
private fun TopBar(vm: EditorVm, menu: Boolean, set: (Boolean) -> Unit, back: () -> Unit) {
    val d = vm.doc; val b = vm.busy == null
    Row(Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconBtn(Ico.Back, "Kaydet ve çık", enabled = b, onClick = back); Spacer(Modifier.weight(1f)); IconBtn(Ico.Undo, "Geri al", enabled = b && (d.undo > 0 || vm.tool == Tool.TRANSFORM)) { vm.undo() }; IconBtn(Ico.Redo, "Yinele", enabled = b && d.redo > 0) { vm.redo() }
        Box(Modifier.size(44.dp).pointerInput(Unit) { awaitEachGesture { awaitFirstDown(); vm.holdCompare(true); waitForUpOrCancellation(); vm.holdCompare(false) } }, Alignment.Center) { Ic(Ico.Compare, "Özgünle karşılaştır (basılı tut)", if (vm.compare) C.accent else C.text) }
        IconBtn(Ico.Layers, "Katmanlar", vm.panel == Panel.Layers) { vm.show(if (vm.panel == Panel.Layers) null else Panel.Layers) }
        Box { IconBtn(Ico.More, "Menü") { set(true) }; androidx.compose.material3.DropdownMenu(menu, { set(false) }, containerColor = C.raised, shadowElevation = 0.dp, tonalElevation = 0.dp) { @Composable fun I(i: androidx.compose.ui.graphics.vector.ImageVector, n: String, c: () -> Unit) = androidx.compose.material3.DropdownMenuItem({ T(n, size = 15) }, { set(false); c() }, leadingIcon = { Ic(i, null) })
            I(Ico.File, "Taslağı kaydet") { vm.save { vm.toast = "Kaydedildi" } }; I(Ico.Resize, "Boyut") { vm.show(Panel.Size) }; I(Ico.Rot, "Tuvali sağa döndür") { vm.run("rotate deg=90") }; I(Ico.FlipH, "Tuvali yatay çevir") { vm.run("flip") }; I(Ico.Canvas, "Boş kenarları kırp") { vm.run("trimdoc") }; I(Ico.History, "Geçmiş") { vm.show(Panel.HistoryP) }; I(Ico.Rec, "Adım kaydı") { vm.show(Panel.Macros) }; I(Ico.Fit, "Ekrana sığdır") { vm.canvas?.fit() } } }
        Box(Modifier.padding(horizontal = 6.dp)) { Btn("Dışa aktar", true, enabled = b) { vm.show(Panel.Export) } }
    }
}

@Composable
private fun Rail(vm: EditorVm) {
    val photos = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(12)) { if (it.isNotEmpty()) vm.addPhotos(it) }; val t = vm.tool; val p = vm.panel
    Box(Modifier.fillMaxWidth().height(1.dp).background(C.line))
    HRow(Modifier.padding(vertical = 4.dp), 0.dp, 4.dp) {
        ToolBtn(Ico.Move, "Taşı", t == Tool.MOVE || t == Tool.HAND) { vm.pick(Tool.MOVE) }; ToolBtn(Ico.Transform, "Dönüştür", t == Tool.TRANSFORM) { if (t != Tool.TRANSFORM) vm.pick(Tool.TRANSFORM) }; ToolBtn(Ico.Select, "Seç", t.isSel) { if (!t.isSel) vm.pick(Tool.S_QUICK) }; ToolBtn(Ico.Crop, "Kırp", t == Tool.CROP || t == Tool.PCROP) { vm.pick(Tool.CROP) }
        ToolBtn(Ico.Magic, "Akıllı", p == Panel.Ai) { vm.show(Panel.Ai) }; ToolBtn(Ico.Adjust, "Ayar", p == Panel.Adjust) { vm.show(Panel.Adjust) }; ToolBtn(Ico.Looks, "Görünüm", p == Panel.Looks) { vm.show(Panel.Looks) }; ToolBtn(Ico.Filter, "Filtre", p == Panel.Filters) { vm.show(Panel.Filters) }
        ToolBtn(Ico.Heal, "Rötuş", t.isRetouch) { if (!t.isRetouch) vm.pick(Tool.SPOT) }; ToolBtn(Ico.Brush, "Fırça", t == Tool.BRUSH) { vm.pick(Tool.BRUSH) }; ToolBtn(Ico.Eraser, "Silgi", t == Tool.ERASER) { vm.pick(Tool.ERASER) }; ToolBtn(Ico.Text, "Yazı") { vm.addText() }; ToolBtn(Ico.Sticker, "Çıkartma", p == Panel.Stickers) { vm.show(Panel.Stickers) }; ToolBtn(Ico.PhotoAdd, "Resim") { photos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
        ToolBtn(Ico.Bucket, "Doldur", t == Tool.BUCKET || t == Tool.GRADIENT || t == Tool.PICKER) { vm.pick(Tool.BUCKET) }; ToolBtn(Ico.Liquify, "Sıvılaştır", t == Tool.LIQUIFY) { if (t != Tool.LIQUIFY) vm.pick(Tool.LIQUIFY) }
    }
}

private val selIcons = listOf(Tool.S_QUICK to Ico.Quick, Tool.S_WAND to Ico.Wand, Tool.S_LASSO to Ico.Lasso, Tool.S_POLY to Ico.Poly, Tool.S_PEN to Ico.Pen, Tool.S_RECT to Ico.Select, Tool.S_ELL to Ico.Ellipse, Tool.S_BRUSH to Ico.Brush)
private val retIcons = listOf(Tool.SPOT to Ico.Spot, Tool.HEAL to Ico.Heal, Tool.CLONE to Ico.Clone, Tool.SMOOTH to Ico.Skin, Tool.WHITEN to Ico.Tooth, Tool.DODGE to Ico.Dodge, Tool.BURN to Ico.Burn, Tool.SPONGE to Ico.Sponge, Tool.BLUR to Ico.Blur, Tool.SHARPEN to Ico.Sharp, Tool.SMUDGE to Ico.Smudge, Tool.MOSAIC to Ico.Mosaic, Tool.HISTORY to Ico.History)

@Composable
private fun ToolOptions(vm: EditorVm) {
    val t = vm.tool; val d = vm.doc; val b = vm.brush(); fun up(n: BrushCfg) { vm.brushes[t] = n }; var more by remember(t) { mutableStateOf(false) }
    Sheet {
        when {
            t == Tool.MOVE || t == Tool.HAND -> HRow(Modifier.padding(vertical = 6.dp)) { Chip("Dokununca seç", vm.autoSelect) { vm.autoSelect = !vm.autoSelect }; Chip("Gezin", t == Tool.HAND) { vm.pick(if (t == Tool.HAND) Tool.MOVE else Tool.HAND) }; listOf("Sola" to "h=l", "Yatay orta" to "h=c", "Sağa" to "h=r", "Üste" to "v=t", "Dikey orta" to "v=c", "Alta" to "v=b").forEach { (n, c) -> Chip(n, false) { vm.run("align $c") } } }
            t == Tool.TRANSFORM -> { PanelHead("Dönüştür", { vm.endTransform(false) }, { vm.endTransform(true) }) { IconBtn(Ico.FlipH, "Yatay çevir") { vm.canvas?.quadOp { q, x, _ -> for (i in 0..3) q[i * 2] = 2 * x - q[i * 2] } }; IconBtn(Ico.FlipV, "Dikey çevir") { vm.canvas?.quadOp { q, _, y -> for (i in 0..3) q[i * 2 + 1] = 2 * y - q[i * 2 + 1] } }; IconBtn(Ico.Rot, "90 derece döndür") { vm.canvas?.quadOp { q, x, y -> for (i in 0..3) { val X = q[i * 2] - x; val Y = q[i * 2 + 1] - y; q[i * 2] = x - Y; q[i * 2 + 1] = y + X } } } }
                HRow(Modifier.padding(bottom = 8.dp)) { Chip("Oranlı", !vm.freeTransform) { vm.freeTransform = false }; Chip("Serbest (perspektif)", vm.freeTransform) { vm.freeTransform = true }; Chip("Eğ (ızgara)", false) { vm.endTransform(true, false); vm.warpFrom() }; Chip("Tuvali kapla", false) { vm.canvas?.quadOp { q, _, _ -> val w = kotlin.math.hypot(q[2] - q[0], q[3] - q[1]); val h = kotlin.math.hypot(q[6] - q[0], q[7] - q[1]); val k = kotlin.math.max(d.w / w, d.h / h); val W = w * k / 2; val H = h * k / 2; val x = d.w / 2f; val y = d.h / 2f; floatArrayOf(x - W, y - H, x + W, y - H, x + W, y + H, x - W, y + H).copyInto(q) } }; Chip("Sıfırla", false) { vm.canvas?.resetTransform() } } }
            t == Tool.WARP -> { PanelHead("Eğ", { vm.pick(Tool.MOVE) }, { vm.canvas?.warpApply() }) { IconBtn(Ico.History, "Sıfırla") { vm.canvas?.warpReset() } }; HRow(Modifier.padding(bottom = 10.dp)) { fun q(x: Float) = 4 * x * (1 - x)
                val ps: List<Pair<String, (Float, Float) -> Pair<Float, Float>>> = listOf("Yay" to { u, v -> u to v - .3f * q(u) + .15f }, "Ters yay" to { u, v -> u to v + .3f * q(u) - .15f }, "Bayrak" to { u, v -> u to v + .16f * kotlin.math.sin(u * 6.2832f) }, "Kubbe" to { u, v -> u to v - .35f * q(u) * (1 - v) }, "Şişkin" to { u, v -> u + (u - .5f) * .5f * q(v) to v + (v - .5f) * .5f * q(u) }, "Bel" to { u, v -> u - (u - .5f) * .5f * q(v) to v }, "Yelpaze" to { u, v -> .5f + (u - .5f) * (1.35f - .7f * v) to v - .15f * q(u) })
                ps.forEach { (n, f) -> Chip(n, false) { vm.canvas?.warpSet(f) } } } }
            t == Tool.CROP -> { PanelHead("Kırp", { vm.pick(Tool.MOVE) }, { vm.canvas?.applyCrop(); vm.pick(Tool.MOVE) }) { IconBtn(Ico.Persp, "Perspektif kırp") { vm.pick(Tool.PCROP) } }; HRow { listOf("Serbest" to null, "Özgün" to d.w / d.h.toFloat(), "1:1" to 1f, "4:5" to .8f, "9:16" to .5625f, "16:9" to 16 / 9f, "3:4" to .75f, "4:3" to 4 / 3f, "2:3" to 2 / 3f, "3:2" to 1.5f, "A4" to .7071f).forEach { (n, a) -> Chip(n, vm.cropAspect == a) { vm.canvas?.setAspect(a) } } }; Sl("Düzelt", vm.cropAngle, -45f, 45f, 0f, .5f, unit = "°", labelW = 60.dp) { vm.cropAngle = it; vm.canvas?.invalidate() } }
            t == Tool.PCROP -> { PanelHead("Perspektif kırp", { vm.pick(Tool.MOVE) }, { vm.canvas?.applyCrop(); vm.pick(Tool.MOVE) }); T("Köşeleri belgenin, tablonun veya binanın köşelerine taşıyın.", Modifier.padding(14.dp, 0.dp, 14.dp, 12.dp), 13, C.sub) }
            t == Tool.LIQUIFY -> { PanelHead("Sıvılaştır", { vm.run("lqend ok=0"); vm.lqOff() }, { vm.run("lqend ok=1", text = "Uygulanıyor"); vm.lqOff() }); HRow { listOf("push" to "İt", "bloat" to "Şişir", "pucker" to "Daralt", "cw" to "Sağa bur", "ccw" to "Sola bur", "restore" to "Geri getir").forEach { Chip(it.second, vm.lqMode == it.first) { vm.lqMode = it.first } } }; Sl("Boyut", vm.lqSize, 10f, 2000f, 300f, curve = 2f, done = { vm.hint(0f) }) { vm.lqSize = it; vm.hint(it) }; Sl("Güç", vm.lqStr, 1f, 100f, 60f) { vm.lqStr = it } }
            t.isSel -> {
                HRow(Modifier.padding(top = 4.dp), 0.dp, 4.dp) { selIcons.forEach { (x, i) -> ToolBtn(i, x.label, t == x) { vm.pick(x) } }; ToolBtn(Ico.Person, "Konu") { vm.subject("select") } }
                HRow(Modifier.padding(vertical = 6.dp)) { if (t != Tool.S_BRUSH) listOf("new" to "Yeni", "add" to "Ekle", "sub" to "Çıkar", "int" to "Kesiştir").forEach { Chip(it.second, vm.selOp == it.first) { vm.selOp = it.first } } else { Chip("Ekle", !b.alt) { up(b.copy(alt = false)) }; Chip("Çıkar", b.alt) { up(b.copy(alt = true)) } }; if (t == Tool.S_POLY) Chip("Kapat", true) { vm.canvas?.polyDone() }; if (t == Tool.S_WAND) { Chip("Bitişik", vm.contiguous) { vm.contiguous = !vm.contiguous }; Chip("Tüm katmanlar", vm.sampleAll) { vm.sampleAll = !vm.sampleAll } }; Chip("Tümü", false) { vm.run("sel type=all") } }
                if (t == Tool.S_PEN) { T("Dokun: köşe. Dokunup sürükle: eğri. İlk noktaya dokun: yolu kapat.", Modifier.padding(horizontal = 14.dp), 13, C.sub); HRow(Modifier.padding(vertical = 6.dp)) { Chip("Seçime çevir", true) { vm.canvas?.penSelect() }; Swatch(vm.fg, true, 36) { vm.colorPick(vm.fg, { vm.fg = it }, null) }; Chip("Doldur", false) { vm.canvas?.penFill() }; Chip("Fırçayla çiz", false) { vm.canvas?.penStroke() }; Chip("Köşe / eğri", false) { vm.canvas?.penCorner() }; Chip("Son noktayı sil", false) { vm.canvas?.penUndo() }; Chip("Temizle", false) { vm.canvas?.penClear() } } }
                if (t == Tool.S_WAND || t == Tool.S_QUICK) Sl("Tolerans", vm.tol, 1f, 150f, 32f) { vm.tol = it }; if (t == Tool.S_QUICK || t == Tool.S_BRUSH) Sl("Boyut", b.size, 4f, 800f, 80f, curve = 2f, done = { vm.hint(0f) }) { up(b.copy(size = it)); vm.hint(it) }; if (t in listOf(Tool.S_RECT, Tool.S_ELL, Tool.S_LASSO, Tool.S_POLY, Tool.S_PEN)) Sl("Tüy", vm.selFeather, 0f, 200f, 0f, curve = 2f) { vm.selFeather = it }
                if (d.sel) HRow(Modifier.padding(bottom = 6.dp)) { Chip("Seçimi kaldır", false) { vm.run("sel type=none") }; Chip("Ters çevir", false) { vm.run("sel type=invert") }; Chip("Kenar...", false) { vm.show(Panel.SelMod) }; Chip("Maskeye çevir", false) { vm.run("maskadd mode=sel") }; Chip("Kopyala", false) { vm.run("via mode=copy") { if (it != "ok") vm.toast = "Görüntü katmanı seçin" } }; Chip("Kes", false) { vm.run("via mode=cut") { if (it != "ok") vm.toast = "Görüntü katmanı seçin" } }; Chip("Sil", false) { vm.run("clear") { if (it != "ok") vm.toast = "Görüntü katmanı seçin" } }; Chip("Doldur (çevreyle)", false) { vm.run("cafill", text = "Dolduruluyor") { if (it != "ok") vm.toast = "Doldurulamadı: görüntü katmanı seçin" } }; Chip("Renkle doldur", false) { vm.run("fill color=${vm.fg} target=${if (vm.editMask) 1 else 0}") }; Chip("Çıkartma olarak sakla", false) { vm.saveSticker() }; Chip("Fırça ucu yap", false) { vm.run("deftip") { if (it == "ok") { vm.brushes[Tool.BRUSH] = vm.brush(Tool.BRUSH).copy(tip = 5, spacing = 30f); vm.toast = "Seçim fırça ucu oldu"; vm.pick(Tool.BRUSH) } } } }
                else HRow(Modifier.padding(bottom = 6.dp)) { Chip("Renkten ve tondan seç...", false) { vm.show(Panel.SelMod) } }
            }
            t == Tool.BUCKET || t == Tool.GRADIENT || t == Tool.PICKER -> {
                HRow(Modifier.padding(vertical = 6.dp)) { listOf(Tool.BUCKET, Tool.GRADIENT, Tool.PICKER).forEach { x -> Chip(x.label, t == x) { vm.pick(x) } }; FgBg(vm); if (t == Tool.BUCKET) { Chip("Bitişik", vm.contiguous) { vm.contiguous = !vm.contiguous }; Chip("Tüm katmanlar", vm.sampleAll) { vm.sampleAll = !vm.sampleAll } } }
                if (t == Tool.BUCKET) Sl("Tolerans", vm.tol, 0f, 200f, 32f) { vm.tol = it }; if (t == Tool.GRADIENT) { HRow { listOf("Doğrusal", "Dairesel", "Açısal", "Yansıyan", "Elmas").forEachIndexed { i, n -> Chip(n, vm.gradType == i) { vm.gradType = i } }; Chip("Saydama", vm.gradTrans) { vm.gradTrans = !vm.gradTrans }; Chip("Ters", vm.gradRev) { vm.gradRev = !vm.gradRev }; Chip("Ön > arka renk", vm.gradStops.isEmpty()) { vm.gradStops = "" } }; GradRow(vm.gradStops) { vm.gradStops = it } }; if (t != Tool.PICKER) Sl("Opaklık", vm.fillOp, 1f, 100f, 100f) { vm.fillOp = it } else T("Renk almak için parmağınızı fotoğrafta gezdirin.", Modifier.padding(14.dp, 0.dp, 14.dp, 10.dp), 13, C.sub)
            }
            t.stroke -> {
                if (t.isRetouch) HRow(Modifier.padding(top = 4.dp), 0.dp, 4.dp) { retIcons.forEach { (x, i) -> ToolBtn(i, x.label, t == x) { vm.pick(x) } } }
                if (t == Tool.BRUSH) HRow(Modifier.padding(top = 6.dp)) { FgBg(vm); Chip("Damlalık", false) { vm.pick(Tool.PICKER) }; listOf("Yuvarlak", "Kare", "Tebeşir", "Sprey", "Kıl", "Özel").forEachIndexed { i, n -> Chip(n, b.tip == i) { if (i == 5) vm.toast = "Özel uç: bir alan seçip Seç > Fırça ucu yap deyin"; up(b.copy(tip = i)) } } }
                if (t == Tool.BRUSH && vm.presets.isNotEmpty()) HRow(Modifier.padding(top = 6.dp)) { vm.presets.forEach { (n, q) -> Chip(n, b == q) { up(q) } } }
                Sl("Boyut", b.size, 1f, 1500f, defBrush(t).size, curve = 2.5f, done = { vm.hint(0f) }) { up(b.copy(size = it)); vm.hint(it) }
                if (t == Tool.HEAL || t == Tool.CLONE) T("Kaynak için uzun basın, sonra hedefi boyayın.", Modifier.padding(horizontal = 14.dp), 13, C.sub); if (t == Tool.SPOT) T("Silinecek nesnenin üstünü tümüyle boyayın.", Modifier.padding(horizontal = 14.dp), 13, C.sub)
                if (t in listOf(Tool.BLUR, Tool.SHARPEN, Tool.SMUDGE, Tool.MOSAIC)) Sl("Güç", b.strength, 1f, 100f, 50f) { up(b.copy(strength = it)) } else if (t != Tool.SPOT) Sl("Opaklık", b.op, 1f, 100f, defBrush(t).op) { up(b.copy(op = it)) }
                if (t == Tool.SPONGE) HRow { Chip("Doygunlaştır", !b.alt) { up(b.copy(alt = false)) }; Chip("Soldur", b.alt) { up(b.copy(alt = true)) } }; if (t == Tool.DODGE || t == Tool.BURN) HRow { listOf("Gölgeler", "Orta tonlar", "Vurgular").forEachIndexed { i, n -> Chip(n, b.range == i) { up(b.copy(range = i)) } } }
                if (more) Column(Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState())) { Sl("Sertlik", b.hard, 0f, 100f, 70f) { up(b.copy(hard = it)) }; Sl("Akış", b.flow, 1f, 100f, 100f) { up(b.copy(flow = it)) }; Sl("Yumuşatma", b.smooth, 0f, 100f, 40f) { up(b.copy(smooth = it)) }; if (t == Tool.BRUSH || t == Tool.ERASER) { Sl("Aralık", b.spacing, 2f, 300f, 10f, curve = 2f) { up(b.copy(spacing = it)) }; Sl("Saçılma", b.scatter, 0f, 300f, 0f) { up(b.copy(scatter = it)) }; Sl("Boyut oynaması", b.jsize, 0f, 100f, 0f) { up(b.copy(jsize = it)) }; Sl("Açı", b.angle, -180f, 180f, 0f) { up(b.copy(angle = it)) }; Sl("Yuvarlaklık", b.round, 5f, 100f, 100f) { up(b.copy(round = it)) } }
                    HRow(Modifier.padding(vertical = 4.dp)) { Chip("Yatay simetri", b.sym and 1 != 0) { up(b.copy(sym = b.sym xor 1)) }; Chip("Dikey simetri", b.sym and 2 != 0) { up(b.copy(sym = b.sym xor 2)) }; if (t == Tool.SPOT || t == Tool.HEAL || t == Tool.CLONE) Chip("Tüm katmanlardan örnekle", b.all) { up(b.copy(all = !b.all)) } }; if (t == Tool.BRUSH) HRow(Modifier.padding(vertical = 4.dp)) { Specs.blends.take(28).forEachIndexed { i, n -> Chip(n, b.blend == i) { up(b.copy(blend = i)) } } } }
                if (more && t == Tool.BRUSH) { var ask by remember { mutableStateOf(false) }; HRow(Modifier.padding(vertical = 4.dp)) { Chip("Fırçayı sakla", false) { if (b.tip == 5) vm.toast = "Özel uçlu fırça henüz saklanamıyor" else ask = true }; vm.presets.firstOrNull { it.second == b }?.let { q -> Chip("“${q.first}” fırçasını sil", false) { vm.storePresets(vm.presets - q) } } }; if (ask) { var n by remember { mutableStateOf("Fırça ${vm.presets.size + 1}") }; Dlg("Fırça adı", { ask = false }, "Sakla", { vm.storePresets(vm.presets.filter { it.first != n } + (n.ifBlank { "Fırça" } to b)); ask = false }) { Field(n, Modifier.fillMaxWidth()) { n = it } } } }
                Row(Modifier.fillMaxWidth().height(34.dp).clickable { more = !more }, Arrangement.Center, Alignment.CenterVertically) { T(if (more) "Daha az" else "Fırça ayrıntıları", size = 13, color = C.sub); Spacer(Modifier.width(6.dp)); Ic(if (more) Ico.Down else Ico.Up, null, C.sub, 16.dp) }
            }
        }
    }
}
@Composable private fun FgBg(vm: EditorVm) { Swatch(vm.fg, true, 36) { vm.colorPick(vm.fg, { vm.fg = it }, null) }; Swatch(vm.bgc, false, 36) { vm.colorPick(vm.bgc, { vm.bgc = it }, null) }; IconBtn(Ico.Swap, "Renkleri değiştir", size = 36.dp) { vm.swapColors() } }
