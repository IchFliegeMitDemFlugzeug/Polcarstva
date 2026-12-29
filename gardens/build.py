"""Generate compact planting groups from the vanilla block survey (city.npz)."""
import numpy as np, random, math, gzip,struct,collections
from scipy import ndimage as nd
from pathlib import Path
o=np.load('city.npz');a=o['a'];names=list(map(str,o['names']));idx=names.index
X,Z=np.indices(a.shape[:2]);X-=176;Z-=224
dist=np.maximum(np.maximum(-X-96,X-95),abs(Z)-150)
mask=lambda *ns:np.isin(a,[idx(n) for n in ns if n in names])
logs=mask('oak_log','spruce_log','birch_log');leaves=mask('oak_leaves','spruce_leaves','birch_leaves')
rng=random.Random(437); pick=rng.choice
groups=[];used={};stats=collections.Counter()
def old(x,y,z):return names[a[x+176,z+224,y]]
def free(x,y,z):return (x,y,z) not in used and old(x,y,z)=='air'
def points(m):
 p=list(zip(X[m].tolist(),Z[m].tolist()));rng.shuffle(p);return p
def add(label,g):
 if not g or any(not free(*p) for p in g):return False
 used.update(g);groups.append(g);stats[label]+=1;return True
def leaf(name):return name+'_leaves[persistent=true]'
def crown(x,y,z,r,kind):
 g={}
 for dx in range(-r,r+1):
  for dz in range(-r,r+1):
   for dy in range(-2,3):
    p=x+dx,y+dy,z+dz
    if (dx*dx+dz*dz)/(r+.25)**2+(dy/2.35)**2<rng.uniform(.8,1.15) and free(*p):
     g[p]=leaf(kind)
 return g
# Reconnect three orphaned oak crowns at the original western cut.
for x,z,base,tip in [(-113,-115,69,72),(-113,-125,69,75),(-114,-39,70,79)]:
 assert old(x,tip,z)=='oak_log' and old(x,base-1,z)=='grass_block'
 g={(x,y,z):'oak_log' for y in range(base,tip)}
 g.update(crown(x,tip+2,z,3,'oak'))
 assert add('trunk_repair',g)
# Repair sparse or sheared canopies around rooted trunks, preserving every existing log.
soil=mask('grass_block','dirt','coarse_dirt','rooted_dirt')
roots=logs & np.roll(soil,1,axis=2)
for x,z in points(roots.any(2)&(dist>=9)&(dist<=26)):
 i,j=x+176,z+224;bottom=np.where(roots[i,j])[0][0];top=bottom
 while logs[i,j,top+1]:top+=1
 if top-bottom<3:continue
 kind=old(x,top,z).split('_')[0]
 k=leaves[i-3:i+4,j-3:j+4,top-2:top+3]
 if k.sum()<68 or min(k[:2].sum(),k[-2:].sum(),k[:,:2].sum(),k[:,-2:].sum())<7:
  g=crown(x,top-1,z,3,kind)
  if kind=='spruce':
   g={}
   for h in range(top+1,bottom+2,-1):
    r=min(3,1+(top+1-h)//3)
    if (top-h)%3==1:r=max(1,r-1)
    for dx in range(-r,r+1):
     for dz in range(-r,r+1):
      if dx*dx+dz*dz<=r*r+.65 and free(x+dx,h,z+dz):g[x+dx,h,z+dz]=leaf(kind)
  add('repair',g)
# Avoid structures, thresholds, NPC origins and ceremonial sight lines.
grass=(a[:,:,68]==idx('grass_block'))&(a[:,:,69:]==0).all(2)
road=np.isin(a[:,:,68],[idx(n) for n in ['stone_bricks','smooth_stone_slab','cobblestone','gravel','dirt_path','coarse_dirt']])
clearance=nd.distance_transform_edt(grass)
nearroad=nd.distance_transform_edt(~road)
doors=mask('oak_door','iron_door','oak_fence_gate').any(2)
protect=nd.distance_transform_edt(~doors)<3.5
for line in Path('grove/people.txt').read_text().splitlines():
 if not line or line.startswith('#'):continue
 k=line.split();x,z=int(k[1]),int(k[3]);protect|=(X-x)**2+(Z-z)**2<6
protect|=((X+56)**2+(Z+98)**2<18**2)|((X+48)**2+(Z+126)**2<13**2)|((X+5)**2+(Z-12)**2<9**2)
inside=grass&(dist<-4)&~protect
outside=grass&(dist>=4)&(dist<=32)&~protect
view=((Z<-144)&(abs(X+34)<22))|((Z>144)&(abs(X+4)<10))
centres=[]
def apart(x,z,r):return all((x-u)**2+(z-v)**2>=r*r for u,v in centres)
def tree(x,z,h,r,kind):
 g={(x,y,z):kind+'_log' for y in range(69,69+h)}
 g1=crown(x,68+h,z,r,kind)
 for dx,dz in pick([[(1,0),(-1,1)],[(0,-1),(-1,0)],[(1,1),(-1,0)]]):
  g1.update(crown(x+dx,67+h,z+dz,r-1,kind))
 g1.update(g)
 return add('city_tree' if dist[x+176,z+224]<0 else 'meadow_tree',g1)
# Small irregular orchard groups with an unobstructed view from the spawn hill.
for zone,count,spacing in [(inside,27,15),(outside&~view&(dist>=8),42,11)]:
 n=0
 for x,z in points(zone&(clearance>=3.2)&(nearroad>=3)):
  if not apart(x,z,spacing):continue
  if tree(x,z,pick([5,6,6,7]),pick([2,2,3]),pick(['oak','oak','birch'])):
   centres.append((x,z));n+=1
  if n==count:break
flowers=[['azure_bluet','oxeye_daisy','white_tulip'],['poppy','red_tulip','oxeye_daisy'],['allium','cornflower','azure_bluet']]
# Beds follow their adjacent street, with connected low wooden rails at the back.
for x,z in points(inside&(nearroad<=4)&(nearroad>=1.5)):
 if not apart(x,z,10):continue
 i,j=x+176,z+224
 dx,dz=min([(1,0),(-1,0),(0,1),(0,-1)],key=lambda d:nearroad[i+d[0],j+d[1]])
 g={};palette=pick(flowers)
 for k in range(-2,3):
  u,v=x+k*dz,z+k*dx
  g[u,69,v]=pick(palette)
  if abs(k)==2:g[u,69,v]=leaf('azalea')
  side=('east','west') if dz else ('south','north')
  dirs=[side[0] if k<2 else '',side[1] if k>-2 else '']
  g[u-dx,69,v-dz]='spruce_fence['+','.join(d+'=true' for d in dirs if d)+']'
 if all(inside[u+176,v+224] for u,y,v in g) and add('bed',g):centres.append((x,z))
 if stats['bed']>=22:break
for x,z in points(inside&(nearroad==1)):
 if not apart(x,z,12):continue
 if add('lamp',{(x,69,z):'stone_brick_wall',(x,70,z):'spruce_fence',(x,71,z):'spruce_fence',(x,72,z):'lantern'}):centres.append((x,z))
 if stats['lamp']>=26:break
for x,z in points((inside|(outside&~view))&(nearroad>=1.5)):
 if not apart(x,z,8):continue
 g={};kind=pick(['oak','azalea','oak','flowering_azalea'])
 for dx,dz in [(0,0),(1,0),(0,1),(-1,0),(1,1)]:
  if (dx or dz) and rng.random()<.38:continue
  u,v=x+dx,z+dz
  if grass[u+176,v+224] and not protect[u+176,v+224]:g[u,69,v]=leaf(kind)
 if add('shrub',g):centres.append((x,z))
 if stats['shrub']>=100:break
# Low, non-colliding meadow patches. Leave paths and entrances clear.
noise=nd.gaussian_filter(np.random.default_rng(42).normal(size=X.shape),3.7)
for x,z in points((inside|outside)&(noise>-.04)):
 i,j=x+176,z+224
 if rng.random()>(.18 if inside[i,j] else .32):continue
 palette=flowers[(x//17+z//19)%3]
 add('ground',{(x,69,z):pick(palette) if rng.random()<.21 else 'short_grass'})
print(stats,len(used))
# A group is placed only when its required air and supporting surfaces are intact.
with gzip.GzipFile('gardens/plantings.gz','wb',mtime=0) as f:
 for g in groups:
  f.write((str(len(g))+'\n').encode())
  for (x,y,z),s in g.items():f.write(f'{x} {y} {z} {s}\n'.encode())
# Remove obstructed nodes from the existing graph, keep indices of remaining links consistent.
with gzip.open('nav.orig','rb') as f:
 magic,n=struct.unpack('>II',f.read(8));nodes=[struct.unpack('>hhhBB',f.read(8)) for _ in range(n)]
 edges=[]
 for i in range(n):
  k=f.read(1)[0];edges.append(struct.unpack('>'+str(k)+'I',f.read(k*4)))
solid={p for p,v in used.items() if v not in sum(flowers,[])+['short_grass']}
keep={i:0 for i,(x,y,z,m,fl) in enumerate(nodes) if not any((x,h,z) in solid for h in range(y//16,math.ceil(y/16+1.8)))}
keep=dict(zip(keep,range(len(keep))))
with gzip.GzipFile('grove/nav.bin.gz','wb',mtime=0) as f:
 f.write(struct.pack('>II',magic,len(keep)))
 for i in keep:f.write(struct.pack('>hhhBB',*nodes[i]))
 for i in keep:
  js=[keep[j] for j in edges[i] if j in keep];f.write(struct.pack('>B'+'I'*len(js),len(js),*js))
print('nodes removed',n-len(keep))
