"""Films one typed action in an original on the free server, the way the app asks for it (data/Scene.kt, pov)."""
import sys,time,subprocess,zipfile,re,requests
n,who,tag,look,place,typed=sys.argv[1:7]; f=f"e{n}-stills-{who}_calm.zip"
subprocess.run(["gh","release","download","plottwist-takes","-p",f],check=True); zipfile.ZipFile(f).extractall("s"); subprocess.run(["ffmpeg","-v","error","-y","-i",f"s/{who}_calm.png","-vf","scale=512:-2,crop=512:min(ih\\,896),scale=512:896","-q:v","3","a.jpg"],check=True)
p=(f"First-person point of view, the camera is the viewer's own eyes and keeps moving naturally with them. The picture shows the {look}, in {place}. The scene continues from this picture in one take. The viewer does this now: \"{typed}\". "
   f"The viewer's own hands come into the picture when the action needs them, the action is clearly seen from start to finish, and it changes the place. The person in front of the viewer reacts at once with the whole body and face. Nobody speaks, only real sounds of the action, breathing and the room. Live-action television drama, everyone is a fully clothed adult, realistic, cinematic light, natural acting, no captions.")
host="https://upsampler-ltx-2-5.hf.space"; s=requests.Session(); t=time.time()
path=s.post(host+"/gradio_api/upload",files={"files":("a.jpg",open("a.jpg","rb"),"image/jpeg")},timeout=60).json()[0]
ev=s.post(host+"/gradio_api/call/generate_video",json={"data":[p,{"path":path,"meta":{"_type":"gradio.FileData"}},896,512,5,42,"conv",False,True,True]},timeout=60).json()["event_id"]; kind=""
with s.get(f"{host}/gradio_api/call/generate_video/{ev}",stream=True,timeout=300) as g:
    for l in g.iter_lines(decode_unicode=True):
        if l.startswith("event:"): kind=l[6:].strip()
        elif l.startswith("data:") and kind in("complete","error"):
            m=re.search(r'"url": "([^"]+)"',l); print("RES",round(time.time()-t),kind,"" if m else l[:600],flush=True)
            if m: open(f"pov{tag}.mp4","wb").write(s.get(m.group(1),timeout=120).content); subprocess.run(["gh","release","upload","plottwist-probe",f"pov{tag}.mp4","--clobber"])
            break
# try 2
