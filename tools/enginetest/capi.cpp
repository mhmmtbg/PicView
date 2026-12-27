// Masaüstünde motoru Python'dan sınamak için ince C arayüzü.
#include "engine.hpp"
using namespace pv;
extern "C" {
void* pv_new() { return new Engine(); }
void pv_free(void* e) { delete (Engine*)e; }
const char* pv_exec(void* e, const char* c) { static std::string r; r = ((Engine*)e)->exec(c); return r.c_str(); }
void pv_stash(void* e, const u8* p, int w, int h) { Img i(w, h); memcpy(i.d.data(), p, i.d.size()); ((Engine*)e)->stash = std::move(i); }
void pv_size(void* e, int* wh) { wh[0] = ((Engine*)e)->s.w; wh[1] = ((Engine*)e)->s.h; }
void pv_flat(void* e, u8* o) { Img i = ((Engine*)e)->flat(); memcpy(o, i.d.data(), i.d.size()); }
void pv_under(void* e, u8* o, int w, int h, const float* m) { ((Engine*)e)->sprUnder(o, w, h, w * 4, m, 0x202020); }
void pv_sprite(void* e, u8* o, int k) { auto& s = ((Engine*)e)->spr; const Img& i = k == 0 ? s.img : k == 1 ? s.over : s.mask; memcpy(o, i.d.data(), i.d.size()); }
void pv_view(void* e, u8* o, int w, int h, const float* m, int ov) { ((Engine*)e)->view(o, w, h, w * 4, m, 0x202020, 0, ov); }
}
