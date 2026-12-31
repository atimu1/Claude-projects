"""Makes the sound files the virtual watch listens to."""
import glob, sys, numpy as np, sherpa_onnx as so, soundfile as sf
d=glob.glob('vits-piper-*')[0]
t=so.OfflineTts(so.OfflineTtsConfig(model=so.OfflineTtsModelConfig(vits=so.OfflineTtsVitsModelConfig(model=glob.glob(d+'/*.onnx')[0],tokens=d+'/tokens.txt',data_dir=d+'/espeak-ng-data'),num_threads=4)))
for name,text in {'talk':'I think we should leave around nine tomorrow. The weather looks fine and there is no traffic.','call':'Hey Claude. How long do I boil an egg?','ask':'How long do I boil an egg?','more':'And what about a soft one?','stop':'That is all.','name':'Hey Claude.','near':'Hey, clown, stop it. Go and clean your room.'}.items():
    for i,sid in enumerate((3,120,500)):
        a=t.generate(text,sid=sid); x=np.array(a.samples); sf.write(f'{name}{i}.wav',x/abs(x).max()*.6,a.sample_rate)
