#!/bin/bash
# Times photo-real picture models on a plain build server.
set -x; M=$1; pip install -q huggingface_hub
U=$(gh api repos/leejet/stable-diffusion.cpp/releases/latest --jq '.assets[].browser_download_url' | grep -iE 'linux.*x86_64.*zip' | grep -viE 'vulkan|rocm|cuda' | head -1); gh api repos/leejet/stable-diffusion.cpp/releases/latest --jq '.assets[].name'
curl -sL "$U" -o sd.zip; unzip -q sd.zip -d sd; S=$(find sd -name sd-cli -o -name sd | head -1); chmod +x $S; export LD_LIBRARY_PATH=$(dirname $S); lscpu | grep "Model name"
python3 - <<'P'
from huggingface_hub import list_repo_files as l
for r in ("manishdashsharma/flux2-klein-4b-gguf","leejet/Z-Image-Turbo-GGUF","Comfy-Org/z_image_turbo"):
    try: print(r,l(r))
    except Exception as e: print(r,e)
P
P1="Cinematic film still from a modern television drama. Medium close-up portrait of a 32 year old Latina woman with long dark wavy hair, cream blouse and blazer, standing in a luxury penthouse at night with city lights behind her, looking just past the camera with a tense expression, mouth closed. Natural skin with visible pores and fine lines, light makeup, shot on ARRI Alexa, 50mm lens, shallow depth of field, soft practical light."
P2="Cinematic film still from a modern television drama. Medium close-up portrait of a 38 year old South Asian man with dark curly hair and short beard, charcoal suit, standing in a luxury penthouse at night, looking just past the camera, mouth closed. Natural skin with visible pores and fine lines, shot on ARRI Alexa, 50mm lens, shallow depth of field, soft practical light."
P3="Cinematic film still from a modern television drama. The woman from image 1 and the man from image 2 stand face to face, very close, in a luxury penthouse at night, seen from the side, both faces visible in profile, tension between them. Natural skin with visible pores, shot on ARRI Alexa, 50mm lens."
mkdir out
if [ $M = klein ]; then hf download manishdashsharma/flux2-klein-4b-gguf flux-2-klein-4b-q8_0.gguf Qwen3-4B-Q4_K_S.gguf flux2-vae.safetensors --local-dir m
 A="--diffusion-model m/flux-2-klein-4b-q8_0.gguf --llm m/Qwen3-4B-Q4_K_S.gguf --vae m/flux2-vae.safetensors --cfg-scale 1.0 --steps 4 --diffusion-fa -v"
else F=$(python3 -c "from huggingface_hub import list_repo_files as l;f=[x for x in l('leejet/Z-Image-Turbo-GGUF') if x.endswith('.gguf')];print(sorted(f,key=lambda x:('Q5' not in x,'Q4_K' not in x and 'q4_k' not in x))[0])"); hf download leejet/Z-Image-Turbo-GGUF $F --local-dir m; hf download manishdashsharma/flux2-klein-4b-gguf Qwen3-4B-Q4_K_S.gguf --local-dir m; hf download Comfy-Org/z_image_turbo split_files/vae/ae.safetensors --local-dir m
 A="--diffusion-model m/$F --llm m/Qwen3-4B-Q4_K_S.gguf --vae m/split_files/vae/ae.safetensors --cfg-scale 1.0 --steps 8 --diffusion-fa -v"; fi
g() { o=$1; shift; s=$(date +%s); $S $A -W 576 -H 960 -o out/$M-$o.png "$@" 2>&1 | grep -iE "error|s/it|taking|completed|unknown" | tail -12; echo "TIME $o $(( $(date +%s)-s ))"; gh release upload plottwist-probe out/$M-$o.png --clobber; }
g woman -p "$P1" -s 11; g man -p "$P2" -s 12
[ $M = klein ] && g two -p "$P3" -s 13 -r out/klein-woman.png -r out/klein-man.png
true
