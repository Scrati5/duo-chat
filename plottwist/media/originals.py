"""Shoots the original stories on plain build servers. Every step keeps what it already made in the plottwist-takes release.
usage: originals.py stills|voice|clips|acts|talk|cut 01 part/parts"""
import sys, os, re, json, time, zipfile, subprocess, shutil
HERE=os.path.dirname(os.path.abspath(__file__)); DIR=HERE+"/../content/originals/"
CAST="e"   # change this when the cast changes, so that takes of earlier actors are never reused
TAKES="plottwist-takes"; MEDIA="plottwist-originals"
def log(*a): print(time.strftime("%H:%M:%S"),*a,flush=True)
def sh(*a,**k): return subprocess.run(a,capture_output=True,text=True,**k)
def get(tag,f,d="."):
    for k in range(9):   # many servers share one hourly allowance of requests, so "not found" can also mean "ask again later"
        r=sh("gh","release","download",tag,"-p",f,"-D",d,"--clobber")
        if r.returncode==0 or "no assets match" in r.stderr: return r.returncode==0
        log("waiting to fetch",f,r.stderr.strip()[:90]); time.sleep(60*(k+1))
    return False
def put(tag,f):
    for k in range(10):
        r=sh("gh","release","upload",tag,f,"--clobber")
        if r.returncode==0: return log("saved",f,os.path.getsize(f)//1024,"KB")
        time.sleep(20*(k+1))
    raise SystemExit("upload failed "+r.stderr)

MOODS={"calm":"calm","quiet":"calm","whisper":"calm","tense":"calm","soft":"warm","warm":"warm","smile":"warm","laugh":"warm","cold":"dark","angry":"dark","shout":"dark","sad":"sad","broken":"sad","scared":"sad","shock":"sad"}
LOOKS={"calm":"","warm":"now with a warm gentle smile in the eyes, lips closed","dark":"now with a cold intense stare, brow lowered, jaw set, lips closed, harder side light","sad":"now with eyes wet with held back tears, worried brow, lips closed"}
class Story:
    """Reads one story file. Lines are numbered inside their episode, in file order, exactly as the app numbers them."""
    def __init__(s,n):
        s.n=n; s.cast={}; s.places={}; s.eps={}; s.clue=""; last="calm"; who=None; ep=None
        for l in open(f"{DIR}{n}.txt",encoding="utf-8"):
            l=l.rstrip("\n")
            if m:=re.match(r"(LOVE|VILLAIN|FRIEND) (.+?)\|(\w)\|(.+)",l): s.cast[m[1][0]]=dict(name=m[2],g=m[3],look=m[4])
            elif m:=re.match(r"PLACE_(\w) (.+)",l): s.places[m[1]]=m[2]
            elif m:=re.match(r"(TITLE|GENRE|CLUE|LOGLINE|YOU) (.+)",l): setattr(s,m[1].lower(),m[2])
            elif m:=re.match(r"EPISODE (\d+): (.+)",l): ep=s.eps[int(m[1])]=[]
            elif m:=re.match(r"(@ )?([A-Z]+) \((\w+)\): (.+)",l): who=s.key(m[2]); last=m[3]; ep.append(dict(who=who,mood=m[3],text=m[4],kind="ask" if m[1] else "say"))
            elif l[:2] in("+ ","- ","= "): ep.append(dict(who=who,mood={"+":"warm","-":"cold","=":"quiet"}[l[0]],text=l[2:],kind=l[0]))
            elif l.startswith("* "): ep.append(dict(who="N",mood="calm",text=l[2:],kind="tell"))
        k=0; shots=shotlist(n)
        s.where={"L":"A","V":"A","F":"A"}; s.where.update(shots[0])
        for e in s.eps.values():
            for x in e:
                if x["who"]=="N": x["shot"]=k; k+=1
        s.shots=shots[1]; assert len(s.shots)==k,(n,k,len(s.shots))
        v=[l.strip().split("|") for l in open(DIR+"voices.txt") if l.startswith(n+"|")][0]; s.voice=dict(zip("NLVF",v[1:]))
    def key(s,name):
        for k,p in s.cast.items():
            if name in p["name"].upper().split(): return k
        raise SystemExit(f"{s.n}: who is {name}?")
def shotlist(n):
    on=False; out=[]; w={}
    for l in open(DIR+"shots.txt",encoding="utf-8"):
        l=l.strip()
        if l.startswith("=="): f=l.split(); on=f[1]==n; w=dict(x.split("=") for x in f[2:]) if on else w
        elif l and on: out.append(l)
    return w,out
def grown(look):
    """The picture model makes people look younger than asked, so the young leads are asked for a few years older, as clear adults; it ages the thirties up, so those are asked for as 30."""
    return re.sub(r"(\d+) year old",lambda m:f"{int(m[1])+4 if int(m[1])<29 else 30} year old grown adult",look)
STAR="The adult lead actor of a prestige drama: strikingly good-looking and charismatic, a memorable original face, defined cheekbones and jaw, expressive eyes, healthy real skin, styled hair, subtle film makeup, fitted costume."
LIGHT="Lit by a master cinematographer: large soft key light from one side, gentle fill, a rim light on the hair, bright catchlights in the eyes, warm and cool colour contrast."
FILM="Cinematic film still from a prestige television drama, shot on ARRI Alexa with anamorphic lens, natural skin texture, motivated practical light, rich shadows, shallow depth of field, subtle film grain. No text, no watermark."
def jobs(s):
    """Everything to photograph: name, prompt, pictures to keep faces consistent."""
    o=[]
    for k,p in s.cast.items():
        o.append((f"{k}_calm",f"Medium close-up of a {grown(p['look'])}. {STAR} The setting behind, softly out of focus: {s.places[s.where[k]]}. Shoulders angled a little, but the face is turned straight to the camera with both cheeks and both ears equally visible, looking directly into the lens with quiet magnetic presence, lips closed, head and shoulders with some space above the head. {LIGHT} {FILM}",[]))
        # The last one is caught in the middle of a word. The lip matching reads this person's teeth and lips from it.
        for m,t in [*LOOKS.items(),("talk","now in the middle of speaking, mouth open a little, upper teeth clearly visible")]:
            if t: o.append((f"{k}_{m}",f"The same person from image 1 with the same face, hair, clothes, place and framing, {t}, looking directly into the lens. {LIGHT} {FILM}",[k+"_calm"]))
    for i,t in enumerate(s.shots):
        r=[]
        def ref(m):
            if m[1] not in r: r.append(m[1])
            return f"the {'man' if s.cast[m[1]]['g']=='m' else 'woman'} from image {r.index(m[1])+1}"
        t=re.sub(r"\[([LVF])\]",ref,t); o.append((f"shot{i:02d}",t[0].upper()+t[1:]+" "+FILM,[x+"_calm" for x in r]))
    a=lambda k:"man" if s.cast[k]["g"]=="m" else "woman"
    o.append(("poster",f"Dramatic clean photograph with no lettering. The {a('L')} from image 1 stands in front, looking into the lens. Behind, half in shadow, the {a('V')} from image 2. Setting: {s.places['A']}. Bold light, deep colour contrast. {FILM}",["L_calm","V_calm"]))
    return o
def mine(xs):
    i,n=map(int,sys.argv[3].split("/")); return xs[i::n]
def pack(f,files):
    with zipfile.ZipFile(f,"w",zipfile.ZIP_STORED) as z: [z.write(x,os.path.basename(x)) for x in files]
    put(TAKES,f)
def unpack(pat,d):
    os.makedirs("zips",exist_ok=True); os.makedirs(d,exist_ok=True); get(TAKES,pat,"zips"); import fnmatch
    for f in sorted(os.listdir("zips")):
        if fnmatch.fnmatch(f,pat): zipfile.ZipFile("zips/"+f).extractall(d)

class Camera:
    """FLUX.2 klein through PyTorch, which uses the matrix units of the build server and is many times faster there than ggml."""
    def __init__(s,prompts):
        import torch, gc
        from diffusers import Flux2KleinPipeline
        s.torch=torch; torch.set_num_threads(os.cpu_count()); cpu=open("/proc/cpuinfo").read(); D=torch.bfloat16 if "avx512_bf16" in cpu or "amx_bf16" in cpu else torch.float32
        R="black-forest-labs/FLUX.2-klein-4B"; log("dtype",D); p=Flux2KleinPipeline.from_pretrained(R,transformer=None,vae=None,torch_dtype=D); s.words={}
        with torch.inference_mode():
            for t in prompts: s.words[t]=p.encode_prompt(prompt=t,device="cpu",num_images_per_prompt=1,max_sequence_length=384)[0].clone()
        log("read",len(prompts),"prompts"); del p; gc.collect()
        s.p=Flux2KleinPipeline.from_pretrained(R,text_encoder=None,tokenizer=None,torch_dtype=D); s.p.set_progress_bar_config(disable=True); log("camera ready")
    def shoot(s,t,seed,refs=(),W=576,H=960):
        with s.torch.inference_mode(): return s.p(image=list(refs) or None,prompt_embeds=s.words[t],width=W,height=H,num_inference_steps=4,guidance_scale=1.0,generator=s.torch.manual_seed(seed)).images[0]
def stills(s):
    """The first portraits are shared out over the first parts. Everything that shows those people again waits for them."""
    from PIL import Image
    i,n=map(int,sys.argv[3].split("/")); d="st"; unpack(f"{CAST}{s.n}-stills-*.zip",d); have=lambda k:os.path.exists(f"{d}/{k}.png")
    base=[j for j in jobs(s) if j[0].endswith("_calm")]; rest=[j for j in jobs(s) if not j[0].endswith("_calm")][i::n]
    if i<3: rest=base[i::min(n,3)]+rest
    redo=[x.split(":")[1] for x in open("plottwist/media/originals.txt").read().split() if x.startswith(s.n+":")]   # "04:shot03" shoots only that one, again
    rest=[j for j in jobs(s) if j[0] in redo][i::n] if redo else [j for j in rest if not have(j[0])]
    if not rest: return log("nothing to do")
    c=Camera([p for _,p,_ in rest])
    for k,p,r in rest:
        t=time.time()
        while not all(have(x) for x in r):
            if time.time()-t>5400: raise SystemExit("no portraits")
            time.sleep(30); unpack(f"{CAST}{s.n}-stills-*.zip",d)
        t=time.time(); small=not k.endswith(("warm","dark","sad","talk"))   # a face is enough to recognise someone in a wider shot
        refs=[(lambda m:m.crop((60,60,516,700)).resize((320,448),Image.LANCZOS) if small else m)(Image.open(f"{d}/{x}.png").convert("RGB")) for x in r]
        c.shoot(p,int(s.n)*100+7+int(os.environ.get("TAKE","0"))*1000,refs).save(f"{d}/{k}.png"); log("still",s.n,k,round(time.time()-t),"s"); pack(f"{CAST}{s.n}-stills-{k}.zip",[f"{d}/{k}.png"])

def lines(s):
    return [(f"{e}_{i}",x) for e,L in s.eps.items() for i,x in enumerate(L)]
HEAT={"calm":(.45,.5),"quiet":(.4,.5),"whisper":(.3,.55),"tense":(.6,.45),"soft":(.4,.5),"warm":(.55,.5),"smile":(.55,.5),"laugh":(.75,.4),"cold":(.5,.45),"angry":(.8,.35),"shout":(.95,.3),"sad":(.6,.4),"broken":(.75,.35),"scared":(.75,.4),"shock":(.8,.4)}
def norm(t): return re.sub(r"[^a-z0-9 ]","",t.lower().replace("-"," ")).split()
def wer(a,b):
    a,b=norm(a),norm(b); p=list(range(len(b)+1))
    for i,x in enumerate(a,1):
        q=[i]
        for j,y in enumerate(b,1): q.append(min(p[j]+1,q[-1]+1,p[j-1]+(x!=y)))
        p=q
    return p[-1]/max(1,len(a))
def voice(s):
    """Acts every line with the strongest free voice model, checks the words by listening back, and keeps the best take."""
    import torch, torchaudio, numpy as np, soundfile as sf
    from faster_whisper import WhisperModel
    from chatterbox.tts import ChatterboxTTS
    i,n=map(int,sys.argv[3].split("/")); z=f"b{s.n}-voice-{i}of{n}.zip"
    if get(TAKES,z,"zips"): return log("already made")
    torch.set_num_threads(os.cpu_count()); get("plottwist-models","voices.tgz"); subprocess.run("tar xzf voices.tgz",shell=True,check=True)
    m=ChatterboxTTS.from_pretrained("cpu"); ear=WhisperModel("small.en",device="cpu",compute_type="int8"); os.makedirs("vo",exist_ok=True); out=[]; tot=[]
    for id,x in mine(lines(s)):
        ex,cfg=HEAT[x["mood"]]; best=None; t=time.time()
        if x["who"]=="N": ex,cfg=.45,.4
        text=x["text"].replace("...",". ")
        for take in range(3):
            torch.manual_seed(int(s.n)*1000+take*77+len(text)); w=m.generate(text,audio_prompt_path=f"v/{s.voice[x['who']]}.wav",exaggeration=max(.35,ex-.12*take),cfg_weight=cfg,temperature=.75).squeeze().numpy()
            sf.write("t.wav",w,m.sr); heard=" ".join(q.text for q in ear.transcribe("t.wav",language="en",beam_size=3)[0]); e=wer(text,heard); sec=len(w)/m.sr; rate=len(text)/max(.1,sec)
            e+=max(0,9-rate)*.05   # long silences and rambling count against a take
            if best is None or e<best[0]: best=(e,w,heard)
            if e<=.12: break
        w=best[1]; a=np.abs(w); on=np.where(a>.02*a.max())[0]; w=w[max(0,on[0]-1200):on[-1]+4800]; w=w/max(1e-6,np.abs(w).max())*.89
        f=f"vo/{id}.wav"; sf.write(f,w,m.sr,subtype="PCM_16"); out.append(f); tot.append(best[0]); log(id,x["who"],x["mood"],"err",round(best[0],2),"takes",take+1,round(len(w)/m.sr,1),"s in",round(time.time()-t),"s",("HEARD "+best[2]) if best[0]>.12 else "")
    log("MEAN",sum(tot)/len(tot)); pack(z,out)

ACTS="embrace hand near shove threat shout leave come give laugh comfort hush search call drink break".split()
def takes(s,step):
    """The clips to film in one step: the scenes, or what each actor does when the viewer acts instead of talking."""
    if step=="clips": return [j[0] for j in jobs(s) if j[0]!="poster" and not j[0].endswith("_talk")]
    only=[x[3:] for x in open("plottwist/media/originals.txt").read().split() if x in (s.n+":L",s.n+":V",s.n+":F")]; return [f"{k}_act_{a}" for a in ACTS for k in s.cast if not only or k in only]
def still(k): return k.split("_")[0]+"_calm" if "_act_" in k else k
def key(s,k):
    if k.startswith("shot"): return "place"
    return ("act_"+k.split("_")[2] if "_act_" in k else "listen_"+k.split("_")[1])+("man" if s.cast[k[0]]["g"]=="m" else "woman")
def there():
    while not (a:=set(sh("gh","release","view",TAKES,"--json","assets","-q",".assets[].name").stdout.split())): log("no list yet"); time.sleep(120)
    return a
def clips(s,step="clips"):
    os.environ.setdefault("TRACE",""); argv=sys.argv; sys.argv=["g","1","x"]; import generate as g; from PIL import Image; sys.argv=argv
    # Every part starts at its own place in the list and carries on past its share, so fast servers help slow ones.
    i,n=map(int,argv[3].split("/")); g.W,g.H=640,1056; names=takes(s,step); q=i*len(names)//n; names=names[q:]+names[:q]; names.sort(key=lambda k:f"{s.n}:{k}" in open("plottwist/media/originals.txt").read().split())   # pictures being shot again right now come last
    left=lambda a:[k for k in names if f"{CAST}{s.n}-clip-{k}.zip" not in a]
    if not left(there()): return log("nothing to do")
    get("plottwist-media","emb.pt"); c=g.Clips("emb.pt"); t=time.time()
    while names:=left(a:=there()):
        k=next((k for k in names if f"{CAST}{s.n}-stills-{still(k)}.zip" in a),None)
        if not k:
            if time.time()-t>5400: raise SystemExit("no stills")
            time.sleep(45); continue
        unpack(f"{CAST}{s.n}-stills-{still(k)}.zip","st"); t=time.time(); os.makedirs("cl",exist_ok=True)
        im=Image.open(f"st/{still(k)}.png").convert("RGB"); h=max(1056,round(im.height*640/im.width)); im=im.resize((640,h),Image.LANCZOS).crop((0,0,640,1056)); shot=k.startswith("shot") or "_act_" in k
        c.make(im,key(s,k),int(s.n)*31+7,f"cl/{k}.mp4",81 if "_act_" in k else 65,crf=16,loop=not shot); log("clip",k,round(time.time()-t),"s"); pack(f"{CAST}{s.n}-clip-{k}.zip",[f"cl/{k}.mp4"])
OW,OH=640,1040
def mel(w):
    import numpy as np, librosa
    w=np.append(w[0],w[1:]-.97*w[:-1]); S=np.abs(librosa.stft(w,n_fft=800,hop_length=200,win_length=800,pad_mode="constant"))
    M=librosa.filters.mel(sr=16000,n_fft=800,n_mels=80,fmin=55,fmax=7600)@S; return np.clip(8*((20*np.log10(np.maximum(1e-5,M))+80)/100)-4,-4,4).astype("float32")
def frames(p):
    import cv2
    c=cv2.VideoCapture(p); o=[]
    while True:
        k,f=c.read()
        if not k: return o
        o.append(f)
class Lips:
    def __init__(s):
        import cv2, onnxruntime as ort, urllib.request, numpy as np
        urllib.request.urlretrieve("https://media.githubusercontent.com/media/opencv/opencv_zoo/main/models/face_detection_yunet/face_detection_yunet_2023mar.onnx","y.onnx"); s.det=cv2.FaceDetectorYN.create("y.onnx","",(320,320),.6)
        get("plottwist-models","wav2lip_256.onnx"); s.net=ort.InferenceSession("wav2lip_256.onnx",providers=["CPUExecutionProvider"])
        M=np.zeros((256,256),np.float32); cv2.ellipse(M,(128,196),(58,46),0,0,360,1,-1); s.mask=cv2.GaussianBlur(M,(0,0),12)[...,None]
    def boxes(s,F):
        """Where the face is in every frame, steadied over neighbouring frames so that the mouth never jitters."""
        import numpy as np
        h,w=F[0].shape[:2]; s.det.setInputSize((w,h)); R=[]
        for f in F:
            r=s.det.detect(f)[1]; R.append(max(r,key=lambda x:x[2]*x[3])[:4] if r is not None else (R[-1] if R else None))
        if any(r is None for r in R): raise SystemExit("no face found")
        R=np.array(R,dtype="float32"); n=len(R); R=np.array([R[[(i+k)%n for k in range(-4,5)]].mean(0) for i in range(n)])
        return [[int(v) for v in(max(0,x-.02*b),max(0,y),min(w,x+1.02*b),min(h,y+c))] for x,y,b,c in R]
    def open_mouth(s,k):
        import cv2
        f=cv2.resize(cv2.imread(f"st/{k}_talk.png"),(640,1067),interpolation=cv2.INTER_AREA); x1,y1,x2,y2=s.boxes([f]*3)[0]; return cv2.resize(f[y1:y2,x1:x2],(256,256),interpolation=cv2.INTER_AREA)
    def speak(s,f,box,m,j,ref):
        import cv2, numpy as np
        x1,y1,x2,y2=box; c=cv2.resize(f[y1:y2,x1:x2],(256,256),interpolation=cv2.INTER_AREA); k=c.copy(); k[128:]=0
        X=np.concatenate([k,ref],2).transpose(2,0,1)[None].astype(np.float32)/255; w=m[:,[min(max(0,j+t),m.shape[1]-1) for t in range(16)]]
        p=(s.net.run(None,{"mel_spectrogram":w[None,None],"video_frames":X})[0][0].transpose(1,2,0)*255).clip(0,255)
        k=cv2.GaussianBlur(p,(0,0),1.1); p=(p+.45*(p-k)).clip(0,255)   # the model paints a little soft next to a sharp face
        a=cv2.resize(s.mask[...,0],(x2-x1,y2-y1))[...,None]; q=cv2.resize(p,(x2-x1,y2-y1),interpolation=cv2.INTER_CUBIC)
        o=f.copy(); o[y1:y2,x1:x2]=(q*a+o[y1:y2,x1:x2]*(1-a)).clip(0,255).astype("uint8"); return o
def room(w,r,wet,size):
    """A small room around the voice, so that it sits in the scene and not in a studio."""
    import numpy as np
    from scipy.signal import fftconvolve
    g=np.random.default_rng(3); n=int(size*r); ir=g.standard_normal(n)*np.exp(-6.5*np.arange(n)/n); ir[:int(.006*r)]=0; ir/=np.sqrt((ir**2).sum()); q=w+wet*fftconvolve(w,ir)[:len(w)]; return q*.89/max(.89,np.abs(q).max())
def write(f,F,wav,crf=22,size=None):
    a=["ffmpeg","-y","-loglevel","error","-f","rawvideo","-pix_fmt","bgr24","-s","%dx%d"%(size or (OW,OH)),"-r","24","-i","-"]+(["-i",wav,"-c:a","aac","-b:a","96k","-shortest"] if wav else [])+["-c:v","libx264","-profile:v","high","-preset","slow","-crf",str(crf),"-pix_fmt","yuv420p","-g","48","-movflags","+faststart",f]
    p=subprocess.Popen(a,stdin=subprocess.PIPE); [p.stdin.write(x.tobytes()) for x in F]; p.stdin.close(); assert p.wait()==0
def frame(f,z,cx,cy):
    """Reframes the shot like a camera operator: z is the zoom, cx and cy what to keep in view."""
    import cv2
    h,w=f.shape[:2]; cw=min(w,h*OW/OH)/z; ch=cw*OH/OW; x=min(max(0,cx*w-cw/2),w-cw); y=min(max(0,cy*h-ch*.42),h-ch); k=OW/cw
    import numpy as np
    return cv2.warpAffine(f,np.float32([[k,0,-x*k],[0,k,-y*k]]),(OW,OH),flags=cv2.INTER_CUBIC,borderMode=cv2.BORDER_REPLICATE)
def spoken(s,id,who):
    """The voice of one line as it is heard in the film: in the room, with a breath of silence around it."""
    import numpy as np, soundfile as sf
    w,r=sf.read(f"vo/{id}.wav",dtype="float32")
    if who!="N": w=room(w,r,.16,.5)
    return np.concatenate([np.zeros(int(.22*r),"float32"),w.astype("float32"),np.zeros(int(.38*r),"float32")]),r
FORCE={"calm":1.0,"quiet":.9,"whisper":.85,"cold":.9,"tense":1.1,"angry":1.3,"shout":1.45,"shock":1.3,"scared":1.2,"broken":1.2,"laugh":1.2}
def talked(s):
    """Every line that an actor speaks, and for each look a take of the face at work with closed lips, which the app puts new words on."""
    return [(id,x["who"],MOODS[x["mood"]],id,x["mood"]) for id,x in lines(s) if x["who"]!="N"]+[(f"{k}_{m}talk",k,m,[id for id,x in lines(s) if x["who"]==k and len(x["text"])>45][i],"calm") for k in s.cast for i,m in enumerate(LOOKS)]
def talk(s):
    """Moves the whole face of the filmed actor with the recorded voice (face.py). The parts share the lines like the clips."""
    import cv2, librosa, face as fc, tarfile, numpy as np
    i,n=map(int,sys.argv[3].split("/")); z=lambda id:f"{CAST}{s.n}-talk-{id}.zip"; a=there(); J=[j for j in talked(s) if z(j[0]) not in a]; q=i*len(J)//n; J=J[q:]+J[:q]
    def left(): a=there(); return [j for j in J if z(j[0]) not in a]
    if not J: return log("nothing to do")
    for f in("face-joy.tar","face-lp.tar"): get("plottwist-models",f); tarfile.open(f).extractall(".",filter="data")
    unpack(f"{CAST}{s.n}-clip-?_*.zip","cl"); unpack(f"b{s.n}-voice-*.zip","vo"); lip=Lips(); act=fc.Motion("joy"); face=fc.Face("lp/liveportrait_onnx"); base={}; os.makedirs("tk",exist_ok=True)
    while x:=left():
        id,who,look,voice,mood=x[0]; t0=time.time(); w,r=spoken(s,voice,who); loop=id.endswith("talk"); m=act.act(librosa.resample(w,orig_sr=r,target_sr=16000),seed=int(s.n)*100+len(w)%97); rest=m.mean(0)
        if (who,look) not in base: F=frames(f"cl/{who}_{look}.mp4"); base[who,look]=F,lip.boxes(F)
        F,B=base[who,look]; at=0 if loop else (int(id.split("_")[1])*37)%len(F); N=min(len(m),len(F)//2+1) if loop else int(len(w)/r*24); G=[]
        # The model moves the lips one picture early, measured against the lip matching model.
        for t in range(N): k=(at+t)%len(F); G.append(face.draw(F[k],B[k],m[min(max(0,t-1),len(m)-1)],rest,FORCE.get(mood,1.0),0 if loop else 1.3))
        if loop: G+=G[-2:0:-1]
        h,wd=G[0].shape[:2]; f=f"tk/{id}.mp4"; write(f,G,None,13,(wd,h)); log("talk",id,N,"pictures",round((time.time()-t0)/N,1),"s each"); pack(z(id),[f])
# Takes that were looked at and turned out wrong (hands over the face, mostly). Without one, the app tells the action in words.
DROP={"*":{"give","hand"},"01":{"F_embrace","V_embrace"},"03":{"F_embrace","L_laugh"},"04":{"L_embrace","F_call","V_call","F_leave"}}
def bundle(s):
    """Packs what the actors do for the app. The takes begin with a moment of stillness, which is cut."""
    want={f"{CAST}{s.n}-clip-{k}.zip" for k in takes(s,"acts")}; t=time.time()
    while want-there() and time.time()-t<18000: time.sleep(60)
    unpack(f"{CAST}{s.n}-clip-?_act_*.zip","cl"); os.makedirs("out",exist_ok=True); out=[]
    for k in takes(s,"acts"):
        if not os.path.exists(f"cl/{k}.mp4") or k.split("_")[-1] in DROP["*"] or k.replace("_act_","_") in DROP.get(s.n,()): continue
        sh("ffmpeg","-y","-loglevel","error","-ss","0.6","-i",f"cl/{k}.mp4","-vf","setpts=1.3*PTS,minterpolate=fps=24:mi_mode=mci:mc_mode=aobmc:vsbmc=1","-crf","12","slow.mp4"); F=frames("slow.mp4"); F=F[:int(len(F)*(.62 if k.endswith("hush") else 1))]; f=f"out/{k}.mp4"; write(f,(frame(x,1.02,.5,.45) for x in F),None,21); out.append(f)
    with zipfile.ZipFile(f"o{s.n}_acts.zip","w",zipfile.ZIP_STORED) as a: [a.write(f,os.path.basename(f)) for f in out]
    put(MEDIA,f"o{s.n}_acts.zip"); log(len(out),"of",len(want))
def cut(s):
    """Edits the finished scenes: every line with its own voice, matched lips, framing and room, packed per episode."""
    import numpy as np, soundfile as sf, librosa, cv2
    from PIL import Image
    want={f"{CAST}{s.n}-clip-{k}.zip" for k in takes(s,"clips")}|{f"{CAST}{s.n}-talk-{j[0]}.zip" for j in talked(s)}; t=time.time()
    while want-there():
        if time.time()-t>14000: raise SystemExit("clips are missing")
        time.sleep(150)
    unpack(f"{CAST}{s.n}-stills-*.zip","st"); unpack(f"{CAST}{s.n}-clip-*.zip","cl"); unpack(f"{CAST}{s.n}-talk-*.zip","tk"); unpack(f"b{s.n}-voice-*.zip","vo"); lip=Lips(); base={}; boxes={}; ref={k:lip.open_mouth(k) for k in s.cast}
    for k in s.cast:
        for m in LOOKS: F=frames(f"cl/{k}_{m}.mp4"); base[k,m]=F; boxes[f"{k}_{m}"]=lip.boxes(F)
    i,n=map(int,sys.argv[3].split("/")); os.makedirs("out",exist_ok=True)
    for e,L in list(s.eps.items())[i::n]:
        z=f"o{s.n}_{e}.zip"; out=[]; turn={}
        for q,x in enumerate(L):
            who=x["who"]; f=f"out/{e}_{q}.mp4"; w,r=spoken(s,f"{e}_{q}",who); N=int(len(w)/r*24)
            # Measured against the lip matching model, the talking faces still run one and a half pictures ahead: one picture is taken off here, and half of one off the sound.
            if who!="N": w=np.concatenate([w[int(.021*r):],np.zeros(int(.021*r),"float32")])
            sf.write("a.wav",w,r)
            if who=="N":
                c=f"cl/shot{x['shot']:02d}.mp4"; sh("ffmpeg","-y","-loglevel","error","-i",c,"-vf","setpts=2*PTS,minterpolate=fps=24:mi_mode=mci:mc_mode=aobmc:vsbmc=1","-crf","12","slow.mp4"); F=frames("slow.mp4") or frames(c); F=F+F[-2:0:-1]
                G=(frame(F[t%len(F)],1.02+.05*t/max(N,1),.5,.45) for t in range(N))
            else:
                F=frames(f"tk/{e}_{q}.mp4"); k=turn[who]=turn.get(who,-1)+1; C=np.array(boxes[f"{who}_{MOODS[x['mood']]}"],"float32")
                Z=1.3 if x["kind"]=="ask" or x["mood"] in("whisper","broken","shout","shock") else (1.0,1.18,1.08)[k%3]; h,wd=F[0].shape[:2]; cx=(C[:,0]+C[:,2]).mean()/2/wd; cy=(C[:,1]+C[:,3]).mean()/2/h
                G=(frame(F[min(max(0,t-1),len(F)-1)],Z+.045*t/max(N,1),cx,cy) for t in range(N))
            write(f,G,"a.wav"); out.append(f)
        with zipfile.ZipFile(z,"w",zipfile.ZIP_STORED) as a: [a.write(f,os.path.basename(f)) for f in out]
        put(MEDIA,z)
    if i==0:
        files=[]; meta={}
        for k in s.cast:
            for m in LOOKS:
                F=base[k,m]; h,w=F[0].shape[:2]; C=np.array(boxes[f"{k}_{m}"],"float32"); cx=(C[:,0]+C[:,2]).mean()/2/w; cy=(C[:,1]+C[:,3]).mean()/2/h; G=[frame(f,1.12,cx,cy) for f in F]; B=lip.boxes(G); f=f"out/{k}_{m}.mp4"; write(f,G,None,21); files.append(f); meta[f"{k}_{m}"]=B
                G=[frame(x,1.12,cx,cy) for x in frames(f"tk/{k}_{m}talk.mp4")]; f=f"out/{k}_{m}talk.mp4"; write(f,G,None,21); files.append(f); meta[f"{k}_{m}talk"]=lip.boxes(G)
            Image.open(f"st/{k}_calm.png").convert("RGB").resize((432,720),Image.LANCZOS).save(f"out/{k}.webp",quality=82); files.append(f"out/{k}.webp"); cv2.imwrite(f"out/{k}_open.webp",ref[k],[cv2.IMWRITE_WEBP_QUALITY,95]); files.append(f"out/{k}_open.webp")
            get("plottwist-models","voices.tgz") if not os.path.exists("voices.tgz") else 0; subprocess.run("tar xzf voices.tgz",shell=True); w,r=librosa.load(f"v/{s.voice[k]}.wav",sr=24000); sf.write(f"out/{k}.wav",w[:24000*12],24000,subtype="PCM_16"); files.append(f"out/{k}.wav")
        w,r=librosa.load(f"v/{s.voice['N']}.wav",sr=24000); sf.write("out/N.wav",w[:24000*12],24000,subtype="PCM_16"); files.append("out/N.wav")
        json.dump(meta,open("out/boxes.json","w")); files.append("out/boxes.json"); Image.open("st/poster.png").convert("RGB").save("out/poster.webp",quality=86); files.append("out/poster.webp")
        with zipfile.ZipFile(f"o{s.n}.zip","w",zipfile.ZIP_STORED) as a: [a.write(f,os.path.basename(f)) for f in files]
        put(MEDIA,f"o{s.n}.zip")
if __name__=="__main__": {"stills":stills,"voice":voice,"talk":talk,"clips":clips,"acts":lambda s:clips(s,"acts"),"bundle":bundle,"cut":cut}[sys.argv[1]](Story(sys.argv[2]))
