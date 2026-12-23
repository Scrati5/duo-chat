"""Prepares the free on-device models for the plottwist-models release: the voice, and the mouth model with its weights stored at half size."""
import subprocess, os, zipfile, tarfile, sys, urllib.request as u
import numpy as np, onnx
from onnx import helper, numpy_helper, TensorProto
def up(f):
    r=subprocess.run(["gh","release","upload","plottwist-models",f,"--clobber"],capture_output=True,text=True); print(f,os.path.getsize(f)>>20,"MB",r.stderr); assert r.returncode==0
def halve(src,dst):
    """Stores the weights as 16-bit numbers and widens them when the model loads, so it runs exactly as fast as before."""
    m=onnx.load(src); g=m.graph; casts=[]
    for i in list(g.initializer):
        a=numpy_helper.to_array(i)
        if a.dtype!=np.float32 or a.size<1024: continue
        n=i.name; g.initializer.remove(i); g.initializer.append(numpy_helper.from_array(a.astype(np.float16),n+"_h")); casts.append(helper.make_node("Cast",[n+"_h"],[n],to=TensorProto.FLOAT))
        for x in [x for x in g.input if x.name==n]: g.input.remove(x)
    nodes=list(g.node); del g.node[:]; g.node.extend(casts+nodes); onnx.save(m,dst)
if __name__=="__main__":
    B="https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/sherpa-onnx-pocket-tts-int8-2026-01-26.tar.bz2"
    u.urlretrieve(B,"p.tbz"); tarfile.open("p.tbz").extractall("p",filter="data"); d=[x for x in os.listdir("p") if not x.startswith(".")][0]
    with zipfile.ZipFile("pocket.zip","w",zipfile.ZIP_DEFLATED) as z:
        for f in "lm_flow.int8.onnx lm_main.int8.onnx encoder.onnx decoder.int8.onnx text_conditioner.onnx vocab.json token_scores.json".split(): z.write(f"p/{d}/{f}",f)
        # Voices for the catalogue shows, by gender: real recordings that were given away for this use.
        subprocess.run(["gh","release","download","plottwist-models","-p","voices.tgz","--clobber"],check=True); tarfile.open("voices.tgz").extractall("r",filter="data")
        for g,l in dict(f="p294 p301 p341 p330 p306 p333 p299 p300 p318 p361 p267 p229",m="p345 p311 p334 p360 p302 p316 p226 p254 p278 p347 p363 p287").items():
            for k,x in enumerate(l.split()): subprocess.run(["ffmpeg","-y","-v","error","-i",f"r/v/vctk__{x}_023.wav","-ac","1","-ar","24000","-t","11","-c:a","pcm_s16le",f"ref_{g}{k:02d}.wav"],check=True); z.write(f"ref_{g}{k:02d}.wav")
    up("pocket.zip"); subprocess.run(["gh","release","download","plottwist-models","-p","wav2lip_256.onnx","--clobber"],check=True); halve("wav2lip_256.onnx","mouth.onnx"); up("mouth.onnx")
    for a in("com/google/ai/edge/litertlm/litertlm-android","com/google/mlkit/genai-prompt","com/google/mlkit/genai-common"):
        try: print(a,u.urlopen(f"https://dl.google.com/dl/android/maven2/{a}/maven-metadata.xml").read().decode()[-900:])
        except Exception as e: print(a,e)
