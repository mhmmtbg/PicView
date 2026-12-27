// Photoshop karışım modları (float, 0..1).
#pragma once
#include "core.hpp"
namespace pv {
enum Blend { B_NORMAL, B_DISSOLVE, B_DARKEN, B_MULTIPLY, B_COLORBURN, B_LINEARBURN, B_DARKER, B_LIGHTEN, B_SCREEN, B_COLORDODGE, B_ADD, B_LIGHTER, B_OVERLAY, B_SOFT, B_HARD, B_VIVID, B_LINEAR, B_PIN, B_HARDMIX, B_DIFF, B_EXCL, B_SUB, B_DIV, B_HUE, B_SAT, B_COLOR, B_LUM, B_XOR, B_PASS, B_COUNT };
inline float lumf(const float* c) { return .3f * c[0] + .59f * c[1] + .11f * c[2]; }
inline void setLum(const float* c, float l, float* o) {
    float d = l - lumf(c); float r[3] = {c[0] + d, c[1] + d, c[2] + d}; float n = std::min(r[0], std::min(r[1], r[2])), x = std::max(r[0], std::max(r[1], r[2]));
    if (n < 0) for (int i = 0; i < 3; i++) r[i] = l + (r[i] - l) * l / (l - n + 1e-9f);
    if (x > 1) for (int i = 0; i < 3; i++) r[i] = l + (r[i] - l) * (1 - l) / (x - l + 1e-9f);
    o[0] = r[0]; o[1] = r[1]; o[2] = r[2];
}
inline float satOf(const float* c) { return std::max(c[0], std::max(c[1], c[2])) - std::min(c[0], std::min(c[1], c[2])); }
inline void setSat(const float* c, float s, float* o) { float n = std::min(c[0], std::min(c[1], c[2])), x = std::max(c[0], std::max(c[1], c[2])); float k = x > n ? s / (x - n) : 0; for (int i = 0; i < 3; i++) o[i] = (c[i] - n) * k; }

template <int M> inline float ch(float b, float s) {
    switch (M) {
        case B_DARKEN: return std::min(b, s);
        case B_MULTIPLY: return b * s;
        case B_COLORBURN: return b >= 1 ? 1 : s <= 0 ? 0 : 1 - std::min(1.f, (1 - b) / s);
        case B_LINEARBURN: return std::max(0.f, b + s - 1);
        case B_LIGHTEN: return std::max(b, s);
        case B_SCREEN: return b + s - b * s;
        case B_COLORDODGE: return b <= 0 ? 0 : s >= 1 ? 1 : std::min(1.f, b / (1 - s));
        case B_ADD: return std::min(1.f, b + s);
        case B_OVERLAY: return b <= .5f ? 2 * b * s : 1 - 2 * (1 - b) * (1 - s);
        case B_HARD: return s <= .5f ? 2 * b * s : 1 - 2 * (1 - b) * (1 - s);
        case B_SOFT: { if (s <= .5f) return b - (1 - 2 * s) * b * (1 - b); float d = b <= .25f ? ((16 * b - 12) * b + 4) * b : sqrtf(b); return b + (2 * s - 1) * (d - b); }
        case B_VIVID: return s <= .5f ? ch<B_COLORBURN>(b, 2 * s) : ch<B_COLORDODGE>(b, 2 * s - 1);
        case B_LINEAR: return sat(b + 2 * s - 1);
        case B_PIN: return s <= .5f ? std::min(b, 2 * s) : std::max(b, 2 * s - 1);
        case B_HARDMIX: return b + s >= 1 ? 1.f : 0.f;
        case B_DIFF: return fabsf(b - s);
        case B_EXCL: return b + s - 2 * b * s;
        case B_SUB: return std::max(0.f, b - s);
        case B_DIV: return s <= 0 ? (b <= 0 ? 0.f : 1.f) : std::min(1.f, b / s);
        default: return s;
    }
}
template <int M> inline void mix3(const float* b, const float* s, float* o) {
    switch (M) {
        case B_DARKER: { const float* p = lumf(b) < lumf(s) ? b : s; o[0] = p[0]; o[1] = p[1]; o[2] = p[2]; return; }
        case B_LIGHTER: { const float* p = lumf(b) > lumf(s) ? b : s; o[0] = p[0]; o[1] = p[1]; o[2] = p[2]; return; }
        case B_HUE: { float t[3]; setSat(s, satOf(b), t); setLum(t, lumf(b), o); return; }
        case B_SAT: { float t[3]; setSat(b, satOf(s), t); setLum(t, lumf(b), o); return; }
        case B_COLOR: setLum(s, lumf(b), o); return;
        case B_LUM: setLum(b, lumf(s), o); return;
        default: for (int i = 0; i < 3; i++) o[i] = ch<M>(b[i], s[i]);
    }
}
/** acc: ön-çarpılmış birikim; src: düz renk + alfa. atop: arka alfa korunur (kırpma maskesi). */
template <int M> void blendRow(float* acc, const float* src, int n, bool atop, int X, int Y) {
    for (int i = 0; i < n; i++, acc += 4, src += 4) {
        float as = src[3]; if (as <= 0) continue; float ab = acc[3];
        if (M == B_DISSOLVE) as = rnd2(X + i, Y, 77) < as ? 1.f : 0.f;
        if (M == B_XOR) { float ar = as * (1 - ab) + ab * (1 - as); for (int c = 0; c < 3; c++) acc[c] = src[c] * as * (1 - ab) + acc[c] * (1 - as); acc[3] = ar; continue; }
        float o[3];
        if (ab > 1e-5f) { float inv = 1.f / ab, b[3] = {std::min(1.f, acc[0] * inv), std::min(1.f, acc[1] * inv), std::min(1.f, acc[2] * inv)}; mix3<M>(b, src, o); }
        else { o[0] = src[0]; o[1] = src[1]; o[2] = src[2]; }
        if (atop) { float k = as * ab; for (int c = 0; c < 3; c++) acc[c] = acc[c] * (1 - as) + o[c] * k; }
        else { for (int c = 0; c < 3; c++) acc[c] = acc[c] * (1 - as) + as * ((1 - ab) * src[c] + ab * o[c]); acc[3] = as + ab - as * ab; }
    }
}
inline void blendNormal(float* acc, const float* src, int n, bool atop) {
    if (atop) { for (int i = 0; i < n; i++) { float as = src[i * 4 + 3], k = as * acc[i * 4 + 3], q = 1 - as; acc[i * 4] = acc[i * 4] * q + src[i * 4] * k; acc[i * 4 + 1] = acc[i * 4 + 1] * q + src[i * 4 + 1] * k; acc[i * 4 + 2] = acc[i * 4 + 2] * q + src[i * 4 + 2] * k; } }
    else for (int i = 0; i < n; i++) { float as = src[i * 4 + 3], q = 1 - as; acc[i * 4] = acc[i * 4] * q + src[i * 4] * as; acc[i * 4 + 1] = acc[i * 4 + 1] * q + src[i * 4 + 1] * as; acc[i * 4 + 2] = acc[i * 4 + 2] * q + src[i * 4 + 2] * as; acc[i * 4 + 3] = as + acc[i * 4 + 3] * q; }
}
typedef void (*RowFn)(float*, const float*, int, bool, int, int);
template <int... I> inline RowFn rowFn(int m, std::integer_sequence<int, I...>) { static const RowFn t[] = {&blendRow<I>...}; return t[m]; }
inline void blendBuf(float* acc, const float* src, int w, int h, int mode, bool atop, int X, int Y) {
    if (mode < 0 || mode >= B_PASS) mode = 0;
    if (mode == 0) { blendNormal(acc, src, w * h, atop); return; }
    RowFn f = rowFn(mode, std::make_integer_sequence<int, B_PASS>());
    for (int y = 0; y < h; y++) f(acc + (size_t)y * w * 4, src + (size_t)y * w * 4, w, atop, X, Y + y);
}
}  // namespace pv
