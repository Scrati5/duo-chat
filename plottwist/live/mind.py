"""Checks what the downloadable model answers to the prompts of the app (live/Lines.kt), and how fast, on a plain processor."""
import re, subprocess, time
R="litert-community/gemma-4-E2B-it-litert-lm"; F="gemma-4-E2B-it.litertlm"
ASK=re.search(r'return """(.*?)"""',open("plottwist/app/src/main/java/com/scrat/plottwist/live/Lines.kt").read(),re.S)[1]
def prompt(n,who,mood,past,first,said):
    s=open(f"plottwist/content/originals/{n}.txt").read(); g=lambda k:re.search(rf"^{k} (.+)$",s,re.M)[1]
    cast={k:g(w).split("|")[0] for k,w in zip("LVF",("LOVE","VILLAIN","FRIEND"))}
    lines=s.split("\n"); at=next(i for i,l in enumerate(lines) if l.startswith("@") and first in l); like=[l[2:] for l in lines[at+1:at+4]]; t=ASK
    t=re.sub(r"\$\{like\[Original\.Kind\.(\w+)\].*?\}",lambda m:like[("WARM","COLD","OTHER").index(m[1])],t)
    for a,b in {"${me.name}":cast[who],"${o.title}":g("TITLE"),"${who(o, who)}":"\nAbout you: "+g("KNOWS_"+who),"${o.you}":g("YOU"),
        '${j.said.takeLast(12).joinToString("\\n")}':"\n".join(past),"$mood":mood,"${said.take(300)}":said}.items(): t=t.replace(a,b)
    assert "$" not in t,t
    return t
A=("03","L","quiet",["Iris: We're closed. Oh. It's you.","Iris: You don't remember me, do you? What exactly do you remember?"],"What exactly do you remember")
B=("04","L","soft",["Julian: Oh, my love. You were doing so well.","Julian: I'm not a monster. I get lonely, that's all. Haven't I been good to you?"],"Haven't I been good")
C=("12","V","tense",["Colonel: Sit down, sit down. Shot him clean through the, where was he shot?","Colonel: You're looking at me as though I'm a fool. Out with it. What have you spotted?"],"What have you spotted")
def ask(p,repo=R,file=F):
    return subprocess.run(["litert-lm","run",f"--from-huggingface-repo={repo}",file,"--backend=cpu","--prompt",p],capture_output=True,text=True,timeout=900)
for k in range(8):   # the download can fail for a while
    if ask("Say hello.").returncode==0: break
    time.sleep(45)
for scene,said in ((A,"Are you afraid of him?"),(A,"I remember your laugh."),(A,"Stop lying to me and hand it over!"),(A,"What's your favourite pizza?"),(A,"Did we use to be in love?"),(B,"How old are you really?"),(B,"You have been good to me. I still want you to go."),(C,"He wasn't shot. You're covering for somebody."),(C,"Can I have some of that brandy?")):
    t=time.time(); r=ask(prompt(*scene,said))
    print("###",said,"|",round(time.time()-t,1),"s |",r.stdout.strip().split("\n")[-1][-500:],"|",r.stderr.strip()[-600:] if r.returncode else "",flush=True)
r=ask(prompt(*A,"Are you afraid of him? /no_think"),"litert-community/Qwen3-0.6B","Qwen3-0.6B.litertlm"); print("### the stand-in of the self-test |",r.stdout.strip()[-600:],"|",r.stderr.strip()[-300:] if r.returncode else "",flush=True)
