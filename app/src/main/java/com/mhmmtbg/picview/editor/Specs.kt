package com.mhmmtbg.picview.editor

/** Tek bir kaydırıcı, anahtar veya renk değeri. kind: 0 sayı, 1 aç/kapa, 2 renk, 3 seçenek */
class P(val key: String, val label: String, val min: Float = 0f, val max: Float = 100f, val def: Float = 0f, val step: Float = 1f, val kind: Int = 0, val color: String = "", val opts: List<String> = emptyList(), val curve: Float = 1f)
class Spec(val id: String, val name: String, val ps: List<P>, val hint: String = "")

private fun s(k: String, l: String, min: Int, max: Int, d: Number, st: Float = 1f, curve: Float = 1f) = P(k, l, min.toFloat(), max.toFloat(), d.toFloat(), st, curve = curve)
private fun sw(k: String, l: String, d: Int = 0) = P(k, l, 0f, 1f, d.toFloat(), kind = 1)
private fun co(k: String, l: String, c: String) = P(k, l, kind = 2, color = c)
private fun r(d: Number, max: Int = 200, l: String = "Yarıçap") = s("radius", l, 0, max, d, 1f, 2f)
private val CX = s("cx", "Merkez yatay", 0, 100, 50); private val CY = s("cy", "Merkez dikey", 0, 100, 50); private val ANG = s("angle", "Açı", -180, 180, 0)

fun Spec.cmd(v: Map<String, String>): String = id + ps.joinToString("") { " ${it.key}=" + (v[it.key] ?: it.defStr()) }
fun P.defStr() = if (kind == 2) color else if (step < 1f) def.toString() else def.toInt().toString()

object Specs {
    val adjust = listOf(
        Spec("brightness", "Parlaklık/Kontrast", listOf(s("brightness", "Parlaklık", -100, 100, 0), s("contrast", "Kontrast", -100, 100, 0))),
        Spec("tone", "Işık", listOf(s("highlights", "Vurgular", -100, 100, 0), s("shadows", "Gölgeler", -100, 100, 0), s("whites", "Beyazlar", -100, 100, 0), s("blacks", "Siyahlar", -100, 100, 0))),
        Spec("levels", "Düzeyler", emptyList()), Spec("curves", "Eğriler", emptyList()),
        Spec("exposure", "Pozlama", listOf(s("exposure", "Pozlama", -5, 5, 0, .05f), P("offset", "Kaydırma", -.2f, .2f, 0f, .01f), P("gamma", "Gama", .2f, 3f, 1f, .05f))),
        Spec("temperature", "Sıcaklık", listOf(s("temp", "Sıcaklık", -100, 100, 0), s("tint", "Ton", -100, 100, 0))),
        Spec("vibrance", "Canlılık", listOf(s("vibrance", "Canlılık", -100, 100, 0), s("saturation", "Doygunluk", -100, 100, 0))),
        Spec("hue", "Ton/Doygunluk", listOf(s("hue", "Ton", -180, 180, 0), s("saturation", "Doygunluk", -100, 100, 0), s("lightness", "Açıklık", -100, 100, 0), sw("colorize", "Renklendir"))),
        Spec("hsl", "HSL (8 renk)", emptyList()), Spec("balance", "Renk dengesi", emptyList()),
        Spec("bw", "Siyah beyaz", listOf(s("r", "Kırmızılar", -100, 200, 40), s("y", "Sarılar", -100, 200, 60), s("g", "Yeşiller", -100, 200, 40), s("c", "Camgöbeği", -100, 200, 60), s("b", "Maviler", -100, 200, 20), s("m", "Macenta", -100, 200, 80), sw("tinted", "Renk tonu ver"), co("tint", "Ton rengi", "E1D3B3"))),
        Spec("photofilter", "Fotoğraf filtresi", listOf(co("color", "Filtre rengi", "EC8A00"), s("density", "Yoğunluk", 0, 100, 25))),
        Spec("mixer", "Kanal karıştırıcı", emptyList()), Spec("selective", "Seçici renk", emptyList()), Spec("gradmap", "Degrade eşleme", emptyList()), Spec("lut", "LUT (.cube)", listOf(s("amount", "Güç", 0, 100, 100))),
        Spec("invert", "Ters çevir", emptyList()), Spec("posterize", "Posterleştir", listOf(s("levels", "Düzey", 2, 24, 4))), Spec("threshold", "Eşik", listOf(s("level", "Eşik", 1, 254, 128))),
    )
    val filters: List<Pair<String, List<Spec>>> = listOf(
        "Otomatik" to listOf(Spec("autotone", "Otomatik ton", emptyList()), Spec("autocontrast", "Otomatik kontrast", emptyList()), Spec("autocolor", "Otomatik renk", emptyList())),
        "Netlik" to listOf(
            Spec("unsharp", "Keskinleştir", listOf(s("amount", "Güç", 0, 500, 100), P("radius", "Yarıçap", .3f, 50f, 1.6f, .1f, curve = 2f), s("threshold", "Eşik", 0, 60, 2))), Spec("clarity", "Netlik (clarity)", listOf(s("amount", "Güç", -100, 100, 40))), Spec("texture", "Doku", listOf(s("amount", "Güç", -100, 100, 40))),
            Spec("dehaze", "Pus gider", listOf(s("amount", "Güç", -100, 100, 40))), Spec("shadowhl", "Gölge/Vurgu", listOf(s("shadows", "Gölgeleri aç", -100, 100, 40), s("highlights", "Vurguları kıs", -100, 100, 0))), Spec("hdr", "HDR", listOf(s("amount", "Güç", 0, 100, 50))), Spec("highpass", "Yüksek geçiş", listOf(r(10, 100)), "Üstüne Kaplama karışımı verirseniz ince keskinlik sağlar.")),
        "Rötuş" to listOf(Spec("skin", "Cilt pürüzsüzleştir", listOf(s("amount", "Güç", 0, 100, 60), sw("all", "Ten dışına da uygula"))), Spec("denoise", "Gürültü azalt", listOf(s("strength", "Parlaklık", 0, 100, 40), s("color", "Renk", 0, 100, 60))), Spec("dust", "Toz ve çizik", listOf(r(4, 40), s("threshold", "Eşik", 0, 100, 12))), Spec("median", "Medyan", listOf(r(3, 40))), Spec("redeye", "Kırmızı göz", emptyList(), "Önce göz bebeğini seçin, sonra uygulayın.")),
        "Bulanık" to listOf(Spec("gaussian", "Gauss", listOf(P("radius", "Yarıçap", 0f, 250f, 8f, .5f, curve = 2.2f))), Spec("lens", "Lens (bokeh)", listOf(r(14, 100), s("bright", "Işık noktaları", 0, 100, 40))), Spec("tiltshift", "Eğim kaydırma", listOf(r(12, 100, "Bulanıklık"), CY, s("width", "Net bant", 0, 100, 20), s("feather", "Geçiş", 1, 100, 25), ANG)), Spec("motion", "Hareket", listOf(s("distance", "Uzaklık", 1, 400, 30, 1f, 2f), ANG)),
            Spec("zoom", "Yakınlaşma", listOf(s("amount", "Güç", 1, 100, 25), CX, CY)), Spec("spin", "Dönme", listOf(s("amount", "Güç", 1, 90, 10), CX, CY)), Spec("surface", "Yüzey", listOf(r(8, 100), s("threshold", "Eşik", 2, 120, 25))), Spec("box", "Kutu", listOf(r(6)))),
        "Efekt" to listOf(Spec("dispersion", "Dağıtma", listOf(s("angle", "Yön", -180, 180, 0), s("stretch", "Uzaklık", 5, 100, 45), s("density", "Yoğunluk", 5, 100, 60), s("size", "Parça", 4, 150, 24, 1f, 2f)), "Önce konuyu seçin; parçalar seçimin yön tarafından kopar."), Spec("trails", "Hareket izi", listOf(s("angle", "Yön", -180, 180, 180), s("distance", "Uzaklık", 1, 100, 35), s("count", "Kopya", 1, 24, 7), s("opacity", "Opaklık", 5, 100, 60)), "Önce konuyu seçin; seçilen alanın kopyaları iz bırakır."),
            Spec("stretch", "Piksel esnetme", listOf(CX, CY, ANG, s("length", "Uzunluk", 5, 100, 100))), Spec("glow", "Işıltı", listOf(s("amount", "Güç", 0, 100, 50), r(18, 100))), Spec("glitch", "Glitch", listOf(s("amount", "Güç", 0, 100, 45), s("seed", "Çeşit", 1, 50, 1))), Spec("chroma", "Renk sapması", listOf(s("amount", "Güç", -100, 100, 35), CX, CY)),
            Spec("vignette", "Vinyet", listOf(s("amount", "Güç", -100, 100, 50), s("mid", "Orta alan", 0, 100, 45), s("feather", "Yumuşaklık", 5, 100, 60), CX, CY, co("color", "Renk", "000000"))), Spec("lightleak", "Işık sızması", listOf(s("amount", "Güç", 0, 100, 60), co("color", "Renk", "FF7A30"))), Spec("grain", "Film greni", listOf(s("amount", "Güç", 0, 100, 25), P("size", "Boyut", 1f, 8f, 1.6f, .1f))), Spec("noise", "Gürültü ekle", listOf(s("amount", "Güç", 0, 100, 12), sw("mono", "Tek renk", 1))), Spec("neon", "Neon kenar", listOf(s("amount", "Güç", 10, 300, 120))), Spec("solarize", "Solarize", listOf(s("level", "Eşik", 0, 255, 128)))),
        "Sanat" to listOf(Spec("oil", "Yağlı boya", listOf(r(6, 24))), Spec("cartoon", "Çizgi film", listOf(s("levels", "Ton sayısı", 3, 16, 7), s("edge", "Kontur", 0, 100, 60))), Spec("sketch", "Karakalem", listOf(s("amount", "Güç", 10, 200, 90))), Spec("edges", "Kenar bul", listOf(s("amount", "Güç", 10, 300, 100))), Spec("emboss", "Kabartma", listOf(s("height", "Yükseklik", 1, 20, 3), s("amount", "Güç", 10, 300, 100), s("angle", "Açı", -180, 180, 135))),
            Spec("halftone", "Yarım ton", listOf(s("size", "Nokta", 3, 80, 10, 1f, 1.6f), s("angle", "Açı", 0, 90, 45), sw("color", "Renkli", 1))), Spec("mosaic", "Mozaik", listOf(s("size", "Boyut", 2, 300, 20, 1f, 2f))), Spec("crystallize", "Kristal", listOf(s("size", "Boyut", 3, 200, 24, 1f, 2f))), Spec("pointillize", "Noktacılık", listOf(s("size", "Boyut", 3, 100, 14, 1f, 2f))), Spec("clouds", "Bulutlar", listOf(s("scale", "Ölçek", 20, 1500, 400, 1f, 1.6f), co("c1", "Renk 1", "FFFFFF"), co("c2", "Renk 2", "3A6EA5"), s("seed", "Çeşit", 1, 99, 1)))),
        "Bozma" to listOf(Spec("lenscorr", "Lens düzelt", listOf(s("amount", "Bozulma", -100, 100, 0), s("scale", "Ölçek", 50, 150, 100))), Spec("spherize", "Küre / Sıkıştır", listOf(s("amount", "Güç", -100, 100, 60), s("radius", "Yarıçap", 10, 200, 80), CX, CY)), Spec("twirl", "Girdap", listOf(s("angle", "Açı", -720, 720, 120), s("radius", "Yarıçap", 5, 200, 60), CX, CY)), Spec("wave", "Dalga", listOf(s("amplitude", "Yükseklik", 0, 200, 14, 1f, 1.6f), s("length", "Boy", 5, 800, 120, 1f, 1.6f), ANG)), Spec("ripple", "Su halkası", listOf(s("amplitude", "Yükseklik", 0, 100, 10, 1f, 1.6f), s("length", "Boy", 5, 400, 60, 1f, 1.6f), CX, CY)),
            Spec("polar", "Kutupsal", listOf(sw("inverse", "Ters"))), Spec("mirror", "Ayna", listOf(P("mode", "Yön", kind = 3, opts = listOf("Sol", "Sağ", "Üst", "Alt", "Dörtlü")))), Spec("kaleido", "Kaleydoskop", listOf(s("segments", "Dilim", 3, 32, 8), ANG, CX, CY)), Spec("offset", "Kaydır (döşeme)", listOf(s("x", "Yatay", 0, 100, 50), s("y", "Dikey", 0, 100, 50)))),
        "Diğer" to listOf(Spec("maximum", "Maksimum", listOf(r(3, 40))), Spec("minimum", "Minimum", listOf(r(3, 40)))),
    )
    fun find(id: String): Spec? = adjust.firstOrNull { it.id == id } ?: filters.firstNotNullOfOrNull { c -> c.second.firstOrNull { it.id == id } }

    /** Görünümler: yalnızca ayar katmanlarından oluşur; sonradan tek tek düzenlenebilir. */
    val looks: List<Pair<String, List<String>>> = listOf(
        "Yaz" to listOf("temperature temp=22 tint=4", "vibrance vibrance=30 saturation=4", "tone shadows=20 highlights=-10"),
        "Mavi saat" to listOf("temperature temp=-30 tint=6", "curves rgb=0,12,70,58,190,200,255,250 b=0,20,255,250"),
        "Teal turuncu" to listOf("balance s=-28,4,28 m=8,0,-6 h=24,4,-24 keep=1", "brightness brightness=0 contrast=14"),
        "Mat" to listOf("curves rgb=0,38,64,74,190,196,255,238", "vibrance vibrance=-12 saturation=-8"),
        "Film 400" to listOf("curves rgb=0,14,60,52,190,204,255,248 r=0,4,128,134,255,255 b=0,16,128,124,255,236", "hsl h2=-12 s2=-10 s3=-24 l3=-6 s5=-10"),
        "Sinema" to listOf("curves rgb=0,6,64,48,180,188,255,244", "balance s=-14,0,20 m=0,0,0 h=14,4,-12 keep=1", "vibrance vibrance=-10 saturation=-10"),
        "Portre" to listOf("tone shadows=22 highlights=-14", "temperature temp=8 tint=3", "hsl h1=-4 s1=-10 l1=10 s0=-6 l0=6"),
        "Manzara" to listOf("vibrance vibrance=38 saturation=4", "hsl s3=16 h3=8 s5=18 l5=-10 s4=10", "brightness contrast=14 brightness=0"),
        "Soluk" to listOf("curves rgb=0,48,128,140,255,232", "vibrance vibrance=-20 saturation=-24", "temperature temp=8"),
        "Klasik 70" to listOf("temperature temp=26 tint=-4", "curves rgb=0,30,128,130,255,236 b=0,40,255,212", "vibrance vibrance=0 saturation=-14"),
        "Gümüş" to listOf("bw r=40 y=60 g=40 c=60 b=20 m=80", "brightness contrast=24 brightness=2"),
        "Noir" to listOf("bw r=30 y=50 g=30 c=40 b=0 m=60", "curves rgb=0,0,80,36,170,200,255,255"),
        "Sepya" to listOf("bw r=40 y=60 g=40 c=60 b=20 m=80 tinted=1 tint=D9B98C", "curves rgb=0,16,255,246"),
        "Siyanotip" to listOf("gradmap stops=0:#04142b,0.45:#1f5f94,1:#f3f7f4"),
        "Gün batımı" to listOf("gradmap stops=0:#1a0a3a,0.4:#b0346b,0.7:#ff8a4a,1:#ffe9b0"),
        "İki ton" to listOf("gradmap stops=0:#11204d,1:#ffd84d"),
        "Çapraz" to listOf("curves r=0,0,90,70,170,196,255,255 g=0,0,90,82,170,184,255,255 b=0,34,128,128,255,220"),
        "Buz" to listOf("temperature temp=-40 tint=0", "brightness brightness=8 contrast=8", "vibrance vibrance=0 saturation=-20"),
        "Neon gece" to listOf("balance s=10,-20,40 m=14,-14,20 h=0,10,10 keep=0", "vibrance vibrance=40 saturation=10", "brightness contrast=20 brightness=-6"),
        "Orman" to listOf("hsl h3=14 s3=-20 l3=-14 h2=16 s2=-20", "temperature temp=-8 tint=-6", "curves rgb=0,16,128,122,255,244"),
        "Pastel" to listOf("curves rgb=0,40,128,158,255,250", "vibrance vibrance=10 saturation=-20", "temperature temp=4 tint=8"),
        "Yüksek kontrast" to listOf("curves rgb=0,0,64,38,192,220,255,255", "vibrance vibrance=10 saturation=6"),
    )
    val gradients = listOf("Siyah-beyaz" to "0:#000000,1:#ffffff", "Beyaz-siyah" to "0:#ffffff,1:#000000", "Alev" to "0:#1a0000,0.4:#b81a00,0.75:#ff9a00,1:#fff3b0", "Mor-turuncu" to "0:#3b0f70,0.5:#d6456b,1:#fec287", "Deniz" to "0:#03263a,0.5:#1b7f8c,1:#d7f5e8", "Orman" to "0:#0b1f14,0.6:#5c8a3c,1:#f1efb8", "Gökkuşağı" to "0:#ff0000,0.17:#ffff00,0.33:#00ff00,0.5:#00ffff,0.67:#0000ff,0.83:#ff00ff,1:#ff0000", "Krom" to "0:#29506d,0.48:#ffffff,0.52:#5a4632,1:#ffffff", "Altın" to "0:#5a3a06,0.5:#e8c35a,1:#fff6d0", "Gece" to "0:#0f1033,1:#e56b9a")
    val blends = listOf("Normal", "Çözülme", "Koyulaştır", "Çoğalt", "Renk yakma", "Doğrusal yakma", "Koyu renk", "Açıklaştır", "Ekran", "Renk soldurma", "Doğrusal soldurma (Ekle)", "Açık renk", "Kaplama", "Yumuşak ışık", "Sert ışık", "Canlı ışık", "Doğrusal ışık", "Nokta ışığı", "Sert karışım", "Fark", "Dışlama", "Çıkar", "Böl", "Ton", "Doygunluk", "Renk", "Parlaklık", "XOR", "Geçişli (grup)")
}
