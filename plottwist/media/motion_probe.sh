#!/bin/bash
# Compares ways to bring a photo-real still to life on a plain build server.
set -x; M=$1; gh release download plottwist-probe -p klein-woman.png -O w.png
up() { gh release upload plottwist-probe "$1" --clobber; }
if [ $M = wan ]; then
 pip install -q huggingface_hub
 U=$(gh api repos/leejet/stable-diffusion.cpp/releases/latest --jq '.assets[].browser_download_url' | grep -iE 'linux.*x86_64.*zip' | grep -viE 'vulkan|rocm|cuda' | head -1); curl -sL "$U" -o sd.zip; unzip -q sd.zip -d sd; S=$(realpath $(find sd -type f \( -name sd-cli -o -name sd \) | head -1)); chmod +x $S; export LD_LIBRARY_PATH=$(dirname $S)
 python3 - <<'P'
from huggingface_hub import list_repo_files as l, HfApi, hf_hub_download as d
import re,json
def pick(r,*pats):
    f=l(r); print(r,f)
    for p in pats:
        g=[x for x in f if re.search(p,x,re.I)]
        if g: return d(r,sorted(g)[0])
print([m.id for m in HfApi().list_models(search="Wan2.2-TI2V-5B-Turbo")],[m.id for m in HfApi().list_models(search="FastWan2.2-TI2V-5B")])
o={"m":pick("hum-ma/Wan2.2-TI2V-5B-Turbo-GGUF",r"Q8_0.*gguf",r"Q6.*gguf",r"Q5.*gguf",r"gguf"),"v":pick("Comfy-Org/Wan_2.2_ComfyUI_Repackaged",r"wan2\.2_vae"),"t":pick("city96/umt5-xxl-encoder-gguf",r"Q8_0",r"Q5_K_M")}
open("p.env","w").write("".join(f"{k.upper()}F={v}\n" for k,v in o.items()))
P
 . ./p.env; cat p.env
 s=$(date +%s); $S -M vid_gen --diffusion-model $MF --vae $VF --t5xxl $TF -i w.png -p "The woman looks straight into the camera and talks quietly in conversation, blinking, small natural head movements. Slow cinematic push-in, subtle handheld, realistic motion, shallow depth of field, film still." --cfg-scale 1.0 --steps 4 --sampling-method euler -W 480 -H 832 --video-frames 49 --fps 24 --flow-shift 5 --diffusion-fa --vae-tiling -v -o wan.avi 2>&1 | grep -v '|' | tail -60
 echo "TIME wan $(( $(date +%s)-s ))"; ls -la; ffmpeg -v error -y -i wan.avi -c:v libx264 -crf 18 -pix_fmt yuv420p motion-wan.mp4; up motion-wan.mp4
else
 pip install -q torch --index-url https://download.pytorch.org/whl/cpu; pip install -q tiktoken diffusers "transformers<5" accelerate sentencepiece protobuf safetensors
 cd plottwist/media; python3 generate.py 1 embed || exit 1
 python3 - <<'P'
import sys; sys.argv=["g","1","x"]
import generate as g, time
from PIL import Image
c=g.Clips("emb.pt"); im=Image.open("../../w.png").convert("RGB")
for w,h in ((512,832),(384,640),(640,1056)):
    g.W,g.H=w,h; t=time.time(); c.make(im.resize((w,int(960*w/576))).crop((0,0,w,h)),"talk_calmwoman",5,f"motion-ltx{w}.mp4",49); print("TIME",w,time.time()-t,flush=True)
    import subprocess; subprocess.run(["gh","release","upload","plottwist-probe",f"motion-ltx{w}.mp4","--clobber"])
P
fi
