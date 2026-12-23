"""Copies the free on-device models from Hugging Face to the plottwist-models release, and lists voices to choose from."""
import subprocess,os,json,urllib.request as u
from huggingface_hub import list_repo_tree,hf_hub_download
def up(f): print(subprocess.run(["gh","release","upload","plottwist-models",f,"--clobber"],capture_output=True,text=True))
for r in("vnalex/wav2lip-256-onnx","litert-community/gemma-4-E2B-it-litert-lm","litert-community/Qwen3-0.6B","litert-community/gemma-4-E4B-it-litert-lm"):
    try: print(r,[(f.path,getattr(f,"size",0)>>20) for f in list_repo_tree(r)])
    except Exception as e: print("ERR",r,str(e)[:200])
f=[x.path for x in list_repo_tree("vnalex/wav2lip-256-onnx") if x.path.endswith(".onnx")]
for x in f: up(hf_hub_download("vnalex/wav2lip-256-onnx",x))
v=[x.path for x in list_repo_tree("kyutai/tts-voices",recursive=True) if x.path.endswith(".wav")]
from collections import Counter; print(Counter(x.split("/")[0] for x in v))
for d in("alba-mackenna","voice-zero","voice-donations","unmute-prod-website"): print(d,[x for x in v if x.startswith(d)][:90])
os.makedirs("v",exist_ok=True); import shutil
pick=[x for x in v if x.startswith(("alba-mackenna","voice-zero","vctk")) and "enhanced" not in x]
for x in pick:
    try: shutil.copy(hf_hub_download("kyutai/tts-voices",x),"v/"+x.replace("/","__"))
    except Exception as e: print(x,str(e)[:80])
subprocess.run("tar czf voices.tgz v",shell=True); print(len(pick),os.path.getsize("voices.tgz")>>20); up("voices.tgz")
for a in("com/google/ai/edge/litertlm/litertlm-android","com/google/mlkit/genai-prompt","com/google/android/gms/play-services-mlkit-face-detection"):
    try: print(a,u.urlopen(f"https://dl.google.com/dl/android/maven2/{a}/maven-metadata.xml").read().decode()[-500:])
    except Exception as e: print(a,e)
