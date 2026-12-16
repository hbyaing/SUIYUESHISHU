from pathlib import Path
import bpy,sys,struct,gzip,json
root=Path(__file__).resolve().parent
sys.path.insert(0,str(root.parent/'blender-studio'))
import starcrown_studio as sc
sc.register();C=bpy.context
out=root/'resources/studio';out.mkdir(exist_ok=True,parents=True)
labels=['站立','拄剑','行走','奔跑','拿出圣剑','挥剑','回斩','格挡蓄力','完美格挡','风王铁槌','隐藏圣剑','突进','右下挑','横扫','左下挑','下劈','瞬闪','黄金光波','准备解放','EX 咖喱棒','乖离剑站立','乖离剑行走','乖离剑奔跑']
manifest={'bones':sc.bake.NAMES,'actions':[]}
for i,(k,(group,n,t,d,events)) in enumerate(sc.SLOTS.items()):
 manifest['actions'].append(dict(key=k,label=labels[i],group=group,length=int(t*2),loop=d in ('stride','loop'),marks=[dict(name=s,frame=round(tm*2),tick=tm) for tm,s in events]))
(out/'actions.json').write_text(json.dumps(manifest,ensure_ascii=False,indent=2),'utf8')
for v in ('third','first'):
 bpy.ops.starcrown.view(view=v);s=C.scene;actor=sc.actor(s)
 with gzip.GzipFile(filename=str(out/(v+'.dat.gz')),mode='wb',mtime=0) as f:
  for key in sc.SLOTS:
   sc.switch(s,key);data,warning=sc.bake.bake(C,actor);assert not warning,warning;frames=json.loads(data)['frames'];assert len(frames)==s.frame_end+1
   for row in frames:f.write(struct.pack('>126f',*row))
 print(v,len(sc.SLOTS),'OK',flush=True)
