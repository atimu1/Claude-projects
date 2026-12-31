"""How well does the offline detector hear "Hey Claude"? Many made-up voices, noise, and hours of ordinary speech."""
import glob, os, sys, time, subprocess, numpy as np, sherpa_onnx as so, soundfile as sf
K='kws'; rng=np.random.default_rng(1)
enc=glob.glob(f'{K}/encoder*int8.onnx')[0]; dec=[f for f in glob.glob(f'{K}/decoder*.onnx') if 'int8' not in f][0]; joi=glob.glob(f'{K}/joiner*int8.onnx')[0]
def tokens(phrases):
    open('raw.txt','w').write('\n'.join(phrases)+'\n')
    subprocess.run(['sherpa-onnx-cli','text2token','--tokens',f'{K}/tokens.txt','--tokens-type','bpe','--bpe-model',f'{K}/bpe.model','raw.txt','kw.txt'],check=True)
    return [l.strip() for l in open('kw.txt')]
SETS={'snd':['HEY CLAUDE','HEY CLOD','HEY CLAWED','HEY CLAUD'],'wide':['HEY CLAUDE','HEY CLOD','HEY CLAWED','HEY CLAUD','HEY CLOUD','HI CLAUDE','HEY CLAW','HAY CLAUDE','HE CLAUDE','A CLAUDE']}
def spotter(lines,score,thr):
    kf=f'k{os.getpid()}.txt'; open(kf,'w').write('\n'.join(lines)+'\n')
    return so.KeywordSpotter(tokens=f'{K}/tokens.txt',encoder=enc,decoder=dec,joiner=joi,num_threads=1,keywords_file=kf,keywords_score=score,keywords_threshold=thr,num_trailing_blanks=1)
def hits(s,x,k=1):
    """k: how many copies of the detector listen, each starting a little later (it judges sound in fixed blocks)."""
    n=0; sts=[]
    for j in range(k):
        st=s.create_stream(); st.accept_waveform(16000,np.zeros(1+j*2560,np.float32)); sts.append(st)
    last=-99999
    for i in range(0,len(x),1600):
        for st in sts:
            st.accept_waveform(16000,x[i:i+1600])
            while s.is_ready(st):
                s.decode_stream(st)
                if s.get_result(st):
                    s.reset_stream(st)
                    if i-last>24000: n+=1
                    last=i
    return n
d=glob.glob('vits-piper-*')[0]
tts=so.OfflineTts(so.OfflineTtsConfig(model=so.OfflineTtsModelConfig(vits=so.OfflineTtsVitsModelConfig(model=glob.glob(d+'/*.onnx')[0],tokens=d+'/tokens.txt',data_dir=d+'/espeak-ng-data'),num_threads=4)))
def say(t,sid,speed=1.0):
    a=tts.generate(t,sid=sid,speed=speed); x=np.array(a.samples,dtype=np.float32)
    m=int(len(x)*16000/a.sample_rate); x=np.interp(np.linspace(0,len(x)-1,m),np.arange(len(x)),x).astype(np.float32)
    return x/max(1e-6,abs(x).max())*.4
def pad(x): return np.concatenate([np.zeros(int(rng.integers(8000,24000)),np.float32),x,np.zeros(16000,np.float32)])
files=sorted(glob.glob('LibriSpeech/dev-clean/*/*/*.flac'))[::3]
talk=[sf.read(f,dtype='float32')[0] for f in files]; hours=sum(map(len,talk))/16000/3600
bab=np.concatenate(talk[:200])
def noisy(x,snr,kind):
    if kind=='babble': i=int(rng.integers(0,len(bab)-len(x))); n=bab[i:i+len(x)].copy()
    else: n=np.cumsum(rng.standard_normal(len(x))).astype(np.float32); n=np.diff(n,prepend=0)*.5+np.convolve(rng.standard_normal(len(x)),np.ones(8)/8,'same').astype(np.float32); n=n.astype(np.float32)
    return x+n*np.sqrt((x**2).mean()/max(1e-9,(n**2).mean())/10**(snr/10))
sids=rng.choice(tts.num_speakers,60,replace=False)
pos=[pad(say(t,int(s),float(rng.uniform(.85,1.2)))) for s in sids for t in ('Hey Claude.',"Hey Claude, how long do I boil eggs?")]
near=['Hey Claudia, come here.','Look at that cloud up there.','Hey, close the door.','Hey, clean that up.','Hey clown, stop it.','They applauded.','He crawled under it.','Okay, cloud storage is full.']
neg=[pad(say(t,int(s))) for s in sids[:25] for t in near]
sets={k:tokens(v) for k,v in SETS.items()}
for k,v in sets.items(): print(k,v)
P={'clean':pos,'white10':[noisy(x,10,'w') for x in pos],'babble10':[noisy(x,10,'babble') for x in pos],'babble5':[noisy(x,5,'babble') for x in pos]}
print(f'{len(pos)} calls, {hours:.1f} h of ordinary speech, {len(neg)} sound-alikes',flush=True)
def trial(a):
    k,score,thr,m=a
    s=spotter(sets[k],score,thr); r={n:sum(hits(s,x,m)>0 for x in v)/len(v) for n,v in P.items()}
    t=time.time(); fa=sum(hits(s,x,m) for x in talk); t=time.time()-t
    return f"{k} {score} {thr} x{m} "+' '.join(f'{n} {v:.0%}' for n,v in r.items())+f' | sound-alikes {sum(hits(s,x,m)>0 for x in neg)}/{len(neg)} | false {fa} = {fa/hours:.2f}/h | cpu {t/hours/36:.2f}%'
import multiprocessing as mp
if __name__=='__main__':
    with mp.get_context('fork').Pool(4) as p:
        for line in p.imap(trial,[('snd',3,.05,2),('snd',5,.02,1),('snd',5,.02,2),('wide',3,.05,1),('wide',3,.05,2),('wide',5,.02,1),('wide',5,.02,2),('wide',8,.005,2)]): print(line,flush=True)
