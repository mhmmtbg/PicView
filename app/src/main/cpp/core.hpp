// PicView çekirdeği: döşemeli (tile) piksel düzlemleri, iş parçacığı havuzu, yardımcılar.
#pragma once
#include <algorithm>
#include <array>
#include <atomic>
#include <cmath>
#include <condition_variable>
#include <cstdint>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <functional>
#include <map>
#include <memory>
#include <mutex>
#include <string>
#include <thread>
#include <unordered_map>
#include <vector>

namespace pv {
constexpr int TS = 256;
constexpr int MAXL = 6;  // mip düzeyi sayısı (0 = tam çözünürlük)
typedef uint8_t u8;
typedef uint16_t u16;

template <class T> inline T clampv(T v, T a, T b) { return v < a ? a : (v > b ? b : v); }
inline float sat(float v) { return v < 0.f ? 0.f : (v > 1.f ? 1.f : v); }
inline u8 to8(float v) { return (u8)(sat(v) * 255.f + .5f); }
inline u8 c8(float v) { return (u8)(v < 0 ? 0 : v > 255 ? 255 : v + .5f); }
inline int fdiv(int a, int b) { int q = a / b; return (a % b < 0) ? q - 1 : q; }
inline uint32_t hash2(int x, int y, uint32_t s = 0) {
    uint32_t h = (uint32_t)x * 374761393u + (uint32_t)y * 668265263u + s * 2246822519u;
    h = (h ^ (h >> 13)) * 1274126177u; return h ^ (h >> 16);
}
inline float rnd2(int x, int y, uint32_t s = 0) { return (hash2(x, y, s) & 0xFFFFFF) / 16777216.f; }

struct Rect {
    int x = 0, y = 0, w = 0, h = 0;
    bool empty() const { return w <= 0 || h <= 0; }
    Rect inter(const Rect& o) const {
        int a = std::max(x, o.x), b = std::max(y, o.y), c = std::min(x + w, o.x + o.w), d = std::min(y + h, o.y + o.h);
        return {a, b, std::max(0, c - a), std::max(0, d - b)};
    }
    Rect uni(const Rect& o) const {
        if (empty()) return o; if (o.empty()) return *this;
        int a = std::min(x, o.x), b = std::min(y, o.y), c = std::max(x + w, o.x + o.w), d = std::max(y + h, o.y + o.h);
        return {a, b, c - a, d - b};
    }
    Rect grow(int k) const { return {x - k, y - k, w + 2 * k, h + 2 * k}; }
};

// ---- İş parçacığı havuzu ----
class Pool {
    std::vector<std::thread> th; std::mutex m; std::condition_variable cv, done;
    const std::function<void(int)>* fn = nullptr; std::atomic<int> next{0}; int n = 0, active = 0; uint64_t gen = 0; bool stop = false;
    void work() { int i; while ((i = next.fetch_add(1)) < n) (*fn)(i); }
public:
    Pool() {
        int k = clampv((int)std::thread::hardware_concurrency(), 1, 8) - 1;
        for (int i = 0; i < k; i++) th.emplace_back([this] {
            uint64_t seen = 0; inside() = true;
            for (;;) {
                { std::unique_lock<std::mutex> l(m); cv.wait(l, [&] { return stop || gen != seen; }); if (stop) return; seen = gen; }
                work();
                { std::lock_guard<std::mutex> l(m); if (--active == 0) done.notify_all(); }
            }
        });
    }
    ~Pool() { { std::lock_guard<std::mutex> l(m); stop = true; } cv.notify_all(); for (auto& t : th) t.join(); }
    void run(int cnt, const std::function<void(int)>& f) {
        if (cnt <= 0) return;
        if (th.empty() || cnt == 1 || inside()) { for (int i = 0; i < cnt; i++) f(i); return; }
        inside() = true;
        { std::lock_guard<std::mutex> l(m); fn = &f; n = cnt; next = 0; active = (int)th.size(); gen++; }
        cv.notify_all(); work();
        { std::unique_lock<std::mutex> l(m); done.wait(l, [&] { return active == 0; }); }
        inside() = false;
    }
    static bool& inside() { static thread_local bool v = false; return v; }
    static Pool& get() { static Pool p; return p; }
};
inline void par(int n, const std::function<void(int)>& f) { Pool::get().run(n, f); }
/** Satırları bantlara bölerek paralel çalıştırır: f(y0,y1) */
inline void parRows(int h, const std::function<void(int, int)>& f, int band = 32) {
    par((h + band - 1) / band, [&](int i) { f(i * band, std::min(h, (i + 1) * band)); });
}

// ---- Düz görüntüler ----
struct Img {  // düz (premultiply edilmemiş) RGBA8
    int w = 0, h = 0; std::vector<u8> d;
    Img() {} Img(int W, int H) : w(W), h(H), d((size_t)W * H * 4, 0) {}
    u8* at(int x, int y) { return &d[((size_t)y * w + x) * 4]; }
    const u8* at(int x, int y) const { return &d[((size_t)y * w + x) * 4]; }
    const u8* cl(int x, int y) const { return at(clampv(x, 0, w - 1), clampv(y, 0, h - 1)); }
    bool empty() const { return w <= 0 || h <= 0; }
};
struct Gray {
    int w = 0, h = 0; std::vector<u8> d;
    Gray() {} Gray(int W, int H, u8 v = 0) : w(W), h(H), d((size_t)W * H, v) {}
    u8& at(int x, int y) { return d[(size_t)y * w + x]; }
    u8 at(int x, int y) const { return d[(size_t)y * w + x]; }
};

// ---- Döşemeli düzlem: yaz-kopyala (COW) + mip önbelleği ----
template <int C> struct Plane {
    struct T { u8 p[TS * TS * C]; };
    typedef std::shared_ptr<T> P;
    typedef std::unordered_map<int64_t, P> Map;
    Map m[MAXL]; u8 def = 0;  // def: döşeme yokken değer (maskelerde 0/255)
    static int64_t key(int tx, int ty) { return (int64_t)(((uint64_t)(uint32_t)ty << 32) | (uint32_t)tx); }
    static int kx(int64_t k) { return (int)(uint32_t)k; }
    static int ky(int64_t k) { return (int)(k >> 32); }
    const u8* get(int tx, int ty, int L = 0) const { auto it = m[L].find(key(tx, ty)); return it == m[L].end() ? nullptr : it->second->p; }
    void invalidate(int tx, int ty) { for (int L = 1; L < MAXL; L++) { tx = fdiv(tx, 2); ty = fdiv(ty, 2); m[L].erase(key(tx, ty)); } }
    u8* mut(int tx, int ty) {
        P& p = m[0][key(tx, ty)];
        if (!p) { p = std::make_shared<T>(); memset(p->p, def, sizeof(p->p)); }
        else if (p.use_count() > 1) p = std::make_shared<T>(*p);
        invalidate(tx, ty); return p->p;
    }
    void clear(u8 dv = 0) { for (auto& x : m) x.clear(); def = dv; }
    bool empty() const { return m[0].empty(); }
    Rect tileBounds() const {
        Rect r; for (auto& k : m[0]) r = r.uni({kx(k.first) * TS, ky(k.first) * TS, TS, TS}); return r;
    }
    /** İstenen düzeyde alanı kapsayan mip döşemelerini hazırlar (paralel okumadan önce çağrılır). */
    void ensure(int L, const Rect& r) {
        if (L <= 0 || r.empty()) return;
        ensure(L - 1, {r.x * 2 - 2, r.y * 2 - 2, r.w * 2 + 4, r.h * 2 + 4});
        std::vector<std::pair<int, int>> miss;
        for (int ty = fdiv(r.y, TS); ty <= fdiv(r.y + r.h - 1, TS); ty++) for (int tx = fdiv(r.x, TS); tx <= fdiv(r.x + r.w - 1, TS); tx++) {
            if (m[L].count(key(tx, ty))) continue;
            bool any = false; for (int j = 0; j < 2; j++) for (int i = 0; i < 2; i++) any |= get(tx * 2 + i, ty * 2 + j, L - 1) != nullptr;
            if (any) miss.push_back({tx, ty});
        }
        for (auto& t : miss) m[L][key(t.first, t.second)] = std::make_shared<T>();
        par((int)miss.size(), [&](int k) {
            int tx = miss[k].first, ty = miss[k].second; u8* o = m[L].find(key(tx, ty))->second->p;
            // Alt düzeydeki çocuk tam alanı kapsamayabilir; eksik çocuk zinciri varsa düzey 0'dan kurulur
            for (int j = 0; j < 2; j++) for (int i = 0; i < 2; i++) {
                const u8* s = get(tx * 2 + i, ty * 2 + j, L - 1);
                for (int y = 0; y < TS / 2; y++) {
                    u8* q = o + ((j * TS / 2 + y) * TS + i * TS / 2) * C;
                    if (!s) { memset(q, def, TS / 2 * C); continue; }
                    const u8 *a = s + (y * 2 * TS) * C, *b = a + TS * C;
                    for (int x = 0; x < TS / 2; x++, a += 2 * C, b += 2 * C, q += C) {
                        if (C == 1) q[0] = (a[0] + a[1] + b[0] + b[1] + 2) >> 2;
                        else {
                            int A = a[3] + a[7] + b[3] + b[7];
                            if (A == 1020) for (int c = 0; c < 3; c++) q[c] = (a[c] + a[c + 4] + b[c] + b[c + 4] + 2) >> 2;
                            else if (A) for (int c = 0; c < 3; c++) q[c] = (a[c] * a[3] + a[c + 4] * a[7] + b[c] * b[3] + b[c + 4] * b[7] + A / 2) / A;
                            else q[0] = q[1] = q[2] = 0;
                            q[3] = (A + 2) >> 2;
                        }
                    }
                }
            }
        });
    }
    /** Bitişik tampona okur. */
    void read(int L, const Rect& r, u8* out) const {
        for (int ty = fdiv(r.y, TS); ty <= fdiv(r.y + r.h - 1, TS); ty++) for (int tx = fdiv(r.x, TS); tx <= fdiv(r.x + r.w - 1, TS); tx++) {
            const u8* s = get(tx, ty, L);
            Rect q = r.inter({tx * TS, ty * TS, TS, TS}); if (q.empty()) continue;
            for (int y = 0; y < q.h; y++) {
                u8* o = out + ((size_t)(q.y + y - r.y) * r.w + (q.x - r.x)) * C;
                if (s) memcpy(o, s + ((q.y + y - ty * TS) * TS + q.x - tx * TS) * C, (size_t)q.w * C); else memset(o, def, (size_t)q.w * C);
            }
        }
    }
    void write(const Rect& r, const u8* in, bool skipEmpty = true) {
        std::vector<std::array<int, 2>> ts;
        for (int ty = fdiv(r.y, TS); ty <= fdiv(r.y + r.h - 1, TS); ty++) for (int tx = fdiv(r.x, TS); tx <= fdiv(r.x + r.w - 1, TS); tx++) {
            Rect q = r.inter({tx * TS, ty * TS, TS, TS}); if (q.empty()) continue;
            if (skipEmpty && !get(tx, ty)) {
                bool any = false;
                for (int y = 0; y < q.h && !any; y++) { const u8* s = in + ((size_t)(q.y + y - r.y) * r.w + (q.x - r.x)) * C; for (int x = 0; x < q.w; x++) if (s[x * C + C - 1] != def) { any = true; break; } }
                if (!any) continue;
            }
            u8* o = mut(tx, ty);
            for (int y = 0; y < q.h; y++) memcpy(o + ((q.y + y - ty * TS) * TS + q.x - tx * TS) * C, in + ((size_t)(q.y + y - r.y) * r.w + (q.x - r.x)) * C, (size_t)q.w * C);
        }
    }
    size_t bytes() const { return m[0].size() * sizeof(T); }
};
typedef Plane<4> Plane4;
typedef Plane<1> Plane1;

/** Alfa sınırı (dolu piksellerin kutusu). */
inline Rect tight(const Plane4& p) {
    Rect r;
    for (auto& kv : p.m[0]) {
        int bx = Plane4::kx(kv.first) * TS, by = Plane4::ky(kv.first) * TS; const u8* s = kv.second->p; int x0 = TS, x1 = -1, y0 = TS, y1 = -1;
        for (int y = 0; y < TS; y++) for (int x = 0; x < TS; x++) if (s[(y * TS + x) * 4 + 3]) { x0 = std::min(x0, x); x1 = std::max(x1, x); y0 = std::min(y0, y); y1 = y; }
        if (x1 >= 0) r = r.uni({bx + x0, by + y0, x1 - x0 + 1, y1 - y0 + 1});
    }
    return r;
}

// ---- Çift doğrusal örnekleme (alfa ağırlıklı) ----
inline void bilin(const Img& s, float fx, float fy, float* o, bool edgeClamp = false) {
    int x = (int)floorf(fx), y = (int)floorf(fy); float ax = fx - x, ay = fy - y;
    float w[4] = {(1 - ax) * (1 - ay), ax * (1 - ay), (1 - ax) * ay, ax * ay}; float r = 0, g = 0, b = 0, a = 0;
    for (int k = 0; k < 4; k++) {
        int px = x + (k & 1), py = y + (k >> 1);
        if (edgeClamp) { px = clampv(px, 0, s.w - 1); py = clampv(py, 0, s.h - 1); } else if (px < 0 || py < 0 || px >= s.w || py >= s.h) continue;
        const u8* p = s.at(px, py); float wa = w[k] * p[3]; r += p[0] * wa; g += p[1] * wa; b += p[2] * wa; a += wa;
    }
    if (a > .01f) { o[0] = r / a; o[1] = g / a; o[2] = b / a; o[3] = a; } else o[0] = o[1] = o[2] = o[3] = 0;
}
inline Img half(const Img& s) {
    Img o(std::max(1, (s.w + 1) / 2), std::max(1, (s.h + 1) / 2));
    parRows(o.h, [&](int y0, int y1) { for (int y = y0; y < y1; y++) for (int x = 0; x < o.w; x++) {
        const u8* p[4] = {s.cl(2 * x, 2 * y), s.cl(2 * x + 1, 2 * y), s.cl(2 * x, 2 * y + 1), s.cl(2 * x + 1, 2 * y + 1)};
        int A = p[0][3] + p[1][3] + p[2][3] + p[3][3]; u8* q = o.at(x, y);
        if (A) for (int c = 0; c < 3; c++) q[c] = (p[0][c] * p[0][3] + p[1][c] * p[1][3] + p[2][c] * p[2][3] + p[3][c] * p[3][3] + A / 2) / A;
        q[3] = (A + 2) >> 2;
    } });
    return o;
}
/** Lanczos-3 yeniden boyutlama (iki geçişli, alfa ağırlıklı). */
inline Img resize(const Img& s, int W, int H) {
    W = std::max(1, W); H = std::max(1, H); if (s.empty() || (W == s.w && H == s.h)) return s;
    auto kern = [](int in, int out, std::vector<int>& st, std::vector<float>& ws, int& n) {
        double sc = (double)in / out, f = std::max(1.0, sc), rad = 3 * f; n = (int)ceil(rad) * 2 + 1; st.resize(out); ws.assign((size_t)out * n, 0);
        for (int i = 0; i < out; i++) {
            double c = (i + .5) * sc - .5; int a = (int)floor(c - rad) + 1; st[i] = a; double sum = 0;
            for (int k = 0; k < n; k++) { double t = (a + k - c) / f, v; if (fabs(t) >= 3) v = 0; else if (fabs(t) < 1e-8) v = 1; else { double p = M_PI * t; v = 3 * sin(p) * sin(p / 3) / (p * p); } ws[(size_t)i * n + k] = (float)v; sum += v; }
            for (int k = 0; k < n; k++) ws[(size_t)i * n + k] /= (float)sum;
        }
    };
    std::vector<int> sx, sy; std::vector<float> wx, wy; int nx, ny; kern(s.w, W, sx, wx, nx); kern(s.h, H, sy, wy, ny);
    std::vector<float> t((size_t)W * s.h * 4);
    parRows(s.h, [&](int a, int b) { for (int y = a; y < b; y++) for (int x = 0; x < W; x++) {
        float r[4] = {0, 0, 0, 0}; const float* w = &wx[(size_t)x * nx];
        for (int k = 0; k < nx; k++) if (w[k] != 0) { const u8* p = s.at(clampv(sx[x] + k, 0, s.w - 1), y); float wa = w[k] * p[3] / 255.f; r[0] += p[0] * wa; r[1] += p[1] * wa; r[2] += p[2] * wa; r[3] += wa; }
        memcpy(&t[((size_t)y * W + x) * 4], r, 16);
    } });
    Img o(W, H);
    parRows(H, [&](int a, int b) { for (int y = a; y < b; y++) for (int x = 0; x < W; x++) {
        float r[4] = {0, 0, 0, 0}; const float* w = &wy[(size_t)y * ny];
        for (int k = 0; k < ny; k++) if (w[k] != 0) { const float* p = &t[((size_t)clampv(sy[y] + k, 0, s.h - 1) * W + x) * 4]; for (int c = 0; c < 4; c++) r[c] += p[c] * w[k]; }
        u8* q = o.at(x, y); if (r[3] > .002f) { for (int c = 0; c < 3; c++) q[c] = c8(r[c] / r[3]); q[3] = to8(r[3]); }
    } });
    return o;
}

// ---- Bulanıklıklar ----
/** Ayrık kutu bulanıklığı: n kanallı u16 tampon, yerinde. */
inline void boxU16(std::vector<u16>& b, int w, int h, int n, int r) {
    if (r < 1) return;
    parRows(h, [&](int y0, int y1) {
        std::vector<u16> t((size_t)w * n);
        for (int y = y0; y < y1; y++) { u16* p = &b[(size_t)y * w * n]; memcpy(t.data(), p, (size_t)w * n * 2); float inv = 1.f / (2 * r + 1);
            for (int c = 0; c < n; c++) { uint64_t s = (uint64_t)t[c] * (r + 1); for (int i = 1; i <= r; i++) s += t[(size_t)std::min(i, w - 1) * n + c];
                for (int x = 0; x < w; x++) { p[x * n + c] = (u16)(s * inv + .5f); s += t[(size_t)std::min(x + r + 1, w - 1) * n + c]; s -= t[(size_t)std::max(x - r, 0) * n + c]; } } }
    });
    int cols = w * n, blk = 64;
    par((cols + blk - 1) / blk, [&](int k) {
        int c0 = k * blk, c1 = std::min(cols, c0 + blk), m = c1 - c0; std::vector<u16> t((size_t)h * m); std::vector<uint32_t> s(m, 0); float inv = 1.f / (2 * r + 1);
        for (int y = 0; y < h; y++) memcpy(&t[(size_t)y * m], &b[(size_t)y * cols + c0], m * 2);
        std::vector<uint64_t> S(m); for (int i = 0; i < m; i++) S[i] = (uint64_t)t[i] * (r + 1);
        for (int j = 1; j <= r; j++) { const u16* q = &t[(size_t)std::min(j, h - 1) * m]; for (int i = 0; i < m; i++) S[i] += q[i]; }
        for (int y = 0; y < h; y++) { u16* p = &b[(size_t)y * cols + c0]; const u16 *a = &t[(size_t)std::min(y + r + 1, h - 1) * m], *d = &t[(size_t)std::max(y - r, 0) * m];
            for (int i = 0; i < m; i++) { p[i] = (u16)((float)S[i] * inv + .5f); S[i] = S[i] + a[i] - d[i]; } }
    });
}
inline void gaussU16(std::vector<u16>& b, int w, int h, int n, float sigma) {
    if (sigma < .3f) return;
    if (sigma < 2.f) {  // küçük yarıçapta gerçek çekirdek
        int r = (int)ceilf(sigma * 3); std::vector<float> k(2 * r + 1); float s = 0; for (int i = -r; i <= r; i++) s += k[i + r] = expf(-i * i / (2 * sigma * sigma)); for (auto& v : k) v /= s;
        std::vector<u16> t(b.size());
        parRows(h, [&](int a, int e) { for (int y = a; y < e; y++) for (int x = 0; x < w; x++) for (int c = 0; c < n; c++) { float v = 0; for (int i = -r; i <= r; i++) v += k[i + r] * b[((size_t)y * w + clampv(x + i, 0, w - 1)) * n + c]; t[((size_t)y * w + x) * n + c] = (u16)(v + .5f); } });
        parRows(h, [&](int a, int e) { std::vector<float> v((size_t)w * n); for (int y = a; y < e; y++) { std::fill(v.begin(), v.end(), .5f); for (int i = -r; i <= r; i++) { const u16* q = &t[(size_t)clampv(y + i, 0, h - 1) * w * n]; float kk = k[i + r]; for (int j = 0; j < w * n; j++) v[j] += kk * q[j]; } u16* o = &b[(size_t)y * w * n]; for (int j = 0; j < w * n; j++) o[j] = (u16)v[j]; } });
        return;
    }
    double ideal = sqrt(12.0 * sigma * sigma / 3 + 1); int wl = (int)ideal; if (wl % 2 == 0) wl--; int m = (int)round((12.0 * sigma * sigma - 3.0 * wl * wl - 12.0 * wl - 9) / (-4.0 * wl - 4));
    for (int i = 0; i < 3; i++) boxU16(b, w, h, n, ((i < m ? wl : wl + 2) - 1) / 2);
}
inline std::vector<u16> premul(const Img& s) {
    std::vector<u16> b(s.d.size());
    parRows(s.h, [&](int a, int e) { for (size_t i = (size_t)a * s.w, n = (size_t)e * s.w; i < n; i++) { const u8* p = &s.d[i * 4]; b[i * 4] = p[0] * p[3]; b[i * 4 + 1] = p[1] * p[3]; b[i * 4 + 2] = p[2] * p[3]; b[i * 4 + 3] = p[3] * 257; } });
    return b;
}
inline Img unpremul(const std::vector<u16>& b, int w, int h) {
    Img o(w, h);
    parRows(h, [&](int a, int e) { for (size_t i = (size_t)a * w, n = (size_t)e * w; i < n; i++) { float A = b[i * 4 + 3] / 257.f; u8* q = &o.d[i * 4]; q[3] = c8(A); if (A > .2f) for (int c = 0; c < 3; c++) q[c] = c8(b[i * 4 + c] / A); } });
    return o;
}
inline Img gauss(const Img& s, float sigma) { if (sigma < .3f) return s; auto b = premul(s); gaussU16(b, s.w, s.h, 4, sigma); return unpremul(b, s.w, s.h); }
inline Img boxBlur(const Img& s, int r) { auto b = premul(s); boxU16(b, s.w, s.h, 4, r); return unpremul(b, s.w, s.h); }
inline Gray gaussG(const Gray& s, float sigma) {
    std::vector<u16> b(s.d.size()); for (size_t i = 0; i < b.size(); i++) b[i] = s.d[i] * 257; gaussU16(b, s.w, s.h, 1, sigma);
    Gray o(s.w, s.h); for (size_t i = 0; i < b.size(); i++) o.d[i] = (b[i] + 128) / 257; return o;
}
/** Öklid benzeri genişletme (+) / daraltma (-): dairesel yapı elemanı, uzaklık dönüşümüyle. */
inline Gray dilate(const Gray& s, float r) {
    if (r == 0) return s; bool inv = r < 0; r = fabsf(r); int w = s.w, h = s.h; const float INF = 1e12f;
    std::vector<float> f((size_t)w * h);
    for (size_t i = 0; i < f.size(); i++) { int v = inv ? 255 - s.d[i] : s.d[i]; float t = 1 - v / 255.f; f[i] = v == 0 ? INF : t * t; }
    auto dt = [&](float* d, int n, int st, std::vector<float>& g, std::vector<int>& v, std::vector<float>& z) {
        for (int i = 0; i < n; i++) g[i] = d[(size_t)i * st]; int k = 0; v[0] = 0; z[0] = -INF; z[1] = INF;
        for (int q = 1; q < n; q++) { float t; for (;;) { t = ((g[q] + (float)q * q) - (g[v[k]] + (float)v[k] * v[k])) / (2.f * q - 2.f * v[k]); if (t <= z[k] && k > 0) k--; else break; } if (t <= z[k]) { v[k] = q; z[k + 1] = INF; } else { k++; v[k] = q; z[k] = t; z[k + 1] = INF; } }
        k = 0; for (int q = 0; q < n; q++) { while (z[k + 1] < q) k++; float dx = (float)(q - v[k]); d[(size_t)q * st] = dx * dx + g[v[k]]; }
    };
    parRows(h, [&](int a, int e) { std::vector<float> g(w), z(w + 2); std::vector<int> v(w + 1); for (int y = a; y < e; y++) dt(&f[(size_t)y * w], w, 1, g, v, z); });
    parRows(w, [&](int a, int e) { std::vector<float> g(h), z(h + 2); std::vector<int> v(h + 1); for (int x = a; x < e; x++) dt(&f[x], h, w, g, v, z); });
    Gray o(w, h); for (size_t i = 0; i < f.size(); i++) { float d = sat(r + 1.f - sqrtf(f[i])); u8 q = to8(d); o.d[i] = inv ? 255 - q : q; } return o;
}

// ---- Komut ayrıştırma: "ad k=v k=v" (değerler % ile kodlanır) ----
struct Args {
    std::string name; std::map<std::string, std::string> kv;
    static std::string dec(const std::string& s) { std::string o; for (size_t i = 0; i < s.size(); i++) if (s[i] == '%' && i + 2 < s.size()) { o += (char)strtol(s.substr(i + 1, 2).c_str(), nullptr, 16); i += 2; } else o += s[i]; return o; }
    static std::string enc(const std::string& s) { std::string o; char b[4]; for (unsigned char c : s) if (c <= 32 || c == '%' || c == '=' || c == '"' || c == '\\' || c == ';' || c == '|') { snprintf(b, 4, "%%%02X", c); o += b; } else o += (char)c; return o; }
    explicit Args(const std::string& s) { size_t i = 0; bool first = true; while (i < s.size()) { size_t j = s.find(' ', i); if (j == std::string::npos) j = s.size(); std::string t = s.substr(i, j - i); i = j + 1; if (t.empty()) continue; if (first) { name = t; first = false; continue; } size_t e = t.find('='); if (e != std::string::npos) kv[t.substr(0, e)] = dec(t.substr(e + 1)); } }
    bool has(const char* k) const { return kv.count(k) > 0; }
    double d(const char* k, double v = 0) const { auto i = kv.find(k); return i == kv.end() ? v : strtod(i->second.c_str(), nullptr); }
    float f(const char* k, double v = 0) const { return (float)d(k, v); }
    int i(const char* k, int v = 0) const { auto it = kv.find(k); return it == kv.end() ? v : (int)strtol(it->second.c_str(), nullptr, 10); }
    std::string s(const char* k, const char* v = "") const { auto it = kv.find(k); return it == kv.end() ? v : it->second; }
    std::vector<float> list(const char* k) const { std::vector<float> o; auto it = kv.find(k); if (it == kv.end()) return o; const char* p = it->second.c_str(); char* e; while (*p) { float v = strtof(p, &e); if (e == p) { p++; continue; } o.push_back(v); p = e; } return o; }
    /** #RRGGBB veya RRGGBB */
    std::array<float, 3> col(const char* k, uint32_t def = 0) const { uint32_t v = def; auto it = kv.find(k); if (it != kv.end()) { const char* p = it->second.c_str(); if (*p == '#') p++; v = (uint32_t)strtoul(p, nullptr, 16); } return {((v >> 16) & 255) / 255.f, ((v >> 8) & 255) / 255.f, (v & 255) / 255.f}; }
};
}  // namespace pv
