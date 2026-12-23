import json,sys,urllib.request as u,time
from gradio_client import Client,handle_file
def get(x): return json.load(u.urlopen(x,timeout=40))
seen={}
for q in ["ltx-2","ltx 2.5","ltx-2.5","ltx-video","wan2.2","wan 2.2 i2v","image to video","fast video","first last frame"]:
    try:
        for s in get("https://huggingface.co/api/spaces?search="+q.replace(" ","%20")+"&sort=likes&direction=-1&limit=40&full=true&expand[]=runtime&expand[]=likes&expand[]=trendingScore"):
            r=s.get("runtime") or {}
            if r.get("stage")=="RUNNING" and "zero" in str(r.get("hardware")): seen[s["id"]]=(s.get("trendingScore",0),s.get("likes",0))
    except Exception as e: print("ERR",q,e)
ids=sorted(seen,key=lambda k:seen[k],reverse=True)
print(len(ids),"running")
for i in ids[:60]: print(i,seen[i])
want=["zerogpu-aoti/wan2-2-fp8da-aoti-faster"]+[i for i in ids if any(k in i.lower() for k in("ltx","wan","video","i2v"))][:16]
for i in dict.fromkeys(want):
    print("=====",i)
    try:
        c=Client(i,verbose=False); a=c.view_api(return_format="dict")["named_endpoints"]
        for n,e in a.items():
            if any("ideo" in json.dumps(x) for x in e["returns"]): print(n,json.dumps([(p["parameter_name"],p.get("component"),p.get("parameter_default")) for p in e["parameters"]])[:1500],"->",[r.get("component") for r in e["returns"]])
    except Exception as e: print("ERR",repr(e)[:300])
