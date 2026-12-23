"""Checks what the downloadable model answers to the prompts of the app (live/Lines.kt), and how fast, on a plain processor."""
import re, subprocess, time
R="litert-community/gemma-4-E2B-it-litert-lm"; F="gemma-4-E2B-it.litertlm"
ASK=re.search(r'return """(.*?)"""',open("plottwist/app/src/main/java/com/scrat/plottwist/live/Lines.kt").read(),re.S)[1]
def prompt(n,who,mood,past,question,said):
    s=open(f"plottwist/content/originals/{n}.txt").read(); g=lambda k:re.search(rf"^{k} (.+)$",s,re.M)[1]
    cast={k:g(w).split("|")[0] for k,w in zip("LVF",("LOVE","VILLAIN","FRIEND"))}
    t=ASK
    for a,b in {"${me.name}":cast[who],"${o.title}":g("TITLE"),"${who(o, who)}":" Who you are, and what you keep to yourself: "+g("KNOWS_"+who),"${o.you}":g("YOU"),"${o.logline}":g("LOGLINE"),
        "${o.cast.filterKeys { it != who }.values.joinToString { it.name }}":", ".join(v for k,v in cast.items() if k!=who),'${j.said.takeLast(16).joinToString("\\n")}':"\n".join(past),"$mood":mood,"${ep.question}":question,"${said.take(300)}":said}.items(): t=t.replace(a,b)
    assert "$" not in t,t
    return t
A=("03","L","quiet",["Iris: We're closed. Oh. It's you.","Iris: You don't remember me, do you? What exactly do you remember?"],"The vial is warm. What do you do?")
B=("04","L","soft",["Julian: Oh, my love. You were doing so well.","Julian: I'm not a monster. I get lonely, that's all. Haven't I been good to you?"],"The bell is within reach. So is his hand.")
C=("12","V","tense",["Colonel: Sit down, sit down. Shot him clean through the, where was he shot?","Colonel: You're looking at me as though I'm a fool. Out with it. What have you spotted?"],"Who do you believe?")
for scene,said in ((A,"Are you afraid of him?"),(A,"I remember your laugh."),(A,"Stop lying to me and hand it over!"),(A,"What's your favourite pizza?"),(A,"Did we use to be in love?"),(B,"How old are you really?"),(B,"You have been good to me. I still want you to go."),(C,"He wasn't shot. You're covering for somebody."),(C,"Can I have some of that brandy?")):
    t=time.time(); r=subprocess.run(["litert-lm","run",f"--from-huggingface-repo={R}",F,"--backend=cpu","--prompt",prompt(*scene,said)],capture_output=True,text=True,timeout=900)
    print("###",said,"|",round(time.time()-t,1),"s |",r.stdout.strip().split("\n")[-1][-500:],"|",r.stderr.strip()[-600:] if r.returncode else "",flush=True)
