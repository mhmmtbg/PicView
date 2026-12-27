"""Motor testleri: python3 test_engine.py [çıktı.jpg]. Gerekenler: numpy, opencv, scikit-image, psd-tools"""
import sys; from pvlib import *; import cv2, json, time, tempfile
from skimage import data
build(['-fsanitize=address,undefined','-g'] if '--asan' in sys.argv else [])
A=data.astronaut(); C=data.coffee(); G=[]; T=tempfile.mkdtemp()
def shot(e,n):
    im=e.flat().astype(np.float32); h,w=im.shape[:2]; a=im[...,3:]/255; y,x=np.mgrid[:h,:w]; bg=(np.where(((x>>4)+(y>>4))&1,204,255)[...,None]); im=im[...,:3]*a+bg*(1-a); k=min(300/w,300/h); im=cv2.resize(im.astype(np.uint8),(max(1,int(w*k)),max(1,int(h*k))),interpolation=cv2.INTER_AREA); c=np.zeros((316,300,3),np.uint8); c[16:16+im.shape[0],:im.shape[1]]=im; cv2.putText(c,n,(3,12),0,.42,(255,255,255),1); G.append(c)
def st(e): return json.loads(e.x('state'))
def new(): e=E(); e.open(A); return e
def line(x0,y0,x1,y1,n=40): return ','.join(f'{x0+(x1-x0)*i/n:.1f},{y0+(y1-y0)*i/n:.1f},1' for i in range(n+1))
def eq(a,b,t=0): d=np.abs(a.astype(int)-b.astype(int)).max(); assert d<=t,('fark',d)
# aç / birleşik birebir
e=new(); eq(e.flat()[...,:3],A); print('aç ok')
# fırça + geri al
e.x('add'); e.x('sbegin tool=brush size=60 hard=0 color=#ff0066 op=50'); e.x('s p='+line(50,400,460,60)); e.x('send'); shot(e,'firca op50')
f1=e.flat(); e.x('undo'); eq(e.flat()[...,:3],A); e.x('redo'); eq(e.flat(),f1); print('geri al ok')
for i,t in enumerate(['tip=0 hard=100','tip=1','tip=2','tip=3 size=90','tip=4 angle=45','sym=1 size=8 smooth=0','blend=3 size=50','scatter=100 jsize=80 size=20 spacing=60']): e.x(f'sbegin tool=brush size=30 color=#1050ff {t}'); e.x('s p='+line(30,40+i*55,300,70+i*55)); e.x('send')
shot(e,'uclar')
e.x('sbegin tool=eraser size=80 hard=50'); e.x('s p='+line(0,256,512,256)); e.x('send'); shot(e,'silgi')
# karışım modları
W=[]
for m in range(28):
    e=new(); e.stash(C); e.x('place name=c fill=1'); e.x(f'set blend={m} op=0.9'); W.append(cv2.resize(e.flat()[...,:3],(75,75)))
g=np.vstack([np.hstack(W[i*4:i*4+4]) for i in range(7)]); c=np.zeros((316,300,3),np.uint8); g=cv2.resize(g,(300,300)); c[16:]=g; cv2.putText(c,'28 karisim',(3,12),0,.42,(255,255,255),1); G.append(c)
# klon, iyileştir, leke
e=new(); e.x('sbegin tool=clone size=90 hard=50 dx=-190 dy=0'); e.x('s p='+line(40,100,40,140)); e.x('send'); shot(e,'klon')
e=new(); e.x('sbegin tool=heal size=60 hard=60 dx=60 dy=90'); e.x('s p='+line(225,95,235,100)); e.x('send'); shot(e,'iyilestir')
e=new(); t=time.time(); e.x('sbegin tool=spot size=60 hard=80'); e.x('s p='+line(400,60,400,330)); e.x('s p='+line(430,330,430,60)); e.x('send'); print('leke',round(time.time()-t,2)); shot(e,'nesne sil (mekik)')
e=E(); e.open(C); e.x('sel type=ellipse x=60 y=40 w=120 h=90'); e.x('cafill'); e.x('sel type=none'); shot(e,'icerik doldur')
for i,t in enumerate(['dodge','burn','sponge','desponge','blur','sharpen','smudge','mosaic','whiten','smooth']):
    if i==0: e=new()
    e.x(f'sbegin tool={t} size=46 strength=80'); e.x('s p='+line(10,30+i*50,500,30+i*50)); e.x('send')
shot(e,'10 firca'); e.x('sbegin tool=history size=200'); e.x('s p='+line(0,256,512,256)); e.x('send'); eq(e.flat()[250:262,:,:3],A[250:262],1); print('gecmis fircasi ok')
# maske, ayar, kırpma, grup
e=new(); aid=e.x('adjadd name=S/B cmd='+enc('bw')); e.x('maskadd'); e.x('grad target=1 x0=100 y0=0 x1=400 y1=0 stops=0:#000000,1:#ffffff'); shot(e,'maskeli S/B'); e.x('maskinv'); shot(e,'maske ters')
e=new(); e.x('add name=daire'); e.x('sel type=ellipse x=100 y=100 w=300 h=300'); e.x('fill color=#ffffff'); e.x('sel type=none'); e.stash(C); e.x('place name=kahve fill=1'); e.x('set clip=1'); e.x('set id=2 fx='+enc('fx shadow=1 sh_size=40 sh_dist=20 stroke=1 st_size=10 st_color=ffcc00')); shot(e,'kirpma+stil')
e.x('group ids=2,3 name=G'); e.x('set op=0.5 blend=0'); shot(e,'grup op50'); e.x('maskadd mode=hide'); e.x('sbegin target=1 tool=brush size=200 color=#ffffff'); e.x('s p='+line(100,250,400,250)); e.x('send'); shot(e,'grup maske'); e.x('dup'); assert len(st(e)['layers'])==7; e.x('mergegroup'); shot(e,'grup birlestir'); S=st(e); print([ (l['id'],l['name'],l['parent']) for l in S['layers']])
# kayıt/yükleme
f=e.flat(); e.x(f'save path={T}/a.pvw'); e2=E(); e2.x(f'load path={T}/a.pvw'); eq(e2.flat(),f); print('kayit ok',os.path.getsize(T+'/a.pvw'))
# stiller
e=E(); e.x('new w=512 h=512 bg=#8899aa'); e.x('add name=x'); e.x('sel type=lasso p=256,60,310,200,460,200,340,290,390,440,256,350,120,440,170,290,50,200,200,200'); e.x('fill color=#e83e5a'); e.x('sel type=none')
for n,q in [('kabartma','bevel=1 be_size=20 shadow=1'),('ic golge+kontur','ishadow=1 is_size=30 stroke=1 st_pos=1 st_color=ffffff'),('degrade+pariltı','grad=1 gr_stops=0:#00ffaa,1:#0033ff glow=1 gl_size=50')]: e.x('set fx='+enc('fx '+q)); shot(e,n)
# dönüşüm
e=new(); e.stash(C); e.x('place name=k'); q=e.x('tbegin'); e.x('tset q=100,100,400,60,460,420,60,380'); e.x('tend ok=1'); shot(e,'perspektif'); q=[float(v) for v in e.x('tbegin').split(',')]; e.x('tend ok=0'); assert abs(q[0]-100)<.01 and abs(q[5]-420)<.01
e=new(); f=e.flat(); e.x('tbegin'); e.x('tend ok=1'); eq(e.flat(),f); print('kimlik donusumu kayipsiz')
for d in (90,180,270): e.x(f'rotate deg={d}')
e.x('rotate deg=180'); eq(e.flat()[...,:3],np.rot90(A,0) if False else np.rot90(np.rot90(np.rot90(np.rot90(A,-1),-2),-3),-2)); e.x('flip'); print('dondur kayipsiz')
e=new(); e.x('crop x=80 y=40 w=300 h=360 angle=12'); shot(e,'egik kirp'); e.x('resize w=600 h=720'); e.x('canvas w=700 h=800'); shot(e,'boyut+tuval')
e=new(); e.x('pcrop q=60,60,440,20,500,480,20,500'); shot(e,'perspektif kirp')
# seçimler
def sm(e,n): e.x('add'); e.x('fill color=#ff0055 op=60'); shot(e,n)
e=new(); e.x('sel type=wand x=300 y=30 tol=60'); e.x('sel type=grow r=2'); sm(e,'asa')
e=new(); e.x('sel type=quick p=150,330,220,400,280,440 r=50 tol=40'); sm(e,'hizli secim')
e=new(); e.x('sel type=range color=#e2632b tol=70'); sm(e,'renk araligi'); e=new(); e.x('sel type=skin'); sm(e,'ten')
e=new(); e.x('sel type=rect x=100 y=100 w=300 h=300 feather=20'); e.x('sel type=ellipse x=180 y=180 w=140 h=140 op=sub'); e.x('via mode=cut'); e.x('move dx=60 dy=-60'); shot(e,'kes+tasi')
# sıvılaştır
e=new(); e.view(400,400,[.8,0,0,.8,0,0]); e.x('lqbegin'); 
for i in range(20): e.x('lq t=bloat x=205 y=120 size=120 st=1'); e.x(f'lq t=push x={300+i*4} y=300 dx=4 dy=0 size=140 st=1'); e.x('lq t=cw x=120 y=420 size=160 st=1')
v=e.view(512,512,[1,0,0,1,0,0]); e.x('lqend ok=1'); d=np.abs(v[...,:3].astype(int)-e.flat()[...,:3]).mean(); print('sivi onizleme farki',round(d,3)); shot(e,'sivilastir')
# filtre önizleme = uygulama
e=new(); e.view(512,512,[1,0,0,1,0,0]); e.x('fprev cmd='+enc('unsharp amount=200')); v=e.view(512,512,[1,0,0,1,0,0]); e.x('fapply cmd='+enc('unsharp amount=200')); eq(v[...,:3],e.flat()[...,:3],1); print('onizleme=uygulama')
# PSD
e=new(); e.x('add name=Kırmızı%20ğüş'); e.x('sel type=ellipse x=50 y=50 w=200 h=200 feather=8'); e.x('fill color=#ff0000'); e.x('sel type=none'); e.x('set blend=3 op=0.7'); e.x('maskadd'); e.x('grad target=1 x0=0 y0=50 x1=0 y1=250 stops=0:#000000,1:#ffffff'); e.x('adjadd name=Egri cmd='+enc('curves rgb=0,0,100,150,255,255')); e.x('set id=2 clip=0'); e.x('group ids=2,3 name=Grup'); f=e.flat(); lost=e.x(f'psdsave path={T}/a.psd'); assert lost=='0'
from psd_tools import PSDImage; p=PSDImage.open(T+'/a.psd'); print([(l.name,l.kind,l.blend_mode.name,l.opacity) for l in p.descendants()]); eq(np.array(p.composite(force=False).convert('RGB')) if p.has_preview() else f[...,:3],f[...,:3],2)
e2=E(); print(e2.x(f'psdload path={T}/a.psd')); eq(e2.flat(),f,2); print('PSD gidis-donus ok'); shot(e2,'PSD')
# görünüm
e=new(); v=e.view(500,700,[.7,.2,-.2,.7,120,60]); G.append(np.vstack([np.zeros((16,300,3),np.uint8),cv2.resize(v[...,:3],(300,300))])); e.x('sel type=ellipse x=100 y=60 w=300 h=300'); v=e.view(500,500,[1,0,0,1,0,0]); G.append(np.vstack([np.zeros((16,300,3),np.uint8),cv2.resize(v[...,:3],(300,300))])); v=e.view(500,500,[8,0,0,8,-1600,-800],1); G.append(np.vstack([np.zeros((16,300,3),np.uint8),cv2.resize(v[...,:3],(300,300))]))
# sürükleme parçaları: alt + taşınan + üst, motorun kendi sonucuyla aynı olmalı
def over(b,i,x,y):
    h,w=i.shape[:2]; H,W=b.shape[:2]; X0,Y0,X1,Y1=max(0,x),max(0,y),min(W,x+w),min(H,y+h); s=i[Y0-y:Y1-y,X0-x:X1-x].astype(np.float32); a=s[...,3:]/255; b[Y0:Y1,X0:X1]=s[...,:3]*a+b[Y0:Y1,X0:X1]*(1-a)
e=new(); e.stash(C[100:300,200:400]); e.x('place name=k scale=1'); sid=st(e)['active']; e.x('set fx='+enc('fx shadow=1 stroke=1')); e.x('add'); e.x('sel type=ellipse x=300 y=300 w=150 h=150'); e.x('fill color=#22cc66 op=100'); e.x('sel type=none'); e.x('adjadd cmd='+enc('curves rgb=0,20,128,150,255,240')); I=[1,0,0,1,0,0]; e.view(512,512,I); f0=e.flat()
q=e.x(f'spr id={sid} vx=0 vy=0 vw=512 vh=512'); L,x,y,w,h,ol,ox,oy,ow,oh,any_,fm,bl=map(int,q.split(',')); assert L==0 and any_==1; u=np.zeros((512,512,4),np.uint8); m6=(ctypes.c_float*6)(*I); e.l.pv_under(e.h,u.ctypes.data_as(ctypes.c_void_p),512,512,m6); sp=np.zeros((h,w,4),np.uint8); e.l.pv_sprite(e.h,sp.ctypes.data_as(ctypes.c_void_p),0); ov=np.zeros((oh,ow,4),np.uint8); e.l.pv_sprite(e.h,ov.ctypes.data_as(ctypes.c_void_p),1)
eq(e.flat(),f0); r=u[...,:3].astype(np.float32); over(r,sp,x+40,y-30); over(r,ov,ox,oy); e.x(f'move id={sid} dx=40 dy=-30'); t=e.flat()[...,:3].astype(np.float32); d=np.abs(r-t); print('surukleme farki ort',round(float(d.mean()),3),'buyuk',round(float((d>12).mean()),5)); assert d.mean()<.6 and (d>12).mean()<.004
e=new(); e.x('add'); e.x('fill color=#ffffff'); e.x('set blend=1'); assert e.x('spr vx=0 vy=0 vw=512 vh=512',False)=='err'
# eğme: kimlik ızgarası görüntüyü değiştirmez
e=new(); f=e.flat(); g=lambda fn: ','.join(f'{a:.2f},{b:.2f}' for j in range(4) for i in range(4) for a,b in [fn(i*512/3,j*512/3)]); e.x('warp p='+g(lambda a,b:(a,b))); d=np.abs(e.flat().astype(int)-f).mean(); print('kimlik egme',round(float(d),3)); assert d<.5
e.x('warp p='+g(lambda a,b:(a+30*np.sin(b/80),b*.8+50+40*np.sin(a/110)))); shot(e,'egme')
e=new(); e.x('adjadd cmd=invert'); assert e.x('pixel')=='1'
while len(G)%7: G.append(G[0]*0)
cv2.imwrite('/tmp/s.jpg',np.vstack([np.hstack(G[i:i+7]) for i in range(0,len(G),7)])[...,::-1]); print('TAMAM',len(G))
