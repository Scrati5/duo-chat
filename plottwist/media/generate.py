"""Makes the footage for the catalog on ordinary CI machines: stills with a distilled image model, then clips with a distilled
image-to-video model that starts from those stills. Output per show: N.zip (clips + stills), plus a poster and three faces for the APK.
usage: generate.py first,second,... images|video"""
import sys, os, gc, time, zipfile, subprocess, json
import torch
from PIL import Image
HERE=os.path.dirname(os.path.abspath(__file__))
SHOWS={}
for l in open(HERE+"/../app/src/main/assets/shows.txt",encoding="utf-8"):
    f=l.rstrip("\n").split("|")
    if len(f)==17: SHOWS[int(f[0])]=f
SPECS=sys.argv[1].split(","); IDS=[int(x.split(":")[0]) for x in SPECS]
torch.set_num_threads(os.cpu_count()); torch.manual_seed(0)
W,H=448,768
def noun(g): return "man" if g.endswith("m") else "woman"
def prompts(f):
    n,g,title,log,h,hl,l,ll,v,vl,a,b,sec,sch,clue,tw,tone=f
    q=f"photograph, natural skin texture, movie still, {tone}, sharp focus"
    period="period drama, " if g=="ROY" else ""
    who=lambda look:("handsome " if " man," in look else "elegant mature ")+look
    short=lambda look:look.split(", wearing ")[0]
    return {
     "hero":f"{period}close-up portrait of a {who(hl)}, determined eyes, fully dressed, {q}",
     "love":f"{period}close-up portrait of a {who(ll)}, intense longing gaze, fully dressed, {q}",
     "villain":f"{period}close-up portrait of a {who(vl)}, cold cruel smile, fully dressed, {q}",
     "two":f"two people, a couple, {short(hl)} and {short(ll)}, facing each other in profile, faces close, both faces visible, medium close-up, {period}{q}",
     "a":f"{period}wide shot of {a}, empty, no people, dramatic, cinematic film still, {tone}, photorealistic",
     "b":f"{period}wide shot of {b}, empty, no people, dramatic, cinematic film still, {tone}, photorealistic",
     "clue":f"{period}macro close-up of {clue} on a dark table, single beam of light, mysterious, cinematic film still, photorealistic"}
MOTION={
 "hero":"The {x} looks up slowly and speaks with emotion, lips moving, blinking, hair moving slightly. Slow cinematic push-in, realistic motion, shallow depth of field.",
 "love":"The {x} speaks softly, lips moving, eyes searching, a small breath. Slow cinematic push-in, realistic motion, shallow depth of field.",
 "villain":"The {x} speaks slowly with a cold smile, lips moving, head tilting slightly. Slow cinematic push-in, realistic motion, dramatic light.",
 "two":"The two people lean closer to each other and hold the look, breathing, light flickering. Slow cinematic orbit, realistic motion.",
 "hero_hit":"The {x} shouts in fury and shock, mouth open, eyes wide, head jerking forward. Fast handheld push-in, dramatic light, realistic motion.",
 "hero_soft":"The {x} breaks into a small warm smile, eyes softening, head tilting. Slow cinematic push-in, realistic motion, shallow depth of field.",
 "hero_sad":"The {x} fights back tears, lips trembling, looks down and closes the eyes. Slow cinematic push-in, realistic motion, shallow depth of field.",
 "love_hit":"The {x} shouts a desperate warning, mouth open, turning the head sharply. Fast handheld push-in, dramatic light, realistic motion.",
 "love_soft":"The {x} smiles tenderly and whispers, eyes warm, leaning a little closer. Slow cinematic push-in, realistic motion, shallow depth of field.",
 "villain_hit":"The {x} yells in rage, mouth open, brow furrowed, head shaking. Fast handheld push-in, dramatic light, realistic motion.",
 "two_soft":"The two people close their eyes and share a gentle kiss, light flickering. Slow cinematic push-in, realistic motion."}
# For the originals: the actor looks straight at the viewer. The mouth is replaced later, to match the recorded line.
MOTION.update({
 "listen_calm":"The {x} keeps looking straight into the camera and listens closely, head facing forward, eyes fixed on the viewer, lips closed, a natural blink, small breaths, a tiny nod. Slow cinematic push-in, subtle handheld, realistic motion, shallow depth of field.",
 "listen_warm":"The {x} keeps looking straight into the camera with a warm smile, head facing forward, eyes fixed on the viewer, lips closed, a natural blink, tilting the head a little. Slow cinematic push-in, subtle handheld, realistic motion, shallow depth of field.",
 "listen_dark":"The {x} keeps staring straight into the camera with cold intensity, head facing forward, eyes fixed on the viewer, lips closed, a slow blink, leaning slightly closer. Slow cinematic push-in, dramatic light, realistic motion, shallow depth of field.",
 "listen_sad":"The {x} keeps looking straight into the camera with wet eyes, head facing forward, eyes fixed on the viewer, lips closed, blinking slowly, an unsteady breath. Slow cinematic push-in, subtle handheld, realistic motion, shallow depth of field.",
 "place":"Slow cinematic dolly forward into the scene, light, air and people moving gently and naturally, realistic motion, film grain.",
 "pair":"The two people talk quietly to each other, small natural head movements, breathing, light moving over them. Slow cinematic orbit, realistic motion."})
# What the viewer does to them, seen through the viewer's own eyes. The app picks one of these when the viewer acts instead of talking.
ACTS={
 "embrace":"The {x} steps forward right up to the camera until the shoulder and the hair fill the whole picture, chin resting past the lens, eyes closing, breathing out in relief, the picture swaying gently.",
 "hand":"The {x} looks down, reaches out one hand toward the camera, takes the viewer's hand and holds it, then looks up into the lens with feeling.",
 "near":"The {x} slowly comes closer to the camera until the face fills the picture, soft shining eyes looking into the lens, lips parting in a faint loving smile, arms down out of sight.",
 "shove":"The {x} jerks backwards as if struck, the upper body rocking back and the hair swinging, then catches the balance and stares into the lens in shock, mouth open, breathing hard. The face stays toward the camera.",
 "threat":"The {x} freezes in fear, raises both open hands slowly in front of the chest and takes one careful step back from the camera, breathing fast.",
 "shout":"The {x} flinches hard at a sudden shout, shoulders jumping, turns the face away for a moment, then looks back at the camera with wide eyes.",
 "leave":"The {x} reaches one arm out toward the camera, desperate to stop the viewer from leaving, as the camera moves backwards and away, the figure getting smaller.",
 "come":"The {x} turns, waves for the viewer to follow and walks quickly away through the room, looking back once over the shoulder, the camera following behind, handheld.",
 "give":"The {x} reaches out toward the camera, takes a small object from the viewer's hand, lifts it to the eyes and studies it closely with surprise.",
 "laugh":"The {x} bursts out laughing, head tipping back, shoulders shaking, teeth showing, then looks back into the lens with bright eyes and a wide grin, hands out of sight.",
 "comfort":"The {x} breaks down crying, tears running, lowers the head into both hands, then looks up at the camera with a grateful broken look.",
 "hush":"The {x} suddenly presses one finger to the lips, eyes wide, looks sharply over the shoulder at a noise and crouches down low, tense.",
 "search":"The {x} turns away from the camera and searches the room quickly with both hands, moving things aside, then turns back to the camera having found something.",
 "call":"The {x} watches nervously and shakes the head no, stepping quickly toward the camera with one hand reaching to grab the viewer's phone.",
 "drink":"The {x} raises a glass toward the camera in a toast, drinks slowly without looking away, lowers it and exhales.",
 "break":"Glass shatters in front of the {x}, who jumps back with raised arms, pieces and dust flying through the light, then stares at the camera in disbelief."}
MOTION.update({"act_"+k:v+" The viewer is the camera. Handheld cinematic shot, one continuous take, realistic body motion, dramatic light, shallow depth of field." for k,v in ACTS.items()})
def log(*a): print(time.strftime("%H:%M:%S"),*a,flush=True)
def embed(path):
    from transformers import T5EncoderModel, T5Tokenizer
    B="Lightricks/LTX-Video"; tk=T5Tokenizer.from_pretrained(B,subfolder="tokenizer")
    te=T5EncoderModel.from_pretrained(B,subfolder="text_encoder",torch_dtype=torch.bfloat16,low_cpu_mem_usage=True).eval(); log("t5 ready")
    out={}
    for k,m in MOTION.items():
        for x in ("man","woman") if "{x}" in m else ("",):
            t=tk(m.format(x=x),padding="max_length",max_length=128,truncation=True,return_tensors="pt")
            with torch.inference_mode(): e=te(t.input_ids,attention_mask=t.attention_mask)[0]
            out[k+x]=(e.to(torch.bfloat16).clone(),t.attention_mask.bool().clone()); log("embedded",k,x)
    torch.save(out,path)
STEPS=[1.0,.975,.9094,.725,.4219]   # five of the eight distilled steps: hard to tell apart and much faster
class Stills:
    def __init__(s):
        from diffusers import DiffusionPipeline
        s.p=DiffusionPipeline.from_pretrained("SimianLuo/LCM_Dreamshaper_v7",torch_dtype=torch.float32); s.p.set_progress_bar_config(disable=True)
    def make(s,prompt,seed,steps=4):
        for k in range(4):   # the safety checker blacks out anything unsuitable, so try another seed
            r=s.p(prompt,width=W,height=H,num_inference_steps=steps,guidance_scale=8.0,generator=torch.manual_seed(seed+k*1000)); im=r.images[0]
            if max(im.convert("L").resize((8,8)).getdata())>12: return im
        return im
class Clips:
    def __init__(s,emb):
        from diffusers import LTXImageToVideoPipeline, LTXVideoTransformer3DModel, AutoencoderKLLTXVideo, FlowMatchEulerDiscreteScheduler
        from huggingface_hub import hf_hub_download
        DT=torch.bfloat16 if "avx512_bf16" in open("/proc/cpuinfo").read() else torch.float32; log("dtype",DT)   # half precision is emulated, and crawls, on older chips
        s.emb=torch.load(emb); s.emb={k:(e.to(DT),m) for k,(e,m) in s.emb.items()}; cfg="Lightricks/LTX-Video-0.9.5"
        f=hf_hub_download("Lightricks/LTX-Video","ltxv-2b-0.9.8-distilled.safetensors"); log("checkpoint")
        class Distilled(FlowMatchEulerDiscreteScheduler):   # the fixed steps that this model was distilled for
            def set_timesteps(self,num_inference_steps=None,device=None,sigmas=None,mu=None,timesteps=None):
                v=torch.tensor(STEPS); self.timesteps=v*1000; self.sigmas=torch.cat([v,torch.zeros(1)])
                self.num_inference_steps=len(v); self._step_index=None; self._begin_index=None
        tr=LTXVideoTransformer3DModel.from_single_file(f,config=cfg,subfolder="transformer",torch_dtype=DT); gc.collect(); log("transformer")
        s.vae=AutoencoderKLLTXVideo.from_single_file(f,config=cfg,subfolder="vae",torch_dtype=DT); gc.collect(); log("vae",s.vae.config.timestep_conditioning)
        s.pipe=LTXImageToVideoPipeline(scheduler=Distilled.from_pretrained(cfg,subfolder="scheduler"),vae=s.vae,text_encoder=None,tokenizer=None,transformer=tr)
        s.pipe.tokenizer_max_length=128; s.pipe.set_progress_bar_config(disable=True)
    def make(s,im,key,seed,out,frames=57,crf=25,loop=True):
        pe,pm=s.emb[key]; t=time.time()
        with torch.inference_mode():
            v=s.pipe(image=im,prompt_embeds=pe,prompt_attention_mask=pm,width=W,height=H,num_frames=frames,frame_rate=24,num_inference_steps=len(STEPS),
                guidance_scale=1.0,decode_timestep=0.05,decode_noise_scale=0.025,generator=torch.manual_seed(seed),output_type="np",callback_on_step_end=lambda p,i,ts,k:(log("step",i),k)[1] if os.environ.get("TRACE") else k).frames[0]; log("decoded")
        a=(v*255).clip(0,255).astype("uint8"); a=__import__("numpy").concatenate([a,a[-2:0:-1]]) if loop else a   # there and back, so it loops without a jump
        subprocess.run(["ffmpeg","-y","-loglevel","error","-f","rawvideo","-pix_fmt","rgb24","-s",f"{W}x{H}","-r","24","-i","-","-c:v","libx264","-profile:v","main","-preset","slow","-crf",str(crf),"-pix_fmt","yuv420p","-movflags","+faststart",out],input=a.tobytes(),check=True)
        log("clip",out,round(time.time()-t),"s",os.path.getsize(out)//1024,"KB")
STILLS=("hero","love","villain","two","a","b","clue"); CLIPS=("hero","love","villain","two"); MOODS=("hero_hit","two_soft","villain_hit","love_soft","hero_sad","love_hit","hero_soft")
def gh(*a): return subprocess.run(["gh","release",*a],capture_output=True,text=True)
def upload(tag,f):
    for k in range(5):
        r=gh("upload",tag,f,"--clobber")
        if r.returncode==0: return
        log("upload retry",r.stderr[:200]); time.sleep(8*(k+1))
    raise SystemExit("upload failed "+f)
def pack(n,d):
    with zipfile.ZipFile(f"{n}.zip","w",zipfile.ZIP_STORED) as z:
        for f in sorted(os.listdir(d)): z.write(f"{d}/{f}",f)
    upload("plottwist-media",f"{n}.zip"); log("published",n,os.path.getsize(f"{n}.zip")//1024,"KB")
def trim(im):
    """The image model sometimes paints a pale paper border along the top or bottom. Cut it off and keep the shape."""
    import numpy as np
    a=np.asarray(im.convert("L"),dtype="float32"); h,w=a.shape; flat=(a.std(1)<14)&(a.mean(1)>120); lim=h//6; t=b=0
    while t<lim and flat[t]: t+=1
    while b<lim and flat[h-1-b]: b+=1
    if t<3: t=0
    if b<3: b=0
    if not t and not b: return im
    t+=5 if t else 0; b+=5 if b else 0; nh=h-t-b; nw=int(w*nh/h); x=(w-nw)//2
    return im.crop((x,t,x+nw,h-b)).resize((w,h),Image.LANCZOS)
def redo():
    """Remakes single pictures with another seed. usage: generate.py 12:two,34:love:2 redo"""
    s=Stills()
    for spec in SPECS:
        n,k,*r=spec.split(":"); n=int(n); r=int(r[0]) if r else 1; d=f"p{n}"; os.makedirs(d,exist_ok=True)
        gh("download","plottwist-media","-p",f"{n}.zip","--clobber")
        with zipfile.ZipFile(f"{n}.zip") as z: z.extractall(d)
        i=STILLS.index(k); s.make(prompts(SHOWS[n])[k],n*10+i+50000*r,6).save(f"{d}/{k}.webp",quality=88); pack(n,d)
def images():
    s=Stills(); os.makedirs("art",exist_ok=True); shard=IDS[0]
    for n in IDS:
        d=f"p{n}"; os.makedirs(d,exist_ok=True); t=time.time()
        for i,(k,p) in enumerate(prompts(SHOWS[n]).items()):
            im=s.make(p,n*10+i); im.save(f"{d}/{k}.webp",quality=88)
            if k=="two": w=int(H*.62); im.crop(((W-min(w,W))//2,0,(W+min(w,W))//2,int(min(w,W)/.66))).resize((380,576),Image.LANCZOS).save(f"art/{n}.webp",quality=74)
            if k in("hero","love","villain"): im.crop((24,40,424,540)).resize((176,220),Image.LANCZOS).save(f"art/{n}_{k}.webp",quality=70)
        log("show",n,round(time.time()-t),"s"); pack(n,d)
    with zipfile.ZipFile(f"art-{shard}.zip","w") as z: [z.write("art/"+f,f) for f in os.listdir("art")]
    upload("plottwist-art",f"art-{shard}.zip")
def video(takes=CLIPS,letter="v"):
    global W,H
    W,H=384,640; gh("download","plottwist-media","-p","emb.pt")
    if not os.path.exists("emb.pt"): gh("download","plottwist-probe","-p","emb.pt")   # the first set, without the mood takes
    c=Clips("emb.pt")
    for n in IDS:
        z0=f"{letter}{n}.zip"
        if gh("download","plottwist-media","-p",z0,"-O",os.devnull,"--clobber").returncode==0: continue   # already made
        gh("download","plottwist-media","-p",f"{n}.zip","--clobber"); d=f"p{n}"; o=f"{letter}{n}"; os.makedirs(d,exist_ok=True); os.makedirs(o,exist_ok=True)
        with zipfile.ZipFile(f"{n}.zip") as z: z.extractall(d)
        f=SHOWS[n]; g={"hero":noun(f[4]),"love":noun(f[6]),"villain":noun(f[8])}
        for i,k in enumerate(takes):
            who=k.split("_")[0]; c.make(trim(Image.open(f"{d}/{who}.webp").convert("RGB")),k+g.get(who,""),n*10+i,f"{o}/{k}.mp4",41)
        with zipfile.ZipFile(z0,"w",zipfile.ZIP_STORED) as z: [z.write(f"{o}/{k}.mp4",f"{k}.mp4") for k in takes]
        upload("plottwist-media",z0); log("published clips",z0)
def moods(): video(MOODS,"m")
def clips(): moods(); video()
def embeddings(): embed("emb.pt"); upload("plottwist-media","emb.pt")
if __name__=="__main__": {"images":images,"video":video,"moods":moods,"clips":clips,"redo":redo,"embed":embeddings}[sys.argv[2]]()
