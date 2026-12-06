# Usage: export_looks.py <pages dir> <out dir> [flip]
import json, glob, os, sys, numpy as np
from PIL import Image, ImageOps
from ai_edge_litert.interpreter import Interpreter
it = Interpreter(model_path='models/leoxs22_int8.tflite'); it.allocate_tensors()
src, out = sys.argv[1], sys.argv[2]; flip = 'flip' in sys.argv[3:]
os.makedirs(out+'/in', exist_ok=True)
def letterbox(w, h):
    s = min(640/w, 640/h); cw = min(640, max(1, int(w*s))); ch = min(640, max(1, int(h*s)))
    return (640-cw)//2, (640-ch)//2, cw, ch
def run(c):
    it.set_tensor(it.get_input_details()[0]['index'], (np.asarray(c, dtype=np.float32)/255.0)[None]); it.invoke()
    t = it.get_tensor(it.get_output_details()[0]['index'])[0]
    return [[float(v) for v in r[:5]] for r in t if int(r[5])==0 and r[4] > 0.05]
index=[]
for f in sorted(glob.glob(src+'/*')):
    img = Image.open(f).convert('RGB'); W,H = img.size; name = os.path.splitext(os.path.basename(f))[0]
    crops = [(0.0,1.0)] + ([(0.0,0.5),(0.5,1.0)] if W > H*1.15 else [])
    looks=[]
    for k,(l,r) in enumerate(crops):
        part = img.crop((int(W*l),0,int(W*r),H)); w,h = part.size; px,py,cw,ch = letterbox(w,h)
        c = Image.new('RGB',(640,640),(114,114,114)); c.paste(part.resize((cw,ch), Image.BILINEAR),(px,py))
        c.save(f'{out}/in/{name}_{k}.png')
        raw = run(c)
        if flip:
            m = run(ImageOps.mirror(c))
            raw += [[1-x2, y1, 1-x1, y2, s] for x1,y1,x2,y2,s in m]
        looks.append({'png': f'{name}_{k}.png','left':l,'right':r,'padX':px,'padY':py,'w':cw,'h':ch,'raw':raw})
    index.append({'name':name,'page':os.path.abspath(f),'width':W,'height':H,'looks':looks})
json.dump(index, open(out+'/index.json','w'))
print(len(index),'pages')
