import sys,zlib,struct,glob,os
import numpy as np
from PIL import Image

class R:
    def __init__(s,b): s.b=b; s.p=0
    def u8(s): v=s.b[s.p]; s.p+=1; return v
    def i16(s): v=struct.unpack_from('>h',s.b,s.p)[0]; s.p+=2; return v
    def i32(s): v=struct.unpack_from('>i',s.b,s.p)[0]; s.p+=4; return v
    def i64(s): v=struct.unpack_from('>q',s.b,s.p)[0]; s.p+=8; return v
    def f32(s): s.p+=4
    def f64(s): s.p+=8
    def str(s):
        n=struct.unpack_from('>H',s.b,s.p)[0]; s.p+=2; v=s.b[s.p:s.p+n].decode('utf8','replace'); s.p+=n; return v
    def payload(s,t):
        if t==1: return s.u8()
        if t==2: return s.i16()
        if t==3: return s.i32()
        if t==4: return s.i64()
        if t==5: s.f32(); return 0
        if t==6: s.f64(); return 0
        if t==7:
            n=s.i32(); v=s.b[s.p:s.p+n]; s.p+=n; return v
        if t==8: return s.str()
        if t==9:
            it=s.u8(); n=s.i32(); return [s.payload(it) for _ in range(n)]
        if t==10:
            d={}
            while True:
                tt=s.u8()
                if tt==0: return d
                k=s.str(); d[k]=s.payload(tt)
        if t==11:
            n=s.i32(); v=struct.unpack_from('>%di'%n,s.b,s.p); s.p+=4*n; return v
        if t==12:
            n=s.i32(); v=np.frombuffer(s.b,dtype='>i8',count=n,offset=s.p).astype(np.int64); s.p+=8*n; return v
        raise Exception(t)

def unpack(longs,bits,count):
    per=64//bits
    out=np.empty(count,dtype=np.int64)
    u=longs.astype(np.uint64)
    mask=np.uint64((1<<bits)-1)
    idx=np.arange(count)
    li=idx//per; sh=((idx%per)*bits).astype(np.uint64)
    return ((u[li]>>sh)&mask).astype(np.int64)

COL={'grass_block':(110,160,70),'short_grass':(110,160,70),'dirt':(120,85,55),'sand':(224,214,160),'red_sand':(190,100,50),'gravel':(130,130,130),
'stone':(125,125,125),'snow_block':(245,245,250),'snow':(245,245,250),'water':(50,90,200),'terracotta':(160,100,70),'podzol':(90,70,40),'coarse_dirt':(110,80,50),
'dirt_path':(150,125,70),'ice':(160,190,240),'sandstone':(210,200,150),'mud':(70,60,60),'moss_block':(80,120,50)}
def color(n):
    if n in COL: return COL[n]
    if 'leaves' in n: return (50,110,40)
    if 'log' in n or 'planks' in n or 'wood' in n: return (110,80,50)
    return (160,160,160)

def main(regdir,x0,z0,size,out):
    img=np.zeros((size,size,3),dtype=np.uint8); hmap=np.zeros((size,size),dtype=np.float32); wmap=np.zeros((size,size),dtype=np.float32)
    for f in glob.glob(regdir+'/r.*.mca'):
        _,rx,rz,_=os.path.basename(f).split('.'); rx=int(rx); rz=int(rz)
        d=open(f,'rb').read()
        for i in range(1024):
            off=int.from_bytes(d[i*4:i*4+3],'big')
            if off==0: continue
            o=off*4096; ln=struct.unpack('>I',d[o:o+4])[0]
            raw=zlib.decompress(d[o+5:o+4+ln])
            r=R(raw); r.u8(); r.str(); nbt=r.payload(10)
            cx=rx*32+i%32; cz=rz*32+i//32
            bx=cx*16-x0; bz=cz*16-z0
            if bx<0 or bz<0 or bx+16>size or bz+16>size: continue
            hm=nbt.get('Heightmaps',{})
            miny=nbt['yPos']*16
            secs={s['Y']:s for s in nbt['sections']}
            maxsec=max(secs)
            totalh=(maxsec+1-nbt['yPos'])*16
            bits=9
            ws=unpack(hm['WORLD_SURFACE'],bits,256).reshape(16,16)
            of=unpack(hm['OCEAN_FLOOR'],bits,256).reshape(16,16)
            decoded={}
            for lz in range(16):
                for lx in range(16):
                    ytop=int(ws[lz,lx])+miny-1
                    sy=ytop>>4
                    s=secs.get(sy)
                    name='air'
                    if s and 'block_states' in s:
                        bs=s['block_states']; pal=[((p if isinstance(p,str) else (p.get('id') or p.get('Name') or p.get('') or 'minecraft:air'))).split(':')[1] for p in bs['palette']]
                        if len(pal)==1: name=pal[0]
                        else:
                            if sy not in decoded:
                                b=max(4,(len(pal)-1).bit_length()); decoded[sy]=unpack(bs['data'],b,4096)
                            name=pal[decoded[sy][((ytop&15)<<8)|(lz<<4)|lx]]
                    c=color(name)
                    img[bz+lz,bx+lx]=c
                    hmap[bz+lz,bx+lx]=of[lz,lx]+miny
                    wmap[bz+lz,bx+lx]=ws[lz,lx]+miny
    # Hangschattierung aus Gelaendehoehe
    h=hmap
    dx=np.zeros_like(h); dx[:,1:-1]=(h[:,2:]-h[:,:-2])
    shade=np.clip(1.0+0.06*dx,0.6,1.4)[...,None]
    res=np.clip(img*shade,0,255).astype(np.uint8)
    Image.fromarray(res).save(out)
    np.save(out+'.h.npy',hmap)
    print("ok",out)
if __name__=='__main__':
    main(sys.argv[1],int(sys.argv[2]),int(sys.argv[3]),int(sys.argv[4]),sys.argv[5])
