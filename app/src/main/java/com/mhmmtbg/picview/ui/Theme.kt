package com.mhmmtbg.picview.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mhmmtbg.picview.R
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Düz tasarım: gölge, parlama, bulanıklık yok. Zemin nötr gri; fotoğrafın rengini yanıltmaz.
 * Turuncu (karanlık oda ışığı) yalnızca seçili araç ve etkin değer içindir.
 */
object C {
    var light by mutableStateOf(false)
    val bg get() = if (light) Color(0xFFF3F3F2) else Color(0xFF121212)
    val work get() = if (light) Color(0xFFD9D9D8) else Color(0xFF0A0A0A)
    val panel get() = if (light) Color(0xFFFFFFFF) else Color(0xFF1C1C1C)
    val raised get() = if (light) Color(0xFFE9E9E8) else Color(0xFF2A2A2A)
    val line get() = if (light) Color(0xFFD6D6D4) else Color(0xFF333333)
    val text get() = if (light) Color(0xFF161616) else Color(0xFFF1F0EE)
    val sub get() = if (light) Color(0xFF5E5D5A) else Color(0xFFA3A19D)
    val accent get() = if (light) Color(0xFFC8480C) else Color(0xFFFF7A3D)
    val onAccent get() = if (light) Color.White else Color(0xFF1E0B02)
    val danger get() = if (light) Color(0xFFB3261E) else Color(0xFFFF8A80)
}

val UiFont = FontFamily(Font(R.font.barlow_regular, FontWeight.Normal), Font(R.font.barlow_medium, FontWeight.Medium), Font(R.font.barlow_semibold, FontWeight.SemiBold))

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val base = TextStyle(fontFamily = UiFont, fontSize = 15.sp)
    val ty = Typography(bodyLarge = base, bodyMedium = base.copy(fontSize = 14.sp), bodySmall = base.copy(fontSize = 12.sp), labelLarge = base, labelSmall = base.copy(fontSize = 12.sp))
    val cs = if (C.light) lightColorScheme(primary = C.accent, onPrimary = C.onAccent, background = C.bg, surface = C.panel, onSurface = C.text, onBackground = C.text)
    else darkColorScheme(primary = C.accent, onPrimary = C.onAccent, background = C.bg, surface = C.panel, onSurface = C.text, onBackground = C.text)
    MaterialTheme(colorScheme = cs, typography = ty) { CompositionLocalProvider(LocalContentColor provides C.text, content = content) }
}

@Composable
fun T(s: String, modifier: Modifier = Modifier, size: Int = 14, color: Color = C.text, w: FontWeight = FontWeight.Normal, max: Int = Int.MAX_VALUE, align: TextAlign? = null) =
    Text(s, modifier, color = color, fontSize = size.sp, fontWeight = w, fontFamily = UiFont, maxLines = max, overflow = TextOverflow.Ellipsis, textAlign = align, lineHeight = (size * 1.3f).sp)

@Composable
fun Ic(i: ImageVector, desc: String?, tint: Color = C.text, size: Dp = 22.dp, modifier: Modifier = Modifier) = Icon(i, desc, modifier.size(size), tint)

@Composable
fun IconBtn(i: ImageVector, desc: String, on: Boolean = false, enabled: Boolean = true, size: Dp = 44.dp, tint: Color? = null, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }; val pr by src.collectIsPressedAsState()
    Box(Modifier.size(size).clip(RoundedCornerShape(8.dp)).background(if (pr) C.raised else Color.Transparent).clickable(src, null, enabled = enabled, onClick = onClick), Alignment.Center) {
        Ic(i, desc, if (!enabled) C.sub.copy(alpha = .4f) else tint ?: if (on) C.accent else C.text)
    }
}

/** Alt araç: simge + ad. */
@Composable
fun ToolBtn(i: ImageVector, label: String, on: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }; val pr by src.collectIsPressedAsState()
    val c = if (!enabled) C.sub.copy(alpha = .4f) else if (on) C.accent else C.text
    Column(Modifier.widthIn(min = 62.dp).height(56.dp).clip(RoundedCornerShape(8.dp)).background(if (pr) C.raised else Color.Transparent).clickable(src, null, enabled = enabled, onClick = onClick).padding(horizontal = 6.dp), Arrangement.Center, Alignment.CenterHorizontally) {
        Ic(i, null, c); Spacer(Modifier.height(4.dp)); T(label, size = 12, color = c, max = 1, w = if (on) FontWeight.SemiBold else FontWeight.Normal)
    }
}

@Composable
fun Chip(s: String, on: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) =
    Box(modifier.height(36.dp).clip(RoundedCornerShape(8.dp)).background(if (on) C.accent else C.raised).clickable(onClick = onClick).padding(horizontal = 12.dp), Alignment.Center) { T(s, color = if (on) C.onAccent else C.text, max = 1, w = if (on) FontWeight.SemiBold else FontWeight.Normal) }

@Composable
fun Btn(s: String, primary: Boolean = false, modifier: Modifier = Modifier, icon: ImageVector? = null, danger: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) =
    Row(modifier.height(44.dp).clip(RoundedCornerShape(8.dp)).background(if (primary && enabled) C.accent else C.raised).clickable(enabled = enabled, onClick = onClick).padding(horizontal = 16.dp), Arrangement.Center, Alignment.CenterVertically) {
        val c = if (!enabled) C.sub else if (primary) C.onAccent else if (danger) C.danger else C.text
        if (icon != null) { Ic(icon, null, c, 20.dp); Spacer(Modifier.width(8.dp)) }
        T(s, color = c, w = FontWeight.SemiBold, max = 1)
    }

@Composable
fun HRow(modifier: Modifier = Modifier, gap: Dp = 6.dp, pad: Dp = 12.dp, content: @Composable RowScope.() -> Unit) =
    Row(modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = pad), Arrangement.spacedBy(gap), Alignment.CenterVertically, content)

@Composable
fun Sw(label: String, on: Boolean, modifier: Modifier = Modifier, set: (Boolean) -> Unit) =
    Row(modifier.heightIn(min = 44.dp).clickable { set(!on) }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        T(label, Modifier.weight(1f)); Spacer(Modifier.width(10.dp))
        Box(Modifier.size(40.dp, 24.dp).clip(CircleShape).background(if (on) C.accent else C.raised).border(1.dp, if (on) C.accent else C.sub, CircleShape).padding(4.dp), if (on) Alignment.CenterEnd else Alignment.CenterStart) { Box(Modifier.size(14.dp).clip(CircleShape).background(if (on) C.onAccent else C.sub)) }
    }

/**
 * İnce kaydırıcı. Parmağın bulunduğu yere atlamaz; sürükleme miktarı kadar değişir, böylece ince ayar yapılır.
 * Değere dokununca varsayılana döner. curve>1: küçük değerlerde hassas.
 */
@Composable
fun Sl(label: String, value: Float, min: Float, max: Float, def: Float = 0f, step: Float = 1f, curve: Float = 1f, unit: String = "", labelW: Dp = 92.dp, done: () -> Unit = {}, set: (Float) -> Unit) {
    val cur by rememberUpdatedState(value); val cb by rememberUpdatedState(set); val end by rememberUpdatedState(done)
    fun toT(v: Float) = ((v - min) / (max - min)).coerceIn(0f, 1f).pow(1 / curve)
    fun toV(t: Float): Float { val v = min + (max - min) * t.coerceIn(0f, 1f).pow(curve); return ((v / step).roundToInt() * step).coerceIn(min, max) }
    Row(Modifier.fillMaxWidth().height(40.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        T(label, Modifier.width(labelW), size = 13, color = C.sub, max = 1)
        val line = C.line; val ac = C.accent; val tx = C.text
        Box(Modifier.weight(1f).fillMaxHeight().semantics { contentDescription = "$label kaydırıcısı" }.pointerInput(min, max) {
            awaitEachGesture {
                val d = awaitFirstDown(); var t = toT(cur); val x0 = d.position.x; val w = size.width.toFloat()
                if (kotlin.math.abs(x0 - t * w) > 40.dp.toPx()) { t = x0 / w; cb(toV(t)) }
                horizontalDrag(d.id) { ch -> t = (t + (ch.position.x - ch.previousPosition.x) / w).coerceIn(0f, 1f); ch.consume(); cb(toV(t)) }
                end()
            }
        }.drawBehind {
            val y = size.height / 2; val z = toT(if (min < 0 && max > 0) 0f else min) * size.width; val x = toT(value) * size.width; val s = 3.dp.toPx()
            drawRoundRect(line, Offset(0f, y - s / 2), Size(size.width, s), CornerRadius(s)); drawRect(ac, Offset(kotlin.math.min(z, x), y - s / 2), Size(kotlin.math.abs(x - z), s)); drawCircle(tx, 8.dp.toPx(), Offset(x.coerceIn(8.dp.toPx(), size.width - 8.dp.toPx()), y))
        })
        val txt = if (step < 1f) "%.${if (step < .1f) 2 else 1}f".format(value) else value.roundToInt().toString()
        Box(Modifier.width(54.dp).height(36.dp).clickable { set(def); done() }, Alignment.CenterEnd) { T(txt + unit, size = 13, w = FontWeight.Medium, max = 1) }
    }
}

@Composable
fun PanelHead(title: String, onCancel: (() -> Unit)?, onOk: (() -> Unit)?, extra: @Composable RowScope.() -> Unit = {}) =
    Row(Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onCancel != null) IconBtn(Ico.Close, "Vazgeç", onClick = onCancel) else Spacer(Modifier.width(12.dp))
        T(title, Modifier.weight(1f).padding(start = 4.dp), 15, w = FontWeight.SemiBold, max = 1); extra()
        if (onOk != null) IconBtn(Ico.Check, "Uygula", tint = C.accent, onClick = onOk)
    }

/** Çizgi simgeler (24x24). */
object Ico {
    private fun l(vararg p: String, s: Float = 1.7f): ImageVector { val b = ImageVector.Builder("i", 24.dp, 24.dp, 24f, 24f); p.forEach { b.addPath(addPathNodes(it), stroke = SolidColor(Color.Black), strokeLineWidth = s, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) }; return b.build() }
    private const val CIR = "M12 4a8 8 0 1 0 0 16a8 8 0 1 0 0-16z"
    val Back = l("M15 5l-7 7 7 7", s = 2f); val Close = l("M6 6l12 12", "M18 6L6 18", s = 2f); val Check = l("M5 12.5l4.5 4.5L19 7.5", s = 2.2f); val Plus = l("M12 5v14", "M5 12h14", s = 2f)
    val Undo = l("M8 5L4 9l4 4", "M4 9h10a5.5 5.5 0 0 1 0 11h-4"); val Redo = l("M16 5l4 4-4 4", "M20 9H10a5.500 5.500 0 0 0 0 11h4")
    val Layers = l("M12 4l8.500 4.500L12 13 3.500 8.500z", "M3.500 12.500L12 17l8.500-4.500", "M3.500 16.500L12 21l8.500-4.500"); val Export = l("M12 15V4", "M8.500 7.500L12 4l3.500 3.500", "M5 13v6h14v-6"); val More = l("M5 12h.01", "M12 12h.01", "M19 12h.01", s = 3f)
    val Compare = l("M12 4v16", "M10 6H5v12h5", "M14 6h5v12h-5"); val Move = l("M12 3.500v17", "M3.500 12h17", "M9.500 6L12 3.500 14.500 6", "M9.500 18l2.500 2.500 2.500-2.500", "M6 9.500L3.500 12 6 14.500", "M18 9.500l2.500 2.500-2.500 2.500")
    val Transform = l("M6 6h12v12H6z", "M4.500 4.500h3v3h-3z", "M16.500 4.500h3v3h-3z", "M4.500 16.500h3v3h-3z", "M16.500 16.500h3v3h-3z"); val Select = l("M4 8V4h4", "M16 4h4v4", "M20 16v4h-4", "M8 20H4v-4", "M11 4h2", "M11 20h2", "M4 11v2", "M20 11v2")
    val Ellipse = l("M12 5.500c5 0 8.500 2.900 8.500 6.500s-3.500 6.500-8.500 6.500S3.500 15.600 3.500 12 7 5.500 12 5.500z"); val Lasso = l("M12 4.500c4.700 0 8.500 2.500 8.500 5.700s-3.800 5.700-8.500 5.700-8.500-2.500-8.500-5.700S7.300 4.500 12 4.500z", "M7.500 15c-1.500 1-1.500 3 0 3.500s2 2 .5 3"); val Pen = l("M4 20l3-10 7-3 3 3-3 7z", "M4 20l6-6", "M14 7l3-3 3 3-3 3"); val Poly = l("M5 18L4 8l9-4 7 7-6 3 2 6z")
    val Wand = l("M4 20L14 10", "M17 3v4", "M15 5h4", "M19 11v3", "M17.500 12.500h3", "M9 4v3", "M7.500 5.500h3"); val Quick = l("M4 14c0-5 3-9 7-9", "M13.500 13.500l6-6", "M10 20c2.500 0 4.500-1.500 4.500-4a2.500 2.500 0 0 0-5 0c0 1.500-1 2-2 2.500.700 1 1.500 1.500 2.500 1.500z"); val Person = l("M12 4a3.500 3.500 0 1 0 0 7a3.500 3.500 0 1 0 0-7z", "M5 20c0-4 3-6.500 7-6.500s7 2.500 7 6.500")
    val Crop = l("M7 3v14h14", "M3 7h14v14"); val Persp = l("M4 6l16-2v16L4 18z", "M12 5v14", "M4 12h16"); val Brush = l("M20 4L10.500 13.500", "M8 13c2 0 3.500 1.500 3.500 3.500S10 20 7 20H4c1.500-1 1.500-2 1.500-3.500S6.500 13 8 13z"); val Eraser = l("M8 19l-4.500-4.500L13 5l6 6-8 8z", "M8.500 9.500l6 6", "M8 19h12")
    val Heal = l("M5 13.500L13.500 5a4 4 0 0 1 5.500 5.500L10.500 19A4 4 0 0 1 5 13.500z", "M10.500 12h.01", "M12 10.500h.01", "M13.500 12h.01", "M12 13.500h.01"); val Spot = l(CIR, "M8 12h8", "M12 8v8"); val Clone = l("M12 4a3 3 0 0 0-2 5.200V12H5v4h14v-4h-5V9.200A3 3 0 0 0 12 4z", "M5 20h14")
    val Dodge = l("M12 8a4 4 0 1 0 0 8a4 4 0 1 0 0-8z", "M12 3v2", "M12 19v2", "M3 12h2", "M19 12h2", "M5.600 5.600L7 7", "M17 17l1.400 1.400", "M18.400 5.600L17 7", "M7 17l-1.400 1.400"); val Burn = l("M19 14.500A8 8 0 0 1 9.500 5a8 8 0 1 0 9.500 9.500z"); val Sponge = l("M5 8h14v9H5z", "M9 11h.01", "M13 13.500h.01", "M16 11h.01", "M10 14.500h.01")
    val Blur = l("M12 4c3.500 4.200 5.500 7 5.500 10a5.500 5.500 0 0 1-11 0c0-3 2-5.800 5.500-10z"); val Sharp = l("M12 4l7.500 15h-15z"); val Smudge = l("M9 20c-3-1-5-3-5-6l5-3 2-6a1.600 1.600 0 0 1 3 1l-1 5h5c2 0 2 3 0 3l-3 .5", "M15 20h-6"); val Skin = l(CIR, "M9 10h.01", "M15 10h.01", "M8.500 14.500c2 2 5 2 7 0"); val Tooth = l("M7 4c2 0 3 1 5 1s3-1 5-1 3 2 3 5-2 4-2.500 6-1 5-2.500 5-1-5-3-5-1.500 5-3 5-2-3-2.500-5S4 12 4 9s1-5 3-5z")
    val Mosaic = l("M4 4h16v16H4z", "M4 12h16", "M12 4v16", "M8 4v16", "M16 4v16", "M4 8h16", "M4 16h16", s = 1.2f); val History = l("M4.600 9A8 8 0 1 1 4 12", "M4.200 4.800V9h4.200", "M12 8v4.300l2.800 1.700"); val Bucket = l("M11 4l8 8-7 7a2 2 0 0 1-3 0l-5-5a2 2 0 0 1 0-3z", "M4 12.500h14.500", "M20.500 15.500c1 1.500 1 3 0 3s-1-1.500 0-3z"); val Gradient = l("M4 5h16v14H4z", "M9 5v14", "M13 5v14", "M16 5v14", "M18 5v14")
    val Text = l("M5 7V5h14v2", "M12 5v14", "M9 19h6"); val Shape = l("M4 11h9v9H4z", "M15 4a5 5 0 1 1-.1 0z"); val Sticker = l("M5 4h14a1 1 0 0 1 1 1v9l-6 6H5a1 1 0 0 1-1-1V5a1 1 0 0 1 1-1z", "M20 14h-5a1 1 0 0 0-1 1v5"); val Photo = l("M4 5h16v14H4z", "M4 16l5-5 4 4 2.500-2.500L20 17", "M15.500 9h.01"); val PhotoAdd = l("M20 11V5H4v14h8", "M4 16l5-5 4 4", "M18 14v7", "M14.500 17.500h7")
    val Adjust = l("M4 7h9", "M17 7h3", "M15 5v4", "M4 17h3", "M11 17h9", "M9 15v4"); val Filter = l("M9 5a5 5 0 1 0 0 10A5 5 0 1 0 9 5z", "M15 9a5 5 0 1 0 0 10 5 5 0 1 0 0-10z"); val Fx = l("M10 5c-2.500 0-3 1.500-3.300 4L5 20", "M4.500 10.500h6", "M12.500 12l6 7", "M18.500 12l-6 7"); val Looks = l("M4 6h11v11H4z", "M8 17v3h12V9h-5"); val Liquify = l("M4 8c3-4 5 4 8 0s5 4 8 0", "M4 13c3-4 5 4 8 0s5 4 8 0", "M4 18c3-4 5 4 8 0s5 4 8 0")
    val Magic = l("M12 4l1.800 5.200L19 11l-5.200 1.800L12 18l-1.800-5.200L5 11l5.200-1.800z", "M19 16v4", "M17 18h4"); val Eye = l("M3 12c2.500-4 5.500-6 9-6s6.500 2 9 6c-2.500 4-5.500 6-9 6s-6.500-2-9-6z", "M12 9.500a2.500 2.500 0 1 0 0 5a2.500 2.500 0 1 0 0-5z"); val EyeOff = l("M3 12c2.500-4 5.500-6 9-6s6.500 2 9 6c-2.500 4-5.500 6-9 6s-6.500-2-9-6z", "M5 19L19 5"); val Lock = l("M7.500 11V8a4.500 4.500 0 0 1 9 0v3", "M6 11h12v9H6z"); val Unlock = l("M7.500 11V8a4.500 4.500 0 0 1 8.500-2", "M6 11h12v9H6z")
    val Mask = l("M4 5h16v14H4z", "M12 8.500a3.500 3.500 0 1 0 0 7a3.500 3.500 0 1 0 0-7z"); val Group = l("M4 7h6l2 2h8v10H4z"); val Dup = l("M9 9h11v11H9z", "M15 9V4H4v11h5"); val Trash = l("M5 7h14", "M9.500 7V4.500h5V7", "M7 7l1 12.500h8L17 7"); val Merge = l("M12 4v10", "M8 10.500l4 4 4-4", "M4 19h16"); val Clip = l("M8 5v8h8", "M13 10l3 3-3 3", "M4 19h16"); val Up = l("M6 14.500l6-6 6 6", s = 2f); val Down = l("M6 9.500l6 6 6-6", s = 2f); val Right = l("M9 5l7 7-7 7", s = 2f)
    val FlipH = l("M12 4v16", "M9 7L4 17h5z", "M15 7l5 10h-5z"); val FlipV = l("M4 12h16", "M7 9L17 4v5z", "M7 15l10 5v-5z"); val Rot = l("M19.500 12a7.500 7.500 0 1 1-2.200-5.300", "M19.500 4v4h-4"); val Resize = l("M4 14v6h6", "M20 10V4h-6", "M4 20l7-7", "M20 4l-7 7"); val Picker = l("M4 20l1-4 8-8 3 3-8 8z", "M12 7l5 5", "M15 9l2.500-2.500a2.100 2.100 0 0 0-3-3L12 6"); val Settings = l("M12 9a3 3 0 1 0 0 6a3 3 0 1 0 0-6z", "M12 3v3", "M12 18v3", "M3 12h3", "M18 12h3", "M5.600 5.600l2.200 2.200", "M16.200 16.200l2.200 2.200", "M18.400 5.600l-2.200 2.200", "M7.800 16.200l-2.200 2.200")
    val Camera = l("M4 8h4l1.500-2.500h5L16 8h4v11H4z", "M12 10a3.200 3.200 0 1 0 0 6.400a3.200 3.200 0 1 0 0-6.400z"); val Collage = l("M4 4h16v16H4z", "M12 4v16", "M12 13h8"); val File = l("M6 3.500h8l4 4v13H6z", "M14 3.500v4h4"); val Canvas = l("M5 4h14v16H5z"); val Rec = l(CIR, "M12 9.500a2.500 2.500 0 1 0 0 5a2.500 2.500 0 1 0 0-5z"); val Play = l("M8 5.500v13l10.500-6.500z"); val Fit = l("M4 9V4h5", "M15 4h5v5", "M20 15v5h-5", "M9 20H4v-5"); val Align = l("M12 3v18", "M7 7h10v3H7z", "M5 14h14v3H5z"); val Swap = l("M7 4L4 7l3 3", "M4 7h13", "M17 14l3 3-3 3", "M20 17H7"); val Edit = l("M4 20h4L19 9l-4-4L4 16z"); val Invert = l(CIR, "M12 4v16", "M12 8h3.500", "M12 12h5", "M12 16h3.500"); val Share = l("M17 4.500a2.500 2.500 0 1 0 0 5 2.500 2.500 0 1 0 0-5z", "M6 9.500a2.500 2.500 0 1 0 0 5 2.500 2.500 0 1 0 0-5z", "M17 14.500a2.500 2.500 0 1 0 0 5 2.500 2.500 0 1 0 0-5z", "M8.300 10.900l6.400-2.800", "M8.300 13.100l6.400 2.800")
}
