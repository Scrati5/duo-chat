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
# Other ways to ask, tried next to the one in the app.
def facts(sc):
    n,who,mood,past,first=sc; t=open(f"plottwist/content/originals/{n}.txt").read(); g=lambda k:re.search(rf"^{k} (.+)$",t,re.M)[1]; return g({"L":"LOVE","V":"VILLAIN","F":"FRIEND"}[who]).split("|")[0],g("TITLE"),g("KNOWS_"+who),g("YOU"),"\n".join(past),mood
def two(sc,said):
    a,t,k,y,p,m=facts(sc); return f'''You are {a}. {k}
You are in a scene of the film "{t}", face to face with {y}.
{p}
They say: "{said}"

Answer them as {a}. First answer what they said, clearly, then add one small true detail from your life. Two short spoken sentences, 25 words at most. Talk like a real person, not like a poem. You keep your secret, but you may show that you have one.
Format: WARM or COLD or OTHER (how their words made you feel), a colon, then what you say.'''
def three(sc,said):
    a,t,k,y,p,m=facts(sc); return f'''{k}

You are {a}, talking to {y}. Mood: {m}.
{p}

Someone kind says: "You look tired." You could answer -> WARM: I am. It has been a long night, and I didn't expect to see you.
Someone rude says: "You're useless." You could answer -> COLD: Then go. The door works both ways.
Someone asks: "What time is it?" You could answer -> OTHER: Late. Why, is somebody waiting for you?

Now they say: "{said}" You answer, as {a}, straight to the point and with your own past in mind, in one or two short sentences ->'''
def four(sc,said):
    a,t,k,y,p,m=facts(sc); f=a.split()[-2] if a.split()[0] in("Dr.","Colonel","Sergeant") else a.split()[0]; return f'''You are {a}, an adult, in the film "{t}". {k}
You are face to face with {y}. You feel {m}.

{p}
Them: "{said}"

Say your next line. Answer their words directly, like a real person in a tense moment, in one or two short everyday sentences. If they ask a question, the first sentence answers it or refuses to. No poetry, no riddles, and do not repeat their words or your own earlier lines. If they get close to your secret, show that it hurts, but keep it.

Examples of the form, from another film:
Them: "You look tired." -> WARM: I am. You're the first person who noticed.
Them: "You're useless." -> COLD: Then find somebody better. I'll wait.
Them: "What time is it?" -> OTHER: Almost four. Why, is somebody waiting for you?

Them: "{said}" ->'''
E4=("litert-community/gemma-4-E4B-it-litert-lm","gemma-4-E4B-it.litertlm")
for name,make,m in (("four",four,(R,F)),("four, bigger",four,E4),("three, bigger",three,E4),("app, bigger",lambda sc,x:prompt(*sc,x),E4)):
  for scene,said in ((A,"Are you afraid of him?"),(A,"I remember your laugh."),(A,"Stop lying to me and hand it over!"),(A,"What's your favourite pizza?"),(A,"Did we use to be in love?"),(A,"I love you."),(B,"I trust you completely."),(B,"How old are you really?"),(B,"You have been good to me. I still want you to go."),(C,"He wasn't shot. You're covering for somebody."),(C,"Can I have some of that brandy?")):
    t=time.time(); r=ask(make(scene,said),*m); print("###",name,"|",said,"|",round(time.time()-t,1),"s |",r.stdout.strip().split("\n")[-1][-300:],"|",r.stderr.strip()[-200:] if r.returncode else "",flush=True)
