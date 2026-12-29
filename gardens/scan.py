import io,nbtlib,zlib,numpy as np
from pathlib import Path
names=['air'];a=np.zeros((352,448,148),np.uint16)
for i in [-1,0]:
 for j in [-1,0]:
  r=Path(f'r.{i}.{j}.mca').read_bytes()
  for x in range(32):
   for z in range(32):
    X=i*512+x*16+176;Z=j*512+z*16+224
    if not(0<=X<352 and 0<=Z<448):continue
    off=int.from_bytes(r[(x+32*z)*4:][:3],'big')*4096
    c=nbtlib.File.parse(io.BytesIO(zlib.decompress(r[off+5:off+4+int.from_bytes(r[off:off+4],'big')])))
    for s in c['sections']:
     y=int(s['Y'])*16
     if not 48<=y<144:continue
     b=s['block_states'];pal=[]
     for m in b['palette']:
      n=str(m.get('id',m.get('')) if isinstance(m,dict) else m)[10:]
      if n not in names:names.append(n)
      pal.append(names.index(n))
     if len(pal)==1:d=pal[0]
     else:
      bits=max(4,(len(pal)-1).bit_length());k=64//bits
      data=np.array(b['data'],dtype=np.int64)
      ix=np.arange(4096);d=np.array(pal)[(data[ix//k]>>((ix%k)*bits))&((1<<bits)-1)].reshape(16,16,16).T
     a[X:X+16,Z:Z+16,y:y+16]=d
np.savez('city',a=a,names=names)
