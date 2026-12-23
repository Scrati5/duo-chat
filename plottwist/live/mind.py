"""Checks what the downloadable model answers to the prompts of the app (live/Lines.kt), and how fast, on a plain processor."""
import re, subprocess, time
R="litert-community/gemma-4-E2B-it-litert-lm"; F="gemma-4-E2B-it.litertlm"
E4=("litert-community/gemma-4-E4B-it-litert-lm","gemma-4-E4B-it.litertlm")
ASK=re.search(r'fun prompt\(.*?"""(.*?)"""',open("plottwist/app/src/main/java/com/scrat/plottwist/live/Lines.kt").read(),re.S)[1]
def prompt(n,who,mood,past,said):
    s=open(f"plottwist/content/originals/{n}.txt").read(); g=lambda k:re.search(rf"^{k} (.+)$",s,re.M)[1]; t=ASK
    for a,b in {"${who(o, who)}":g("KNOWS_"+who)+"\n\n","${o.cast.getValue(who).name}":g({"L":"LOVE","V":"VILLAIN","F":"FRIEND"}[who]).split("|")[0],"${o.title}":g("TITLE"),"${o.you}":g("YOU"),"$mood":mood,
        '${j.said.takeLast(12).joinToString("\\n")}':"\n".join(past),"${said.take(300)}":said}.items(): t=t.replace(a,b)
    assert "$" not in t,t
    return t
SRC=open("plottwist/app/src/main/java/com/scrat/plottwist/live/Lines.kt").read(); SCENE=re.search(r'private fun scene\(.*?"""(.*?)"""',SRC,re.S)[1]
def deed(n,who,past,did,f="deed"):
    s=open(f"plottwist/content/originals/{n}.txt").read(); g=lambda k:re.search(rf"^{k} (.+)$",s,re.M)[1]; t=SCENE+re.search(r'fun '+f+r'\(.*?"""(.*?)"""',SRC,re.S)[1]
    for a,b in {"${who(o, who)}":g("KNOWS_"+who)+"\n\n","${o.cast.getValue(who).name}":g({"L":"LOVE","V":"VILLAIN","F":"FRIEND"}[who]).split("|")[0],"${o.title}":g("TITLE"),"${o.you}":g("YOU"),"${o.logline}":g("LOGLINE"),
        '${j.said.takeLast(12).joinToString("\\n")}':"\n".join(past),"${did.take(300)}":did}.items(): t=t.replace(a,b)
    assert "$" not in t,t
    return t
def ask(p,repo=R,file=F):
    return subprocess.run(["litert-lm","run",f"--from-huggingface-repo={repo}",file,"--backend=cpu","--prompt",p],capture_output=True,text=True,timeout=900)
A=("03","L","quiet",["Iris: We're closed. Oh. It's you.","Iris: You don't remember me, do you? What exactly do you remember?"])
B=("04","L","soft",["Julian: Oh, my love. You were doing so well.","Julian: I'm not a monster. I get lonely, that's all. Haven't I been good to you?"])
C=("12","V","tense",["Colonel: Sit down, sit down. Shot him clean through the, where was he shot?","Colonel: You're looking at me as though I'm a fool. Out with it. What have you spotted?"])
D=("01","L","whisper",["Nora: Oh thank God. Please don't hang up. There's someone downstairs.","Nora: He cut the lights. I'm in the kitchen now. Who am I talking to?"])
if __name__=="__main__":
    for r,f in ((R,F),E4): print("### size",f,subprocess.run(f"curl -sIL https://huggingface.co/{r}/resolve/main/{f} | grep -i content-length | tail -1",shell=True,capture_output=True,text=True).stdout.strip(),flush=True)
    for name,m in (("small",(R,F)),("big",E4)):
        for k in range(8):   # the download can fail for a while
            if ask("Say hello.",*m).returncode==0: break
            time.sleep(45)
        P3=["Iris: We're closed. Oh. It's you.","Iris: This is the memory you sold me. Please don't drink it."]; P4=["Augusta: Nine chairs, eight Harrows. You have until the candles burn down.","Julian: It's only a game, love."]; P1=["Nora: He cut the lights. I'm in the kitchen now.","Cole: Long night, huh? I brought you a coffee."]
        for q in (deed("03","L",P3,"I smash the vial on the floor and run out the door"),deed("04","V",P4,"throw my wine in her face"),deed("01","V",P1,"I kiss him"),deed("01","V",P1,"I order a pizza and dance on the desk"),
                  deed("04","L",P4+["The viewer did this: throw my wine in Augusta's face","Then: You see her smile for the first time tonight."],"","finale")):
            t=time.time(); r=ask(q,*m); print("###",name,"|",round(time.time()-t,1),"s |",r.stdout.strip()[-900:],"|",r.stderr.strip()[-300:] if r.returncode else "",flush=True)
