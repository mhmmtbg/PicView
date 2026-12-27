// İçeriğe duyarlı doldurma: çok ölçekli PatchMatch (yapay zekâ modeli gerektirmez).
#pragma once
#include "core.hpp"
namespace pv {
class Inpaint {
    static constexpr int R = 3;  // 7x7 yama
    struct Lv { Img im; Gray hole; };
    static float dist(const Img& t, int tx, int ty, const Img& s, int sx, int sy, float best) {
        float d = 0;
        for (int j = -R; j <= R; j++) { if (ty + j < 0 || ty + j >= t.h) { d += 7 * 1200; continue; }
            for (int i = -R; i <= R; i++) { int x = tx + i; if (x < 0 || x >= t.w) { d += 1200; continue; } const u8 *a = t.at(x, ty + j), *b = s.at(sx + i, sy + j); int r = a[0] - b[0], g = a[1] - b[1], c = a[2] - b[2]; d += r * r + g * g + c * c; }
            if (d >= best) return d; }
        return d;
    }
    struct NN { int16_t x, y; float d; };
    static void level(Img& T, const Img& S, const Gray& hole, std::vector<NN>& nn, const std::vector<u8>& valid, const std::vector<std::pair<int16_t, int16_t>>& vlist, int em, int pm, uint32_t seed, bool coarse) {
        int w = T.w, h = T.h; std::vector<u8> tgt((size_t)w * h, 0); int x0 = w, y0 = h, x1 = -1, y1 = -1;
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) if (hole.at(x, y)) { x0 = std::min(x0, x); x1 = std::max(x1, x); y0 = std::min(y0, y); y1 = std::max(y1, y); }
        if (x1 < 0) return; x0 = std::max(0, x0 - R); y0 = std::max(0, y0 - R); x1 = std::min(w - 1, x1 + R); y1 = std::min(h - 1, y1 + R);
        for (int y = y0; y <= y1; y++) for (int x = x0; x <= x1; x++) { bool a = false; for (int j = -R; j <= R && !a; j++) for (int i = -R; i <= R; i++) { int X = x + i, Y = y + j; if (X >= 0 && Y >= 0 && X < w && Y < h && hole.at(X, Y)) { a = true; break; } } tgt[(size_t)y * w + x] = a; }
        auto V = [&](int x, int y) { return x >= 0 && y >= 0 && x < w && y < h && valid[(size_t)y * w + x]; };
        // Boşluk kenarına uzaklıkla azalan oy ağırlığı
        std::vector<float> conf((size_t)w * h, 1.f); { Gray g = gaussG(hole, 4.f); for (size_t i = 0; i < conf.size(); i++) conf[i] = powf(1.3f, -g.d[i] / 20.f); }
        auto vote = [&](bool last) {
            Img O = T;
            parRows(y1 - y0 + 1, [&](int a, int b) { for (int y = y0 + a; y < y0 + b; y++) for (int x = x0; x <= x1; x++) { if (!hole.at(x, y)) continue; float c[3] = {0, 0, 0}, W = 0; float ds[49]; int m = 0; const u8* ps[49]; float ws[49];
                for (int j = -R; j <= R; j++) for (int i = -R; i <= R; i++) { int X = x + i, Y = y + j; if (X < 0 || Y < 0 || X >= w || Y >= h) continue; size_t k = (size_t)Y * w + X; if (!tgt[k]) continue; const NN& n = nn[k]; if (!V(n.x, n.y)) continue; ds[m] = n.d; ws[m] = conf[k] * (last && !i && !j ? 8.f : 1.f); ps[m++] = S.at(n.x - i, n.y - j); }
                if (!m) continue; std::vector<float> q(ds, ds + m); std::nth_element(q.begin(), q.begin() + m * 3 / 4, q.end()); float sg = std::max(200.f, q[m * 3 / 4]);
                for (int i = 0; i < m; i++) { float g = ws[i] * expf(-2 * ds[i] / sg); c[0] += ps[i][0] * g; c[1] += ps[i][1] * g; c[2] += ps[i][2] * g; W += g; }
                if (last) { float bd = 1e30f; int bi = 0; for (int i = 0; i < 3; i++) c[i] /= W; for (int i = 0; i < m; i++) { float d = 0; for (int z = 0; z < 3; z++) d += (ps[i][z] - c[z]) * (ps[i][z] - c[z]); d += ds[i] * .002f; if (d < bd) { bd = d; bi = i; } } for (int i = 0; i < 3; i++) c[i] = c[i] * .35f + ps[bi][i] * .65f; W = 1; }
                u8* o = O.at(x, y); for (int i = 0; i < 3; i++) o[i] = c8(c[i] / W); o[3] = 255; } });
            T = std::move(O); };
        if (!coarse) { for (auto& n : nn) if (n.x >= 0) n.d = 0; vote(false); }  // ince düzeyde önce net dokuyu kur
        float sp = 49 * 3 * 260.f / ((float)w * w + (float)h * h);  // yakın kaynağı yeğle
        for (int e = 0; e < em; e++) {
            parRows(y1 - y0 + 1, [&](int a, int b) { for (int y = y0 + a; y < y0 + b; y++) for (int x = x0; x <= x1; x++) { size_t k = (size_t)y * w + x; if (!tgt[k]) continue; NN& n = nn[k]; if (!V(n.x, n.y)) { auto p = vlist[hash2(x, y, seed + e) % vlist.size()]; n.x = p.first; n.y = p.second; } float b0 = sp * ((x - n.x) * (float)(x - n.x) + (y - n.y) * (float)(y - n.y)); n.d = b0 + dist(T, x, y, S, n.x, n.y, 1e30f); } });
            for (int it = 0; it < pm; it++) { bool rev = it & 1;
                parRows(y1 - y0 + 1, [&](int a, int b) {
                    uint32_t rs = hash2(a, it * 7 + e, seed) | 1; auto rnd = [&]() { rs ^= rs << 13; rs ^= rs >> 17; rs ^= rs << 5; return rs; };
                    for (int yy = a; yy < b; yy++) for (int xx = 0; xx <= x1 - x0; xx++) {
                        int y = rev ? y0 + b - 1 - (yy - a) : y0 + yy, x = rev ? x1 - xx : x0 + xx; size_t k = (size_t)y * w + x; if (!tgt[k]) continue; NN& n = nn[k]; int s = rev ? 1 : -1;
                        auto tryp = [&](int sx, int sy) { if (!V(sx, sy) || (sx == n.x && sy == n.y)) return; float b0 = sp * ((x - sx) * (float)(x - sx) + (y - sy) * (float)(y - sy)); if (b0 >= n.d) return; float d = b0 + dist(T, x, y, S, sx, sy, n.d - b0); if (d < n.d) { n.x = sx; n.y = sy; n.d = d; } };
                        if (x + s >= x0 && x + s <= x1 && tgt[k + s]) tryp(nn[k + s].x - s, nn[k + s].y);
                        if (y + s >= y0 && y + s <= y1 && tgt[k + (ptrdiff_t)s * w]) tryp(nn[k + (ptrdiff_t)s * w].x, nn[k + (ptrdiff_t)s * w].y - s);
                        for (int r = std::max(w, h) / 2; r >= 1; r /= 3) tryp(n.x + (int)(rnd() % (2 * r + 1)) - r, n.y + (int)(rnd() % (2 * r + 1)) - r);
                    }
                }, 24); }
            vote(e == em - 1);
        }
    }
    static void validity(const Img& s, const Gray& hole, std::vector<u8>& v, std::vector<std::pair<int16_t, int16_t>>& l) {
        int w = s.w, h = s.h; std::vector<int> I((size_t)(w + 1) * (h + 1), 0); for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) I[(size_t)(y + 1) * (w + 1) + x + 1] = I[(size_t)y * (w + 1) + x + 1] + I[(size_t)(y + 1) * (w + 1) + x] - I[(size_t)y * (w + 1) + x] + (hole.at(x, y) || s.at(x, y)[3] < 128);
        v.assign((size_t)w * h, 0); l.clear(); for (int y = R; y < h - R; y++) for (int x = R; x < w - R; x++) { int a = x - R, b = y - R, c = x + R + 1, d = y + R + 1; if (I[(size_t)d * (w + 1) + c] - I[(size_t)b * (w + 1) + c] - I[(size_t)d * (w + 1) + a] + I[(size_t)b * (w + 1) + a] == 0) { v[(size_t)y * w + x] = 1; l.push_back({(int16_t)x, (int16_t)y}); } }
    }
public:
    /** hole>0 pikselleri çevreden doldurur. */
    static bool fill(Img& im, const Gray& hole) {
        std::vector<Lv> P; P.push_back({im, hole}); for (auto& x : P[0].hole.d) x = x > 8 ? 255 : 0;
        size_t area = 0; for (auto x : P[0].hole.d) area += x > 0; if (!area) return false;
        while (std::min(P.back().im.w, P.back().im.h) > 48 && P.size() < 8) {
            const Lv& a = P.back(); Lv b; b.im = half(a.im); b.hole = Gray(b.im.w, b.im.h);
            for (int y = 0; y < b.im.h; y++) for (int x = 0; x < b.im.w; x++) { int m = 0; for (int j = 0; j < 2; j++) for (int i = 0; i < 2; i++) m |= a.hole.at(std::min(2 * x + i, a.im.w - 1), std::min(2 * y + j, a.im.h - 1)); b.hole.at(x, y) = m ? 255 : 0; }
            size_t n = 0, vv = 0; std::vector<u8> v; std::vector<std::pair<int16_t, int16_t>> l; validity(b.im, b.hole, v, l); vv = l.size(); for (auto x : b.hole.d) n += x > 0; if (n < 4 || vv < 64) break; P.push_back(std::move(b));
        }
        Img T; std::vector<NN> nn; int pw = 0;
        for (int L = (int)P.size() - 1; L >= 0; L--) {
            const Img& S = P[L].im; const Gray& H = P[L].hole; int w = S.w, h = S.h; std::vector<u8> v; std::vector<std::pair<int16_t, int16_t>> l; validity(S, H, v, l); if (l.size() < 8) return false;
            std::vector<NN> n2((size_t)w * h, {-1, -1, 1e30f}); Img T2 = S; size_t ha = 0; for (auto x : H.d) ha += x > 0;
            if (T.empty()) {  // en kaba düzey: kenardan içeri yumuşak doldurma
                std::vector<float> c((size_t)w * h * 4, 0); for (int i = 0; i < w * h; i++) if (!H.d[i] && S.d[i * 4 + 3] > 127) { for (int k = 0; k < 3; k++) c[i * 4 + k] = S.d[i * 4 + k]; c[i * 4 + 3] = 1; }
                for (int it = 0; it < w + h; it++) { bool ch = false; auto q = c; for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) { size_t i = (size_t)y * w + x; if (c[i * 4 + 3] > 0) continue; float s[4] = {0, 0, 0, 0}; const int dx[4] = {1, -1, 0, 0}, dy[4] = {0, 0, 1, -1}; for (int k = 0; k < 4; k++) { int X = x + dx[k], Y = y + dy[k]; if (X < 0 || Y < 0 || X >= w || Y >= h) continue; const float* p = &c[((size_t)Y * w + X) * 4]; if (p[3] > 0) { s[0] += p[0]; s[1] += p[1]; s[2] += p[2]; s[3] += 1; } } if (s[3] > 0) { for (int k = 0; k < 3; k++) q[i * 4 + k] = s[k] / s[3]; q[i * 4 + 3] = 1; ch = true; } } c = q; if (!ch) break; }
                for (int i = 0; i < w * h; i++) if (H.d[i]) { for (int k = 0; k < 3; k++) T2.d[i * 4 + k] = c8(c[i * 4 + k]); T2.d[i * 4 + 3] = 255; }
            } else {
                for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) { size_t i = (size_t)y * w + x; const NN& n = nn[(size_t)std::min(y / 2, T.h - 1) * pw + std::min(x / 2, T.w - 1)]; if (n.x >= 0) { n2[i].x = n.x * 2 + (x & 1); n2[i].y = n.y * 2 + (y & 1); } if (H.d[i]) { memcpy(&T2.d[i * 4], T.at(std::min(x / 2, T.w - 1), std::min(y / 2, T.h - 1)), 3); T2.d[i * 4 + 3] = 255; } }
            }
            int em = L == (int)P.size() - 1 ? 24 : ha < 4000 ? 10 : ha < 20000 ? 6 : ha < 80000 ? 3 : 1, pm = ha < 20000 ? 4 : ha < 200000 ? 2 : 1;
            level(T2, S, H, n2, v, l, em, pm, 1234 + L, L == (int)P.size() - 1); T = std::move(T2); nn = std::move(n2); pw = w;
        }
        im = std::move(T); return true;
    }
};
/** Poisson benzeri dikişsiz yapıştırma: src+zar(dst-src). Maske içinde uygulanır, çok ızgaralı Laplace çözümü. */
inline void seamless(const Img& dst, Img& src, const Gray& mask) {
    int w = dst.w, h = dst.h; std::vector<std::vector<float>> D, W; std::vector<std::pair<int, int>> sz;
    std::vector<float> d((size_t)w * h * 3, 0), m((size_t)w * h, 0);
    for (int i = 0; i < w * h; i++) if (mask.d[i] < 4 && dst.d[i * 4 + 3] > 8 && src.d[i * 4 + 3] > 8) { m[i] = 1; for (int c = 0; c < 3; c++) d[i * 3 + c] = (float)dst.d[i * 4 + c] - src.d[i * 4 + c]; }
    D.push_back(d); W.push_back(m); sz.push_back({w, h});
    while (sz.back().first > 1 || sz.back().second > 1) { int a = sz.back().first, b = sz.back().second, A = (a + 1) / 2, B = (b + 1) / 2; std::vector<float> e((size_t)A * B * 3, 0), n((size_t)A * B, 0); for (int y = 0; y < b; y++) for (int x = 0; x < a; x++) { float q = W.back()[(size_t)y * a + x]; if (q <= 0) continue; size_t k = (size_t)(y / 2) * A + x / 2; n[k] += q; for (int c = 0; c < 3; c++) e[k * 3 + c] += D.back()[((size_t)y * a + x) * 3 + c] * q; } for (int i = 0; i < A * B; i++) if (n[i] > 0) { for (int c = 0; c < 3; c++) e[i * 3 + c] /= n[i]; n[i] = std::min(1.f, n[i]); } D.push_back(e); W.push_back(n); sz.push_back({A, B}); }
    std::vector<float> U = D.back();
    for (int L = (int)D.size() - 2; L >= 0; L--) { int a = sz[L].first, b = sz[L].second, A = sz[L + 1].first, B = sz[L + 1].second; std::vector<float> V((size_t)a * b * 3);
        for (int y = 0; y < b; y++) for (int x = 0; x < a; x++) { size_t k = (size_t)y * a + x; if (W[L][k] > 0) { for (int c = 0; c < 3; c++) V[k * 3 + c] = D[L][k * 3 + c]; continue; } float fx = clampv((x - .5f) / 2, 0.f, A - 1.f), fy = clampv((y - .5f) / 2, 0.f, B - 1.f); int X = std::min((int)fx, std::max(0, A - 2)), Y = std::min((int)fy, std::max(0, B - 2)), X1 = std::min(X + 1, A - 1), Y1 = std::min(Y + 1, B - 1); fx -= X; fy -= Y; for (int c = 0; c < 3; c++) V[k * 3 + c] = (U[((size_t)Y * A + X) * 3 + c] * (1 - fx) + U[((size_t)Y * A + X1) * 3 + c] * fx) * (1 - fy) + (U[((size_t)Y1 * A + X) * 3 + c] * (1 - fx) + U[((size_t)Y1 * A + X1) * 3 + c] * fx) * fy; }
        for (int it = 0; it < 12; it++) for (int col = 0; col < 2; col++) for (int y = 0; y < b; y++) for (int x = (y + col) & 1; x < a; x += 2) { size_t k = (size_t)y * a + x; if (W[L][k] > 0) continue; float s[3] = {0, 0, 0}; int n = 0; auto ad = [&](size_t q) { s[0] += V[q * 3]; s[1] += V[q * 3 + 1]; s[2] += V[q * 3 + 2]; n++; }; if (x) ad(k - 1); if (x < a - 1) ad(k + 1); if (y) ad(k - a); if (y < b - 1) ad(k + a); if (n) for (int c = 0; c < 3; c++) V[k * 3 + c] = s[c] / n; }
        U = std::move(V); }
    for (int i = 0; i < w * h; i++) if (mask.d[i] >= 4) for (int c = 0; c < 3; c++) src.d[i * 4 + c] = c8(src.d[i * 4 + c] + U[i * 3 + c]);
}
}  // namespace pv
