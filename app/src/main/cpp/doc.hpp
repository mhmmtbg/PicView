// Belge modeli: katmanlar, durum (geçmiş için ucuz kopyalanır), matris yardımcıları.
#pragma once
#include "filters.hpp"
#include "inpaint.hpp"
namespace pv {
typedef std::array<double, 9> Mat;
inline Mat matI() { return {1, 0, 0, 0, 1, 0, 0, 0, 1}; }
inline Mat matT(double x, double y) { return {1, 0, x, 0, 1, y, 0, 0, 1}; }
inline Mat matS(double x, double y) { return {x, 0, 0, 0, y, 0, 0, 0, 1}; }
inline Mat matR(double a) { double c = cos(a), s = sin(a); if (fabs(c) < 1e-12) c = 0; if (fabs(s) < 1e-12) s = 0; return {c, -s, 0, s, c, 0, 0, 0, 1}; }
inline Mat mul(const Mat& a, const Mat& b) { Mat o; for (int i = 0; i < 3; i++) for (int j = 0; j < 3; j++) o[i * 3 + j] = a[i * 3] * b[j] + a[i * 3 + 1] * b[3 + j] + a[i * 3 + 2] * b[6 + j]; return o; }
inline Mat inv(const Mat& m) { double d = m[0] * (m[4] * m[8] - m[5] * m[7]) - m[1] * (m[3] * m[8] - m[5] * m[6]) + m[2] * (m[3] * m[7] - m[4] * m[6]); if (fabs(d) < 1e-14) d = 1e-14; return {(m[4] * m[8] - m[5] * m[7]) / d, (m[2] * m[7] - m[1] * m[8]) / d, (m[1] * m[5] - m[2] * m[4]) / d, (m[5] * m[6] - m[3] * m[8]) / d, (m[0] * m[8] - m[2] * m[6]) / d, (m[2] * m[3] - m[0] * m[5]) / d, (m[3] * m[7] - m[4] * m[6]) / d, (m[1] * m[6] - m[0] * m[7]) / d, (m[0] * m[4] - m[1] * m[3]) / d}; }
inline void app(const Mat& m, double x, double y, double& X, double& Y) { double w = m[6] * x + m[7] * y + m[8]; X = (m[0] * x + m[1] * y + m[2]) / w; Y = (m[3] * x + m[4] * y + m[5]) / w; }
/** Birim kare -> dörtgen (sol üst, sağ üst, sağ alt, sol alt) */
inline Mat quadMat(const double* q) {
    double dx1 = q[2] - q[4], dx2 = q[6] - q[4], sx = q[0] - q[2] + q[4] - q[6], dy1 = q[3] - q[5], dy2 = q[7] - q[5], sy = q[1] - q[3] + q[5] - q[7];
    if (fabs(sx) < 1e-7 && fabs(sy) < 1e-7) return {q[2] - q[0], q[6] - q[0], q[0], q[3] - q[1], q[7] - q[1], q[1], 0, 0, 1};
    double d = dx1 * dy2 - dx2 * dy1; if (fabs(d) < 1e-12) d = 1e-12; double g = (sx * dy2 - dx2 * sy) / d, h = (dx1 * sy - sx * dy1) / d;
    return {q[2] - q[0] + g * q[2], q[6] - q[0] + h * q[6], q[0], q[3] - q[1] + g * q[3], q[7] - q[1] + h * q[7], q[1], g, h, 1};
}

struct Smart { std::vector<Img> lv; explicit Smart(Img&& i) { lv.push_back(std::move(i)); while ((lv.back().w > 64 || lv.back().h > 64) && lv.size() < 7) lv.push_back(half(lv.back())); } };
enum Kind { K_PIXEL, K_ADJ, K_GROUP, K_SMART };
struct Fx { Plane4 under, over; };
struct Layer {
    int id = 0, kind = K_PIXEL; std::string name, meta; bool vis = true, lock = false, lockA = false, clip = false, open = true; float op = 1; int blend = B_NORMAL, parent = 0;
    Plane4 px; int ox = 0, oy = 0;
    bool hasMask = false, maskOn = true, maskLink = true; Plane1 mask; int mx = 0, my = 0;
    std::shared_ptr<Smart> src; Mat M = matI(), Mi = matI();
    std::string adj; std::shared_ptr<Adj> A;
    std::string fx; std::shared_ptr<Fx> fxc;
    void setM(const Mat& m) { M = m; Mi = inv(m); }
    Rect bounds() const {
        if (kind == K_PIXEL) { Rect r = tight(px); r.x += ox; r.y += oy; return r; }
        if (kind == K_SMART && src) { double a[4], b[4]; int w = src->lv[0].w, h = src->lv[0].h; app(M, 0, 0, a[0], b[0]); app(M, w, 0, a[1], b[1]); app(M, w, h, a[2], b[2]); app(M, 0, h, a[3], b[3]); int x0 = (int)floor(*std::min_element(a, a + 4)), x1 = (int)ceil(*std::max_element(a, a + 4)), y0 = (int)floor(*std::min_element(b, b + 4)), y1 = (int)ceil(*std::max_element(b, b + 4)); return {x0, y0, x1 - x0, y1 - y0}; }
        return {};
    }
};
typedef std::shared_ptr<Layer> LP;
struct State { int w = 0, h = 0, active = 0, nextId = 1; std::vector<LP> L; Plane1 sel; bool hasSel = false; std::string label; };

/** Katman içeriğini düz float'a okur: rgb 0..1 + alfa (maske dahil, opaklık hariç). r: L düzeyi koordinatı. */
inline bool fetch(const Layer& l, int L, const Rect& r, float* out, bool useMask = true) {
    size_t n = (size_t)r.w * r.h; static const std::vector<float> T = [] { std::vector<float> t(256); for (int i = 0; i < 256; i++) t[i] = i / 255.f; return t; }(); static thread_local std::vector<u8> tmp;
    if (l.kind == K_PIXEL) {
        if (l.px.empty()) return false; Rect q = {r.x - (int)floor(l.ox / (double)(1 << L) + .5), r.y - (int)floor(l.oy / (double)(1 << L) + .5), r.w, r.h};
        bool any = false; for (int ty = fdiv(q.y, TS); ty <= fdiv(q.y + q.h - 1, TS); ty++) for (int tx = fdiv(q.x, TS); tx <= fdiv(q.x + q.w - 1, TS); tx++) any |= l.px.get(tx, ty, L) != nullptr; if (!any) return false;
        tmp.resize(n * 4); l.px.read(L, q, tmp.data()); for (size_t i = 0; i < n * 4; i++) out[i] = T[tmp[i]];
    } else if (l.kind == K_SMART) {
        if (!l.src) return false; double s = 1 << L; Rect b = l.bounds(); if (Rect{(int)floor(b.x / s) - 1, (int)floor(b.y / s) - 1, (int)ceil(b.w / s) + 3, (int)ceil(b.h / s) + 3}.inter(r).empty()) return false;
        double cx = (r.x + r.w / 2.) * s, cy = (r.y + r.h / 2.) * s, x0, y0, x1, y1, x2, y2; app(l.Mi, cx, cy, x0, y0); app(l.Mi, cx + s, cy, x1, y1); app(l.Mi, cx, cy + s, x2, y2);
        double sc = std::max(hypot(x1 - x0, y1 - y0), hypot(x2 - x0, y2 - y0)); int ml = clampv((int)floor(log2(std::max(1.0, sc)) + .35), 0, (int)l.src->lv.size() - 1); const Img& S = l.src->lv[ml]; double k = 1.0 / (1 << ml); const Mat& m = l.Mi; bool persp = fabs(m[6]) + fabs(m[7]) > 1e-12;
        for (int y = 0; y < r.h; y++) { float* o = out + (size_t)y * r.w * 4; double Y = (r.y + y + .5) * s; for (int x = 0; x < r.w; x++, o += 4) { double X = (r.x + x + .5) * s, w = persp ? m[6] * X + m[7] * Y + m[8] : m[8]; if (persp && w * m[8] <= 0) { o[0] = o[1] = o[2] = o[3] = 0; continue; } float u = (float)((m[0] * X + m[1] * Y + m[2]) / w * k - .5), v = (float)((m[3] * X + m[4] * Y + m[5]) / w * k - .5); if (u <= -1 || v <= -1 || u >= S.w || v >= S.h) { o[0] = o[1] = o[2] = o[3] = 0; continue; } bilin(S, u, v, o); o[0] /= 255; o[1] /= 255; o[2] /= 255; o[3] /= 255; } }
    } else return false;
    if (useMask && l.hasMask && l.maskOn) { tmp.resize(n); l.mask.read(L, {r.x - (int)floor(l.mx / (double)(1 << L) + .5), r.y - (int)floor(l.my / (double)(1 << L) + .5), r.w, r.h}, tmp.data()); for (size_t i = 0; i < n; i++) out[i * 4 + 3] *= T[tmp[i]]; }
    return true;
}
/** Alanı düz RGBA8 görüntü olarak okur (paralel). */
inline Img layerImg(Layer& l, int L, const Rect& r, bool useMask) {
    l.px.ensure(L, {r.x - (l.ox >> L) - 1, r.y - (l.oy >> L) - 1, r.w + 2, r.h + 2}); if (l.hasMask) l.mask.ensure(L, {r.x - (l.mx >> L) - 1, r.y - (l.my >> L) - 1, r.w + 2, r.h + 2});
    Img o(r.w, r.h); int bh = 64; par((r.h + bh - 1) / bh, [&](int k) { Rect q = {r.x, r.y + k * bh, r.w, std::min(bh, r.h - k * bh)}; std::vector<float> f((size_t)q.w * q.h * 4); if (!fetch(l, L, q, f.data(), useMask)) return; u8* p = o.at(0, k * bh); for (size_t i = 0; i < f.size(); i++) p[i] = to8(f[i]); }); return o;
}

/** Katman stillerini (gölge, kontur, parıltı, kaplama, kabartma) hesaplar. */
inline void computeFx(Layer& l, int W, int H) {
    Args a(l.fx); l.fxc = std::make_shared<Fx>(); Rect b = l.bounds(); if (b.empty() || l.fx.empty()) return;
    float mg = 2; if (a.i("shadow")) mg = std::max(mg, a.f("sh_dist", 20) + a.f("sh_size", 20) * 1.6f + 2); if (a.i("glow")) mg = std::max(mg, a.f("gl_size", 30) * 1.6f + 2); if (a.i("stroke")) mg = std::max(mg, a.f("st_size", 8) + 2);
    Rect r = b.grow((int)mg).inter({-(int)mg, -(int)mg, W + 2 * (int)mg, H + 2 * (int)mg}); if (r.empty()) return; Img c = layerImg(l, 0, r, true); int w = r.w, h = r.h; Gray al(w, h); for (size_t i = 0; i < al.d.size(); i++) al.d[i] = c.d[i * 4 + 3]; c = Img();
    Img un(w, h), ov(w, h); bool hu = false, ho = false;
    auto put = [&](Img& t, size_t i, const float* q, float k) { if (k <= 0) return; u8* p = &t.d[i * 4]; float A = k + p[3] / 255.f * (1 - k); for (int j = 0; j < 3; j++) p[j] = c8((q[j] * 255 * k + p[j] * p[3] / 255.f * (1 - k)) / A); p[3] = to8(A); };
    auto blurA = [&](const Gray& g, float size, float spread) { Gray t = spread > 0 ? dilate(g, size * spread) : g; return gaussG(t, std::max(.01f, size * (1 - spread) * .5f)); };
    if (a.i("shadow")) { hu = true; auto q = a.col("sh_color", 0); float op = a.f("sh_op", 60) / 100, an = a.f("sh_angle", 120) * (float)M_PI / 180, d = a.f("sh_dist", 20); Gray g = blurA(al, a.f("sh_size", 20), a.f("sh_spread") / 100); int dx = (int)roundf(-cosf(an) * d), dy = (int)roundf(sinf(an) * d); for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) { int X = x - dx, Y = y - dy; if (X < 0 || Y < 0 || X >= w || Y >= h) continue; put(un, (size_t)y * w + x, q.data(), g.at(X, Y) / 255.f * op); } }
    if (a.i("glow")) { hu = true; auto q = a.col("gl_color", 0xFFE08A); float op = a.f("gl_op", 80) / 100; Gray g = blurA(al, a.f("gl_size", 30), .25f); for (size_t i = 0; i < g.d.size(); i++) put(un, i, q.data(), sat(g.d[i] / 255.f * 1.4f) * op); }
    if (a.i("color")) { ho = true; auto q = a.col("co_color", 0xFF3B30); float op = a.f("co_op", 100) / 100; for (size_t i = 0; i < al.d.size(); i++) put(ov, i, q.data(), al.d[i] / 255.f * op); }
    if (a.i("grad")) { ho = true; auto st = parseStops(a.s("gr_stops", "0:#FF6A00,1:#7A00FF")); float op = a.f("gr_op", 100) / 100, an = a.f("gr_angle", 90) * (float)M_PI / 180, cx = b.x - r.x + b.w / 2.f, cy = b.y - r.y + b.h / 2.f, L = (fabsf(cosf(an)) * b.w + fabsf(sinf(an)) * b.h) / 2 + 1e-3f; for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) { size_t i = (size_t)y * w + x; if (!al.d[i]) continue; float q[3]; evalStops(st, (((x - cx) * cosf(an) - (y - cy) * sinf(an)) / L + 1) / 2, q); put(ov, i, q, al.d[i] / 255.f * op); } }
    if (a.i("ishadow")) { ho = true; auto q = a.col("is_color", 0); float op = a.f("is_op", 60) / 100, an = a.f("is_angle", 120) * (float)M_PI / 180, d = a.f("is_dist", 10); Gray iv = al; for (auto& v : iv.d) v = 255 - v; Gray g = blurA(iv, a.f("is_size", 14), 0); int dx = (int)roundf(-cosf(an) * d), dy = (int)roundf(sinf(an) * d); for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) put(ov, (size_t)y * w + x, q.data(), g.at(clampv(x - dx, 0, w - 1), clampv(y - dy, 0, h - 1)) / 255.f * al.at(x, y) / 255.f * op); }
    if (a.i("iglow")) { ho = true; auto q = a.col("ig_color", 0xFFFFFF); float op = a.f("ig_op", 70) / 100; Gray iv = al; for (auto& v : iv.d) v = 255 - v; Gray g = blurA(iv, a.f("ig_size", 20), 0); for (size_t i = 0; i < g.d.size(); i++) put(ov, i, q.data(), sat(g.d[i] / 255.f * 1.4f) * al.d[i] / 255.f * op); }
    if (a.i("bevel")) { ho = true; float sz = a.f("be_size", 12), dp = a.f("be_depth", 100) / 100, an = a.f("be_angle", 120) * (float)M_PI / 180, op = a.f("be_op", 70) / 100; Gray g = gaussG(al, sz * .5f + .3f); float wt[3] = {1, 1, 1}, bk[3] = {0, 0, 0}, lx = cosf(an), ly = -sinf(an); for (int y = 1; y < h - 1; y++) for (int x = 1; x < w - 1; x++) { size_t i = (size_t)y * w + x; if (!al.d[i]) continue; float gx = (g.at(x + 1, y) - g.at(x - 1, y)) / 255.f, gy = (g.at(x, y + 1) - g.at(x, y - 1)) / 255.f; float v = -(gx * lx + gy * ly) * sz * dp * 1.4f; put(ov, i, v > 0 ? wt : bk, std::min(1.f, fabsf(v)) * al.d[i] / 255.f * op); } }
    if (a.i("stroke")) { ho = true; auto q = a.col("st_color", 0xFFFFFF); float s = a.f("st_size", 8), op = a.f("st_op", 100) / 100; int p = a.i("st_pos"); Gray O = p == 1 ? al : dilate(al, p == 2 ? s / 2 : s), I = p == 0 ? al : dilate(al, p == 2 ? -s / 2 : -s); for (size_t i = 0; i < al.d.size(); i++) { float k = p == 0 ? O.d[i] / 255.f * (1 - I.d[i] / 255.f) : std::max(0.f, (O.d[i] - I.d[i]) / 255.f); put(ov, i, q.data(), k * op); } }
    if (hu) l.fxc->under.write(r, un.d.data()); if (ho) l.fxc->over.write(r, ov.d.data());
}

/** Çokgen doldurma (tek-çift kuralı), 4x düşey örnekleme + yatay tam kapsama. */
inline void fillPoly(const std::vector<float>& p, Gray& g) {
    size_t n = p.size() / 2; if (n < 3) return; float mn = 1e9, mx = -1e9; for (size_t i = 0; i < n; i++) { mn = std::min(mn, p[i * 2 + 1]); mx = std::max(mx, p[i * 2 + 1]); } int y0 = std::max(0, (int)floorf(mn)), y1 = std::min(g.h - 1, (int)ceilf(mx));
    parRows(std::max(0, y1 - y0 + 1), [&](int a, int b) { std::vector<float> c(g.w + 2), xs; for (int y = y0 + a; y < y0 + b; y++) { std::fill(c.begin(), c.end(), 0.f); for (int s = 0; s < 4; s++) { float Y = y + (s + .5f) / 4; xs.clear(); for (size_t i = 0; i < n; i++) { float xa = p[i * 2], ya = p[i * 2 + 1], xb = p[(i + 1) % n * 2], yb = p[(i + 1) % n * 2 + 1]; if ((ya <= Y) == (yb <= Y)) continue; xs.push_back(xa + (Y - ya) / (yb - ya) * (xb - xa)); } std::sort(xs.begin(), xs.end()); for (size_t i = 0; i + 1 < xs.size(); i += 2) { float u = clampv(xs[i], 0.f, (float)g.w), v = clampv(xs[i + 1], 0.f, (float)g.w); if (v <= u) continue; int iu = (int)u, iv = (int)v; if (iu == iv) c[iu] += (v - u) / 4; else { c[iu] += (iu + 1 - u) / 4; for (int x = iu + 1; x < iv; x++) c[x] += .25f; c[iv] += (v - iv) / 4; } } } for (int x = 0; x < g.w; x++) if (c[x] > 0) g.at(x, y) = to8(c[x]); } });
}
}  // namespace pv
