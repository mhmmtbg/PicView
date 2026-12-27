# PicView

Telefonda çalışan, katmanlı fotoğraf düzenleyici (Android 9+). İnternet izni yoktur; fotoğraflar cihazda kalır.

**İndirme:** [Releases](../../releases/latest) sayfasından APK.

- Katman, grup, maske, kırpma maskesi, 28 karışım modu, 8 katman stili
- 19 tür ayar katmanı (eğriler, düzeyler, HSL, seçici renk, LUT…)
- 56 filtre ve efekt, 22 hazır görünüm
- 7 seçim aracı, konu ayırma, kenar iyileştirme
- Fırça, klon, iyileştirme, nesne silme, sıvılaştırma
- Yazı, şekil, çıkartma, kolaj, adım kaydı
- PSD açma/kaydetme, JPG/PNG/WebP

Photoshop ve Picsart ile kıyaslama: [docs/OZELLIKLER.md](docs/OZELLIKLER.md)

## Yapı

| Klasör | İçerik |
|---|---|
| `app/src/main/cpp` | Motor: `core` (döşemeli katmanlar), `blend`, `adjust`, `filters`, `inpaint`, `doc`, `engine`, `commands`, `io` (proje + PSD) |
| `app/src/main/java/.../editor` | Durum, tuval ve dokunma, yazı/şekil çizimi, araç tanımları |
| `app/src/main/java/.../ui` | Compose arayüzü |
| `tools/enginetest` | Motorun masaüstü testleri: `python3 test_engine.py` |
| `tools/uitest` | Emülatörde ekran ekran denetim |

Arayüz motorla metin komutlarıyla konuşur (`fapply cmd=gaussian%20radius=8`). Yeni filtre eklemek için `filters.hpp` içine işlev, `Specs.kt` içine tanım yazmak yeterlidir.

`main` dalına her gönderimde motor testleri çalışır, APK derlenir ve sürüm yayınlanır.
