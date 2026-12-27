"""Emülatörde PicView'ı gezer, ekran görüntüsü ve sorun listesi üretir. Kullanım: run.py çıktı"""
import subprocess, sys, time, re, os, html
out = sys.argv[1]; os.makedirs(out, exist_ok=True); PKG = 'com.mhmmtbg.picview'; fails = []; n = [0]
def sh(c, t=60):
    try: return subprocess.run(['adb', 'shell', c], capture_output=True, text=True, timeout=t).stdout
    except subprocess.TimeoutExpired: return ''
def shot(name):
    n[0] += 1; d = subprocess.run(['adb', 'exec-out', 'screencap', '-p'], capture_output=True, timeout=60).stdout; p = f'{out}/{n[0]:02d}_{name}.png'; open(p, 'wb').write(d)
    try:
        import cv2; i = cv2.imread(p); cv2.imwrite(p[:-3] + 'jpg', cv2.resize(i, None, fx=.5, fy=.5, interpolation=cv2.INTER_AREA), [1, 85]); os.remove(p)
    except Exception as e: print(e)
def nodes():
    for _ in range(3):
        sh('uiautomator dump /sdcard/u.xml', 40); x = sh('cat /sdcard/u.xml'); r = []
        for m in re.finditer(r'<node [^>]*>', x):
            a = dict(re.findall(r'([\w-]+)="([^"]*)"', m.group())); r.append((html.unescape(a.get('text', '')), html.unescape(a.get('content-desc', '')), list(map(int, re.findall(r'\d+', a.get('bounds', '0'))))))
        if r: return r
        time.sleep(1)
    return []
def find(t, exact=True):
    for tx, cd, b in nodes():
        if len(b) == 4 and (t == tx or t == cd or (not exact and (t in tx or t in cd))): return (b[0] + b[2]) // 2, (b[1] + b[3]) // 2
def tap(t, w=1.2, scroll=None, exact=True):
    p = find(t, exact)
    if not p and scroll:
        for d in (1, 1, 1, 1, 1, -1, -1, -1, -1, -1, -1):
            sh(f'input swipe {800 if d > 0 else 250} {scroll} {250 if d > 0 else 800} {scroll} 250'); time.sleep(.5); p = find(t, exact)
            if p: break
    if not p: fails.append('bulunamadı: ' + t); print('MISSING', t); shot('YOK_' + re.sub(r'\W+', '_', t)[:20]); return False
    sh(f'input tap {p[0]} {p[1]}'); time.sleep(w); return True
def sw(a, b, c, d, ms=500, w=1): sh(f'input swipe {a} {b} {c} {d} {ms}'); time.sleep(w)
def rail(t, w=1.2): return tap(t, w, RY)
def mid(a, b, c, d, name):
    q = subprocess.Popen(['adb', 'shell', f'input swipe {a} {b} {c} {d} 6000']); time.sleep(3.2); shot(name); q.wait(); time.sleep(1.5); shot(name + '_son')
def alive(why):
    if not sh(f'pidof {PKG}').strip(): fails.append('ÇÖKTÜ: ' + why); print('CRASH', why); sh(f'am start -n {PKG}/.MainActivity'); time.sleep(4)
def canvas():
    for tx, cd, b in nodes():
        if cd == 'Tuval': return b
    return [0, 200, 1080, 1800]
sh('settings put global window_animation_scale 0'); sh('settings put secure immersive_mode_confirmations confirmed'); sh('cmd uimode night yes'); sh('mkdir -p /sdcard/Pictures')
for f in ('foto.jpg', 'kahve.jpg'): subprocess.run(['adb', 'push', f, '/sdcard/Pictures/'])
sh('content call --uri content://media --method scan_volume --arg external_primary'); time.sleep(4)
ids = re.findall(r'_id=(\d+), _display_name=(\S+)', sh('content query --uri content://media/external/images/media --projection _id:_display_name')); print(ids); idm = {b.rstrip(','): a for a, b in ids}
H = int(sh('wm size').split('x')[-1]); sh('logcat -c'); sh(f'am start -n {PKG}/.MainActivity'); time.sleep(6); shot('ana')
def openf(f): sh(f"am start -n {PKG}/.MainActivity -a android.intent.action.VIEW -d content://media/external/images/media/{idm.get(f, '1')} -t image/jpeg --grant-read-uri-permission"); time.sleep(7)
openf('foto.jpg'); shot('editor'); alive('foto aç'); b = canvas(); cx, cy = (b[0] + b[2]) // 2, (b[1] + b[3]) // 2
p = find('Taşı'); RY = p[1] if p else H - 150
rail('Fırça'); b = canvas(); cy = (b[1] + b[3]) // 2; sw(250, cy - 200, 800, cy + 150, 700); shot('firca'); alive('fırça'); tap('Fırça ayrıntıları'); shot('firca_ayrinti'); tap('Daha az')
tap('Geri al'); tap('Yinele'); tap('Geri al')
rail('Rötuş'); sw(cx + 200, cy - 220, cx + 200, cy - 60, 600, 4); shot('nesne_sil'); alive('nesne sil'); tap('Geri al')
rail('Seç'); sw(cx - 150, cy + 200, cx + 100, cy + 300, 700, 3); shot('hizli_secim'); alive('seçim'); tap('Kenar...', 1.2, None); shot('secim_kenar'); tap('Uygula')
tap('Maskeye çevir', 2, find('Seçimi kaldır')[1] if find('Seçimi kaldır') else None); shot('maske'); tap('Geri al'); 
rail('Ayar'); shot('ayar_listesi'); tap('Eğriler', 2); shot('egriler'); q = canvas(); sw(540, q[3] + 420, 560, q[3] + 320, 500); shot('egri_suruk'); alive('eğri'); tap('Uygula', 2)
rail('Ayar'); tap('HSL (8 renk)', 2); p = find('Ton kaydırıcısı'); 
if p: sw(p[0], p[1], p[0] + 200, p[1], 400)
shot('hsl'); tap('Uygula', 2)
tap('Katmanlar', 2); shot('katmanlar'); alive('katmanlar'); tap('Yeni katman'); tap('Maske ekle', 2); shot('maske_kipi'); tap('Uygula'); 
if find('Maskeyi bitir'): tap('Maskeyi bitir')
rail('Görünüm', 5); shot('gorunumler'); tap('Teal turuncu', 2.5); shot('teal'); alive('görünüm'); tap('Uygula'); tap('Geri al')
rail('Yazı', 2.5); shot('yazi'); tap('Biçim'); shot('yazi_bicim'); tap('Katman stili', 2); tap('Kontur', 1); 
p = [z for z in nodes() if z[0] == 'Kontur']; 
if p: b2 = p[-1][2]; sh(f'input tap {b2[0] + 40} {(b2[1] + b2[3]) // 2}'); time.sleep(1.5)
shot('stil'); alive('stil'); tap('Uygula', 1.5); shot('katmanlar_yazi'); tap('Uygula')
rail('Dönüştür', 2); shot('donustur'); b = canvas(); sw(cx, (b[1] + b[3]) // 2, cx + 120, (b[1] + b[3]) // 2 - 200, 600); shot('donustur_tasi'); tap('Uygula', 2); alive('dönüştür')
rail('Taşı', 1.5); b = canvas(); p0 = (b[1] + b[3]) // 2; mid(cx, p0, cx - 300, p0 + 330, 'tasirken'); alive('taşı'); tap('Geri al', 2); shot('tasi_geri')
rail('Dönüştür', 2); b = canvas(); mid(cx + 120, (b[1] + b[3]) // 2 - 200, cx - 150, (b[1] + b[3]) // 2 + 250, 'donusturken'); tap('Eğ (ızgara)', 3); shot('egme_izgara'); tap('Bayrak', 1.5); shot('egme_bayrak'); tap('Uygula', 3); shot('egme_bitti'); alive('eğme'); tap('Geri al', 2)
rail('Seç'); tap('Kalem', 1.5, find('Hızlı seçim')[1] if find('Hızlı seçim') else None); b = canvas(); yy = (b[1] + b[3]) // 2; sh(f'input tap {cx - 200} {yy + 150}'); time.sleep(.5); sw(cx, yy - 200, cx + 150, yy - 200, 400); sh(f'input tap {cx + 250} {yy + 150}'); time.sleep(.5); sh(f'input tap {cx - 200} {yy + 150}'); time.sleep(1); shot('kalem'); tap('Seçime çevir', 2); shot('kalem_secim'); alive('kalem'); tap('Seçimi kaldır', 1.5)
rail('Çıkartma', 2); shot('cikartma'); tap('Şekiller', 1.5); shot('sekiller'); tap('Yıldız', 2.5); shot('sekil'); alive('şekil'); tap('Uygula'); 
rail('Kırp', 1.5); tap('4:5'); shot('kirp'); tap('Uygula', 3); shot('kirpildi'); alive('kırp')
tap('Katmanlar', 1.5); p = find('foto'); 
if p: sh(f'input tap {p[0]} {p[1]}'); time.sleep(1.5)
tap('Uygula')
rail('Filtre'); shot('filtreler'); tap('Bulanık', 1, 0 or None); tap('Lens (bokeh)', 3); shot('bokeh_onizleme'); tap('Uygula', 5); shot('bokeh'); alive('filtre'); tap('Uygula'); tap('Geri al', 2)
rail('Sıvılaştır', 2.5); b = canvas(); sw(cx - 100, (b[1] + b[3]) // 2, cx + 150, (b[1] + b[3]) // 2, 800); shot('sivilastir'); alive('sıvılaştır'); tap('Uygula', 3)
rail('Doldur', 1.5); tap('Degrade'); shot('degrade'); tap('Özgünle karşılaştır (basılı tut)')
rail('Akıllı', 1.5); shot('akilli'); tap('Konuyu seç', 14); shot('konu'); alive('konu')
tap('Dışa aktar', 1.5); shot('disa_aktar'); tap('Kaydet', 7); shot('disa_aktar_bitti'); alive('dışa aktar'); tap('PSD (katmanlı)', 1); tap('Kaydet', 7); shot('psd_bitti'); alive('psd'); tap('Vazgeç')
tap('Menü', 1.5); shot('menu'); tap('Geçmiş', 1.5); shot('gecmis'); tap('Uygula')
print(sh('ls -la /sdcard/Pictures/PicView /sdcard/Download/PicView'))
tap('Kaydet ve çık', 6); shot('ana_dolu'); alive('çıkış')
p = find('foto'); 
if p: sh(f'input tap {p[0]} {p[1] - 150}'); time.sleep(6); shot('yeniden_acildi'); alive('taslak aç'); tap('Kaydet ve çık', 5)
tap('Boş tuval', 1.5); shot('bos_tuval'); tap('Oluştur', 4); shot('tuval'); tap('Kaydet ve çık', 4); tap('Ayarlar', 1.5); shot('ayarlar'); tap('Açık tema', 1); tap('Geri', 1); shot('acik_ana'); openf('kahve.jpg'); shot('acik_editor')
log = sh('logcat -d -v brief', 60); err = [l for l in log.splitlines() if 'AndroidRuntime' in l or 'libpicview' in l or 'F DEBUG' in l or 'F/DEBUG' in l or 'F/libc' in l][:120]
open(f'{out}/sonuc.txt', 'w').write('SORUNLAR:\n' + '\n'.join(fails) + '\n\nGÜNLÜK:\n' + '\n'.join(err)); print('\n'.join(fails))
sh('settings put system accelerometer_rotation 0'); sh('settings put system user_rotation 1'); time.sleep(4); tap('Katmanlar', 2); shot('yatay'); alive('yatay'); sh('settings put system user_rotation 0'); time.sleep(3)
if find('Uygula'): tap('Uygula')
log = sh('logcat -d -v brief', 60); open(f'{out}/yatay.txt', 'w').write('\n'.join(fails) + '\n' + '\n'.join(l for l in log.splitlines() if 'AndroidRuntime' in l or 'DEBUG' in l or 'lowmemory' in l.lower())[:9000])
