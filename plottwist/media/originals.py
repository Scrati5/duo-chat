"""Shoots the original stories on plain build servers. Every step keeps what it already made in the plottwist-takes release.
usage: originals.py stills|voice|clips|cut 01 part/parts"""
import sys, os, re, json, time, zipfile, subprocess, shutil
HERE=os.path.dirname(os.path.abspath(__file__)); DIR=HERE+"/../content/originals/"
TAKES="plottwist-takes"; MEDIA="plottwist-originals"
def log(*a): print(time.strftime("%H:%M:%S"),*a,flush=True)
def sh(*a,**k): return subprocess.run(a,capture_output=True,text=True,**k)
def get(tag,f,d="."): return sh("gh","release","download",tag,"-p",f,"-D",d,"--clobber").returncode==0
def put(tag,f):
    for k in range(6):
        r=sh("gh","release","upload",tag,f,"--clobber")
        if r.returncode==0: return log("saved",f,os.path.getsize(f)//1024,"KB")
        time.sleep(6*(k+1))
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
FILM="Cinematic film still from a prestige television drama, shot on ARRI Alexa with anamorphic lens, natural skin with visible pores and fine lines, motivated practical light, rich shadows, shallow depth of field, subtle film grain. No text, no watermark."
def jobs(s):
    """Everything to photograph: name, prompt, pictures to keep faces consistent."""
    o=[]
    for k,p in s.cast.items():
        o.append((f"{k}_calm",f"Medium close-up portrait of a {p['look']}. The setting behind: {s.places[s.where[k]]}. Facing the camera straight on, head level and centered, looking directly into the lens, calm attentive expression, lips closed, head and shoulders with some space above the head. {FILM}",[]))
        for m,t in LOOKS.items():
            if t: o.append((f"{k}_{m}",f"The same person from image 1 with the same face, hair, clothes, place and framing, {t}, facing the camera straight on and looking directly into the lens. {FILM}",[k+"_calm"]))
    for i,t in enumerate(s.shots):
        r=[]
        def ref(m):
            if m[1] not in r: r.append(m[1])
            return f"the {'man' if s.cast[m[1]]['g']=='m' else 'woman'} from image {r.index(m[1])+1}"
        t=re.sub(r"\[([LVF])\]",ref,t); o.append((f"shot{i:02d}",t[0].upper()+t[1:]+" "+FILM,[x+"_calm" for x in r]))
    a=lambda k:"man" if s.cast[k]["g"]=="m" else "woman"
    o.append(("poster",f"Dramatic movie poster photograph. The {a('L')} from image 1 stands in front, looking into the lens. Behind, half in shadow, the {a('V')} from image 2. Setting: {s.places['A']}. Bold light, deep colour contrast. {FILM}",["L_calm","V_calm"]))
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

def stills(s):
    """Portraits come from part 0, so the other parts wait for them."""
    from huggingface_hub import hf_hub_download as hd
    i,n=map(int,sys.argv[3].split("/")); d="st"; unpack(f"{s.n}-stills-*.zip",d); have=lambda k:os.path.exists(f"{d}/{k}.png")
    base=[j for j in jobs(s) if j[0].endswith("_calm")]; rest=[j for j in jobs(s) if not j[0].endswith("_calm")][i::n]
    if i<3: rest=base[i::min(n,3)]+rest
    rest=[j for j in rest if not have(j[0])]
    if not rest: return log("nothing to do")
    R="manishdashsharma/flux2-klein-4b-gguf"; m=[hd(R,f) for f in("flux-2-klein-4b-q8_0.gguf","Qwen3-4B-Q4_K_S.gguf","flux2-vae.safetensors")]
    exe=os.environ["SD"]
    for k,p,r in rest:
        t=time.time()
        while r and not all(have(x) for x in r):
            if time.time()-t>5400: raise SystemExit("no portraits")
            time.sleep(45); unpack(f"{s.n}-stills-*.zip",d)
        t=time.time(); a=[exe,"--diffusion-model",m[0],"--llm",m[1],"--vae",m[2],"--cfg-scale","1.0","--steps","4","--diffusion-fa","-W","576","-H","960","-s",str(int(s.n)*100+7+int(os.environ.get("TAKE","0"))*1000),"-p",p,"-o",f"{d}/{k}.png"]
        for x in r: a+=["-r",f"{d}/{x}.png"]
        q=sh(*a)
        if not have(k): log(q.stdout[-1500:],q.stderr[-1500:]); raise SystemExit("no picture "+k)
        log("still",s.n,k,round(time.time()-t),"s"); pack(f"{s.n}-stills-{k}.zip",[f"{d}/{k}.png"])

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
    i,n=map(int,sys.argv[3].split("/")); z=f"{s.n}-voice-{i}of{n}.zip"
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

def key(s,k):
    if k.startswith("shot"): return "place"
    return "listen_"+k.split("_")[1]+("man" if s.cast[k[0]]["g"]=="m" else "woman")
def clips(s):
    os.environ.setdefault("TRACE",""); argv=sys.argv; sys.argv=["g","1","x"]; import generate as g; from PIL import Image; sys.argv=argv
    g.W,g.H=512,832; unpack(f"{s.n}-stills-*.zip","st"); unpack(f"{s.n}-clip-*.zip","cl"); todo=[k for k,_,_ in mine([j for j in jobs(s) if j[0]!="poster"]) if not os.path.exists(f"cl/{k}.mp4")]
    if not todo: return log("nothing to do")
    get("plottwist-media","emb.pt"); c=g.Clips("emb.pt")
    for k in todo:
        im=Image.open(f"st/{k}.png").convert("RGB"); h=int(im.height*512/im.width); im=im.resize((512,h),Image.LANCZOS).crop((0,0,512,832)); shot=k.startswith("shot")
        c.make(im,key(s,k),int(s.n)*31+7,f"cl/{k}.mp4",int(os.environ.get("FRAMES","57")),crf=16,loop=not shot); pack(f"{s.n}-clip-{k}.zip",[f"cl/{k}.mp4"])
if __name__=="__main__": {"stills":stills,"voice":voice,"clips":clips}[sys.argv[1]](Story(sys.argv[2]))
