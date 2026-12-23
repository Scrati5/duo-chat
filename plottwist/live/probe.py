"""Films one test scene on a public ZeroGPU Space with plain HTTP, the same calls the app makes."""
import json,sys,time,subprocess,zipfile,re,requests
space,name,tmpl,img=sys.argv[1:5]
P={"hero":'A handsome man in a dark room looks straight ahead, furious, points at the camera and shouts: "You lied to me! Give me that letter, now!" He then snatches a paper envelope. Tense dramatic TV series scene, cinematic light, handheld camera.',
   "two":'The two people argue. One of them slaps the other hard across the face, and the other stumbles back, shocked, holding the cheek. She says: "That was for my father." Tense dramatic TV series scene, cinematic light.'}[img]
subprocess.run(["gh","release","download","plottwist-media","-p","2.zip"],check=True); zipfile.ZipFile("2.zip").extractall("s")
host="https://"+re.sub(r"[^a-z0-9]+","-",space.lower())+".hf.space"; s=requests.Session(); t=time.time()
print(host, s.get(host+"/config",timeout=60).status_code)
up=s.post(host+"/gradio_api/upload",files={"files":("a.webp",open(f"s/{img}.webp","rb"),"image/webp")},timeout=60); print(up.status_code,up.text[:200])
fd={"path":up.json()[0],"meta":{"_type":"gradio.FileData"}}
data=[fd if x=="IMG" else P if x=="PROMPT" else x for x in json.loads(tmpl)]
r=s.post(host+"/gradio_api/call/"+name,json={"data":data},timeout=60); print(r.status_code,r.text[:300]); ev=r.json()["event_id"]
kind=""; url=None
with s.get(f"{host}/gradio_api/call/{name}/{ev}",stream=True,timeout=400) as g:
    for l in g.iter_lines(decode_unicode=True):
        if l.startswith("event:"): kind=l[6:].strip()
        elif l.startswith("data:") and kind in("complete","error"):
            print(round(time.time()-t),kind,l[:900]); m=re.search(r'"url": "([^"]+)"',l); url=m and m.group(1); break
if url:
    out=space.replace("/","_")+f"_{img}.mp4"; b=s.get(url,timeout=120); print(b.status_code,len(b.content)); open(out,"wb").write(b.content)
    subprocess.run(["ffprobe","-v","error","-show_entries","stream=codec_name,width,height,nb_frames,duration","-of","compact",out])
    subprocess.run(["gh","release","upload","plottwist-probe",out,"--clobber"])
