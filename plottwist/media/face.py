"""Moves a whole face with a voice: brows, cheeks, jaw and small turns of the head. Audio becomes motion with JoyVASA, and LivePortrait
redraws the filmed face with that motion, so the actor's body, hair and light stay as they were filmed. Everything runs on a plain processor."""
import cv2, numpy as np, onnxruntime as ort
LIPS=[6,12,14,17,19,20]; EYES=[11,13,15,16,18]; rad=np.pi/180
def rot(p,y,r):
    x,y,z=[float(v)*rad for v in(p,y,r)]; c,s=np.cos,np.sin
    X=np.array([[1,0,0],[0,c(x),-s(x)],[0,s(x),c(x)]]); Y=np.array([[c(y),0,s(y)],[0,1,0],[-s(y),0,c(y)]]); Z=np.array([[c(z),-s(z),0],[s(z),c(z),0],[0,0,1]]); return (Z@Y@X).T
def degree(p): e=np.exp(p-p.max()); return float((e/e.sum()*np.arange(66)).sum()*3-97.5)
def smooth(x,k):   # a short weighted average over time, along the first axis
    g=np.hanning(2*k+3)[1:-1]; g/=g.sum(); n=len(x); return np.stack([sum(g[j+k]*x[min(max(0,i+j),n-1)] for j in range(-k,k+1)) for i in range(n)])
D="/dense_motion_network/"; GRID,FLOW,HIDE,MOVED=D+"GridSample_output_0",D+"Transpose_1_output_0",D+"Sigmoid_output_0","/GridSample_output_0"; MID=[GRID,D+"Concat_1_output_0",D+"Reshape_1_output_0",D+"Reshape_2_output_0"]
class Warp:
    """The drawing model, cut in four. OpenVINO runs the two heavy parts several times faster, but does not know the light steps between them."""
    def __init__(s,src):
        import onnx, openvino as ov
        from onnx.utils import Extractor
        m=onnx.load(src)
        for n in m.graph.node:   # these steps only run on a plain processor under a later standard, where one word is spelled differently
            if n.op_type=="GridSample":
                for a in n.attribute:
                    if a.name=="mode": a.s=b"linear"
        m.opset_import[0].version=20; m.ir_version=max(m.ir_version,9); e=Extractor(m); part=lambda i,o:e.extract_model(i,o).SerializeToString(); light=lambda b:ort.InferenceSession(b,providers=["CPUExecutionProvider"])
        cfg={"PERFORMANCE_HINT":"LATENCY","INFERENCE_PRECISION_HINT":"bf16" if "amx_bf16" in open("/proc/cpuinfo").read() else "f32"}; core=ov.Core(); heavy=lambda b:core.compile_model(core.read_model(b),"CPU",cfg)
        s.a=light(part(["feature_3d","kp_driving","kp_source"],MID)); s.b=heavy(part(["feature_3d"]+MID,[FLOW,HIDE])); s.c=light(part(["feature_3d",FLOW],[MOVED])); s.d=heavy(part([MOVED,HIDE],["out"]))
    def __call__(s,f,dst,src):
        x={"feature_3d":f,"kp_driving":dst,"kp_source":src}; d=dict(zip(MID,s.a.run(MID,{i.name:x[i.name] for i in s.a.get_inputs()}))); d["feature_3d"]=f
        b=s.b({i.any_name:d[i.any_name] for i in s.b.inputs}); return s.d({MOVED:s.c.run([MOVED],{"feature_3d":f,FLOW:b[0]})[0],HIDE:b[1]})[0]
class Motion:
    def __init__(s,d):
        s.ear=ort.InferenceSession(d+"/joyvasa_audio_feat.onnx",providers=["CPUExecutionProvider"]); s.step=ort.InferenceSession(d+"/joyvasa_denoise_step.onnx",providers=["CPUExecutionProvider"]); s.z=np.load(d+"/joyvasa_runtime.npz")
    def act(s,w,fps=24,seed=1,scale=1.2):
        """w is the voice at 16000 Hz. Gives the expression, turn and shift of the face for every picture."""
        z=s.z; g=np.random.default_rng(seed); n=len(w); parts=int(np.ceil(n/64000)); w=np.pad(w,(0,parts*64000-n)).astype("f"); pm=z["start_motion_feat"].astype("f"); pa=z["start_audio_feat"].astype("f"); first=None; out=[]
        A,B,C=z["alphas"],z["alpha_bars"],z["sigmas_inflex"]
        for k in range(parts):
            a=s.ear.run(None,{"audio":w[None,k*64000:(k+1)*64000]})[0]; null=np.repeat(z["null_audio_feat"],100,1).astype("f")
            if first is None: first=g.standard_normal((1,100,73)).astype("f")
            x=first
            for t in range(50,0,-1):
                f=lambda c:s.step.run(None,{"motion_feat":x.astype("f"),"audio_feat":c,"prev_motion_feat":pm,"prev_audio_feat":pa,"step":np.array([t],np.int64)})[0][:,-100:]
                u=f(null); q=u+scale*(f(a)-u); e=g.standard_normal(x.shape) if t>1 else 0
                x=(1-B[t-1])*np.sqrt(A[t])/(1-B[t])*x+(1-A[t])*np.sqrt(B[t-1])/(1-B[t])*q+C[t]*e
            x=x.astype("f"); out.append(x[0]); pm=x[:,-10:]; pa=a[:,-10:]
        m=np.concatenate(out)[:max(2,int(n/640))]; u=lambda k,a,b:m[:,a:b]*(z[f"tpl_max_{k}"]-z[f"tpl_min_{k}"])+z[f"tpl_min_{k}"]
        r=np.concatenate([m[:,:63]*z["tpl_std_exp"]+z["tpl_mean_exp"],u("pitch",67,68),u("yaw",68,69),u("roll",69,70),u("t",64,67)],1)
        N=int(n/16000*fps); at=np.arange(N)*25/fps; i=np.clip(at.astype(int),0,len(r)-1); j=np.minimum(i+1,len(r)-1); q=(at-i)[:,None].clip(0,1); return r[i]*(1-q)+r[j]*q
class Face:
    def __init__(s,d):
        o=lambda f:ort.InferenceSession(f,providers=["CPUExecutionProvider"]); s.look=o(d+"/appearance_feature_extractor.onnx"); s.pose=o(d+"/motion_extractor.onnx"); s.stitch=o(d+"/stitching.onnx"); s.warp=Warp(d+"/warping_spade.onnx")
        m=np.zeros((512,512),"f"); cv2.rectangle(m,(70,60),(442,452),1,-1); s.mask=cv2.GaussianBlur(m,(0,0),22)
    def crop(s,box):
        x1,y1,x2,y2=box; h=y2-y1; w=x2-x1; q=2.3*max(w*.96,h*.80); cx=(x1+x2)/2; cy=y1+h*.58-.125*q; k=512/q; return np.float32([[k,0,-(cx-q/2)*k],[0,k,-(cy-q/2)*k]])
    def draw(s,f,box,m,rest,gain=1.0,lips=1.3,head=.8):
        """f is a filmed picture. m is one row from Motion.act and rest its average row, so that only the change counts."""
        M=s.crop(box); c=cv2.warpAffine(f,M,(512,512),flags=cv2.INTER_AREA,borderMode=cv2.BORDER_REPLICATE); x=cv2.cvtColor(cv2.resize(c,(256,256),interpolation=cv2.INTER_AREA),cv2.COLOR_BGR2RGB).transpose(2,0,1)[None].astype("f")/255
        p,y,r,t,e,k,kp=s.pose.run(None,{"img":x}); p,y,r=degree(p[0]),degree(y[0]),degree(r[0]); e=e.reshape(21,3); kp=kp.reshape(21,3); k=float(k[0,0]); t=t[0]
        src=k*(kp@rot(p,y,r)+e); src[:,:2]+=t[:2]; d=(m[:63]-rest[:63]).reshape(21,3); n=e+gain*d; n[LIPS]=(m[:63].reshape(21,3)+(lips-1)*d)[LIPS] if lips else e[LIPS]; n[EYES]=e[EYES]+.25*d[EYES]   # the filmed eyes already blink
        a=(m[63:66]-rest[63:66])*head; dst=k*(kp@rot(p+a[0],y+a[1],r+a[2])+n); dst[:,:2]+=t[:2]
        z=s.stitch.run(None,{"input":np.concatenate([src.ravel(),dst.ravel()])[None].astype("f")})[0][0]; dst=dst+z[:63].reshape(21,3); dst[:,:2]+=z[63:65]
        o=s.warp(s.look.run(None,{"img":x})[0],dst[None].astype("f"),src[None].astype("f"))[0].clip(0,1).transpose(1,2,0)[...,::-1]*255
        h,w=f.shape[:2]; back=cv2.WARP_INVERSE_MAP|cv2.INTER_CUBIC; q=cv2.warpAffine(o.astype("f"),M,(w,h),flags=back); a=cv2.warpAffine(s.mask,M,(w,h),flags=cv2.WARP_INVERSE_MAP|cv2.INTER_LINEAR)[...,None]; return (f*(1-a)+q*a).clip(0,255).astype("uint8")
