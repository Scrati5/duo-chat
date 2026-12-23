"""Checks how long one free run can be, with several shots in a single take, and prints the Space's own limits."""
import json,sys,time,subprocess,zipfile,re,requests
space,name,tag,secs,k=sys.argv[1],sys.argv[2],sys.argv[3],float(sys.argv[4]),sys.argv[5]
subprocess.run(["gh","release","download","plottwist-media","-p","2.zip"],check=True); zipfile.ZipFile("2.zip").extractall("s")
host="https://"+re.sub(r"[^a-z0-9]+","-",space.lower())+".hf.space"; s=requests.Session()
for c in s.get(host+"/config").json()["components"]:
    if c["type"] in("slider","number","radio","checkbox"): print("CFG",c["type"],{x:c["props"].get(x) for x in("label","minimum","maximum","value","choices")})
r=requests.get(f"https://huggingface.co/spaces/{space}/raw/main/app.py").text
for i,l in enumerate(r.split("\n")):
    if re.search(r"duration|spaces.GPU|enhance|def |MAX|limit",l): print("SRC",i,l[:170])
P={"scene":("two",'Shot 1: a woman with long wavy brown hair slaps a bearded man across the face and says: "That was for my father." Shot 2: close-up of the bearded man, holding his cheek, furious, he says: "You have no idea what your father did." Shot 3: the woman snatches a sealed letter from his jacket and runs out into the rain at night. Live-action television drama, realistic, cinematic light, clear voices, no captions.'),
"typed":("two",'The scene continues from this picture. The woman does this: slap him, grab the letter and run out into the rain. Then the man reacts and says: "Come back! You will regret this!" Live-action television drama, realistic, cinematic, clear voices, no captions.')}
img,p=P[k]; t=time.time()
path=s.post(host+"/gradio_api/upload",files={"files":("a.webp",open(f"s/{img}.webp","rb"),"image/webp")},timeout=60).json()[0]
ev=s.post(host+"/gradio_api/call/"+name,json={"data":[p,{"path":path,"meta":{"_type":"gradio.FileData"}},896,512,secs,42,"conv",False,True,False]},timeout=60).json()["event_id"]; kind=""
with s.get(f"{host}/gradio_api/call/{name}/{ev}",stream=True,timeout=300) as g:
    for l in g.iter_lines(decode_unicode=True):
        if l.startswith("event:"): kind=l[6:].strip()
        elif l.startswith("data:") and kind in("complete","error"):
            m=re.search(r'"url": "([^"]+)"',l); print("RES",round(time.time()-t),kind,"" if m else l[:600],flush=True)
            if m: open(f"q{tag}.mp4","wb").write(s.get(m.group(1),timeout=120).content); subprocess.run(["gh","release","upload","plottwist-probe",f"q{tag}.mp4","--clobber"])
            break
