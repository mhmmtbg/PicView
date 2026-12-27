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
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.lazy.grid.items
import com.mhmmtbg.picview.BuildConfig
import com.mhmmtbg.picview.data.Project
import java.io.File
import kotlin.math.roundToInt

private val only = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)

@Composable
fun HomeScreen(vm: EditorVm) {
    var list by remember { mutableStateOf(vm.store.list()) }; var page by remember { mutableStateOf("") }; var photos by remember { mutableStateOf<List<Uri>>(emptyList()) }; var act by remember { mutableStateOf<Project?>(null) }; val ctx = LocalContext.current; var cam by remember { mutableStateOf<Uri?>(null) }
    val one = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { if (it != null) vm.openPhoto(it) }; val many = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(9)) { if (it.size > 1) { photos = it; page = "kolaj" } else if (it.size == 1) vm.toast = "Kolaj için en az iki fotoğraf seçin" }
    val take = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { if (it) cam?.let(vm::openPhoto) }; val file = rememberPicker("*/*") { vm.openPhoto(it) }
    if (page == "tuval") { NewCanvas(vm) { page = "" }; return }; if (page == "kolaj") { CollageScreen(vm, photos) { page = "" }; return }; if (page == "ayar") { SettingsScreen(vm) { page = "" }; return }
    Box(Modifier.fillMaxSize().background(C.bg)) {
        LazyVerticalGrid(GridCells.Adaptive(150.dp), Modifier.fillMaxSize().systemBarsPadding(), contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 24.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            item(span = { GridItemSpan(maxLineSpan) }) { Column { Row(Modifier.height(56.dp), verticalAlignment = Alignment.CenterVertically) { T("PicView", Modifier.weight(1f), 26, w = FontWeight.SemiBold); IconBtn(Ico.Settings, "Ayarlar") { page = "ayar" } }
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(C.accent).clickable { one.launch(only) }.padding(18.dp, 20.dp), verticalAlignment = Alignment.CenterVertically) { Ic(Ico.Photo, null, C.onAccent, 28.dp); Spacer(Modifier.width(14.dp)); T("Fotoğraf düzenle", size = 19, color = C.onAccent, w = FontWeight.SemiBold) }; Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) { @Composable fun RowScope.Q(i: androidx.compose.ui.graphics.vector.ImageVector, n: String, c: () -> Unit) = Column(Modifier.weight(1f).height(76.dp).clip(RoundedCornerShape(12.dp)).background(C.panel).clickable(onClick = c), Arrangement.Center, Alignment.CenterHorizontally) { Ic(i, null); Spacer(Modifier.height(6.dp)); T(n, size = 13, max = 1) }
                    Q(Ico.Canvas, "Boş tuval") { page = "tuval" }; Q(Ico.Collage, "Kolaj") { many.launch(only) }; Q(Ico.Camera, "Kamera") { val u = androidx.core.content.FileProvider.getUriForFile(ctx, "com.mhmmtbg.picview.files", File(ctx.cacheDir, "kamera_${System.currentTimeMillis()}.jpg")); cam = u; runCatching { take.launch(u) }.onFailure { vm.toast = "Kamera uygulaması bulunamadı" } }; Q(Ico.File, "PSD / dosya") { file() } }
                T("Taslaklar", Modifier.padding(top = 22.dp), 17, w = FontWeight.SemiBold); if (list.isEmpty()) T("Düzenledikleriniz burada durur. Çıkarken kendiliğinden kaydedilir.", Modifier.padding(top = 6.dp), color = C.sub) } }
            items(list, key = { it.id }) { p -> val b = remember(p.id, p.time) { android.graphics.BitmapFactory.decodeFile(p.thumb.path) }; Column(Modifier.combinedClickable(onLongClick = { act = p }) { vm.openProject(p) }) { Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(12.dp)).background(C.panel), Alignment.Center) { if (b != null) Image(b.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }; Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { T(p.name, max = 1, w = FontWeight.Medium); T("${p.w} × ${p.h}", size = 12, color = C.sub) }; IconBtn(Ico.More, "Taslak seçenekleri", size = 40.dp) { act = p } } } }
        }
        vm.busy?.let { Box(Modifier.fillMaxSize().background(C.bg.copy(alpha = .8f)).clickable(enabled = true) {}, Alignment.Center) { Row(verticalAlignment = Alignment.CenterVertically) { androidx.compose.material3.CircularProgressIndicator(Modifier.size(22.dp), C.accent, 2.dp); Spacer(Modifier.width(12.dp)); T(it, size = 16) } } }
    }
    act?.let { p -> var n by remember(p.id) { mutableStateOf(p.name) }; Dlg("Taslak", { act = null }, "Kaydet", { vm.store.meta(p.copy(name = n.ifBlank { p.name })); act = null; list = vm.store.list() }) { Field(n, Modifier.fillMaxWidth()) { n = it }; Spacer(Modifier.height(10.dp)); Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) { Btn("Kopyala", modifier = Modifier.weight(1f)) { vm.store.duplicate(p); act = null; list = vm.store.list() }; var sure by remember { mutableStateOf(false) }; Btn(if (sure) "Emin misiniz?" else "Sil", modifier = Modifier.weight(1f), danger = true) { if (sure) { vm.store.delete(p); act = null; list = vm.store.list() } else sure = true } } } }
}

@Composable
private fun Page(title: String, back: () -> Unit, content: @Composable ColumnScope.() -> Unit) { BackHandler(onBack = back); Column(Modifier.fillMaxSize().background(C.bg).systemBarsPadding().imePadding()) { Row(Modifier.height(56.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) { IconBtn(Ico.Back, "Geri", onClick = back); T(title, Modifier.padding(start = 6.dp), 19, w = FontWeight.SemiBold) }; content() } }

private class Sz(val n: String, val w: Int, val h: Int)
private val sizes = listOf(Sz("Kare gönderi", 1080, 1080), Sz("Dikey gönderi", 1080, 1350), Sz("Hikâye / Reels", 1080, 1920), Sz("YouTube küçük resmi", 1280, 720), Sz("Full HD", 1920, 1080), Sz("4K", 3840, 2160), Sz("Profil resmi", 800, 800), Sz("Kapak", 1640, 924), Sz("A4 (300 dpi)", 2480, 3508), Sz("A5 (300 dpi)", 1748, 2480), Sz("Çıkartma", 512, 512), Sz("Telefon duvar kâğıdı", 1440, 3200))
@Composable
private fun NewCanvas(vm: EditorVm, back: () -> Unit) = Page("Boş tuval", back) {
    var w by remember { mutableStateOf("1080") }; var h by remember { mutableStateOf("1080") }; var bg by remember { mutableStateOf("FFFFFF") }; val W = w.toIntOrNull() ?: 0; val H = h.toIntOrNull() ?: 0; val ok = W in 1..12000 && H in 1..12000 && W.toLong() * H <= 80_000_000L
    LazyVerticalGrid(GridCells.Adaptive(140.dp), Modifier.weight(1f), contentPadding = PaddingValues(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { items(sizes) { s -> val on = W == s.w && H == s.h; Column(Modifier.clip(RoundedCornerShape(12.dp)).background(C.panel).border(if (on) 2.dp else 1.dp, if (on) C.accent else C.panel, RoundedCornerShape(12.dp)).clickable { w = "${s.w}"; h = "${s.h}" }.padding(12.dp)) { Box(Modifier.height(56.dp), Alignment.BottomStart) { val m = maxOf(s.w, s.h) / 54f; Box(Modifier.size((s.w / m).dp, (s.h / m).dp).border(1.5.dp, C.sub, RoundedCornerShape(3.dp))) }; T(s.n, Modifier.padding(top = 8.dp), max = 1, w = FontWeight.Medium); T("${s.w} × ${s.h}", size = 12, color = C.sub) } } }
    Column(Modifier.background(C.panel).padding(16.dp)) { Row(verticalAlignment = Alignment.CenterVertically) { Field(w, Modifier.width(96.dp), number = true) { w = it.filter(Char::isDigit).take(5) }; T("  ×  "); Field(h, Modifier.width(96.dp), number = true) { h = it.filter(Char::isDigit).take(5) }; Spacer(Modifier.width(14.dp)); HRow(pad = 0.dp) { listOf("FFFFFF", "000000", "").forEach { Swatch(it, bg == it, 40) { bg = it } } } }; T(if (!ok) "En çok 12000 piksel kenar ve 80 megapiksel." else if (bg.isEmpty()) "Saydam zemin" else " ", Modifier.padding(vertical = 6.dp), 13, if (ok) C.sub else C.danger); Btn("Oluştur", true, Modifier.fillMaxWidth(), enabled = ok) { vm.newDoc(W, H, bg.ifEmpty { "none" }) } }
}

@Composable
private fun SettingsScreen(vm: EditorVm, back: () -> Unit) = Page("Ayarlar", back) {
    var ms by remember { mutableIntStateOf(vm.prefs.maxSide) }; val ctx = LocalContext.current; val crash = remember { File(ctx.filesDir, "crash.txt") }; var has by remember { mutableStateOf(crash.exists()) }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) { Sw("Açık tema", C.light) { C.light = it; vm.prefs.light = it }; T("Koyu tema düzenleme için önerilir: renkler daha doğru algılanır.", size = 13, color = C.sub); Spacer(Modifier.height(20.dp))
        T("Fotoğraf açılış çözünürlüğü (uzun kenar)", size = 15); Row(Modifier.padding(vertical = 8.dp), Arrangement.spacedBy(6.dp)) { listOf(2048 to "2048", 3072 to "3072", 4096 to "4096", 12000 to "Özgün").forEach { (v, n) -> Chip(n, ms == v) { ms = v; vm.prefs.maxSide = v } } }; T("Yüksek değer daha ayrıntılı ama daha yavaştır.", size = 13, color = C.sub); Spacer(Modifier.height(20.dp))
        T("Tuval hareketleri", size = 15, w = FontWeight.SemiBold); listOf("İki parmak" to "yakınlaştır, döndür, kaydır", "İki parmakla dokun" to "geri al", "Üç parmakla dokun" to "yinele", "Taşı aracında çift dokun" to "yazıyı düzenle / ekrana sığdır", "Kaydırıcı değerine dokun" to "varsayılana dön", "Kalem" to "basınca duyarlı").forEach { (a, b) -> Row(Modifier.padding(vertical = 5.dp)) { T(a, Modifier.width(170.dp), color = C.sub); T(b) } }
        if (has) { Spacer(Modifier.height(20.dp)); T("Son çökme kaydı var", size = 15); Row(Modifier.padding(vertical = 8.dp), Arrangement.spacedBy(8.dp)) { Btn("Kopyala") { (ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText("PicView", crash.readText())); vm.toast = "Kopyalandı" }; Btn("Sil") { crash.delete(); has = false } } }
        Spacer(Modifier.height(24.dp)); T("PicView ${BuildConfig.VERSION_NAME}. İnternet izni yoktur; fotoğraflarınız cihazda kalır.", size = 13, color = C.sub) }
}

/** Izgara düzenleri: x, y, genişlik, yükseklik (0..1). */
private fun layouts(n: Int): List<List<FloatArray>> {
    fun g(r: List<Int>, t: Boolean = false): List<FloatArray> { val o = ArrayList<FloatArray>(); r.forEachIndexed { y, c -> repeat(c) { x -> val a = floatArrayOf(x / c.toFloat(), y / r.size.toFloat(), 1f / c, 1f / r.size); o += if (t) floatArrayOf(a[1], a[0], a[3], a[2]) else a } }; return o }
    fun side(k: Float, m: Int, t: Boolean = false) = listOf(floatArrayOf(0f, 0f, k, 1f)) + (0 until m).map { floatArrayOf(k, it / m.toFloat(), 1 - k, 1f / m) }.let { l -> l }.let { l -> if (t) l else l }.let { it }
    fun flip(l: List<FloatArray>) = l.map { floatArrayOf(it[1], it[0], it[3], it[2]) }
    val r = when (n) { 2 -> listOf(g(listOf(1, 1)), g(listOf(2)), side(.62f, 1), flip(side(.62f, 1))); 3 -> listOf(g(listOf(1, 2)), g(listOf(2, 1)), side(.6f, 2), flip(side(.6f, 2)), g(listOf(3)), g(listOf(1, 1, 1))); 4 -> listOf(g(listOf(2, 2)), side(.65f, 3), flip(side(.65f, 3)), g(listOf(1, 3)), g(listOf(1, 2, 1)), g(listOf(1, 1, 1, 1))); 5 -> listOf(g(listOf(2, 3)), g(listOf(3, 2)), g(listOf(2, 3), true), g(listOf(1, 2, 2)), side(.6f, 4)); 6 -> listOf(g(listOf(2, 2, 2)), g(listOf(3, 3)), g(listOf(1, 2, 3)), g(listOf(3, 1, 2))); 7 -> listOf(g(listOf(2, 3, 2)), g(listOf(3, 1, 3)), g(listOf(2, 3, 2), true)); 8 -> listOf(g(listOf(3, 2, 3)), g(listOf(2, 2, 2, 2)), g(listOf(4, 4))); else -> listOf(g(listOf(3, 3, 3)), g(listOf(2, 3, 4)), g(listOf(4, 1, 4))) }; return r }
@Composable
private fun CollageScreen(vm: EditorVm, photos: List<Uri>, back: () -> Unit) = Page("Kolaj", back) {
    val ls = remember(photos.size) { layouts(photos.size) }; var k by remember { mutableIntStateOf(0) }; var gap by remember { mutableFloatStateOf(2f) }; var rad by remember { mutableFloatStateOf(0f) }; var bg by remember { mutableStateOf("FFFFFF") }; var asp by remember { mutableFloatStateOf(1f) }; var order by remember { mutableStateOf(photos) }; var sel by remember { mutableIntStateOf(-1) }; val ctx = LocalContext.current
    val th = remember { mutableStateMapOf<Uri, ImageBitmap>() }; LaunchedEffect(photos) { photos.forEach { u -> kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.mhmmtbg.picview.data.Img.load(ctx, u, 600) }?.let { th[u] = it.asImageBitmap() } } }
    Box(Modifier.weight(1f).fillMaxWidth().padding(16.dp), Alignment.Center) { BoxWithConstraints(Modifier.aspectRatio(asp).background(hexC(bg))) { val W = maxWidth; val H = maxHeight; val m = if (W < H) W else H; val g = m * (gap / 200f); ls[k].forEachIndexed { i, c -> val l = W * c[0] + if (c[0] < .001f) g * 2 else g; val t = H * c[1] + if (c[1] < .001f) g * 2 else g; val r = W * (c[0] + c[2]) - if (c[0] + c[2] > .999f) g * 2 else g; val b = H * (c[1] + c[3]) - if (c[1] + c[3] > .999f) g * 2 else g; val s = if (r - l < b - t) r - l else b - t; Box(Modifier.offset(l, t).size((r - l).coerceAtLeast(1.dp), (b - t).coerceAtLeast(1.dp)).clip(RoundedCornerShape(s * (rad / 200f))).background(C.raised).then(if (sel == i) Modifier.border(3.dp, C.accent) else Modifier).clickable { if (sel < 0) sel = i else { order = order.toMutableList().also { o -> val x = o[sel]; o[sel] = o[i]; o[i] = x }; sel = -1 } }) { th[order[i]]?.let { Image(it, "Fotoğraf ${i + 1}", Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } } } } }
    Column(Modifier.background(C.panel).padding(vertical = 10.dp)) { T(if (sel >= 0) "Yer değiştirmek için ikinci fotoğrafa dokunun." else "Yerlerini değiştirmek için iki fotoğrafa dokunun.", Modifier.padding(horizontal = 14.dp, vertical = 4.dp), 13, C.sub)
        HRow(Modifier.padding(vertical = 6.dp), 8.dp) { ls.forEachIndexed { i, l -> val on = i == k; val c = if (on) C.accent else C.sub; Box(Modifier.size(46.dp).clip(RoundedCornerShape(8.dp)).background(C.raised).clickable { k = i }.padding(7.dp).drawBehind { l.forEach { q -> drawRect(c, Offset(q[0] * size.width + 1.dp.toPx(), q[1] * size.height + 1.dp.toPx()), Size(q[2] * size.width - 2.dp.toPx(), q[3] * size.height - 2.dp.toPx())) } }) } }
        HRow { listOf("1:1" to 1f, "4:5" to .8f, "9:16" to .5625f, "3:4" to .75f, "4:3" to 4 / 3f, "16:9" to 16 / 9f).forEach { (n, a) -> Chip(n, asp == a) { asp = a } } }; Sl("Aralık", gap, 0f, 12f, 2f, .5f) { gap = it }; Sl("Köşe", rad, 0f, 100f) { rad = it }
        HRow(Modifier.padding(vertical = 4.dp)) { listOf("FFFFFF", "000000", "F3E9DC", "F6C6C7", "BFD8D2", "FFD166", "26547C", "2B2D42").forEach { Swatch(it, bg == it, 36) { bg = it } } }; Btn("Düzenleyicide aç", true, Modifier.fillMaxWidth().padding(14.dp, 8.dp)) { val L = 2160; val w = if (asp >= 1) L else (L * asp).roundToInt(); val h = if (asp >= 1) (L / asp).roundToInt() else L; vm.collage(w, h, bg, order, ls[k], gap / 100f, rad / 100f) } }
}
