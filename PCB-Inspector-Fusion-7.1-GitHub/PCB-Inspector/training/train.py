"""Synthetic training only. No user images or filenames are read."""
from pathlib import Path
import numpy as np
from sklearn.neural_network import MLPClassifier
from scipy.ndimage import gaussian_filter
import struct
ROOT=Path(__file__).resolve().parents[1]
def write_array(f,arr):
    f.write(np.asarray(arr,dtype='>f4').tobytes())
def fit(name,parts):
    X=np.concatenate([p[0] for p in parts])
    y=np.concatenate([p[1] for p in parts])
    model=MLPClassifier(hidden_layer_sizes=(48,24),activation='relu',batch_size=256,
        early_stopping=True,learning_rate_init=.002,max_iter=45,random_state=45)
    model.fit(X,y)
    print(name,len(y),model.n_iter_,model.best_validation_score_,flush=True)
    with (ROOT/'models'/name).open('wb') as f:
        for W,b in zip(model.coefs_,model.intercepts_):
            f.write(struct.pack('>ii',*W.shape))
            write_array(f,W.T)
            write_array(f,b)
def patch(rng,n):
    def rand(a,b):return rng.uniform(a,b,(n,1,1))
    y,x=np.mgrid[-8:9,-8:9]/4
    label=rng.choice(5,(n,1,1),p=[.29,.22,.21,.15,.13])
    # 0 unrelated, 1 intact, 2 projected component, 3 bridge, 4 void
    angle=rand(-.79,.79)+np.pi/2*(rand(0,1)>.5)
    u=(x*np.cos(angle)+y*np.sin(angle))*rand(.9,1.1)
    v=(y*np.cos(angle)-x*np.sin(angle))*rand(.9,1.1)
    u+=np.where(label<=1,rand(-.5,.5),rand(-.15,.15))
    v+=np.where(label<=1,rand(-.5,.5),rand(-.15,.15))
    dx=u-np.round(u)
    dy=v-np.round(v)
    r=rand(.23,.355)
    circles=np.hypot(dx,dy)<r
    pair=np.hypot(abs(u)-.5,v)<r
    neck=abs(v-rand(-.09,.09)*np.cos(u*3))<rand(.085,.145)
    bridge=pair|((abs(u)<.5)&neck)
    aligned=np.hypot(u+.5-np.round(u+.5),dy)<r
    smd=(abs(u)<rand(.57,.92))&(abs(v)<rand(.175,.36))
    smd|=(np.abs(abs(v)-1)<.25)&(abs(u)<.79)&(rand(0,1)<.65)
    void=circles&(np.hypot(u+rand(-.045,.045),v+rand(-.045,.045))>rand(.10,.19))
    shadows=np.select([label==1,label==2,label==3,label==4],
        [circles,aligned|smd,aligned|bridge,void],default=False)
    a=rand(.48,.88)-shadows*rand(.23,.51)
    rings=abs(np.hypot(.5-abs(dx),.5-abs(dy))-rand(.10,.24))<.052
    a-=rings*rand(0,.34)
    kind=rng.integers(0,6,(n,1,1))
    other=np.select([kind==0,kind==1,kind==2,kind==3,kind==4],
      [np.sin(u*rand(2,12)),(abs(v)<rand(.1,.7))*1.,(abs(dx)<.22)*1.,
       ((abs(u)<rand(.2,1))&(abs(v)<rand(.2,1)))*1.,rng.normal(size=a.shape)],
      default=gaussian_filter(rng.normal(size=a.shape),(0,1,1))*3)
    a=np.where(label==0,rand(.12,.88)+other*rand(.05,.5),a)
    a+=rand(-.07,.07)*x+rand(-.07,.07)*y+rng.normal(size=a.shape)*rand(.01,.095)
    a=gaussian_filter(a,(0,rng.uniform(.1,.55),rng.uniform(.1,.55)))
    a=np.clip(a,0,1)
    a=(a-a.mean((1,2),keepdims=True))/np.maximum(.055,a.std((1,2),keepdims=True))
    return a.reshape(n,-1).astype('f'),label.ravel()
if __name__=='__main__':
    rng=np.random.default_rng(543901)
    fit('xray.bin',[patch(rng,1000) for _ in range(65)])
