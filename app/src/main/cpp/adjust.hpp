// Ayar (adjustment) işlemleri: nokta işlemleri; ayar katmanlarında canlı, istenirse piksele uygulanır.
#pragma once
#include "blend.hpp"
namespace pv {
inline void rgb2hsl(const float* c, float& h, float& s, float& l) {
    float x = std::max(c[0], std::max(c[1], c[2])), n = std::min(c[0], std::min(c[1], c[2])), d = x - n; l = (x + n) / 2;
    if (d < 1e-6f) { h = s = 0; return; } s = l > .5f ? d / (2 - x - n) : d / (x + n);
    h = x == c[0] ? (c[1] - c[2]) / d + (c[1] < c[2] ? 6 : 0) : x == c[1] ? (c[2] - c[0]) / d + 2 : (c[0] - c[1]) / d + 4; h *= 60;
}
inline float hue1(float p, float q, float t) { if (t < 0) t += 1; if (t > 1) t -= 1; if (t < 1 / 6.f) return p + (q - p) * 6 * t; if (t < .5f) return q; if (t < 2 / 3.f) return p + (q - p) * (2 / 3.f - t) * 6; return p; }
inline void hsl2rgb(float h, float s, float l, float* o) { if (s <= 0) { o[0] = o[1] = o[2] = l; return; } h = fmodf(h, 360); if (h < 0) h += 360; h /= 360; float q = l < .5f ? l * (1 + s) : l + s - l * s, p = 2 * l - q; o[0] = hue1(p, q, h + 1 / 3.f); o[1] = hue1(p, q, h); o[2] = hue1(p, q, h - 1 / 3.f); }

/** Monoton kübik eğri: noktalar 0..255 */
inline std::vector<float> curveLut(std::vector<float> p) {
    std::vector<std::pair<float, float>> v; for (size_t i = 0; i + 1 < p.size(); i += 2) v.push_back({p[i] / 255, p[i + 1] / 255}); std::sort(v.begin(), v.end());
    for (size_t i = 1; i < v.size();) if (v[i].first - v[i - 1].first < 1e-4f) v.erase(v.begin() + i); else i++;
    std::vector<float> o(1025); if (v.size() < 2) { for (int i = 0; i < 1025; i++) o[i] = i / 1024.f; return o; }
    int n = (int)v.size(); std::vector<float> d(n - 1), m(n);
    for (int i = 0; i < n - 1; i++) d[i] = (v[i + 1].second - v[i].second) / (v[i + 1].first - v[i].first);
    m[0] = d[0]; m[n - 1] = d[n - 2]; for (int i = 1; i < n - 1; i++) m[i] = d[i - 1] * d[i] <= 0 ? 0 : (d[i - 1] + d[i]) / 2;
    for (int i = 0; i < n - 1; i++) { if (d[i] == 0) { m[i] = m[i + 1] = 0; continue; } float a = m[i] / d[i], b = m[i + 1] / d[i], s = a * a + b * b; if (s > 9) { float t = 3 / sqrtf(s); m[i] = t * a * d[i]; m[i + 1] = t * b * d[i]; } }
    int k = 0;
    for (int i = 0; i < 1025; i++) { float x = i / 1024.f; if (x <= v[0].first) { o[i] = v[0].second; continue; } if (x >= v[n - 1].first) { o[i] = v[n - 1].second; continue; } while (x > v[k + 1].first) k++;
        float h = v[k + 1].first - v[k].first, t = (x - v[k].first) / h, t2 = t * t, t3 = t2 * t; o[i] = sat((2 * t3 - 3 * t2 + 1) * v[k].second + (t3 - 2 * t2 + t) * h * m[k] + (-2 * t3 + 3 * t2) * v[k + 1].second + (t3 - t2) * h * m[k + 1]); }
    return o;
}
struct Stop { float p, c[3]; };
inline std::vector<Stop> parseStops(const std::string& s) {  // "0:#000000,1:#ffffff"
    std::vector<Stop> v; size_t i = 0; while (i < s.size()) { size_t j = s.find(',', i); if (j == std::string::npos) j = s.size(); std::string t = s.substr(i, j - i); i = j + 1; size_t k = t.find(':'); if (k == std::string::npos) continue; Stop q; q.p = strtof(t.c_str(), nullptr); const char* p = t.c_str() + k + 1; if (*p == '#') p++; uint32_t c = (uint32_t)strtoul(p, nullptr, 16); q.c[0] = ((c >> 16) & 255) / 255.f; q.c[1] = ((c >> 8) & 255) / 255.f; q.c[2] = (c & 255) / 255.f; v.push_back(q); }
    std::sort(v.begin(), v.end(), [](const Stop& a, const Stop& b) { return a.p < b.p; }); if (v.empty()) { v.push_back({0, {0, 0, 0}}); v.push_back({1, {1, 1, 1}}); } return v;
}
inline void evalStops(const std::vector<Stop>& v, float t, float* o) { if (t <= v[0].p) { memcpy(o, v[0].c, 12); return; } for (size_t i = 1; i < v.size(); i++) if (t <= v[i].p) { float k = (t - v[i - 1].p) / std::max(1e-6f, v[i].p - v[i - 1].p); for (int c = 0; c < 3; c++) o[c] = v[i - 1].c[c] + (v[i].c[c] - v[i - 1].c[c]) * k; return; } memcpy(o, v.back().c, 12); }

/** Derlenmiş ayar: kanal başına 1B tablo, renk fonksiyonu veya 3B LUT. */
struct Adj {
    std::vector<float> lut[3]; std::function<void(float*)> fn; int n3 = 0; std::vector<float> l3; bool ok = false;
    void run(float* c) const {
        if (n3) { lut3(c); return; }
        if (fn) { fn(c); return; }
        for (int i = 0; i < 3; i++) c[i] = lut[i][(int)(sat(c[i]) * 1024 + .5f)];
    }
    void lut3(float* c) const {
        float f[3]; int i0[3]; for (int i = 0; i < 3; i++) { float v = sat(c[i]) * (n3 - 1); i0[i] = std::min((int)v, n3 - 2); f[i] = v - i0[i]; }
        float o[3] = {0, 0, 0};
        for (int k = 0; k < 8; k++) { float w = ((k & 1) ? f[0] : 1 - f[0]) * ((k & 2) ? f[1] : 1 - f[1]) * ((k & 4) ? f[2] : 1 - f[2]); if (w <= 0) continue; const float* p = &l3[(((size_t)(i0[2] + (k >> 2)) * n3 + i0[1] + ((k >> 1) & 1)) * n3 + i0[0] + (k & 1)) * 3]; o[0] += p[0] * w; o[1] += p[1] * w; o[2] += p[2] * w; }
        c[0] = o[0]; c[1] = o[1]; c[2] = o[2];
    }
    void bake(int n = 33) { std::vector<float> t((size_t)n * n * n * 3); auto f = fn; par(n, [&](int b) { for (int g = 0; g < n; g++) for (int r = 0; r < n; r++) { float c[3] = {r / (n - 1.f), g / (n - 1.f), b / (n - 1.f)}; f(c); memcpy(&t[(((size_t)b * n + g) * n + r) * 3], c, 12); } }); l3 = std::move(t); n3 = n; fn = nullptr; }
};
inline std::shared_ptr<Adj> compileAdj(const Args& a) {
    auto A = std::make_shared<Adj>(); A->ok = true; const std::string& t = a.name;
    auto one = [&](const std::function<float(float, int)>& f) { for (int c = 0; c < 3; c++) { A->lut[c].resize(1025); for (int i = 0; i < 1025; i++) A->lut[c][i] = sat(f(i / 1024.f, c)); } };
    if (t == "brightness") { float b = a.f("brightness") / 100, c = a.f("contrast") / 100; float k = c >= 0 ? 1 + c * 2 : 1 + c; float g = powf(2.f, -b * 1.2f);
        one([=](float v, int) { v = powf(v, g); if (c > 0) { float s = v < .5f ? .5f * powf(2 * v, k) : 1 - .5f * powf(2 * (1 - v), k); return s; } return (v - .5f) * k + .5f; }); }
    else if (t == "levels") { float P[4][5]; const char* ks[4] = {"rgb", "r", "g", "b"}; for (int i = 0; i < 4; i++) { auto l = a.list(ks[i]); float d[5] = {0, 1, 255, 0, 255}; for (int j = 0; j < 5; j++) P[i][j] = j < (int)l.size() ? l[j] : d[j]; }
        auto lv = [](float v, const float* p) { v = sat((v * 255 - p[0]) / std::max(1.f, p[2] - p[0])); v = powf(v, 1 / std::max(.05f, p[1])); return (p[3] + v * (p[4] - p[3])) / 255; };
        std::vector<float> q(&P[0][0], &P[0][0] + 20); one([=](float v, int c) { return lv(lv(v, &q[(c + 1) * 5]), &q[0]); }); }
    else if (t == "curves") { auto m = curveLut(a.list("rgb")); std::vector<float> c[3] = {curveLut(a.list("r")), curveLut(a.list("g")), curveLut(a.list("b"))}; for (int k = 0; k < 3; k++) { A->lut[k].resize(1025); for (int i = 0; i < 1025; i++) A->lut[k][i] = m[(int)(c[k][i] * 1024 + .5f)]; } }
    else if (t == "exposure") { float e = powf(2.f, a.f("exposure")), o = a.f("offset"), g = 1 / std::max(.1f, a.f("gamma", 1)); one([=](float v, int) { float l = powf(v, 2.2f) * e + o; return powf(powf(std::max(0.f, l), 1 / 2.2f), g); }); }
    else if (t == "tone") {  // Işık paneli: vurgular/gölgeler/beyazlar/siyahlar
        float h = a.f("highlights") / 100, s = a.f("shadows") / 100, w = a.f("whites") / 100, b = a.f("blacks") / 100; one([=](float v, int) { float hs = v * v * (1 - v) * 1.15f, ss = (1 - v) * (1 - v) * v * 1.15f; return v + h * hs + s * ss + w * powf(v, 4) * .25f + b * powf(1 - v, 4) * .25f; }); }
    else if (t == "invert") one([](float v, int) { return 1 - v; });
    else if (t == "posterize") { float n = std::max(2.f, a.f("levels", 4)); one([=](float v, int) { return floorf(std::min(v * n, n - 1)) / (n - 1); }); }
    else if (t == "threshold") { float th = a.f("level", 128) / 255; A->fn = [=](float* c) { c[0] = c[1] = c[2] = lumf(c) >= th ? 1.f : 0.f; }; }
    else if (t == "temperature") { float k = a.f("temp") / 100, g = a.f("tint") / 100; float m[3] = {1 + k * .28f + g * .1f, 1 + k * .03f - g * .16f, 1 - k * .3f + g * .1f}; float n = .3f * m[0] + .59f * m[1] + .11f * m[2]; float M[3] = {m[0] / n, m[1] / n, m[2] / n}; std::array<float, 3> q = {M[0], M[1], M[2]}; one([=](float v, int c) { return powf(powf(v, 2.2f) * powf(q[c], 1.6f), 1 / 2.2f); }); }
    else if (t == "vibrance") { float vb = a.f("vibrance") / 100, st = a.f("saturation") / 100; A->fn = [=](float* c) { float l = lumf(c), x = std::max(c[0], std::max(c[1], c[2])), n = std::min(c[0], std::min(c[1], c[2])), s = x - n; bool skin = c[0] > c[1] && c[1] > c[2]; float k = (1 + st) * (1 + vb * (1 - s) * (skin && vb > 0 ? .6f : 1.f)); for (int i = 0; i < 3; i++) c[i] = sat(l + (c[i] - l) * k); }; }
    else if (t == "hue") { float H = a.f("hue"), S = a.f("saturation") / 100, L = a.f("lightness") / 100; bool col = a.i("colorize") != 0;
        A->fn = [=](float* c) { float h, s, l; if (col) { l = lumf(c); h = H; s = clampv(.5f + S / 2, 0.f, 1.f); } else { rgb2hsl(c, h, s, l); h += H; s = sat(S > 0 ? s + s * (1 - s) * S * 2 + s * S * .3f : s * (1 + S)); } l = L > 0 ? l + (1 - l) * L : l * (1 + L); hsl2rgb(h, s, sat(l), c); }; A->bake(); }
    else if (t == "hsl") {  // 8 renk bandı: h0..h7, s0.., l0..
        std::array<float, 24> v; for (int i = 0; i < 8; i++) { char k[4]; snprintf(k, 4, "h%d", i); v[i] = a.f(k); k[0] = 's'; v[8 + i] = a.f(k) / 100; k[0] = 'l'; v[16 + i] = a.f(k) / 100; }
        A->fn = [=](float* c) { static const float ce[9] = {0, 30, 60, 120, 180, 230, 275, 320, 360}; float h, s, l; rgb2hsl(c, h, s, l); int i = 0; while (i < 7 && h >= ce[i + 1]) i++; float t = (h - ce[i]) / (ce[i + 1] - ce[i]); t = t * t * (3 - 2 * t); int j = (i + 1) % 8; float w = std::min(1.f, s * 4); float dh = (v[i] * (1 - t) + v[j] * t) * w, ds = v[8 + i] * (1 - t) + v[8 + j] * t, dl = (v[16 + i] * (1 - t) + v[16 + j] * t) * w; h += dh * .6f; s = sat(ds > 0 ? s + (1 - s) * s * ds * 1.6f : s * (1 + ds)); l = dl > 0 ? l + (1 - l) * dl * .6f : l * (1 + dl * .7f); hsl2rgb(h, s, sat(l), c); }; A->bake(); }
    else if (t == "balance") { std::array<float, 9> v; const char* z[3] = {"s", "m", "h"}; for (int i = 0; i < 3; i++) { auto l = a.list(z[i]); for (int j = 0; j < 3; j++) v[i * 3 + j] = (j < (int)l.size() ? l[j] : 0) / 100; } bool keep = a.i("keep", 1) != 0;
        A->fn = [=](float* c) { float l0 = lumf(c), l = l0; float sh = sat((.45f - l) / .3f + .5f) * .7f, hi = sat((l - .55f) / .3f + .5f) * .7f, mi = (1 - fabsf(2 * l - 1)) * .7f + .15f; float o[3]; for (int i = 0; i < 3; i++) o[i] = sat(c[i] + (v[i] * sh + v[3 + i] * mi + v[6 + i] * hi) * .4f); if (keep) setLum(o, l0, c); else { c[0] = o[0]; c[1] = o[1]; c[2] = o[2]; } }; A->bake(); }
    else if (t == "bw") { std::array<float, 6> v; const char* ks[6] = {"r", "y", "g", "c", "b", "m"}; float d[6] = {40, 60, 40, 60, 20, 80}; for (int i = 0; i < 6; i++) v[i] = a.f(ks[i], d[i]) / 100; bool tint = a.i("tinted") != 0; auto tc = a.col("tint", 0xE1D3B3);
        A->fn = [=](float* c) { float n = std::min(c[0], std::min(c[1], c[2])), x = std::max(c[0], std::max(c[1], c[2])), m = c[0] + c[1] + c[2] - n - x; int hi = x == c[0] ? 0 : x == c[1] ? 2 : 4; float sec; if (n == c[2]) sec = v[1]; else if (n == c[0]) sec = v[3]; else sec = v[5]; float g = sat(n + (m - n) * sec + (x - m) * v[hi]); if (tint) { float q[3] = {tc[0], tc[1], tc[2]}; setLum(q, g, c); } else c[0] = c[1] = c[2] = g; }; }
    else if (t == "photofilter") { auto q = a.col("color", 0xEC8A00); float k = a.f("density", 25) / 100; A->fn = [=](float* c) { float l = lumf(c), o[3]; for (int i = 0; i < 3; i++) o[i] = c[i] * (1 - k) + c[i] * q[i] * k; setLum(o, l, c); }; }
    else if (t == "mixer") { std::array<float, 12> m; const char* ks[3] = {"r", "g", "b"}; for (int i = 0; i < 3; i++) { auto l = a.list(ks[i]); for (int j = 0; j < 4; j++) m[i * 4 + j] = (j < (int)l.size() ? l[j] : (i == j ? 100 : 0)) / 100; } bool mono = a.i("mono") != 0; A->fn = [=](float* c) { float o[3]; for (int i = 0; i < 3; i++) { const float* q = &m[(mono ? 0 : i) * 4]; o[i] = sat(c[0] * q[0] + c[1] * q[1] + c[2] * q[2] + q[3]); } memcpy(c, o, 12); }; }
    else if (t == "gradmap") { auto st = parseStops(a.s("stops")); std::vector<float> g(1025 * 3); for (int i = 0; i < 1025; i++) evalStops(st, i / 1024.f, &g[i * 3]); A->fn = [=](float* c) { memcpy(c, &g[(int)(sat(lumf(c)) * 1024 + .5f) * 3], 12); }; }
    else if (t == "selective") {  // seçici renk: r,y,g,c,b,m,w,n,k = "C,M,Y,K"
        const char* ks[9] = {"r", "y", "g", "c", "b", "m", "w", "n", "k"}; std::array<float, 36> v; for (int i = 0; i < 9; i++) { auto l = a.list(ks[i]); for (int j = 0; j < 4; j++) v[i * 4 + j] = j < (int)l.size() ? l[j] / 100 : 0; }
        A->fn = [=](float* c) { float n = std::min(c[0], std::min(c[1], c[2])), x = std::max(c[0], std::max(c[1], c[2])), m = c[0] + c[1] + c[2] - n - x; float w[9] = {}; int p = x == c[0] ? 0 : x == c[1] ? 2 : 4; w[p] = x - m; int s = n == c[2] ? 1 : n == c[0] ? 3 : 5; w[s] = m - n; w[6] = n > .5f ? (n - .5f) * 2 : 0; w[8] = x < .5f ? (.5f - x) * 2 : 0; w[7] = 1 - (fabsf(x - .5f) + fabsf(n - .5f)); float o[3]; for (int i = 0; i < 3; i++) { float d = 0; for (int k = 0; k < 9; k++) if (w[k] > 0) { float ad = v[k * 4 + i], K = v[k * 4 + 3]; d += clampv((-1 - ad) * K - ad, -c[i], 1 - c[i]) * w[k]; } o[i] = sat(c[i] + d); } memcpy(c, o, 12); }; A->bake(); }
    else if (t == "lut") {  // .cube dosyası
        std::string path = a.s("file"); FILE* f = fopen(path.c_str(), "rb"); if (!f) { A->ok = false; } else { char ln[512]; int n = 0; bool one1 = false; std::vector<float> v; float lo[3] = {0, 0, 0}, hi[3] = {1, 1, 1}; while (fgets(ln, 512, f)) { if (!strncmp(ln, "LUT_3D_SIZE", 11)) { n = atoi(ln + 11); continue; } if (!strncmp(ln, "LUT_1D_SIZE", 11)) { one1 = true; continue; } if (!strncmp(ln, "DOMAIN_MIN", 10)) { sscanf(ln + 10, "%f %f %f", lo, lo + 1, lo + 2); continue; } if (!strncmp(ln, "DOMAIN_MAX", 10)) { sscanf(ln + 10, "%f %f %f", hi, hi + 1, hi + 2); continue; } float r, g, b; if ((isdigit(ln[0]) || ln[0] == '-' || ln[0] == '.' || ln[0] == ' ') && sscanf(ln, "%f %f %f", &r, &g, &b) == 3) { v.push_back(r); v.push_back(g); v.push_back(b); } } fclose(f); if (!one1 && n >= 2 && n <= 129 && v.size() == (size_t)n * n * n * 3) { A->n3 = n; A->l3 = v; } else A->ok = false; }
        float k = a.f("amount", 100) / 100; if (A->ok && k < 1) { auto B = std::make_shared<Adj>(*A); A->n3 = 0; A->l3.clear(); A->fn = [=](float* c) { float o[3] = {c[0], c[1], c[2]}; B->lut3(o); for (int i = 0; i < 3; i++) c[i] += (o[i] - c[i]) * k; }; } }
    else A->ok = false;
    if (!A->ok) { A->n3 = 0; A->fn = [](float*) {}; }
    return A;
}
}  // namespace pv
