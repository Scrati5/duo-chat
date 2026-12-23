"""Measures what one viewer gets for free: films scenes on a public ZeroGPU Space with plain HTTP until it says no."""
import json,sys,time,subprocess,zipfile,re,requests
space,name,enh=sys.argv[1],sys.argv[2],sys.argv[3]=="1"; tag=sys.argv[4]
subprocess.run(["gh","release","download","plottwist-media","-p","2.zip"],check=True); zipfile.ZipFile("2.zip").extractall("s")
host="https://"+re.sub(r"[^a-z0-9]+","-",space.lower())+".hf.space"; s=requests.Session()
END=" Live-action television drama, realistic, cinematic light, natural acting, clear voices, no captions."
T=[("two","A woman with long wavy brown hair and a bearded man stand face to face. The woman does this: slap him and grab the letter. The man reacts in shock."+END,4),
("hero","A woman with long wavy brown hair does this: burst into tears, tear up the contract and throw it in the air."+END,4),
("villain","The person says coldly, staring: \"You should have stayed gone. Everything you love belongs to me now.\""+END,5),
("two","The couple does this: kiss while the building behind them catches fire."+END,4),
("love","The man leans closer and whispers: \"I knew who you were from the very first night.\""+END,5)]
for k in range(14):
    img,p,d=T[k%5]; t=time.time()
    path=s.post(host+"/gradio_api/upload",files={"files":("a.webp",open(f"s/{img}.webp","rb"),"image/webp")},timeout=60).json()[0]
    r=s.post(host+"/gradio_api/call/"+name,json={"data":[p,{"path":path,"meta":{"_type":"gradio.FileData"}},768,448,d,42,"conv",False,True,enh]},timeout=60)
    if r.status_code!=200: print(r.status_code,r.text[:300]); break
    ev=r.json()["event_id"]; kind="";url=None
    with s.get(f"{host}/gradio_api/call/{name}/{ev}",stream=True,timeout=300) as g:
        for l in g.iter_lines(decode_unicode=True):
            if l.startswith("event:"): kind=l[6:].strip()
            elif l.startswith("data:") and kind in("complete","error"):
                m=re.search(r'"url": "([^"]+)"',l); url=m and m.group(1); print("RES",k,round(time.time()-t),kind,"" if url else l[:600],flush=True); break
    if not url: break
    if k<5:
        out=f"q{tag}_{k}.mp4"; open(out,"wb").write(s.get(url,timeout=120).content); subprocess.run(["gh","release","upload","plottwist-probe",out,"--clobber"])
