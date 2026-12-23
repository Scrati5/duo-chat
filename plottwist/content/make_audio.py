"""Synthesises the score and the stings, so every sound in the app is original. Needs numpy and ffmpeg."""
import numpy as np, subprocess, os
R=32000; out=os.path.join(os.path.dirname(os.path.abspath(__file__)),"../app/src/main/res/raw"); os.makedirs(out,exist_ok=True); rng=np.random.default_rng(7)
def f(m): return 440*2**((m-69)/12)
def env(n,a,r): e=np.ones(n); a=int(a*R); r=int(r*R); e[:a]=np.linspace(0,1,a); e[-r:]*=np.linspace(1,0,r); return e
def add(buf,x,t):
    i=int(t*R)%len(buf); idx=(np.arange(len(x))+i)%len(buf); np.add.at(buf,idx,x)   # wraps, so loops are seamless
def pad(m,d,bright=.35):
    n=int(d*R); t=np.arange(n)/R; x=np.zeros(n)
    for det in(-.06,0,.07):
        for h in range(1,7): x+=np.sin(2*np.pi*f(m+det)*h*t+rng.random()*6)*bright**(h-1)/3
    return x*env(n,d*.3,d*.35)
def piano(m,d=2.5,v=1):
    n=int(d*R); t=np.arange(n)/R
    return v*sum(np.sin(2*np.pi*f(m)*h*(1+.0004*h*h)*t)*np.exp(-t*(1.6+h*.9))/h**1.3 for h in range(1,8))*env(n,.003,.2)
def pluck(m,d=.5,v=1):
    n=int(d*R); t=np.arange(n)/R; return v*sum(np.sin(2*np.pi*f(m)*h*t)/h for h in(1,2,3,4,5))*np.exp(-t*9)*env(n,.004,.05)
def kick(v=1,d=.5): t=np.arange(int(d*R))/R; return v*np.sin(2*np.pi*(45*t+22*(1-np.exp(-t*28))/6))*np.exp(-t*8)
def noise(d,lo,hi):
    n=int(d*R); s=np.fft.rfft(rng.standard_normal(n)); q=np.fft.rfftfreq(n,1/R); s[(q<lo)|(q>hi)]=0; x=np.fft.irfft(s,n); return x/np.abs(x).max()
def verb(x,wet=.35,loop=True):
    ir=rng.standard_normal(int(2.2*R))*np.exp(-np.arange(int(2.2*R))/R*3); n=len(x) if loop else len(x)+len(ir); 
    if loop: k=np.zeros(n); np.add.at(k,np.arange(len(ir))%n,ir)
    else: k=ir
    w=np.fft.irfft(np.fft.rfft(x,n)*np.fft.rfft(k,n),n); w/=np.abs(w).max()+1e-9; d=np.zeros(n); d[:len(x)]=x/np.abs(x).max(); return d*(1-wet)+w*wet
def save(name,x,peak=.8):
    x=x/np.abs(x).max()*peak; p=subprocess.run(["ffmpeg","-y","-loglevel","error","-f","s16le","-ar",str(R),"-ac","1","-i","-","-c:a","libvorbis","-q:a","3",f"{out}/{name}.ogg"],input=(x*32767).astype("<i2").tobytes(),check=True)
def song(bpm,bars,fn):
    b=60/bpm; buf=np.zeros(int(b*4*bars*R)); fn(buf,b); return verb(buf)
AM=[(57,60,64),(53,57,60),(48,55,64),(55,59,62)]; DM=[(50,57,65),(58,62,65),(55,58,62),(57,61,64)]; C=[(60,64,67),(55,59,62),(57,60,64),(53,57,60)]
def tense(B,b):
    for i in range(8):
        c=DM[i%4]; [add(B,pad(m-12,b*4.6,.45)*.5,i*4*b) for m in c]
        for k in range(16): add(B,pluck(c[0]-12+(12 if k%4==2 else 0),.22,.35),(i*4+k/4)*b)
        add(B,kick(.9),i*4*b); add(B,kick(.5),(i*4+2.5)*b)
def love(B,b):
    for i in range(8):
        c=C[i%4]; [add(B,pad(m-12,b*4.8,.25)*.35,i*4*b) for m in c]
        for k,m in enumerate([c[0],c[1],c[2],c[1]+12,c[2],c[1],c[2]+12,c[0]+12]): add(B,piano(m+(12 if i>3 else 0),2.4,.6 if k%2 else .8),(i*4+k/2)*b)
def sad(B,b):
    for i in range(8):
        c=AM[i%4]; [add(B,pad(m-12,b*4.8,.2)*.35,i*4*b) for m in c]; add(B,piano(c[0]-12,3.5,.9),i*4*b)
        for k,m in((1,c[2]),(2,c[1]+12),(3.5,c[2]+(3 if i%4==3 else 0))): add(B,piano(m,3,.7),(i*4+k)*b)
def epic(B,b):
    for i in range(8):
        c=AM[i%4]; [add(B,pad(m-12,b*4.4,.55)*.55,i*4*b) for m in c]; add(B,pad(c[0]-24,b*4.4,.5)*.7,i*4*b)
        for k in(0,1,1.5,2,3,3.25,3.5): add(B,kick(1 if k in(0,2) else .55,.6),(i*4+k)*b)
        for k in range(8): add(B,pluck(c[k%3]+12,.3,.4),(i*4+k/2)*b)
def mystery(B,b):
    for i in range(8):
        c=[(52,59,63),(52,58,64)][i//2%2]; [add(B,pad(m-12,b*5,.3)*.4,i*4*b) for m in c]
        for k,m in((0,76),(1.5,75),(2.5,71+i%3)): add(B,piano(m,3,.45),(i*4+k)*b)
save("music_tense",song(92,8,tense),.7); save("music_love",song(72,8,love),.7); save("music_sad",song(64,8,sad),.7); save("music_epic",song(100,8,epic),.7); save("music_mystery",song(80,8,mystery),.7)
def sfx(x,w=.3): return verb(x,w,False)
hit=np.zeros(int(1.6*R)); k=kick(1,1.2); hit[:len(k)]+=k; nn=noise(.4,60,2500)*np.exp(-np.arange(int(.4*R))/R*12); hit[:len(nn)]+=.6*nn
for m in(38,44,50): p=pad(m,1.5,.6)[::-1]; hit[:len(p)]+=.25*p
save("sfx_hit",sfx(hit)); t=np.arange(int(1.4*R))/R; save("sfx_riser",sfx(noise(1.4,300,6000)*(t/1.4)**3+.4*np.sin(2*np.pi*(120*t+180*t**2))*(t/1.4)**2))
w=noise(.45,400,5000)*np.sin(np.pi*np.arange(int(.45*R))/(.45*R))**2; save("sfx_whoosh",sfx(w,.2),.55)
h=np.zeros(int(1.2*R)); [np.add.at(h,np.arange(int(.35*R))+int(o*R),kick(v,.35)[:int(.35*R)]) for o,v in((0,1),(.28,.7))]; save("sfx_heart",sfx(h,.15))
x=np.zeros(int(2*R)); [x.__setitem__(slice(int(i*.07*R),int(i*.07*R)+len(p)),x[int(i*.07*R):int(i*.07*R)+len(p)]+p) for i,m in enumerate((69,73,76,81)) for p in[piano(m,1.5,.7)]]; save("sfx_choice",sfx(x,.4),.6)
