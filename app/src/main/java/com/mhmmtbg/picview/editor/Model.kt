package com.mhmmtbg.picview.editor

import org.json.JSONObject

data class LayerS(val id: Int, val kind: Int, val name: String, val vis: Boolean, val lock: Boolean, val lockA: Boolean, val clip: Boolean, val open: Boolean, val op: Float, val blend: Int, val parent: Int, val mask: Boolean, val maskOn: Boolean, val maskLink: Boolean, val meta: String, val adj: String, val fx: String) {
    val isPixel get() = kind == 0; val isAdj get() = kind == 1; val isGroup get() = kind == 2; val isSmart get() = kind == 3
    val isText get() = meta.startsWith("{\"t\":\"text\""); val isShape get() = meta.startsWith("{\"t\":\"shape\"")
}
data class DocS(val w: Int = 0, val h: Int = 0, val active: Int = 0, val sel: Boolean = false, val undo: Int = 0, val redo: Int = 0, val layers: List<LayerS> = emptyList(), val hist: List<String> = emptyList(), val redoHist: List<String> = emptyList()) {
    val cur get() = layers.firstOrNull { it.id == active }
    fun get(id: Int) = layers.firstOrNull { it.id == id }
    companion object {
        fun parse(s: String): DocS = runCatching {
            val j = JSONObject(s); val a = j.getJSONArray("layers"); fun strs(k: String) = j.getJSONArray(k).let { x -> (0 until x.length()).map(x::getString) }
            DocS(j.getInt("w"), j.getInt("h"), j.getInt("active"), j.getBoolean("sel"), j.getInt("undo"), j.getInt("redo"), (0 until a.length()).map { i -> val l = a.getJSONObject(i); fun b(k: String) = l.getInt(k) != 0
                LayerS(l.getInt("id"), l.getInt("kind"), l.getString("name"), b("vis"), b("lock"), b("lockA"), b("clip"), b("open"), l.getDouble("op").toFloat(), l.getInt("blend"), l.getInt("parent"), b("mask"), b("maskOn"), b("maskLink"), l.getString("meta"), l.getString("adj"), l.getString("fx")) }, strs("hist"), strs("redoHist"))
        }.getOrDefault(DocS())
    }
}
enum class Tool(val label: String, val stroke: Boolean = false) {
    MOVE("Taşı"), TRANSFORM("Dönüştür"), HAND("Gezin"),
    S_RECT("Dikdörtgen"), S_ELL("Elips"), S_LASSO("Kement"), S_POLY("Çokgen"), S_WAND("Sihirli değnek"), S_QUICK("Hızlı seçim"), S_BRUSH("Seçim fırçası", true), S_PEN("Kalem"), WARP("Eğ"),
    CROP("Kırp"), PCROP("Perspektif"), BRUSH("Fırça", true), ERASER("Silgi", true),
    SPOT("Nesne sil", true), HEAL("İyileştir", true), CLONE("Klon", true), DODGE("Aç", true), BURN("Koyult", true), SPONGE("Doygunluk", true), BLUR("Bulanık", true), SHARPEN("Keskin", true), SMUDGE("Parmak", true), SMOOTH("Pürüzsüz", true), WHITEN("Beyazlat", true), MOSAIC("Sansür", true), HISTORY("Geri getir", true),
    BUCKET("Kova"), GRADIENT("Degrade"), PICKER("Damlalık"), LIQUIFY("Sıvılaştır");
    val isSel get() = name.startsWith("S_"); val isRetouch get() = ordinal in SPOT.ordinal..HISTORY.ordinal
}
data class BrushCfg(val size: Float = 60f, val hard: Float = 70f, val op: Float = 100f, val flow: Float = 100f, val spacing: Float = 10f, val smooth: Float = 40f, val scatter: Float = 0f, val jsize: Float = 0f, val angle: Float = 0f, val round: Float = 100f, val strength: Float = 50f, val tip: Int = 0, val blend: Int = 0, val sym: Int = 0, val range: Int = 1, val all: Boolean = false, val alt: Boolean = false)
fun BrushCfg.pack() = listOf(size, hard, op, flow, spacing, smooth, scatter, jsize, angle, round, strength, tip, blend, sym, range).joinToString(",")
fun unpackBrush(s: String): BrushCfg? { val v = s.split(",").mapNotNull { it.toFloatOrNull() }; return if (v.size < 15) null else BrushCfg(v[0], v[1], v[2], v[3], v[4], v[5], v[6], v[7], v[8], v[9], v[10], v[11].toInt(), v[12].toInt(), v[13].toInt(), v[14].toInt()) }
fun defBrush(t: Tool) = when (t) {
    Tool.BRUSH -> BrushCfg(); Tool.ERASER -> BrushCfg(size = 90f, hard = 60f); Tool.SPOT -> BrushCfg(size = 70f, hard = 90f, smooth = 10f); Tool.HEAL, Tool.CLONE -> BrushCfg(size = 90f, hard = 40f, smooth = 10f); Tool.DODGE, Tool.BURN, Tool.SPONGE -> BrushCfg(size = 160f, hard = 0f, op = 40f)
    Tool.S_BRUSH -> BrushCfg(size = 80f, hard = 85f, smooth = 20f); Tool.SMUDGE -> BrushCfg(size = 80f, hard = 30f, spacing = 6f, smooth = 20f); Tool.WHITEN -> BrushCfg(size = 50f, hard = 30f, op = 70f); else -> BrushCfg(size = 140f, hard = 20f)
}
sealed interface Panel {
    data object Layers : Panel; data object Adjust : Panel; data class AdjEdit(val id: Int, val isNew: Boolean) : Panel; data object Filters : Panel; data class FilterEdit(val spec: Spec) : Panel; data object Looks : Panel
    data class TextP(val id: Int) : Panel; data class ShapeP(val id: Int) : Panel; data object Stickers : Panel; data object Export : Panel; data object Size : Panel; data class Style(val id: Int) : Panel; data object SelMod : Panel; data object Ai : Panel; data object HistoryP : Panel; data object Macros : Panel; data class ColorP(val hex: String, val set: (String) -> Unit, val back: Panel?) : Panel
}
