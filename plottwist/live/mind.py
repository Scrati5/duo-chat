"""Checks what the downloadable model answers to the prompts of the app (live/Lines.kt), and how fast, on a plain processor."""
import subprocess, time
R="litert-community/gemma-4-E2B-it-litert-lm"; F="gemma-4-E2B-it.litertlm"
print(subprocess.run("litert-lm run --help",shell=True,capture_output=True,text=True).stdout[:3500],flush=True)
P='''You are Iris Calloway in "The Memory Broker", a filmed drama. Story: You sold one memory, years ago, and you do not know which. Tonight you have come to buy it back, and the woman behind the counter is begging you not to.
Other characters: Dorian Voss, Pip Sandoval. You are talking face to face with someone who sold a memory and forgot it. You call them "you" and never a name.
What has just happened, oldest first:
Iris: We're closed. Oh. It's you.
Iris: You don't remember me, do you? What exactly do you remember?
Your mood: quiet. The scene must soon reach this decision: The vial is warm. What do you do?
They now say to you: "%s"
Answer as Iris Calloway, out loud, in one or two short natural spoken sentences, 30 words at most. React to exactly what they said, and answer a question if they asked one. Stay in the scene and in character, invent nothing that ends the story, and do not decide for them. Keep it suitable for age 13.
Start with one word for how their words made you feel, WARM, COLD or OTHER, then a colon, then only the words you speak.'''
for said in ("Are you afraid of him?","I remember your laugh.","Stop lying to me and hand it over!","What's your favourite pizza?","Did we use to be in love?"):
    t=time.time(); r=subprocess.run(["litert-lm","run",f"--from-huggingface-repo={R}",F,"--backend=cpu","--prompt",P%said],capture_output=True,text=True,timeout=900)
    print("###",said,"|",round(time.time()-t,1),"s |",r.stdout.strip()[-700:],"|",r.stderr.strip()[-600:] if r.returncode else "",flush=True)
