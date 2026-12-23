"""Checks how long one free run can be, with several shots in a single take, and prints the Space's own limits."""
import json,sys,time,subprocess,zipfile,re,requests
space,name,tag,secs,k=sys.argv[1],sys.argv[2],sys.argv[3],float(sys.argv[4]),sys.argv[5]; enh=sys.argv[6]=='1'
subprocess.run(["gh","release","download","plottwist-media","-p","2.zip"],check=True); zipfile.ZipFile("2.zip").extractall("s")
host="https://"+re.sub(r"[^a-z0-9]+","-",space.lower())+".hf.space"; s=requests.Session()
P={"app":("two","The picture shows Dana, the 33 year old white woman, long dark wavy hair, and Rowan, the 35 year old white man, tousled brown hair. The scene continues from this picture. Dana does this, clearly and with big emotion: slap him and grab the letter. Rowan reacts strongly. Nobody else is there unless the action needs them. Live-action television drama for billionaire romance, everyone is a fully clothed adult, realistic, cinematic light, natural acting, clear voices, no captions."),"scene":("two",'Shot 1: a woman with long wavy brown hair slaps a bearded man across the face and says: "That was for my father." Shot 2: close-up of the bearded man, holding his cheek, furious, he says: "You have no idea what your father did." Shot 3: the woman snatches a sealed letter from his jacket and runs out into the rain at night. Live-action television drama, realistic, cinematic light, clear voices, no captions.'),
"typed":("two",'The scene continues from this picture. The woman does this: slap him, grab the letter and run out into the rain. Then the man reacts and says: "Come back! You will regret this!" Live-action television drama, realistic, cinematic, clear voices, no captions.')}
img,p=P[k]; t=time.time()
path=s.post(host+"/gradio_api/upload",files={"files":("a.webp",open(f"s/{img}.webp","rb"),"image/webp")},timeout=60).json()[0]
for n in range(9):
  t=time.time(); ev=s.post(host+"/gradio_api/call/"+name,json={"data":[p,{"path":path,"meta":{"_type":"gradio.FileData"}},896,512,5,42,"conv",secs>5,True,enh]},timeout=60).json()["event_id"]; kind=""; ok=False
  with s.get(f"{host}/gradio_api/call/{name}/{ev}",stream=True,timeout=300) as g:
      for l in g.iter_lines(decode_unicode=True):
          if l.startswith("event:"): kind=l[6:].strip()
          elif l.startswith("data:") and kind in("complete","error"):
              m=re.search(r'"url": "([^"]+)"',l); print("RES",round(time.time()-t),kind,"" if m else l[:600],flush=True)
              ok=bool(m)
              if m and n==0: open(f"q{tag}.mp4","wb").write(s.get(m.group(1),timeout=120).content); subprocess.run(["gh","release","upload","plottwist-probe",f"q{tag}.mp4","--clobber"])
              break
  if not ok: break
# Lightricks at 5 s, with and without prompt expansion
