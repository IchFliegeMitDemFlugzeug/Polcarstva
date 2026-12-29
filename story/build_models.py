"""Convert supplied Blockbench models to vanilla Java item-display parts.
No external assets are downloaded. The output pack and rig animation files can be
rebuilt from the original user-provided files using Python, NumPy, SciPy, Pillow and ImageMagick.
"""
import base64, gzip, io, json, math, struct, subprocess, zipfile
from collections import defaultdict
from pathlib import Path
import numpy as np
from scipy.spatial.transform import Rotation
from PIL import Image, ImageOps

HERE = Path(__file__).resolve().parent
SRC = Path(__import__('sys').argv[1]).resolve()
PACK = HERE / 'actors-pack.zip'
NS = 'quest_story'
# ItemDisplayRenderer adds a local 180-degree Y rotation AFTER the display
# transformation. Cancel it on the right, around each part's own centre;
# rotating the entire actor instead would also move all bone pivots.
CLIENT_ITEM_TURN = np.diag([-1., 1., -1., 1.])
def compact(j): return json.dumps(j, separators=(',', ':'), ensure_ascii=False)
def t(v):
    m = np.eye(4); m[:3, 3] = v; return m
def r(v):
    m = np.eye(4); m[:3, :3] = Rotation.from_euler('xyz', v, degrees=True).as_matrix(); return m
def s(v):
    m = np.eye(4); m[:3, :3] = np.diag(v); return m
def around(p, rot, scale, pos):
    return t(np.array(p)+pos) @ rot @ s(scale) @ t(-np.array(p))

# Legacy 64x32 skins: mirror the right limbs into the left-limb UV layout.
def skin(path):
    img = Image.open(path).convert('RGBA')
    if img.size == (64, 32):
        full = Image.new('RGBA', (64, 64)); full.paste(img, (0, 0))
        for src, dst in [(0, 16), (40, 32)]:
            for a,b,w,h,dx,dy in [(4,16,4,4,4,48),(8,16,4,4,8,48),
                                  (0,20,4,12,8,52),(4,20,4,12,4,52),
                                  (8,20,4,12,0,52),(12,20,4,12,12,52)]:
                full.paste(ImageOps.mirror(img.crop((src+a,b,src+a+w,b+h))), (dst+dx,dy))
        img = full
    if img.size != (64,64): raise ValueError(f'not a skin: {path}')
    out=io.BytesIO(); img.save(out,'PNG'); return out.getvalue()

def frames_of(anim):
    result={}
    for uuid,bone in anim.get('animators',{}).items():
        ch=defaultdict(list)
        for k in bone.get('keyframes',[]):
            if k['channel'] not in ('rotation','position','scale'):continue
            try: v=np.array([float(k['data_points'][0][a]) for a in ('x','y','z')])
            except (ValueError,TypeError,KeyError):continue
            ch[k['channel']].append((float(k['time']),v,k.get('interpolation','linear')))
        result[uuid]={key:sorted(vals,key=lambda q:q[0]) for key,vals in ch.items()}
    return result

def sample(keys,time,default):
    if not keys:return np.array(default,dtype=float)
    if time<=keys[0][0]:return keys[0][1]
    if time>=keys[-1][0]:return keys[-1][1]
    for i in range(len(keys)-1):
        a,b=keys[i],keys[i+1]
        if a[0]<=time<b[0]:
            f=(time-a[0])/(b[0]-a[0])
            if a[2]=='step':return a[1]
            if a[2]=='catmullrom' or b[2]=='catmullrom':
                p0=keys[max(0,i-1)][1];p1=a[1];p2=b[1];p3=keys[min(len(keys)-1,i+2)][1]
                return .5*((2*p1)+(-p0+p2)*f+(2*p0-5*p1+4*p2-p3)*f*f+(-p0+3*p1-3*p2+p3)*f*f*f)
            return a[1]*(1-f)+b[1]*f
    return keys[-1][1]

def model(pack,id,j,actor_scale,seat=False):
    elements={e['uuid']:e for e in j['elements'] if e.get('type')=='cube'}
    group_defs={g['uuid']:g for g in j.get('groups',[])}
    groups={}; part_groups=defaultdict(list)
    # Blockbench 5 keeps bone definitions separately; version 4 embeds them in outliner.
    def walk(children,parent=None):
        for node in children:
            if isinstance(node,str):
                e=elements.get(node)
                if e is None or e.get('visibility') is False or e.get('export') is False:continue
                rot=tuple(e.get('rotation',[0,0,0]))
                pivot=tuple(e.get('origin',[0,0,0])) if any(rot) else (0,0,0)
                part_groups[(parent,rot,pivot)].append(e)
            else:
                g=group_defs.get(node['uuid'],node)
                if g.get('visibility') is False or g.get('export') is False:continue
                groups[node['uuid']]=(parent,g)
                walk(node.get('children',[]),node['uuid'])
    walk(j['outliner'])
    textures={}
    for i,tex in enumerate(j['textures']):
        data=base64.b64decode(tex['source'].split(',',1)[1])
        if id=='wraith':
            # Weathered charcoal cloth, subdued eyes/claws, unchanged UV and alpha.
            data=subprocess.run(['magick','png:-','-colorspace','gray','-colorspace','sRGB',
                '-channel','RGB','-gamma','1.45','+level','3%,58%','+channel','png:-'],
                input=data,stdout=subprocess.PIPE,check=True).stdout
        img=Image.open(io.BytesIO(data)).convert('RGBA')
        # Since the client uses a separate item atlas, the sprites must be in item/.
        path=f'assets/{NS}/textures/item/story/{id}/t{i}.png'
        b=io.BytesIO();img.save(b,'PNG');pack.writestr(path,b.getvalue())
        # For animated textures, preserve the original vertical frame strip.
        uw=tex.get('uv_width') or j['resolution']['width']; uh=tex.get('uv_height') or j['resolution']['height']
        frame_h=round(img.width*uh/uw)
        if frame_h<img.height and img.height%frame_h==0:
            pack.writestr(path+'.mcmeta',compact({'animation':{'width':img.width,'height':frame_h,'frametime':max(1,int(tex.get('frame_time') or 1))}}))
        textures[i]=(uw,uh)
    parts=[]
    for (parent,rot,pivot),cubes in part_groups.items():
        mins=np.min([np.minimum(e['from'],e['to'])-float(e.get('inflate') or 0) for e in cubes],axis=0)
        maxs=np.max([np.maximum(e['from'],e['to'])+float(e.get('inflate') or 0) for e in cubes],axis=0)
        center=(mins+maxs)/2
        # Item JSON bounds: [0;16]. A display matrix restores the original scale and pivot.
        factor=max(1.,float(max(maxs-mins))/15.8)
        out=[]
        for e in cubes:
            grow=float(e.get('inflate') or 0)
            lo=np.minimum(e['from'],e['to'])-grow;hi=np.maximum(e['from'],e['to'])+grow
            faces={}
            for face,f in e.get('faces',{}).items():
                tex=f.get('texture')
                if tex is None or tex not in textures: continue
                tw,th=textures[tex]
                u,v,u2,v2=f['uv']
                q={'texture':f'#t{tex}','uv':[u*16/tw,v*16/th,u2*16/tw,v2*16/th]}
                if f.get('rotation') in (90,180,270):q['rotation']=f['rotation']
                faces[face]=q
            if faces:out.append({'from':(8+(lo-center)/factor).tolist(),'to':(8+(hi-center)/factor).tolist(),'faces':faces,'shade':True})
        if not out:continue
        key=f'{id}/p{len(parts):03}'
        used={f['texture'][1:] for e in out for f in e['faces'].values()}
        pack.writestr(f'assets/{NS}/models/story/{key}.json',compact({'textures':{k:f'{NS}:item/story/{id}/{k}' for k in sorted(used)},'elements':out,'gui_light':'front'}))
        pack.writestr(f'assets/{NS}/items/{key}.json',compact({'model':{'type':'minecraft:model','model':f'{NS}:story/{key}'}}))
        # Local matrix from model-space pixels to item-display local units.
        local=around(pivot,r(rot),[1,1,1],[0,0,0])@t(center)@s([16*factor]*3)
        parts.append((key,parent,local))
    # Preserve all source clips in a compact baked rig. Idle is sampled at 10 Hz,
    # other clips at 10 Hz too, ready for later combat rather than started now.
    animations=j.get('animations',[])
    raw=io.BytesIO()
    def utf(x):
        b=x.encode('utf-8');raw.write(struct.pack('>H',len(b)));raw.write(b)
    raw.write(struct.pack('>HH',len(parts),len(animations)))
    for key,_,_ in parts:utf(key)
    for anim in animations:
        name=anim['name']; duration=float(anim.get('length') or 1); frames=max(2,math.ceil(duration*10)+1)
        utf(name);raw.write(struct.pack('>HH',frames,2))
        anim_data=frames_of(anim)
        for frame in range(frames):
            time=min(duration,frame/10); matrices={}
            for uuid,(parent,g) in groups.items():
                ch=anim_data.get(uuid,{})
                rot=sample(ch.get('rotation'),time,[0,0,0])
                # Seated pose for the idle rider only. The combat clips keep their source pose.
                if seat and name in ('idle','hurt'):
                    # Hollowmail's thighs open outwards, knees bend around the saddle.
                    pose={'legR0':[35,0,55],'legL0':[35,0,-55],
                          'legR1':[-45,0,0],'legL1':[-45,0,0],
                          'sabatonR':[10,0,0],'sabatonL':[10,0,0]}
                    rot=rot+pose.get(g['name'],[0,0,0])
                pos=sample(ch.get('position'),time,[0,0,0]);scale=sample(ch.get('scale'),time,[1,1,1])
                matrix=around(g.get('origin',[0,0,0]),r(g.get('rotation') or [0,0,0])@r(rot),scale,pos)
                matrices[uuid]=(matrices[parent] if parent is not None else np.eye(4))@matrix
            for key,parent,local in parts:
                m=s([actor_scale/16]*3)@(matrices[parent] if parent is not None else np.eye(4))@local
                # 3x4 affine matrix, encoded column-major for JOML.
                raw.write(struct.pack('>12f',*(m@CLIENT_ITEM_TURN)[:3,:].T.ravel()))
    (HERE/'rigs').mkdir(exist_ok=True)
    (HERE/'rigs'/f'{id}.bin.gz').write_bytes(gzip.compress(raw.getvalue(),compresslevel=9,mtime=0))
    print(id,'parts',len(parts),'clips',len(animations),'rig bytes', (HERE/'rigs'/f'{id}.bin.gz').stat().st_size)

with zipfile.ZipFile(PACK,'w',zipfile.ZIP_DEFLATED,compresslevel=9) as pack:
    pack.writestr('pack.mcmeta',compact({'pack':{'description':'Полцарства — сюжетные персонажи','min_format':[97,1],'max_format':[97,1]}}))
    for k,f in [('king','King-on-planetminecraft-com.png'),('princess','It-s-Her-Big-Wedding-Day-on-planetminecraft-com.png'),('gerhard','King-of-old-on-planetminecraft-com.png'),('herald','The-Emerald-Herald-on-planetminecraft-com.webp')]:
        pack.writestr(f'assets/{NS}/textures/entity/{k}.png',skin(SRC/f))
    for id,f,scale in [('wraith','hooded-wraith.bbmodel',.57),('rat','plague-rat.bbmodel',1.55),('dragon','animated-dragon.bbmodel',.85)]:
        model(pack,id,json.loads((SRC/f).read_text()),scale)
    model(pack,'rider',json.loads((SRC/'hollowmail-cursed-knight.bbmodel').read_text()),.65,True)
print('Pack bytes',PACK.stat().st_size)
