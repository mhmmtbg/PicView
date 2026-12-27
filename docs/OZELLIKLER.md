# Özellik kıyaslaması

Şartname, Photoshop (masaüstü) ve Picsart ile karşılaştırıldı. "Var" sütunu PicView'ın bugünkü durumudur; eksikler GitHub görevlerinde (Issues) izlenir.

| Alan | Şartname | Photoshop | Picsart | PicView |
|---|---|---|---|---|
| Katman, sıra, kilit, çoğaltma, opaklık | ✓ | ✓ | ✓ | Var |
| Katman grupları, geçişli karışım | – | ✓ | – | Var |
| Karışım modları | 8 | 27 | ~15 | 28 (şartnamedeki XOR dahil) |
| Katman maskesi (fırça, degrade, yumuşatma, ters) | "Maske" | ✓ | kısıtlı | Var |
| Kırpma maskesi, alfa kilidi | – | ✓ | – | Var |
| Ayar katmanları (tahribatsız) | DAG olarak | ✓ | – | 19 tür |
| Akıllı nesne (kayıpsız yeniden dönüştürme) | – | ✓ | – | Var (resim, yazı, şekil) |
| Akıllı filtre | – | ✓ | – | Görev |
| Katman stilleri | gölge, kontur | 10 | kısıtlı | 8 |
| Eğriler, düzeyler, HSL, LUT | ✓ | ✓ | eğri, HSL | Var |
| Seçici renk, kanal karıştırıcı, degrade eşleme | – | ✓ | – | Var |
| Seçim: dikdörtgen, elips, kement, çokgen, değnek, hızlı, fırça, renk aralığı | kement, şekil, AI | ✓ | kısıtlı | Var |
| Kenar iyileştirme (saç), tüy, genişlet/daralt | tüy | ✓ | – | Var |
| Kalem aracı, vektör yol | – | ✓ | – | Var (seçim, dolgu, fırçayla çizme); vektör maske görev |
| Konu seçme / arka plan silme | ✓ | ✓ | ✓ | Var (cihazda) |
| Nesne silme, içeriğe duyarlı doldurma | ✓ | ✓ | ✓ | Var (algoritmik); yapay zekâ modeli görev |
| Klon, iyileştirme, aç/koyult/sünger, parmak, geçmiş fırçası | klon | ✓ | klon | Var |
| Sıvılaştır | ✓ | ✓ | ✓ | Var |
| Yüz tanıyan sıvılaştırma, göz/diş/saç rötuşu | rötuş | ✓ | ✓ | Diş beyazlatma, cilt var; gerisi görev |
| Perspektif kırpma ve dönüştürme | ✓ | ✓ | ✓ | Var |
| Eğme (warp) ızgarası, kukla eğme | – | ✓ | – | 4x4 ızgara ve 7 hazır biçim var; kukla eğme görev |
| Fırça: basınç, yumuşatma, simetri, özel uç | ✓ | ✓ | ✓ | Var |
| Yazı: yazı tipi ekleme, aralık, kavis, stil | ✓ | ✓ | ✓ | Var |
| Filtre ve efektler | ✓ | ~100 | ~100 | 56 |
| Dağıtma, hareket izi, piksel esnetme | ✓ | elle | ✓ | Var |
| Kolaj (2-9 fotoğraf) | 2-10 | – | ✓ | Var |
| Çıkartma: kendi kesimlerin, emoji, şekil | ✓ | – | ✓ | Var; çevrimiçi kitaplık görev |
| Replay / Actions (adım kaydı) | ✓ | ✓ | ✓ | Var (yerel, 50 fotoğrafa toplu uygulama); paylaşım görev |
| PSD açma ve kaydetme | – | ✓ | – | Var (8/16 bit RGB, katmanlı) |
| RAW (DNG) işleme | – | ✓ | – | Görev |
| 16 bit, CMYK, ICC renk yönetimi | – | ✓ | – | Görev |
| Metinden görsel, AI değiştir/genişlet, 2x/4x büyütme | ✓ | ✓ | ✓ | Görev (model veya sunucu gerekir) |
| Video düzenleme | ✓ | kısıtlı | ✓ | Görev |
| Topluluk, akış, şablon pazarı, abonelik, bulut | ✓ | – | ✓ | Görev (sunucu gerekir) |

## Şartnamedeki mimariden bilinçli ayrılıklar

- **Kotlin + C++ (NDK).** Şartnamedeki ilk seçenek (yerel uygulama + ortak C++ çekirdek). Motor masaüstünde de derlenir ve orada sınanır.
- **CPU motoru.** Önizleme ve dışa aktarma aynı koddan geçer, sonuç birebir aynıdır. GPU'ya taşıma görev olarak duruyor.
- **Sunucu yok.** Telefonda çalışan bir düzenleyici için gerekmiyor; uygulamanın internet izni de yok.
