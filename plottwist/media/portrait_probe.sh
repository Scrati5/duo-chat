#!/bin/bash
# Brings a photo-real portrait to life while it keeps looking at the viewer.
set -x; git clone -q --depth 1 https://github.com/KlingTeam/LivePortrait lp; cd lp; ls assets/examples/driving
pip install -q torch==2.5.1 torchvision==0.20.1 --index-url https://download.pytorch.org/whl/cpu; pip install -q "numpy<2" pyyaml "opencv-python-headless<4.11" scipy imageio imageio-ffmpeg lmdb tqdm rich onnxruntime onnx scikit-image albumentations matplotlib tyro pykalman pillow==10.4.0 "huggingface_hub[cli]" pydub
hf download KlingTeam/LivePortrait --local-dir pretrained_weights --exclude "*.git*" "README.md" "docs/*" "liveportrait_animals/*" >/dev/null; du -sh pretrained_weights
gh release download plottwist-probe -p klein-woman.png -O w.png
python3 - <<'P'
import pickle,glob
for f in sorted(glob.glob("assets/examples/driving/*.pkl")):
    d=pickle.load(open(f,"rb")); print(f,d.get("n_frames"),d.get("output_fps"),list(d["motion"][0].keys()) if "motion" in d else d.keys())
P
for t in talking aggrieved laugh shy; do s=$(date +%s); python3 inference.py -s w.png -d assets/examples/driving/$t.pkl --flag_force_cpu --no-flag-use-half-precision -o out 2>&1 | grep -v "it/s" | tail -25; echo "TIME $t $(( $(date +%s)-s ))"; ls out; f=$(ls -t out/*.mp4 | grep -v concat | head -1); cp $f ../portrait-$t.mp4; gh release upload plottwist-probe ../portrait-$t.mp4 --clobber; done
