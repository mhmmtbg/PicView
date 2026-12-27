#include <android/bitmap.h>
#include <jni.h>
#include "engine.hpp"
using namespace pv;
static Engine* E(jlong h) { return reinterpret_cast<Engine*>(h); }
static std::string S(JNIEnv* e, jbyteArray a) { jsize n = e->GetArrayLength(a); std::string s(n, 0); if (n) e->GetByteArrayRegion(a, 0, n, reinterpret_cast<jbyte*>(&s[0])); return s; }
struct Lock { JNIEnv* e; jobject b; AndroidBitmapInfo i{}; u8* p = nullptr; Lock(JNIEnv* E, jobject B) : e(E), b(B) { if (AndroidBitmap_getInfo(e, b, &i) == 0 && i.format == ANDROID_BITMAP_FORMAT_RGBA_8888) { void* q = nullptr; if (AndroidBitmap_lockPixels(e, b, &q) == 0) p = (u8*)q; } } ~Lock() { if (p) AndroidBitmap_unlockPixels(e, b); } };
static void toBitmap(const Img& im, Lock& l) { int w = std::min(im.w, (int)l.i.width), h = std::min(im.h, (int)l.i.height); parRows(h, [&](int a, int b) { for (int y = a; y < b; y++) { const u8* p = im.at(0, y); u8* q = l.p + (size_t)y * l.i.stride; for (int x = 0; x < w; x++, p += 4, q += 4) { int A = p[3]; if (A == 255) memcpy(q, p, 4); else { q[0] = (p[0] * A + 127) / 255; q[1] = (p[1] * A + 127) / 255; q[2] = (p[2] * A + 127) / 255; q[3] = A; } } } }); }
extern "C" {
#define F(r, n) JNIEXPORT r JNICALL Java_com_mhmmtbg_picview_engine_Native_##n
F(jlong, create)(JNIEnv*, jobject) { return reinterpret_cast<jlong>(new Engine()); }
F(void, destroy)(JNIEnv*, jobject, jlong h) { delete E(h); }
F(jbyteArray, exec)(JNIEnv* e, jobject, jlong h, jbyteArray c) {
    std::string r; try { r = E(h)->exec(S(e, c)); } catch (const std::bad_alloc&) { r = "err bellek"; } catch (const std::exception&) { r = "err"; }
    jbyteArray o = e->NewByteArray((jsize)r.size()); if (o) e->SetByteArrayRegion(o, 0, (jsize)r.size(), reinterpret_cast<const jbyte*>(r.data())); return o;
}
F(void, stroke)(JNIEnv* e, jobject, jlong h, jfloatArray a, jint n) { std::vector<float> v((size_t)n * 3); e->GetFloatArrayRegion(a, 0, n * 3, v.data()); E(h)->strokePts(v.data(), n); }
F(jboolean, stash)(JNIEnv* e, jobject, jlong h, jobject bm) {
    Lock l(e, bm); if (!l.p) return false; try { Img im(l.i.width, l.i.height); parRows(im.h, [&](int a, int b) { for (int y = a; y < b; y++) { const u8* p = l.p + (size_t)y * l.i.stride; u8* q = im.at(0, y); for (int x = 0; x < im.w; x++, p += 4, q += 4) { int A = p[3]; if (A == 255) memcpy(q, p, 4); else if (A) { for (int c = 0; c < 3; c++) q[c] = std::min(255, (p[c] * 255 + A / 2) / A); q[3] = A; } } } }); E(h)->stash = std::move(im); } catch (const std::bad_alloc&) { return false; } return true;
}
/** Düz alfa maskesi (float 0..1) */
F(jboolean, stashMask)(JNIEnv* e, jobject, jlong h, jobject buf, jint w, jint hh) { float* p = (float*)e->GetDirectBufferAddress(buf); if (!p || e->GetDirectBufferCapacity(buf) < (jlong)w * hh) return false; Img im(w, hh); for (size_t i = 0; i < (size_t)w * hh; i++) { im.d[i * 4 + 3] = to8((p[i] - .15f) / .7f); } E(h)->stash = std::move(im); return true; }
F(jboolean, view)(JNIEnv* e, jobject, jlong h, jobject bm, jfloatArray m, jint bg, jint phase, jint ov) { Lock l(e, bm); if (!l.p) return false; float f[6]; e->GetFloatArrayRegion(m, 0, 6, f); try { E(h)->view(l.p, l.i.width, l.i.height, l.i.stride, f, (uint32_t)bg, phase, ov); } catch (const std::bad_alloc&) { return false; } return true; }
/** Birleşik görüntü -> aynı boyutta bitmap */
F(jboolean, flat)(JNIEnv* e, jobject, jlong h, jobject bm) { Lock l(e, bm); if (!l.p) return false; try { Img o = E(h)->flat(); if (o.w != (int)l.i.width || o.h != (int)l.i.height) o = resize(o, l.i.width, l.i.height); toBitmap(o, l); } catch (const std::bad_alloc&) { return false; } return true; }
/** Katman (veya maskesi) küçük resmi; mode 0 içerik, 1 maske, 2 birleşik, 3 katman kırpılmış */
F(jboolean, thumb)(JNIEnv* e, jobject, jlong h, jobject bm, jint id, jint mode) {
    Lock l(e, bm); if (!l.p) return false; Engine& g = *E(h); int W = l.i.width, H = l.i.height; memset(l.p, 0, (size_t)l.i.stride * H); if (g.s.w == 0) return false; LP p = g.find(id); Rect r = g.docR(); if (mode != 2 && !p) return false; if (mode == 3) { Rect b = p->bounds(); if (!b.empty()) r = b; }
    float k = std::max((float)r.w / W, (float)r.h / H); int L = clampv((int)floorf(log2f(std::max(1.f, k))), 0, MAXL - 1); Rect q = {r.x >> L, r.y >> L, std::max(1, r.w >> L), std::max(1, r.h >> L)}; Img im;
    if (mode == 2) im = g.flat(L, q); else if (mode == 1) { if (!p->hasMask) return false; std::vector<u8> t((size_t)q.w * q.h); p->mask.ensure(L, {q.x - (p->mx >> L) - 1, q.y - (p->my >> L) - 1, q.w + 2, q.h + 2}); g.readMask(*p, L, q, t.data()); im = Img(q.w, q.h); for (size_t i = 0; i < t.size(); i++) { im.d[i * 4] = im.d[i * 4 + 1] = im.d[i * 4 + 2] = t[i]; im.d[i * 4 + 3] = 255; } }
    else if (p->kind == K_GROUP || p->kind == K_ADJ) return false; else im = layerImg(*p, L, q, false);
    float s = k / (1 << L); int ox = (int)((W - q.w / s) / 2), oy = (int)((H - q.h / s) / 2); Img o(W, H); for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) { float X = (x - ox + .5f) * s - .5f, Y = (y - oy + .5f) * s - .5f, c[4]; if (X < -.5f || Y < -.5f || X > q.w - .5f || Y > q.h - .5f) continue; bilin(im, X, Y, c, true); u8* d = o.at(x, y); for (int i = 0; i < 4; i++) d[i] = c8(c[i]); } toBitmap(o, l); return true;
}
/** Sürükleme görüntüleri: 0 taşınan, 1 üsttekiler, 2 sabit maske */
F(jboolean, sprite)(JNIEnv* e, jobject, jlong h, jobject bm, jint which) { Lock l(e, bm); auto& s = E(h)->spr; if (!l.p || !s.on) return false; toBitmap(which == 0 ? s.img : which == 1 ? s.over : s.mask, l); return true; }
F(jboolean, under)(JNIEnv* e, jobject, jlong h, jobject bm, jfloatArray m, jint bg) { Lock l(e, bm); if (!l.p || !E(h)->spr.on) return false; float f[6]; e->GetFloatArrayRegion(m, 0, 6, f); try { E(h)->sprUnder(l.p, l.i.width, l.i.height, l.i.stride, f, (uint32_t)bg); } catch (const std::bad_alloc&) { return false; } return true; }
F(jintArray, size)(JNIEnv* e, jobject, jlong h) { jint v[2] = {E(h)->s.w, E(h)->s.h}; jintArray a = e->NewIntArray(2); e->SetIntArrayRegion(a, 0, 2, v); return a; }
}
