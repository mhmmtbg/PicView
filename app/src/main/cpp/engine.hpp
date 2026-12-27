// PicView motoru: bileştirme, görünüm, fırça, seçim, dönüşüm, geçmiş. Tek iş parçacığından çağrılır.
#pragma once
#include "doc.hpp"
#include <unordered_set>
namespace pv {
class Engine {
public:
    State s; std::vector<State> un, re; size_t memLimit = (size_t)700 << 20; int viewL = 0;
    std::shared_ptr<State> cmpS;  // karşılaştırma sırasında asıl durum
    std::shared_ptr<State> opened;  // geçmiş fırçası kaynağı
    // Önizleme katmanı (filtre / sıvılaştırma)
    struct Pv { bool on = false; int id = 0, L = 0; Img src, out; bool mask = false; } pvw;

    // ---- yardımcılar ----
    LP find(int id) const { for (auto& l : s.L) if (l->id == id) return l; return nullptr; }
    int idx(int id) const { for (size_t i = 0; i < s.L.size(); i++) if (s.L[i]->id == id) return (int)i; return -1; }
    Layer& ed(int id) { LP& p = s.L[idx(id)]; if (p.use_count() > 1) p = std::make_shared<Layer>(*p); return *p; }
    Rect docR() const { return {0, 0, s.w, s.h}; }
    static int lw(int v, int L) { return std::max(1, (v + (1 << L) - 1) >> L); }
    bool noPush = false;
    void push(const std::string& label) { if (noPush) return; un.push_back(s); un.back().label = label; re.clear(); trim(); }
    size_t histBytes() { std::unordered_set<const void*> seen; size_t b = 0; auto ad = [&](const State& st) { for (auto& l : st.L) { if (!seen.insert(l.get()).second) continue; for (auto& k : l->px.m[0]) if (seen.insert(k.second.get()).second) b += TS * TS * 4; for (auto& k : l->mask.m[0]) if (seen.insert(k.second.get()).second) b += TS * TS; if (l->src && seen.insert(l->src.get()).second) b += l->src->lv[0].d.size() * 4 / 3; } }; for (auto& u : un) ad(u); for (auto& u : re) ad(u); ad(s); return b; }
    void trim() { while (un.size() > 60) un.erase(un.begin()); while (un.size() > 3 && histBytes() > memLimit) un.erase(un.begin()); }
    bool undo() { if (un.empty()) return false; std::string l = un.back().label; re.push_back(s); re.back().label = l; s = un.back(); un.pop_back(); pvw.on = false; dirtyAll(); return true; }
    bool redo() { if (re.empty()) return false; std::string l = re.back().label; un.push_back(s); un.back().label = l; s = re.back(); re.pop_back(); pvw.on = false; dirtyAll(); return true; }

    // ---- bileşik önbellek ----
    typedef std::vector<u8> Buf; std::unordered_map<int64_t, std::shared_ptr<Buf>> cache[MAXL];
    void dirtyAll() { for (auto& c : cache) c.clear(); }
    void dirty(Rect r) { r = r.inter(docR()); if (r.empty()) return; for (int L = 0; L < MAXL; L++) { if (cache[L].empty()) continue; int x0 = ((r.x >> L) - 1), y0 = ((r.y >> L) - 1), x1 = ((r.x + r.w) >> L) + 1, y1 = ((r.y + r.h) >> L) + 1; for (int ty = fdiv(y0, TS); ty <= fdiv(y1, TS); ty++) for (int tx = fdiv(x0, TS); tx <= fdiv(x1, TS); tx++) cache[L].erase(Plane4::key(tx, ty)); } }
    int fxMargin(const Layer& l) const { if (l.fx.empty()) return 2; Args a(l.fx); return 4 + (int)std::max(std::max(a.f("sh_dist", 20) + a.f("sh_size", 20) * 1.6f, a.f("gl_size", 30) * 1.6f), a.f("st_size", 8)); }
    void fxDirty(Layer& l) { if (!l.fx.empty()) l.fxc = nullptr; }
    void prep(int L, const Rect& r) {
        for (auto& p : s.L) { Layer& l = *p; if (!l.vis) continue; if (!l.fx.empty() && !l.fxc && (l.kind == K_PIXEL || l.kind == K_SMART)) computeFx(l, s.w, s.h);
            if (l.kind == K_PIXEL) l.px.ensure(L, {r.x - (l.ox >> L) - 1, r.y - (l.oy >> L) - 1, r.w + 3, r.h + 3}); if (l.hasMask) l.mask.ensure(L, {r.x - (l.mx >> L) - 1, r.y - (l.my >> L) - 1, r.w + 3, r.h + 3});
            if (l.fxc) { l.fxc->under.ensure(L, r.grow(1)); l.fxc->over.ensure(L, r.grow(1)); } }
    }
    static std::vector<float>& tl(int d, size_t n) { static thread_local std::vector<std::vector<float>> p(64); auto& v = p[d % 64]; if (v.size() < n) v.resize(n); return v; }
    bool src(const Layer& l, int L, const Rect& r, float* o) {
        if (pvw.on && pvw.id == l.id && pvw.L == L && !pvw.mask) { bool any = false; for (int y = 0; y < r.h; y++) for (int x = 0; x < r.w; x++) { float* q = o + ((size_t)y * r.w + x) * 4; int X = r.x + x, Y = r.y + y; if (X < 0 || Y < 0 || X >= pvw.out.w || Y >= pvw.out.h) { q[0] = q[1] = q[2] = q[3] = 0; continue; } const u8* p = pvw.out.at(X, Y); for (int c = 0; c < 4; c++) q[c] = p[c] / 255.f; any = true; }
            if (l.hasMask && l.maskOn) maskMul(l, L, r, o); return any; }
        return fetch(l, L, r, o);
    }
    void maskMul(const Layer& l, int L, const Rect& r, float* o, float k = 1) { std::vector<u8> t((size_t)r.w * r.h); readMask(l, L, r, t.data()); for (size_t i = 0; i < t.size(); i++) o[i * 4 + 3] *= t[i] / 255.f * k; }
    void readMask(const Layer& l, int L, const Rect& r, u8* t) { l.mask.read(L, {r.x - (int)floor(l.mx / (double)(1 << L) + .5), r.y - (int)floor(l.my / (double)(1 << L) + .5), r.w, r.h}, t); }
    void applyAdj(const Layer& l, int L, const Rect& r, float* acc, int d) {
        if (!l.A) return; size_t n = (size_t)r.w * r.h; auto& b = tl(d, n * 4); const Adj& A = *l.A;
        for (size_t i = 0; i < n; i++) { float a = acc[i * 4 + 3]; float* q = &b[i * 4]; if (a <= 1e-5f) { q[3] = 0; continue; } float iv = 1 / a; q[0] = std::min(1.f, acc[i * 4] * iv); q[1] = std::min(1.f, acc[i * 4 + 1] * iv); q[2] = std::min(1.f, acc[i * 4 + 2] * iv); A.run(q); q[3] = l.op; }
        if (l.hasMask && l.maskOn) maskMul(l, L, r, b.data()); blendBuf(acc, b.data(), r.w, r.h, l.blend, true, r.x, r.y);
    }
    void children(int parent, int L, const Rect& r, float* acc, int d) {
        size_t n = (size_t)r.w * r.h;
        for (size_t i = 0; i < s.L.size(); i++) {
            const Layer& l = *s.L[i]; if (l.parent != parent) continue;
            std::vector<const Layer*> clips; size_t j = i + 1; for (; j < s.L.size(); j++) { if (s.L[j]->parent != parent) continue; if (!s.L[j]->clip) break; if (s.L[j]->vis && s.L[j]->op > 0) clips.push_back(s.L[j].get()); }
            i = j - 1; if (!l.vis || l.op <= 0) continue;
            if (l.kind == K_ADJ) { applyAdj(l, L, r, acc, d); for (auto c : clips) if (c->kind == K_ADJ) applyAdj(*c, L, r, acc, d); continue; }
            if (l.kind == K_GROUP && l.blend == B_PASS && clips.empty()) {
                if (l.op >= 1 && !(l.hasMask && l.maskOn)) { children(l.id, L, r, acc, d + 3); continue; }
                std::vector<float> c(acc, acc + n * 4); children(l.id, L, r, c.data(), d + 3); std::vector<u8> m(n, 255); if (l.hasMask && l.maskOn) readMask(l, L, r, m.data()); for (size_t k = 0; k < n; k++) { float t = m[k] / 255.f * l.op; for (int q = 0; q < 4; q++) acc[k * 4 + q] += (c[k * 4 + q] - acc[k * 4 + q]) * t; } continue; }
            auto& b = tl(d, n * 4); bool any;
            if (l.kind == K_GROUP) { std::vector<float> c(n * 4, 0.f); children(l.id, L, r, c.data(), d + 3); for (size_t k = 0; k < n; k++) { float a = c[k * 4 + 3], iv = a > 1e-5f ? 1 / a : 0; for (int q = 0; q < 3; q++) b[k * 4 + q] = std::min(1.f, c[k * 4 + q] * iv); b[k * 4 + 3] = a; } if (l.hasMask && l.maskOn) maskMul(l, L, r, b.data()); any = true; }
            else any = src(l, L, r, b.data());
            if (l.fxc && !l.fxc->under.empty()) fxBlend(l.fxc->under, L, r, acc, l.op, d + 1);
            if (any) {
                if (!clips.empty()) { std::vector<float> c(n * 4); for (size_t k = 0; k < n; k++) { float a = b[k * 4 + 3]; for (int q = 0; q < 3; q++) c[k * 4 + q] = b[k * 4 + q] * a; c[k * 4 + 3] = a; }
                    for (auto cl : clips) { if (cl->kind == K_ADJ) { applyAdj(*cl, L, r, c.data(), d + 1); continue; } auto& e = tl(d + 1, n * 4); if (cl->kind == K_GROUP) { std::vector<float> g(n * 4, 0.f); children(cl->id, L, r, g.data(), d + 4); for (size_t k = 0; k < n; k++) { float a = g[k * 4 + 3], iv = a > 1e-5f ? 1 / a : 0; for (int q = 0; q < 3; q++) e[k * 4 + q] = g[k * 4 + q] * iv; e[k * 4 + 3] = a; } if (cl->hasMask && cl->maskOn) maskMul(*cl, L, r, e.data()); } else if (!src(*cl, L, r, e.data())) continue; if (cl->op < 1) for (size_t k = 0; k < n; k++) e[k * 4 + 3] *= cl->op; blendBuf(c.data(), e.data(), r.w, r.h, cl->blend, true, r.x, r.y); }
                    auto& b2 = tl(d, n * 4); for (size_t k = 0; k < n; k++) { float a = c[k * 4 + 3], iv = a > 1e-5f ? 1 / a : 0; for (int q = 0; q < 3; q++) b2[k * 4 + q] = std::min(1.f, c[k * 4 + q] * iv); b2[k * 4 + 3] = a; } }
                auto& bb = tl(d, n * 4); if (l.op < 1) for (size_t k = 0; k < n; k++) bb[k * 4 + 3] *= l.op; blendBuf(acc, bb.data(), r.w, r.h, l.blend == B_PASS ? 0 : l.blend, false, r.x, r.y);
            }
            if (l.fxc && !l.fxc->over.empty()) fxBlend(l.fxc->over, L, r, acc, l.op, d + 1);
        }
    }
    void fxBlend(const Plane4& p, int L, const Rect& r, float* acc, float op, int d) { size_t n = (size_t)r.w * r.h; std::vector<u8> t(n * 4); p.read(L, r, t.data()); auto& b = tl(d, n * 4); for (size_t i = 0; i < n; i++) { for (int c = 0; c < 3; c++) b[i * 4 + c] = t[i * 4 + c] / 255.f; b[i * 4 + 3] = t[i * 4 + 3] / 255.f * op; } blendBuf(acc, b.data(), r.w, r.h, 0, false, 0, 0); }
    void compose(int L, const Rect& r, u8* out, int stride) {  // düz RGBA8
        size_t n = (size_t)r.w * r.h; std::vector<float> acc(n * 4, 0.f); children(0, L, r, acc.data(), 0);
        for (int y = 0; y < r.h; y++) { u8* o = out + (size_t)y * stride; const float* a = &acc[(size_t)y * r.w * 4]; for (int x = 0; x < r.w; x++, a += 4, o += 4) { float al = a[3]; if (al <= .001f) { o[0] = o[1] = o[2] = o[3] = 0; continue; } float iv = 255.f / al; o[0] = c8(a[0] * iv); o[1] = c8(a[1] * iv); o[2] = c8(a[2] * iv); o[3] = to8(al); } }
    }
    /** Belgenin birleşik görüntüsü. */
    Img flat(int L, Rect r) { prep(L, r); Img o(r.w, r.h); int B = 128; int nx = (r.w + B - 1) / B, ny = (r.h + B - 1) / B; par(nx * ny, [&](int k) { int x = k % nx * B, y = k / nx * B; compose(L, {r.x + x, r.y + y, std::min(B, r.w - x), std::min(B, r.h - y)}, o.at(x, y), r.w * 4); }); return o; }
    Img flat() { bool p = pvw.on; pvw.on = false; Img o = flat(0, docR()); pvw.on = p; return o; }
    void need(int L, Rect r) {
        r = r.inter({0, 0, lw(s.w, L), lw(s.h, L)}); if (r.empty()) return; if (cache[L].size() > 500) cache[L].clear(); std::vector<std::pair<int, int>> m; Rect mr;
        for (int ty = r.y / TS; ty <= (r.y + r.h - 1) / TS; ty++) for (int tx = r.x / TS; tx <= (r.x + r.w - 1) / TS; tx++) if (!cache[L].count(Plane4::key(tx, ty))) { m.push_back({tx, ty}); mr = mr.uni({tx * TS, ty * TS, TS, TS}); }
        if (m.empty()) return; prep(L, mr); std::vector<std::shared_ptr<Buf>> b(m.size()); int W = lw(s.w, L), H = lw(s.h, L);
        for (auto& x : b) x = std::make_shared<Buf>((size_t)TS * TS * 4, 0);
        // Döşemeyi 128'lik dörtte birlere böl: az döşemede de tüm çekirdekler çalışsın
        par((int)m.size() * 4, [&](int k) { int t = k / 4, x = m[t].first * TS + (k & 1) * 128, y = m[t].second * TS + ((k >> 1) & 1) * 128; Rect q = Rect{x, y, 128, 128}.inter({0, 0, W, H}); if (q.empty()) return; compose(L, q, b[t]->data() + ((size_t)(y - m[t].second * TS) * TS + (x - m[t].first * TS)) * 4, TS * 4); });
        for (size_t i = 0; i < m.size(); i++) cache[L][Plane4::key(m[i].first, m[i].second)] = b[i];
    }

    // ---- görünüm ----
    /** m: belge->ekran (a c e / b d f). out: ön-çarpılmış RGBA (opak). */
    void view(u8* out, int w, int h, int stride, const float* m, uint32_t bg, int phase, int overlay) {
        float a = m[0], b = m[1], c = m[2], d = m[3], e = m[4], f = m[5], det = a * d - b * c; if (fabsf(det) < 1e-9f || s.w == 0) return; float zoom = sqrtf(fabsf(det));
        int L = clampv((int)floorf(log2f(1 / std::max(1e-6f, zoom)) + .25f), 0, MAXL - 1); if (pvw.on) L = pvw.L; viewL = L; float k = 1.f / (1 << L);
        float ia = d / det, ib = -b / det, ic = -c / det, id = a / det; auto X = [&](float x, float y) { return ia * (x - e) + ic * (y - f); }; auto Y = [&](float x, float y) { return ib * (x - e) + id * (y - f); };
        float xs[4] = {X(0, 0), X(w, 0), X(0, h), X(w, h)}, ys[4] = {Y(0, 0), Y(w, 0), Y(0, h), Y(w, h)}; int x0 = (int)floorf(*std::min_element(xs, xs + 4) * k) - 2, x1 = (int)ceilf(*std::max_element(xs, xs + 4) * k) + 2, y0 = (int)floorf(*std::min_element(ys, ys + 4) * k) - 2, y1 = (int)ceilf(*std::max_element(ys, ys + 4) * k) + 2;
        need(L, {x0, y0, x1 - x0, y1 - y0}); int W = lw(s.w, L), H = lw(s.h, L), nx = (W + TS - 1) / TS, ny = (H + TS - 1) / TS; std::vector<const u8*> tb((size_t)nx * ny, nullptr); for (auto& kv : cache[L]) { int tx = Plane4::kx(kv.first), ty = Plane4::ky(kv.first); if (tx >= 0 && ty >= 0 && tx < nx && ty < ny) tb[(size_t)ty * nx + tx] = kv.second->data(); }
        bool nn = zoom * (1 << L) >= 3.f; u8 bc[4] = {(u8)(bg >> 16), (u8)(bg >> 8), (u8)bg, 255};
        // seçim / maske örtüsü
        const Layer* ml = nullptr; LP al = find(s.active); if (overlay == 2 && al && al->hasMask) { ml = al.get(); }
        std::vector<const u8*> st; bool sel = s.hasSel && overlay != 3; const Plane1* sp = ml ? &ml->mask : sel || overlay == 1 ? &s.sel : nullptr; int sox = ml ? ml->mx : 0, soy = ml ? ml->my : 0;
        parRows(h, [&](int r0, int r1) {
            static const u8 zero[4] = {0, 0, 0, 0}; auto P = [&](int x, int y) -> const u8* { if (x < 0) x = 0; if (y < 0) y = 0; if (x >= W) x = W - 1; if (y >= H) y = H - 1; const u8* t = tb[(size_t)(y / TS) * nx + x / TS]; return t ? t + ((size_t)(y % TS) * TS + x % TS) * 4 : zero; };
            int ctx = INT32_MIN, cty = 0; const u8* ct = nullptr; auto SV = [&](int x, int y) -> int { if (x < 0 || y < 0 || x >= s.w || y >= s.h) return 0; x -= sox; y -= soy; int tx = fdiv(x, TS), ty = fdiv(y, TS); if (tx != ctx || ty != cty) { ctx = tx; cty = ty; ct = sp->get(tx, ty); } return ct ? ct[(y - ty * TS) * TS + x - tx * TS] : sp->def; };
            for (int y = r0; y < r1; y++) { u8* o = out + (size_t)y * stride; float dx = X(.5f, y + .5f), dy = Y(.5f, y + .5f);
                for (int x = 0; x < w; x++, o += 4, dx += ia, dy += ib) {
                    if (dx < 0 || dy < 0 || dx >= s.w || dy >= s.h) { memcpy(o, bc, 4); continue; }
                    float q[4]; if (nn) { const u8* p = P((int)(dx * k), (int)(dy * k)); q[0] = p[0]; q[1] = p[1]; q[2] = p[2]; q[3] = p[3]; }
                    else { float u = dx * k - .5f, v = dy * k - .5f; int iu = (int)floorf(u), iv = (int)floorf(v); float fu = u - iu, fv = v - iv; const u8 *p0 = P(iu, iv), *p1 = P(iu + 1, iv), *p2 = P(iu, iv + 1), *p3 = P(iu + 1, iv + 1); float w0 = (1 - fu) * (1 - fv), w1 = fu * (1 - fv), w2 = (1 - fu) * fv, w3 = fu * fv; if (p0[3] == 255 && p1[3] == 255 && p2[3] == 255 && p3[3] == 255) { for (int i = 0; i < 3; i++) q[i] = p0[i] * w0 + p1[i] * w1 + p2[i] * w2 + p3[i] * w3; q[3] = 255; } else { w0 *= p0[3]; w1 *= p1[3]; w2 *= p2[3]; w3 *= p3[3]; q[3] = w0 + w1 + w2 + w3; float iv2 = q[3] > 0 ? 1 / q[3] : 0; for (int i = 0; i < 3; i++) q[i] = (p0[i] * w0 + p1[i] * w1 + p2[i] * w2 + p3[i] * w3) * iv2; } }
                    if (q[3] < 254.5f) { float g = (((x >> 4) + (y >> 4)) & 1) ? 204 : 255, t = q[3] / 255; for (int i = 0; i < 3; i++) q[i] = q[i] * t + g * (1 - t); }
                    if (sp && (ml || overlay == 1)) { int v = SV((int)dx, (int)dy); float t = (ml ? 255 - v : (s.hasSel ? 255 - v : 0)) / 255.f * .5f; q[0] += (255 - q[0]) * t; q[1] += (45 - q[1]) * t; q[2] += (85 - q[2]) * t; }
                    else if (sel) { bool in = SV((int)dx, (int)dy) >= 128; bool n1 = SV((int)floorf(dx + ia * 1.5f), (int)floorf(dy + ib * 1.5f)) >= 128, n2 = SV((int)floorf(dx + ic * 1.5f), (int)floorf(dy + id * 1.5f)) >= 128; if (in != n1 || in != n2 || (in && (dx < 1.5f / zoom || dy < 1.5f / zoom || dx > s.w - 1.5f / zoom || dy > s.h - 1.5f / zoom))) { float g = ((x + y + phase) / 8 & 1) ? 255 : 0; q[0] = q[1] = q[2] = g; } }
                    o[0] = (u8)(q[0] + .5f); o[1] = (u8)(q[1] + .5f); o[2] = (u8)(q[2] + .5f); o[3] = 255;
                } }
        }, 48);
    }

    // ---- katman üretimi ----
    Layer& add(int kind, const std::string& name, int above = -1) {
        auto l = std::make_shared<Layer>(); l->id = s.nextId++; l->kind = kind; l->name = name; int i = idx(above < 0 ? s.active : above); if (i >= 0) { l->parent = s.L[i]->parent; if (kind != K_GROUP && s.L[i]->kind == K_GROUP && s.L[i]->open && above < 0) { l->parent = s.L[i]->id; i = (int)s.L.size() - 1; } s.L.insert(s.L.begin() + i + 1, l); } else s.L.push_back(l);
        s.active = l->id; return *s.L[idx(l->id)];
    }
    void newDoc(int w, int h) { s = State(); s.w = w; s.h = h; un.clear(); re.clear(); pvw.on = false; dirtyAll(); }
    bool descend(int id, int anc) const { for (LP l = find(id); l && l->parent; l = find(l->parent)) if (l->parent == anc) return true; return false; }
    std::vector<int> subtree(int id) const { std::vector<int> v = {id}; for (size_t i = 0; i < v.size(); i++) for (auto& l : s.L) if (l->parent == v[i]) v.push_back(l->id); return v; }
    Rect boundsOf(int id) const { Rect r; for (int i : subtree(id)) r = r.uni(find(i)->bounds()); return r; }
    /** Akıllı/metin katmanını piksele çevirir. */
    void rasterize(int id) { Layer& l = ed(id); if (l.kind != K_SMART) return; Rect r = l.bounds().grow(1); Img im = r.empty() || (size_t)r.w * r.h > 120000000u ? Img() : layerImg(l, 0, r, false); l.px.clear(); l.ox = l.oy = 0; if (!im.empty()) l.px.write(r, im.d.data()); l.kind = K_PIXEL; l.src = nullptr; l.meta.clear(); fxDirty(l); }
    static Plane4 warpPx(Layer& l, const Mat& D, const Rect& lim) {  // piksel katmanını D ile yeniden örnekler
        Plane4 o; Rect b = l.bounds(); if (b.empty()) return o; Layer t; t.kind = K_SMART; t.src = std::make_shared<Smart>(layerImg(l, 0, b, false)); t.setM(mul(D, matT(b.x, b.y))); Rect r = t.bounds().inter(lim); if (r.empty()) return o; Img im = layerImg(t, 0, r, false); o.write(r, im.d.data()); return o;
    }
    static void warpMask(Layer& l, const Mat& D, const Rect& lim) {
        if (!l.hasMask) return; Plane1 o; o.def = l.mask.def; Mat Di = inv(D); Rect r = lim; int B = 64; std::vector<u8> t((size_t)r.w * r.h); const Plane1& m = l.mask; int ox = l.mx, oy = l.my;
        par((r.h + B - 1) / B, [&](int k) { auto V = [&](int x, int y) { x -= ox; y -= oy; const u8* p = m.get(fdiv(x, TS), fdiv(y, TS)); return p ? p[(y - fdiv(y, TS) * TS) * TS + x - fdiv(x, TS) * TS] : m.def; }; for (int y = k * B; y < std::min(r.h, (k + 1) * B); y++) for (int x = 0; x < r.w; x++) { double X, Y; app(Di, r.x + x + .5, r.y + y + .5, X, Y); X -= .5; Y -= .5; int ix = (int)floor(X), iy = (int)floor(Y); float fx = (float)(X - ix), fy = (float)(Y - iy); t[(size_t)y * r.w + x] = c8((V(ix, iy) * (1 - fx) + V(ix + 1, iy) * fx) * (1 - fy) + (V(ix, iy + 1) * (1 - fx) + V(ix + 1, iy + 1) * fx) * fy); } });
        o.write(r, t.data()); l.mask = o; l.mx = l.my = 0;
    }
    /** Tüm belgeyi dönüştürür (kırpma, döndürme, boyutlandırma, perspektif). */
    void docXform(const Mat& D, int nw, int nh) {
        Rect lim = Rect{0, 0, nw, nh}.grow(std::max(nw, nh) / 2); bool tr = D[0] == 1 && D[1] == 0 && D[3] == 0 && D[4] == 1 && D[6] == 0 && D[7] == 0 && D[2] == floor(D[2]) && D[5] == floor(D[5]);
        bool sc = D[1] == 0 && D[3] == 0 && D[6] == 0 && D[7] == 0 && D[0] > 0 && D[4] > 0 && !tr;
        for (auto& p : s.L) { Layer& l = ed(p->id); if (tr) { l.ox += (int)D[2]; l.oy += (int)D[5]; l.mx += (int)D[2]; l.my += (int)D[5]; if (l.kind == K_SMART) l.setM(mul(D, l.M)); fxDirty(l); continue; }
            if (l.kind == K_SMART) l.setM(mul(D, l.M)); else if (l.kind == K_PIXEL) { if (sc && D[2] == 0 && D[5] == 0) { Rect b = l.bounds(); if (!b.empty()) { Rect q = {(int)round(b.x * D[0]), (int)round(b.y * D[4]), std::max(1, (int)round(b.w * D[0])), std::max(1, (int)round(b.h * D[4]))}; Img im = resize(layerImg(l, 0, b, false), q.w, q.h); l.px.clear(); l.px.write(q, im.d.data()); } } else l.px = warpPx(l, D, lim); l.ox = l.oy = 0; }
            warpMask(l, D, lim); if (sc && !l.fx.empty()) l.fx = scaleFx(l.fx, (float)D[0]); fxDirty(l); }
        s.w = nw; s.h = nh; s.sel.clear(); s.hasSel = false; dirtyAll();
    }
    static std::string scaleFx(const std::string& f, float k) { Args a(f); std::string o = a.name; for (auto& kv : a.kv) { std::string v = kv.second; const std::string& n = kv.first; if (n.size() > 3 && (n.substr(2) == "_size" || n.substr(2) == "_dist")) { char b[24]; snprintf(b, 24, "%.2f", atof(v.c_str()) * k); v = b; } o += " " + n + "=" + Args::enc(v); } return o; }

    // ---- seçim ----
    Gray selG() { Gray g(s.w, s.h); if (s.hasSel) s.sel.read(0, docR(), g.d.data()); return g; }
    void setSel(const Gray& g) { bool any = false; for (auto v : g.d) if (v) { any = true; break; } s.sel.clear(); if (any) s.sel.write(docR(), g.d.data()); s.hasSel = any; }
    void combine(Gray g, const std::string& op) { if (op != "new" && s.hasSel) { Gray o = selG(); for (size_t i = 0; i < g.d.size(); i++) { int a = o.d[i], b = g.d[i]; g.d[i] = op == "add" ? std::max(a, b) : op == "sub" ? std::min(a, 255 - b) : std::min(a, b); } } else if (op == "sub") { for (auto& v : g.d) v = 255 - v; } setSel(g); }
    static bool near(const u8* a, const u8* b, int tol) { return abs(a[0] - b[0]) <= tol && abs(a[1] - b[1]) <= tol && abs(a[2] - b[2]) <= tol && abs(a[3] - b[3]) <= tol; }
    static Gray flood(const Img& im, int x, int y, int tol, bool cont, bool aa = true) {
        Gray g(im.w, im.h); if (x < 0 || y < 0 || x >= im.w || y >= im.h) return g; u8 c[4]; memcpy(c, im.at(x, y), 4);
        if (!cont) { parRows(im.h, [&](int a, int b) { for (int j = a; j < b; j++) for (int i = 0; i < im.w; i++) if (near(im.at(i, j), c, tol)) g.at(i, j) = 255; }); }
        else { std::vector<std::pair<int, int>> st = {{x, y}}; while (!st.empty()) { auto p = st.back(); st.pop_back(); int X = p.first, Y = p.second; if (g.at(X, Y) || !near(im.at(X, Y), c, tol)) continue; int a = X, b = X; while (a > 0 && !g.at(a - 1, Y) && near(im.at(a - 1, Y), c, tol)) a--; while (b < im.w - 1 && !g.at(b + 1, Y) && near(im.at(b + 1, Y), c, tol)) b++; for (int i = a; i <= b; i++) g.at(i, Y) = 255; for (int d = -1; d <= 1; d += 2) { int q = Y + d; if (q < 0 || q >= im.h) continue; bool in = false; for (int i = a; i <= b; i++) { bool k = !g.at(i, q) && near(im.at(i, q), c, tol); if (k && !in) st.push_back({i, q}); in = k; } } } }
        if (aa) { Gray o = g; for (int j = 1; j < im.h - 1; j++) for (int i = 1; i < im.w - 1; i++) { int v = g.at(i, j); if (g.at(i - 1, j) != v || g.at(i + 1, j) != v || g.at(i, j - 1) != v || g.at(i, j + 1) != v) o.at(i, j) = (g.at(i - 1, j) + g.at(i + 1, j) + g.at(i, j - 1) + g.at(i, j + 1) + 4 * v) / 8; } return o; } return g;
    }
    /** Seçim kenarını görüntüye oturtur (saç gibi ince ayrıntılar için kılavuzlu süzgeç). */
    static Gray refine(const Img& im, const Gray& m, int r) {
        int w = im.w, h = im.h; size_t n = (size_t)w * h; Img t(w, h); for (size_t i = 0; i < n; i++) { u8 l = c8(lum8(&im.d[i * 4])); t.d[i * 4] = l; t.d[i * 4 + 1] = l; t.d[i * 4 + 2] = l; t.d[i * 4 + 3] = 255; } std::vector<float> I(n), p(n), Ip(n), II(n); for (size_t i = 0; i < n; i++) { I[i] = t.d[i * 4] / 255.f; p[i] = m.d[i] / 255.f; Ip[i] = I[i] * p[i]; II[i] = I[i] * I[i]; }
        auto box = [&](std::vector<float>& v) { std::vector<u16> b(n); for (size_t i = 0; i < n; i++) b[i] = (u16)(clampv(v[i] * .5f + .25f, 0.f, 1.f) * 65535); boxU16(b, w, h, 1, r); for (size_t i = 0; i < n; i++) v[i] = (b[i] / 65535.f - .25f) * 2; };
        auto mI = I, mp = p; box(mI); box(mp); box(Ip); box(II); std::vector<float> a(n), b(n); for (size_t i = 0; i < n; i++) { a[i] = clampv((Ip[i] - mI[i] * mp[i]) / (II[i] - mI[i] * mI[i] + 4e-4f), -.45f * 3, .45f * 3); b[i] = mp[i] - a[i] * mI[i]; } for (auto& v : a) v /= 3; for (auto& v : b) v /= 3; box(a); box(b); Gray o(w, h); for (size_t i = 0; i < n; i++) o.d[i] = to8(((a[i] * I[i] + b[i]) * 3 - .5f) * 1.25f + .5f);
        return o;
    }

    // ---- fırça ----
    struct Stroke { bool on = false; std::string tool; float size = 40, hard = .8f, op = 1, flow = 1, spacing = .1f, scatter = 0, jSize = 0, jHue = 0, angle = 0, round = 1, smooth = .3f, strength = .5f; int blend = 0, tip = 0, target = 0, sym = 0, range = 1; float col[3] = {0, 0, 0}; Plane1 cov; LP orig; Plane1 osel; int dx = 0, dy = 0; std::shared_ptr<Img> all; float lx = 0, ly = 0, sx = 0, sy = 0, rem = 0; bool first = true; Rect dirty, total; uint32_t seed = 1; std::vector<float> carry; int cw = 0; int id = 0; } k;
    Img tipImg;
    bool strokeBegin(const Args& a) {
        LP l = find(s.active); std::string tool = a.s("tool", "brush"); int target = a.i("target"); if (target != 2) { if (!l || l->lock) return false; if (target == 0 && l->kind != K_PIXEL) return false; if (target == 1 && !l->hasMask) return false; }
        push(a.s("label", "Fırça")); k = Stroke(); k.on = true; k.tool = tool; k.id = s.active; k.target = target; k.size = std::max(1.f, a.f("size", 40)); k.hard = clampv(a.f("hard", 80) / 100, 0.f, 1.f); k.op = a.f("op", 100) / 100; k.flow = a.f("flow", 100) / 100; k.spacing = std::max(.02f, a.f("spacing", 10) / 100); k.scatter = a.f("scatter") / 100; k.jSize = a.f("jsize") / 100; k.jHue = a.f("jhue") / 100; k.angle = a.f("angle"); k.round = a.f("round", 100) / 100; k.smooth = a.f("smooth", 30) / 100; k.strength = a.f("strength", 50) / 100; k.blend = a.i("blend"); k.tip = a.i("tip"); k.sym = a.i("sym"); k.range = a.i("range", 1); auto c = a.col("color"); memcpy(k.col, c.data(), 12); k.seed = (uint32_t)un.size() * 7919u + 13; k.dx = a.i("dx"); k.dy = a.i("dy");
        if (target != 2) { k.orig = find(k.id); ed(k.id); } else { k.osel = s.sel; if (!s.hasSel) { k.osel.clear(); s.sel.clear(); } }
        if ((tool == "clone" || tool == "heal" || tool == "spot") && a.i("all")) k.all = std::make_shared<Img>(flat()); return true;
    }
    float shape(float d) const { if (d >= 1) return 0; if (d <= k.hard) return 1; float t = (d - k.hard) / (1 - k.hard); return .5f + .5f * cosf(t * (float)M_PI); }
    int tox() const { LP l = k.target == 2 ? nullptr : find(k.id); return !l ? 0 : k.target == 1 ? l->mx : l->ox; }
    int toy() const { LP l = k.target == 2 ? nullptr : find(k.id); return !l ? 0 : k.target == 1 ? l->my : l->oy; }
    void stampOne(float x, float y, float r, float fl, float ang) {
        float R = std::max(.5f, r); Rect b = Rect{(int)floorf(x - R - 1), (int)floorf(y - R - 1), (int)ceilf(2 * R + 3), (int)ceilf(2 * R + 3)}.inter(docR()); if (b.empty()) return; int ox = tox(), oy = toy(); float cs = cosf(ang), sn = sinf(ang); Rect lb = {b.x - ox, b.y - oy, b.w, b.h}; bool soft = R < 3; uint32_t sd = k.seed++;
        std::vector<std::pair<int, int>> ts; for (int ty = fdiv(lb.y, TS); ty <= fdiv(lb.y + lb.h - 1, TS); ty++) for (int tx = fdiv(lb.x, TS); tx <= fdiv(lb.x + lb.w - 1, TS); tx++) { k.cov.mut(tx, ty); ts.push_back({tx, ty}); }
        auto body = [&](int i) { int tx = ts[i].first, ty = ts[i].second; u8* t = const_cast<u8*>(k.cov.get(tx, ty)); Rect q = lb.inter({tx * TS, ty * TS, TS, TS});
            for (int j = q.y; j < q.y + q.h; j++) { u8* p = t + (j - ty * TS) * TS + (q.x - tx * TS); for (int ii = q.x; ii < q.x + q.w; ii++, p++) { float X = ii + ox + .5f - x, Y = j + oy + .5f - y, u = X * cs + Y * sn, v = (-X * sn + Y * cs) / std::max(.05f, k.round), f;
                if (k.tip == 1) { float m = std::max(fabsf(u), fabsf(v)) / R; f = m < 1 ? shape(m) : 0; } else if (k.tip == 5 && !tipImg.empty()) { float c[4], su = (u / R * .5f + .5f) * tipImg.w, sv = (v / R * .5f + .5f) * tipImg.h; if (su < 0 || sv < 0 || su >= tipImg.w || sv >= tipImg.h) continue; bilin(tipImg, su, sv, c); f = c[3] / 255; }
                else { float d = sqrtf(u * u + v * v); f = soft ? sat(R - d + .5f) * (k.hard < .5f ? shape(d / (R + .5f)) : 1) : k.hard > .97f ? sat(R - d + .5f) : shape(d / R);
                    if (f > 0 && k.tip == 2) { float n = vnoise((ii + ox) * .35f, (j + oy) * .35f, 8) * .6f + rnd2(ii + ox, j + oy, 5) * .5f; f *= sat((n - .42f) * 5); } else if (f > 0 && k.tip == 3) f = rnd2(ii + ox, j + oy, sd) < f * f * .12f ? 1.f : 0.f; else if (f > 0 && k.tip == 4) { float n = rnd2((int)floorf(v / std::max(1.f, R * .07f)), 3, 21); f *= sat(n * 2.2f - .5f); } }
                if (f <= 0) continue; float nv = *p + (255 - *p) * f * fl; *p = (u8)std::min(255.f, nv + ((f * fl >= .999f) ? .5f : rnd2(ii, j, sd))); } } };
        if (R > 60) par((int)ts.size(), body); else for (size_t i = 0; i < ts.size(); i++) body((int)i); k.dirty = k.dirty.uni(b); k.total = k.total.uni(b);
    }
    void smudge(float x, float y, float r) {
        Layer& l = ed(k.id); int d = (int)ceilf(r) * 2 + 1, h = d / 2, X0 = (int)roundf(x) - h, Y0 = (int)roundf(y) - h; Rect R = {X0 - l.ox, Y0 - l.oy, d, d}; Img c(d, d); l.px.read(0, R, c.d.data()); Gray se(d, d, 255); if (s.hasSel) s.sel.read(0, {X0, Y0, d, d}, se.d.data());
        if (k.cw != d) { k.cw = d; k.carry.assign((size_t)d * d * 4, 0); for (int i = 0; i < d * d; i++) { int n = (clampv(Y0 + i / d, 0, s.h - 1) - Y0) * d + clampv(X0 + i % d, 0, s.w - 1) - X0; if (n < 0 || n >= d * d) n = i; memcpy(&c.d[i * 4], &c.d[n * 4], 4); float a = c.d[i * 4 + 3] / 255.f; for (int q = 0; q < 3; q++) k.carry[i * 4 + q] = c.d[i * 4 + q] * a; k.carry[i * 4 + 3] = a * 255; } return; }
        float st = .5f + k.strength * .49f; for (int j = 0; j < d; j++) for (int i = 0; i < d; i++) { size_t n = (size_t)j * d + i; float f = shape(sqrtf((float)(i - h) * (i - h) + (float)(j - h) * (j - h)) / r) * se.d[n] / 255.f; int DX = X0 + i, DY = Y0 + j; if (DX < 0 || DY < 0 || DX >= s.w || DY >= s.h) f = 0; u8* p = &c.d[n * 4]; float a = p[3] / 255.f, cur[4] = {p[0] * a, p[1] * a, p[2] * a, (float)p[3]}; for (int q = 0; q < 4; q++) { float m = k.carry[n * 4 + q] * st + cur[q] * (1 - st); k.carry[n * 4 + q] = m; cur[q] += (m - cur[q]) * f; } if (l.lockA) cur[3] = p[3]; if (cur[3] > .5f) { float iv = 255 / cur[3]; for (int q = 0; q < 3; q++) p[q] = c8(cur[q] * iv); } p[3] = c8(cur[3]); }
        l.px.write(R, c.d.data()); k.dirty = k.dirty.uni({X0, Y0, d, d}); k.total = k.total.uni({X0, Y0, d, d});
    }
    void dab(float x, float y, float pr) {
        uint32_t sd = k.seed; float r = k.size / 2 * pr; if (k.jSize > 0) r *= 1 - k.jSize * rnd2(sd, 1, 3); if (k.scatter > 0) { x += (rnd2(sd, 2, 3) - .5f) * 2 * k.scatter * k.size; y += (rnd2(sd, 3, 3) - .5f) * 2 * k.scatter * k.size; } if (k.tool == "smudge") { smudge(x, y, k.size / 2); return; }
        float an = k.angle * (float)M_PI / 180 + (k.tip == 5 && k.scatter > 0 ? rnd2(sd, 4, 3) * 6.28f : 0); stampOne(x, y, r, k.flow, an); if (k.sym & 1) stampOne(s.w - x, y, r, k.flow, -an); if (k.sym & 2) stampOne(x, s.h - y, r, k.flow, -an); if ((k.sym & 3) == 3) stampOne(s.w - x, s.h - y, r, k.flow, an);
    }
    /** pts: x,y,basınç üçlüleri */
    void strokePts(const float* p, int n) {
        if (!k.on) return; float step = std::max(.7f, k.size * k.spacing); for (int i = 0; i < n; i++) { float x = p[i * 3], y = p[i * 3 + 1], pr = clampv(p[i * 3 + 2], .05f, 1.f); if (k.first) { k.first = false; k.lx = k.sx = x; k.ly = k.sy = y; dab(x, y, pr); k.rem = 0; continue; } float q = 1 - k.smooth * .85f; k.sx += (x - k.sx) * q; k.sy += (y - k.sy) * q; seg(k.sx, k.sy, pr, step); } flush();
    }
    void seg(float X, float Y, float pr, float step) { float dx = X - k.lx, dy = Y - k.ly, d = sqrtf(dx * dx + dy * dy), t = step - k.rem; while (t <= d) { dab(k.lx + dx * t / d, k.ly + dy * t / d, pr); t += step; } k.rem = d - (t - step); k.lx = X; k.ly = Y; }
    /** Kirli alanı özgün katman + fırça örtüsünden yeniden üretir. */
    void flush() {
        Rect r = k.dirty; k.dirty = {}; if (r.empty()) return; if (k.tool == "smudge") { dirty(r.grow(2)); return; } int ox = tox(), oy = toy(); Rect lr = {r.x - ox, r.y - oy, r.w, r.h}; std::vector<std::pair<int, int>> ts; bool m1 = k.target != 0; Layer* l = k.target == 2 ? nullptr : &ed(k.id);
        for (int ty = fdiv(lr.y, TS); ty <= fdiv(lr.y + lr.h - 1, TS); ty++) for (int tx = fdiv(lr.x, TS); tx <= fdiv(lr.x + lr.w - 1, TS); tx++) if (k.cov.get(tx, ty)) { ts.push_back({tx, ty}); if (m1) (l ? l->mask : s.sel).mut(tx, ty); else l->px.mut(tx, ty); }
        if (k.target == 2) s.hasSel = true;
        par((int)ts.size(), [&](int i) { int tx = ts[i].first, ty = ts[i].second; const u8* cv = k.cov.get(tx, ty); Rect q = lr.inter({tx * TS, ty * TS, TS, TS}); if (q.empty()) return;
            if (m1) { const Plane1& op = k.target == 2 ? k.osel : k.orig->mask; const u8* o = op.get(tx, ty); u8* t = const_cast<u8*>((k.target == 2 ? s.sel : l->mask).get(tx, ty)); float v = k.tool == "eraser" ? 0 : lumf(k.col) * 255; std::vector<u8> se; if (k.target == 1 && s.hasSel) { se.resize((size_t)q.w * q.h); s.sel.read(0, {q.x + ox, q.y + oy, q.w, q.h}, se.data()); } for (int y = q.y - ty * TS; y < q.y - ty * TS + q.h; y++) for (int x = q.x - tx * TS; x < q.x - tx * TS + q.w; x++) { int n = y * TS + x; float O = o ? o[n] : op.def, K = cv[n] / 255.f * k.op; if (!se.empty()) K *= se[(size_t)(y - (q.y - ty * TS)) * q.w + x - (q.x - tx * TS)] / 255.f; t[n] = c8(O + (v - O) * K); } return; }
            tilePx(*l, q, tx, ty, cv, ox, oy); });
        dirty(r.grow(2)); if (l) fxStale = true;
    }
    bool fxStale = false;
    void tilePx(Layer& l, const Rect& q, int tx, int ty, const u8* cv, int ox, int oy) {
        const Plane4& op = k.orig->px; const u8* o0 = op.get(tx, ty); u8* t0 = const_cast<u8*>(l.px.get(tx, ty)); static const u8 zero[4] = {0, 0, 0, 0}; std::vector<u8> se; if (s.hasSel) { se.resize((size_t)q.w * q.h); s.sel.read(0, {q.x + ox, q.y + oy, q.w, q.h}, se.data()); } const std::string& T = k.tool;
        Img aux; int mode = T == "eraser" ? 1 : T == "clone" || T == "heal" ? 2 : T == "dodge" ? 3 : T == "burn" ? 4 : T == "sponge" ? 5 : T == "desponge" ? 6 : T == "blur" || T == "smooth" || T == "mosaic" ? 7 : T == "sharpen" ? 8 : T == "history" ? 9 : T == "spot" ? 10 : T == "whiten" ? 11 : 0;
        if (mode == 7 || mode == 8) { int g = T == "mosaic" ? 0 : 16; int z = std::max(4, (int)(4 + k.strength * k.size * .4f)); Rect R = T == "mosaic" ? Rect{fdiv(q.x, z) * z, fdiv(q.y, z) * z, 0, 0} : q.grow(g); if (T == "mosaic") { R.w = ((q.x + q.w - R.x + z - 1) / z) * z; R.h = ((q.y + q.h - R.y + z - 1) / z) * z; } Img im(R.w, R.h); op.read(0, R, im.d.data()); if (T == "mosaic") { char b[40]; snprintf(b, 40, "mosaic size=%d", z); im = runFilter(im, Args(b), 1, nullptr); } else if (T == "smooth") im = guided(im, 7, .012f); else im = gauss(im, mode == 8 ? 1.4f : 1 + k.strength * 5); aux = Img(q.w, q.h); for (int y = 0; y < q.h; y++) memcpy(aux.at(0, y), im.at(q.x - R.x, y + q.y - R.y), (size_t)q.w * 4); }
        if (mode == 2) { aux = Img(q.w, q.h); if (k.all) { for (int y = 0; y < q.h; y++) for (int x = 0; x < q.w; x++) { int X = q.x + x + ox - k.dx, Y = q.y + y + oy - k.dy; if (X >= 0 && Y >= 0 && X < s.w && Y < s.h) memcpy(aux.at(x, y), k.all->at(X, Y), 4); } } else op.read(0, {q.x - k.dx, q.y - k.dy, q.w, q.h}, aux.d.data()); }
        if (mode == 9 && opened) { aux = Img(q.w, q.h); LP h; for (auto& x : opened->L) if (x->id == l.id) h = x; if (h) { if (h->kind == K_PIXEL) h->px.read(0, {q.x + ox - h->ox, q.y + oy - h->oy, q.w, q.h}, aux.d.data()); else { std::vector<float> f((size_t)q.w * q.h * 4, 0.f); fetch(*h, 0, {q.x + ox, q.y + oy, q.w, q.h}, f.data(), false); for (size_t i = 0; i < f.size(); i++) aux.d[i] = to8(f[i]); } } }
        std::vector<float> rs, ra; bool bl = mode == 0 && k.blend != 0; if (bl) { rs.resize(q.w * 4); ra.resize(q.w * 4); }
        for (int y = 0; y < q.h; y++) { int by = q.y + y - ty * TS, bx = q.x - tx * TS; const u8* c = cv + by * TS + bx; const u8* o = o0 ? o0 + (by * TS + bx) * 4 : zero; u8* t = t0 + (by * TS + bx) * 4; int os = o0 ? 4 : 0;
            if (bl) { for (int x = 0; x < q.w; x++) { const u8* p = o + x * os; float a = p[3] / 255.f, K = c[x] / 255.f * k.op; if (!se.empty()) K *= se[(size_t)y * q.w + x] / 255.f; for (int i = 0; i < 3; i++) { ra[x * 4 + i] = p[i] / 255.f * a; rs[x * 4 + i] = k.col[i]; } ra[x * 4 + 3] = a; rs[x * 4 + 3] = K; } blendBuf(ra.data(), rs.data(), q.w, 1, k.blend, l.lockA, q.x, q.y + y); for (int x = 0; x < q.w; x++) { float a = ra[x * 4 + 3]; if (a > 0) for (int i = 0; i < 3; i++) t[x * 4 + i] = c8(ra[x * 4 + i] / a * 255); t[x * 4 + 3] = to8(a); } continue; }
            for (int x = 0; x < q.w; x++, t += 4) { const u8* p = o + x * os; float K = c[x] / 255.f * (mode == 10 ? 1 : k.op); if (!se.empty()) K *= se[(size_t)y * q.w + x] / 255.f; if (K <= 0) { memcpy(t, p, 4); continue; } float a = p[3] / 255.f, S[3] = {k.col[0] * 255, k.col[1] * 255, k.col[2] * 255}, sa = 1;
                switch (mode) {
                    case 1: if (l.lockA) { memcpy(t, p, 4); } else { memcpy(t, p, 3); t[3] = c8(p[3] * (1 - K)); } continue;
                    case 2: case 7: case 9: { const u8* u = aux.at(x, y); S[0] = u[0]; S[1] = u[1]; S[2] = u[2]; sa = u[3] / 255.f; if (mode != 2) { float A = a + (sa - a) * K; if (A > 0) for (int i = 0; i < 3; i++) t[i] = c8((p[i] * a * (1 - K) + S[i] * sa * K) / A); t[3] = to8(A); continue; } K *= sa; break; }
                    case 3: case 4: { float L = lum8(p) / 255, w = k.range == 0 ? (1 - L) * (1 - L) : k.range == 2 ? L * L : 1 - fabsf(2 * L - 1) * .6f; w *= K * .5f; for (int i = 0; i < 3; i++) { float v = p[i] / 255.f; t[i] = to8(mode == 3 ? v + (1 - v) * v * w * 1.6f + w * v * .3f : v * (1 - w * .8f)); } t[3] = p[3]; continue; }
                    case 5: case 6: { float L = lum8(p), g = mode == 5 ? 1 + K * .6f : 1 - K; for (int i = 0; i < 3; i++) t[i] = c8(L + (p[i] - L) * g); t[3] = p[3]; continue; }
                    case 8: { const u8* u = aux.at(x, y); for (int i = 0; i < 3; i++) t[i] = c8(p[i] + ((float)p[i] - u[i]) * K * (1 + k.strength * 2)); t[3] = p[3]; continue; }
                    case 10: S[0] = 255; S[1] = 60; S[2] = 90; K *= .55f; break;
                    case 11: { float L = lum8(p), lo = std::min(p[0], std::min(p[1], p[2])); (void)lo; for (int i = 0; i < 3; i++) { float v = L + (p[i] - L) * (1 - K * .75f); t[i] = c8(v + (255 - v) * K * .16f); } t[3] = p[3]; continue; }
                }
                if (l.lockA) { for (int i = 0; i < 3; i++) t[i] = c8(p[i] + (S[i] - p[i]) * K); t[3] = p[3]; } else { float A = K + a * (1 - K); for (int i = 0; i < 3; i++) t[i] = c8((S[i] * K + p[i] * a * (1 - K)) / A); t[3] = to8(A); }
            } }
    }
    bool strokeEnd(bool cancel) {
        if (!k.on) return false; k.on = false; if (cancel) { undo(); re.clear(); return true; } bool ok = true;
        if (k.target != 2) { Layer& l = ed(k.id); if (k.tool == "heal" || k.tool == "spot") { Rect r = k.total.inter(docR()); if (!r.empty()) {
            int g = k.tool == "heal" ? 6 : clampv(std::max(r.w, r.h), 60, 500); Rect R = r.grow(g).inter(docR()); Img o(R.w, R.h), base; k.orig->px.read(0, {R.x - l.ox, R.y - l.oy, R.w, R.h}, o.d.data()); Gray cv(R.w, R.h); k.cov.read(0, {R.x - l.ox, R.y - l.oy, R.w, R.h}, cv.d.data()); if (s.hasSel) { Gray se(R.w, R.h); s.sel.read(0, R, se.d.data()); for (size_t i = 0; i < cv.d.size(); i++) cv.d[i] = cv.d[i] * se.d[i] / 255; }
            Img im(R.w, R.h);
            if (k.tool == "heal") { if (k.all) { for (int y = 0; y < R.h; y++) for (int x = 0; x < R.w; x++) { int X = R.x + x - k.dx, Y = R.y + y - k.dy; if (X >= 0 && Y >= 0 && X < s.w && Y < s.h) memcpy(im.at(x, y), k.all->at(X, Y), 4); } } else k.orig->px.read(0, {R.x - l.ox - k.dx, R.y - l.oy - k.dy, R.w, R.h}, im.d.data()); seamless(o, im, cv); }
            else { if (k.all) { for (int y = 0; y < R.h; y++) memcpy(im.at(0, y), k.all->at(R.x, R.y + y), (size_t)R.w * 4); } else im = o; ok = fillHole(im, cv); }
            if (ok) for (size_t i = 0; i < cv.d.size(); i++) { float K = std::min(1.f, cv.d[i] / 255.f * (k.tool == "spot" ? 3 : 1)) * k.op * im.d[i * 4 + 3] / 255.f, a = o.d[i * 4 + 3] / 255.f, A = K + a * (1 - K); if (K <= 0 || A <= 0) continue; for (int c = 0; c < 3; c++) o.d[i * 4 + c] = c8((im.d[i * 4 + c] * K + o.d[i * 4 + c] * a * (1 - K)) / A); o.d[i * 4 + 3] = to8(A); }
            l.px.write({R.x - l.ox, R.y - l.oy, R.w, R.h}, o.d.data()); dirty(R); } }
            if (!l.fx.empty()) { fxDirty(l); dirtyAll(); } }
        else { Gray g = selG(); setSel(g); dirtyAll(); }
        k = Stroke(); return ok;
    }
    /** Büyük alanlarda önce küçültülmüş kopyada doldurur, sonra ayrıntıyı tam çözünürlükte tamamlar. */
    static bool fillHole(Img& im, const Gray& hole) { size_t a = 0; for (auto v : hole.d) a += v > 8; if (!a) return false; Gray h = dilate(hole, 2); Img o = im; if (!Inpaint::fill(im, h)) return false; Img f = im; Gray sm = gaussG(h, 1.2f); mixSel(f, o, sm); im = std::move(f); return true; }

    // ---- filtre / önizleme ----
    int pickL() const { int L = viewL; while (L < MAXL - 1 && (size_t)lw(s.w, L) * lw(s.h, L) > 1600000u) L++; return L; }
    static void mixSel(Img& o, const Img& src, const Gray& se) { for (size_t i = 0; i < se.d.size(); i++) { float m = se.d[i] / 255.f; if (m >= 1) continue; u8 *q = &o.d[i * 4]; const u8* p = &src.d[i * 4]; float a = p[3] * (1 - m), b = q[3] * m, A = a + b; if (A > 0) for (int c = 0; c < 3; c++) q[c] = c8((p[c] * a + q[c] * b) / A); q[3] = c8(A); } }
    Gray selL(int L) { Rect r = {0, 0, lw(s.w, L), lw(s.h, L)}; s.sel.ensure(L, r); Gray g(r.w, r.h); s.sel.read(L, r, g.d.data()); return g; }
    static Img g2i(const Gray& g) { Img o(g.w, g.h); for (size_t i = 0; i < g.d.size(); i++) { o.d[i * 4] = o.d[i * 4 + 1] = o.d[i * 4 + 2] = g.d[i]; o.d[i * 4 + 3] = 255; } return o; }
    bool filterPrev(const std::string& cmd) {
        LP l = find(s.active); if (!l || (l->kind != K_PIXEL && l->kind != K_SMART)) return false; int L = pvw.on ? pvw.L : pickL(); Rect r = {0, 0, lw(s.w, L), lw(s.h, L)};
        if (!pvw.on) { pvw = Pv(); pvw.id = l->id; pvw.L = L; pvw.src = layerImg(*l, L, r, false); } Gray se; if (s.hasSel) se = selL(L); Args a(cmd); Img o = runFilter(pvw.src, a, 1.f / (1 << L), s.hasSel ? &se : nullptr); if (o.empty()) return false;
        if (s.hasSel && !filterNeedsSel(a.name)) mixSel(o, pvw.src, se); if (l->lockA) for (size_t i = 3; i < o.d.size(); i += 4) o.d[i] = pvw.src.d[i]; pvw.out = std::move(o); pvw.on = true; dirtyAll(); return true;
    }
    void prevOff() { if (pvw.on) { pvw = Pv(); dirtyAll(); } }
    bool filterApply(const std::string& cmd, const std::string& label, bool onMask) {
        prevOff(); LP l = find(s.active); if (!l) return false; Args a(cmd);
        if (onMask && l->hasMask) { push(label); Layer& e = ed(l->id); Gray g(s.w, s.h); e.mask.read(0, {-e.mx, -e.my, s.w, s.h}, g.d.data()); Img o = runFilter(g2i(g), a, 1, nullptr); if (o.empty()) { undo(); re.clear(); return false; } for (size_t i = 0; i < g.d.size(); i++) g.d[i] = o.d[i * 4]; e.mask.write({-e.mx, -e.my, s.w, s.h}, g.d.data(), false); fxDirty(e); dirtyAll(); return true; }
        if (l->kind != K_PIXEL && l->kind != K_SMART) return false; push(label); if (l->kind == K_SMART) rasterize(l->id); Layer& e = ed(l->id); Img src = layerImg(e, 0, docR(), false); Gray se; if (s.hasSel) se = selG(); Img o = runFilter(src, a, 1, s.hasSel ? &se : nullptr); if (o.empty()) { undo(); re.clear(); return false; }
        if (s.hasSel && !filterNeedsSel(a.name)) mixSel(o, src, se); if (e.lockA) for (size_t i = 3; i < o.d.size(); i += 4) o.d[i] = src.d[i]; e.px.write({-e.ox, -e.oy, s.w, s.h}, o.d.data()); fxDirty(e); dirtyAll(); return true;
    }

    // ---- sıvılaştır ----
    struct Lq { bool on = false; int L = 0, w = 0, h = 0; std::vector<float> f; } lq;
    bool lqBegin() { LP l = find(s.active); if (!l || (l->kind != K_PIXEL && l->kind != K_SMART) || l->lock) return false; prevOff(); int L = 0; while (std::max(lw(s.w, L), lw(s.h, L)) > 1300 && L < MAXL - 1) L++; lq = Lq(); lq.on = true; lq.L = L; lq.w = lw(s.w, L); lq.h = lw(s.h, L); lq.f.assign((size_t)lq.w * lq.h * 2, 0.f); pvw.src = layerImg(*l, L, {0, 0, lq.w, lq.h}, false); pvw.out = pvw.src; pvw.on = true; pvw.id = l->id; pvw.L = L; dirtyAll(); return true; }
    void lqWarp(Rect r) { r = r.inter({0, 0, lq.w, lq.h}); parRows(r.h, [&](int a, int b) { for (int y = r.y + a; y < r.y + b; y++) for (int x = r.x; x < r.x + r.w; x++) { const float* d = &lq.f[((size_t)y * lq.w + x) * 2]; float c[4]; bilin(pvw.src, x + d[0], y + d[1], c, true); u8* q = pvw.out.at(x, y); for (int i = 0; i < 4; i++) q[i] = c8(c[i]); } }); int k2 = 1 << lq.L; dirty({r.x * k2, r.y * k2, r.w * k2, r.h * k2}); }
    void lqMove(const std::string& t, float x, float y, float dx, float dy, float size, float st) {
        if (!lq.on) return; float k2 = 1.f / (1 << lq.L); x *= k2; y *= k2; dx *= k2; dy *= k2; float R = std::max(2.f, size * k2 / 2); Rect r = Rect{(int)(x - R) - 1, (int)(y - R) - 1, (int)(2 * R) + 3, (int)(2 * R) + 3}.inter({0, 0, lq.w, lq.h}); if (r.empty()) return; std::vector<float> o((size_t)r.w * r.h * 2);
        for (int j = 0; j < r.h; j++) for (int i = 0; i < r.w; i++) { int X = r.x + i, Y = r.y + j; float ux = X - x, uy = Y - y, d = sqrtf(ux * ux + uy * uy) / R; const float* f = &lq.f[((size_t)Y * lq.w + X) * 2]; float* q = &o[((size_t)j * r.w + i) * 2]; if (d >= 1) { q[0] = f[0]; q[1] = f[1]; continue; } float w = (1 - d * d); w = w * w * st; if (t == "restore") { q[0] = f[0] * (1 - w * .3f); q[1] = f[1] * (1 - w * .3f); continue; } float px = 0, py = 0; if (t == "push") { px = -dx * w; py = -dy * w; } else if (t == "bloat") { px = -ux * w * .06f; py = -uy * w * .06f; } else if (t == "pucker") { px = ux * w * .06f; py = uy * w * .06f; } else { float an = (t == "ccw" ? 1 : -1) * w * .08f, c = cosf(an), sn = sinf(an); px = ux * c - uy * sn - ux; py = ux * sn + uy * c - uy; }
            float sx = clampv(X + px, 0.f, lq.w - 1.001f), sy = clampv(Y + py, 0.f, lq.h - 1.001f); int ix = (int)sx, iy = (int)sy; float a = sx - ix, b = sy - iy; for (int c = 0; c < 2; c++) { auto V = [&](int u, int v) { return lq.f[((size_t)std::min(v, lq.h - 1) * lq.w + std::min(u, lq.w - 1)) * 2 + c]; }; q[c] = (V(ix, iy) * (1 - a) + V(ix + 1, iy) * a) * (1 - b) + (V(ix, iy + 1) * (1 - a) + V(ix + 1, iy + 1) * a) * b + (c ? py : px); } }
        for (int j = 0; j < r.h; j++) memcpy(&lq.f[((size_t)(r.y + j) * lq.w + r.x) * 2], &o[(size_t)j * r.w * 2], (size_t)r.w * 8); lqWarp(r);
    }
    void lqEnd(bool ok) { if (!lq.on) return; Lq q = std::move(lq); lq = Lq(); prevOff(); if (!ok) return; push("Sıvılaştır"); rasterize(s.active); Layer& e = ed(s.active); Img src = layerImg(e, 0, docR(), false); float k2 = (float)(1 << q.L); Img o = remap(src, [&](float x, float y, float& X, float& Y) { float u = clampv((x + .5f) / k2 - .5f, 0.f, q.w - 1.f), v = clampv((y + .5f) / k2 - .5f, 0.f, q.h - 1.f); int i = std::min((int)u, std::max(0, q.w - 2)), j = std::min((int)v, std::max(0, q.h - 2)); int i1 = std::min(i + 1, q.w - 1), j1 = std::min(j + 1, q.h - 1); u -= i; v -= j; float d[2]; for (int c = 0; c < 2; c++) d[c] = (q.f[((size_t)j * q.w + i) * 2 + c] * (1 - u) + q.f[((size_t)j * q.w + i1) * 2 + c] * u) * (1 - v) + (q.f[((size_t)j1 * q.w + i) * 2 + c] * (1 - u) + q.f[((size_t)j1 * q.w + i1) * 2 + c] * u) * v; X = x + d[0] * k2; Y = y + d[1] * k2; }, true); if (s.hasSel) mixSel(o, src, selG()); e.px.write({-e.ox, -e.oy, s.w, s.h}, o.d.data()); fxDirty(e); dirtyAll(); }

    // ---- dönüşüm ----
    struct Tr { bool on = false, wasPx = false; int id = 0; Mat M0; Rect b0; } tr;
    std::string trBegin() { LP l = find(s.active); if (!l || l->lock || (l->kind != K_PIXEL && l->kind != K_SMART)) return ""; Rect b = l->bounds(); if (b.empty()) return ""; push("Dönüştür"); Layer& e = ed(l->id); tr = Tr(); tr.on = true; tr.id = e.id; tr.b0 = b; if (e.kind == K_PIXEL) { tr.wasPx = true; e.src = std::make_shared<Smart>(layerImg(e, 0, b, false)); e.setM(matT(b.x, b.y)); e.kind = K_SMART; } tr.M0 = e.M; return trQuad(e); }
    std::string trQuad(const Layer& e) { double q[8]; int w = e.src->lv[0].w, h = e.src->lv[0].h; app(e.M, 0, 0, q[0], q[1]); app(e.M, w, 0, q[2], q[3]); app(e.M, w, h, q[4], q[5]); app(e.M, 0, h, q[6], q[7]); char b[260]; snprintf(b, 260, "%.3f,%.3f,%.3f,%.3f,%.3f,%.3f,%.3f,%.3f", q[0], q[1], q[2], q[3], q[4], q[5], q[6], q[7]); return b; }
    void setQuad(Layer& e, const std::vector<float>& v) { if (v.size() < 8 || !e.src) return; double q[8]; for (int i = 0; i < 8; i++) q[i] = v[i]; Rect a = e.bounds(); e.setM(mul(quadMat(q), matS(1.0 / e.src->lv[0].w, 1.0 / e.src->lv[0].h))); fxDirty(e); int m = fxMargin(e); dirty(a.grow(m)); dirty(e.bounds().grow(m)); }
    void trEnd(bool ok) { if (!tr.on) return; Tr t = tr; tr = Tr(); if (!ok) { undo(); re.clear(); return; } Layer& e = ed(t.id); Mat D = mul(e.M, inv(t.M0)); if (e.hasMask && e.maskLink) warpMask(e, D, docR().grow(64)); if (t.wasPx) rasterize(t.id); fxDirty(ed(t.id)); dirtyAll(); }

    void drop1() { if (!un.empty()) { s = un.back(); un.pop_back(); dirtyAll(); } }
    // ---- sürükleme parçaları ----
    // Taşınan katman, altındakiler ve üstündekiler ayrı görüntüler olarak verilir; arayüz bunları GPU'da
    // birleştirip parmağa gecikmesiz bağlar. Birebir ayrıştırılamayan durumlarda boş döner.
    struct Spr { bool on = false; int id = 0, L = 0, ovL = 0; Rect r, ov; Img img, over, mask; } spr; std::shared_ptr<State> sprS; std::vector<int> sprAbove;
    void order(int parent, std::vector<int>& o) const { for (auto& l : s.L) if (l->parent == parent) { o.push_back(l->id); if (l->kind == K_GROUP) order(l->id, o); } }
    /** hide'daki katmanları gizleyip fn çalıştırır; önbellek ve belge değişmez. */
    template <class F> void withHidden(const std::unordered_set<int>& hide, int bare, F fn) {
        State keep = s; std::unordered_map<int64_t, std::shared_ptr<Buf>> kc[MAXL]; for (int i = 0; i < MAXL; i++) kc[i].swap(cache[i]);
        for (auto& p : s.L) if (hide.count(p->id) || p->id == bare) { p = std::make_shared<Layer>(*p); if (p->id == bare) p->hasMask = false; else p->vis = false; }
        fn(); s = keep; for (int i = 0; i < MAXL; i++) kc[i].swap(cache[i]);
    }
    std::string sprMake(int id, Rect vis) {
        spr = Spr(); LP l = find(id); if (!l || pvw.on || cmpS || l->lock || !l->vis || l->clip || l->blend == B_DISSOLVE) return "err"; if (l->kind == K_ADJ) return "err";
        if (l->kind == K_GROUP) { if (l->blend == B_PASS) for (int i : subtree(id)) if (find(i)->kind == K_ADJ) return "err"; }
        for (LP p = find(l->parent); p; p = find(p->parent)) if (p->clip || p->hasMask || !p->vis || !p->fx.empty() || (p->blend != B_PASS && p->blend != 0)) return "err";
        bool past = false; for (auto& q : s.L) { if (q->parent != l->parent) continue; if (q->id == id) { past = true; continue; } if (past) { if (q->clip) return "err"; break; } }
        auto sub = subtree(id); std::unordered_set<int> me(sub.begin(), sub.end()); std::vector<int> od; order(0, od); std::unordered_set<int> hUnder = me, hMe, hOver = me; bool seen = false, any = false;
        for (int i : od) { LP q = find(i); if (me.count(i)) { seen = true; continue; } if (q->kind == K_GROUP) continue; bool adj = q->kind == K_ADJ && !q->clip; if (!seen) { hMe.insert(i); hOver.insert(i); continue; } if (adj) { if (q->hasMask && q->maskOn && q->vis) return "err"; } else { hUnder.insert(i); hMe.insert(i); if (q->vis && q->op > 0) { any = true; if (q->blend != 0 && !q->clip) return "err"; for (LP g = find(q->parent); g; g = find(g->parent)) if (g->blend != B_PASS && g->blend != 0) return "err"; } } }
        Rect b; for (int i : sub) { LP q = find(i); b = b.uni(q->bounds().grow(fxMargin(*q))); } if (b.empty()) return "err"; vis = vis.inter(docR()); if (vis.empty()) return "err";
        int L = viewL; while (L < MAXL - 1 && (double)(b.w >> L) * (b.h >> L) > 5e6) L++; bool fixedMask = l->hasMask && l->maskOn && !l->maskLink; Rect r = {b.x >> L, b.y >> L, (b.w >> L) + 2, (b.h >> L) + 2};
        int bl = l->blend; float op = l->op; withHidden(hMe, fixedMask ? id : -1, [&] { Layer& e = ed(id); e.blend = e.kind == K_GROUP && bl == B_PASS ? (int)B_PASS : 0; e.op = op; spr.img = flat(L, r); });
        spr.ovL = viewL; spr.ov = {vis.x >> viewL, vis.y >> viewL, (vis.w >> viewL) + 2, (vis.h >> viewL) + 2}; spr.ov = spr.ov.inter({0, 0, lw(s.w, viewL), lw(s.h, viewL)}); while ((double)spr.ov.w * spr.ov.h > 6e6 && spr.ovL < MAXL - 1) { spr.ovL++; spr.ov = Rect{vis.x >> spr.ovL, vis.y >> spr.ovL, (vis.w >> spr.ovL) + 2, (vis.h >> spr.ovL) + 2}.inter({0, 0, lw(s.w, spr.ovL), lw(s.h, spr.ovL)}); }
        if (any) withHidden(hOver, -1, [&] { spr.over = flat(spr.ovL, spr.ov); });
        if (fixedMask) { Layer& e = *l; e.mask.ensure(spr.ovL, {spr.ov.x - (e.mx >> spr.ovL) - 1, spr.ov.y - (e.my >> spr.ovL) - 1, spr.ov.w + 2, spr.ov.h + 2}); std::vector<u8> t((size_t)spr.ov.w * spr.ov.h); readMask(e, spr.ovL, spr.ov, t.data()); spr.mask = Img(spr.ov.w, spr.ov.h); for (size_t i = 0; i < t.size(); i++) { spr.mask.d[i * 4] = spr.mask.d[i * 4 + 1] = spr.mask.d[i * 4 + 2] = 255; spr.mask.d[i * 4 + 3] = t[i]; } }
        spr.on = true; spr.id = id; spr.L = L; spr.r = r; sprAbove.assign(hUnder.begin(), hUnder.end());
        char q[200]; snprintf(q, 200, "%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d", L, r.x, r.y, r.w, r.h, spr.ovL, spr.ov.x, spr.ov.y, spr.ov.w, spr.ov.h, any ? 1 : 0, fixedMask ? 1 : 0, bl == B_PASS ? 0 : bl); return q;
    }
    void sprUnder(u8* out, int w, int h, int stride, const float* m, uint32_t bg) { withHidden(std::unordered_set<int>(sprAbove.begin(), sprAbove.end()), -1, [&] { view(out, w, h, stride, m, bg, 0, 3); }); }

    // ---- eğme ızgarası ----
    /** 4x4 nokta yüzeyin üzerindedir (kübik ara değer). p: 16 nokta, satır satır. */
    static void warpPt(const std::vector<float>& p, float u, float v, float& X, float& Y) { auto B = [](float t, float* w) { float a = t * 3; w[0] = -(a - 1) * (a - 2) * (a - 3) / 6; w[1] = a * (a - 2) * (a - 3) / 2; w[2] = -a * (a - 1) * (a - 3) / 2; w[3] = a * (a - 1) * (a - 2) / 6; }; float a[4], b[4]; B(u, a); B(v, b); X = Y = 0; for (int j = 0; j < 4; j++) for (int i = 0; i < 4; i++) { X += p[(j * 4 + i) * 2] * a[i] * b[j]; Y += p[(j * 4 + i) * 2 + 1] * a[i] * b[j]; } }
    bool warp(int id, const std::vector<float>& p) {
        LP l = find(id); if (!l || l->lock || p.size() < 32 || (l->kind != K_PIXEL && l->kind != K_SMART)) return false; Rect b = l->bounds(); if (b.empty()) return false; push("Eğ"); l = nullptr; Layer& e = ed(id); bool mk = e.hasMask && e.maskLink; Rect g = b.grow(2); Smart S(layerImg(e, 0, g, mk)); const int N = 48; std::vector<float> P((N + 1) * (N + 1) * 2);
        float x0 = 1e9, y0 = 1e9, x1 = -1e9, y1 = -1e9; for (int j = 0; j <= N; j++) for (int i = 0; i <= N; i++) { float u = (g.x + g.w * (float)i / N - b.x) / b.w, v = (g.y + g.h * (float)j / N - b.y) / b.h; float* q = &P[(j * (N + 1) + i) * 2]; warpPt(p, u, v, q[0], q[1]); x0 = std::min(x0, q[0]); x1 = std::max(x1, q[0]); y0 = std::min(y0, q[1]); y1 = std::max(y1, q[1]); }
        Rect r = Rect{(int)floorf(x0), (int)floorf(y0), (int)(x1 - x0) + 2, (int)(y1 - y0) + 2}.inter(docR().grow(std::max(s.w, s.h) / 2)); if (r.empty()) { drop1(); return false; } Img o(r.w, r.h);
        parRows(r.h, [&](int ya, int yb) { for (int j = 0; j < N; j++) for (int i = 0; i < N; i++) { int c[4] = {j * (N + 1) + i, j * (N + 1) + i + 1, (j + 1) * (N + 1) + i + 1, (j + 1) * (N + 1) + i}; float U[4] = {(float)i, i + 1.f, i + 1.f, (float)i}, V[4] = {(float)j, (float)j, j + 1.f, j + 1.f};
            for (int t = 0; t < 2; t++) { int k[3] = {0, t ? 2 : 1, t ? 3 : 2}; float X[3], Y[3]; for (int z = 0; z < 3; z++) { X[z] = P[c[k[z]] * 2] - r.x; Y[z] = P[c[k[z]] * 2 + 1] - r.y; } int a0 = std::max(ya, (int)floorf(std::min(Y[0], std::min(Y[1], Y[2])))), a1 = std::min(yb - 1, (int)ceilf(std::max(Y[0], std::max(Y[1], Y[2])))); if (a0 > a1) continue; int b0 = std::max(0, (int)floorf(std::min(X[0], std::min(X[1], X[2])))), b1 = std::min(r.w - 1, (int)ceilf(std::max(X[0], std::max(X[1], X[2]))));
                float d = (X[1] - X[0]) * (Y[2] - Y[0]) - (X[2] - X[0]) * (Y[1] - Y[0]); if (fabsf(d) < 1e-6f) continue; float cell = (float)g.w * g.h / (N * N) / 2, sc = sqrtf(cell / (fabsf(d) / 2 + 1e-3f)); int ml = clampv((int)floorf(log2f(std::max(1.f, sc)) + .35f), 0, (int)S.lv.size() - 1); const Img& I = S.lv[ml]; float kk = 1.f / (1 << ml);
                for (int y = a0; y <= a1; y++) for (int x = b0; x <= b1; x++) { float px = x + .5f, py = y + .5f, w1 = ((px - X[0]) * (Y[2] - Y[0]) - (X[2] - X[0]) * (py - Y[0])) / d, w2 = ((X[1] - X[0]) * (py - Y[0]) - (px - X[0]) * (Y[1] - Y[0])) / d, w0 = 1 - w1 - w2; if (w0 < -1e-4f || w1 < -1e-4f || w2 < -1e-4f) continue; float u = (U[k[0]] * w0 + U[k[1]] * w1 + U[k[2]] * w2) / N * g.w, v = (V[k[0]] * w0 + V[k[1]] * w1 + V[k[2]] * w2) / N * g.h, f[4]; bilin(I, u * kk - .5f, v * kk - .5f, f); u8* q = o.at(x, y); for (int z = 0; z < 4; z++) q[z] = c8(f[z]); } } } }, 64);
        e.kind = K_PIXEL; e.src = nullptr; e.meta.clear(); e.px.clear(); e.ox = e.oy = 0; e.px.write(r, o.d.data()); if (mk) { e.hasMask = false; e.mask.clear(); } fxDirty(e); dirtyAll(); return true;
    }

    std::string exec(const std::string& line);  // commands.cpp
    bool save(const std::string& path); bool load(const std::string& path);
    int psdSave(const std::string& path); bool psdLoad(const std::string& path, std::string& note);
    std::string json(); Img stash;  // JNI'den gelen görüntü (bir sonraki komut kullanır)
};
}  // namespace pv
