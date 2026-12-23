import sys, time, torch, os, gc, traceback
which=sys.argv[1]; os.makedirs("out",exist_ok=True)
torch.set_num_threads(os.cpu_count())
print("cpu", os.cpu_count(), open('/proc/cpuinfo').read().split('model name')[1].split('\n')[0], flush=True)
P=["cinematic still from a glossy vertical drama series, close-up portrait of a 28 year old woman, dark wavy hair, emerald satin evening gown with sleeves, tearful angry eyes, luxury penthouse at night, city lights bokeh, dramatic rim light, 85mm, photorealistic",
   "cinematic still from a glossy vertical drama series, medium shot of a 34 year old man in a black tailored suit, sharp jaw, cold stare, rainy street at night, neon reflections, shallow depth of field, photorealistic",
   "cinematic still from a glossy vertical drama series, a man in a black suit and a woman in a red gown facing each other in a tense argument, grand ballroom, chandeliers, photorealistic"]
def t(label,f):
    a=time.time(); r=f(); print(f"TIME {label} {time.time()-a:.1f}s",flush=True); return r
if which=="dream":
    from diffusers import DiffusionPipeline
    p=DiffusionPipeline.from_pretrained("SimianLuo/LCM_Dreamshaper_v7",torch_dtype=torch.float32)
    for i,x in enumerate(P):
        t("dream",lambda:p(x,width=512,height=768,num_inference_steps=5,guidance_scale=8.0,generator=torch.manual_seed(i)).images[0]).save(f"out/dream{i}.jpg",quality=92)
if which=="xl":
    from diffusers import StableDiffusionXLPipeline, DPMSolverMultistepScheduler
    p=StableDiffusionXLPipeline.from_pretrained("SG161222/RealVisXL_V5.0_Lightning",torch_dtype=torch.bfloat16,variant="fp16",use_safetensors=True)
    p.scheduler=DPMSolverMultistepScheduler.from_config(p.scheduler.config,algorithm_type="sde-dpmsolver++",use_karras_sigmas=True)
    p.vae.to(torch.float32)
    p.vae.enable_tiling()
    for i,x in enumerate(P):
        def g():
            lat=p(x,width=640,height=960,num_inference_steps=5,guidance_scale=1.0,generator=torch.manual_seed(i),output_type="latent").images
            im=p.vae.decode(lat.float()/p.vae.config.scaling_factor).sample
            return p.image_processor.postprocess(im)[0]
        t("xl",g).save(f"out/xl{i}.jpg",quality=92)
if which=="ltx":
    from diffusers import LTXImageToVideoPipeline, LTXVideoTransformer3DModel, AutoencoderKLLTXVideo
    from diffusers.utils import export_to_video
    from transformers import T5EncoderModel, T5Tokenizer
    from PIL import Image
    from diffusers import DiffusionPipeline
    d=DiffusionPipeline.from_pretrained("SimianLuo/LCM_Dreamshaper_v7",torch_dtype=torch.float32)
    ims=[d(x,width=512,height=768,num_inference_steps=5,guidance_scale=8.0,generator=torch.manual_seed(i)).images[0] for i,x in enumerate(P)]
    del d; gc.collect()
    B="Lightricks/LTX-Video"
    te=T5EncoderModel.from_pretrained(B,subfolder="text_encoder",torch_dtype=torch.bfloat16,low_cpu_mem_usage=True); tk=T5Tokenizer.from_pretrained(B,subfolder="tokenizer")
    from diffusers import FlowMatchEulerDiscreteScheduler
    M=["The woman's eyes fill with tears, she slowly shakes her head and speaks angrily, hair moving slightly. Slow cinematic push-in, realistic motion.",
       "The man walks slowly toward the camera in the rain, lips moving as he speaks coldly. Handheld cinematic camera, realistic motion.",
       "The man steps closer to the woman, she turns her face away, chandeliers sparkle. Slow cinematic orbit, realistic motion."]
    pipe=LTXImageToVideoPipeline.from_pretrained(B,text_encoder=te,tokenizer=tk,transformer=None,vae=None)
    emb=[t("t5",lambda:pipe.encode_prompt(m,do_classifier_free_guidance=False,device="cpu",dtype=torch.bfloat16)) for m in M]
    del te; pipe.text_encoder=None; gc.collect()
    from huggingface_hub import hf_hub_download, list_repo_files
    print([f for f in list_repo_files(B) if f.endswith("safetensors") and "/" not in f],flush=True)
    f=hf_hub_download(B,"ltxv-2b-0.9.8-distilled.safetensors")
    cfg="Lightricks/LTX-Video-0.9.5"
    for dt in (torch.bfloat16,torch.float32):
        try:
            tr=LTXVideoTransformer3DModel.from_single_file(f,config=cfg,subfolder="transformer",torch_dtype=dt)
            vae=AutoencoderKLLTXVideo.from_single_file(f,config=cfg,subfolder="vae",torch_dtype=torch.float32)
            pipe=LTXImageToVideoPipeline(scheduler=FlowMatchEulerDiscreteScheduler.from_pretrained(cfg,subfolder="scheduler"),vae=vae,text_encoder=None,tokenizer=tk,transformer=tr)
            vae.enable_tiling()
            for i in range(3 if dt==torch.bfloat16 else 1):
                pe,pm,_,_=emb[i]
                def g():
                    return pipe(image=ims[i],prompt_embeds=pe.to(dt),prompt_attention_mask=pm,width=512,height=768,num_frames=73,frame_rate=24,
                      timesteps=[1000,993,987,981,975,909,725,421],guidance_scale=1.0,decode_timestep=0.05,decode_noise_scale=0.025,generator=torch.manual_seed(i),output_type="latent").frames
                lat=t(f"ltx-denoise-{dt}",g)
                def dec():
                    l=pipe._denormalize_latents(lat,vae.latents_mean,vae.latents_std,vae.config.scaling_factor).float() if lat.ndim==5 else lat
                    n=torch.randn_like(l); l=0.975*l+0.025*n
                    v=vae.decode(l,torch.tensor([0.05]),return_dict=False)[0]
                    return pipe.video_processor.postprocess_video(v,output_type="pil")[0]
                export_to_video(t("ltx-decode",dec),f"out/ltx{i}_{str(dt)[-6:]}.mp4",fps=24)
                ims[i].save(f"out/ltxsrc{i}.jpg")
        except Exception: traceback.print_exc()
