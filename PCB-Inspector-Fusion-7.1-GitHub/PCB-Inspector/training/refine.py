from train import *
import surface
def negatives(rng,n,side,ray):
    def rand(a,b):return rng.uniform(a,b,(n,1,1))
    y,x=np.mgrid[:side,:side]/(side-1)*2-1
    angle=rand(0,6.28)
    u=x*np.cos(angle)+y*np.sin(angle)+rand(-1,1)
    v=y*np.cos(angle)-x*np.sin(angle)+rand(-1,1)
    dx,dy=rand(.3,1.6),rand(.3,1.4)
    def wrap(t,period):return abs(t/period-np.round(t/period))
    shapes=[wrap(v,dy)<rand(.05,.44),np.hypot(u,v)<rand(.08,1.3),
            (abs(u)<rand(.08,.75))&(abs(v)<rand(.08,.62)),
            (wrap(v,dy)<.28)&(wrap(u,dx)<.31),v>rand(-.7,.7),
            abs(np.hypot(u,v)-rand(.1,.9))<rand(.03,.16),
            np.hypot(wrap(u,dx),wrap(v,dy))<rand(.1,.43)]
    base=rng.uniform(.04,.90,(n,1,1,3))
    a=np.broadcast_to(base,(n,side,side,3)).copy()
    for _ in range(3):
        shape=np.choose(rng.integers(0,len(shapes),(n,1,1)),shapes)
        tint=rng.uniform(.02,.98,(n,1,1,3))
        tint=np.where((rand(0,1)<.56)[...,None],rand(.03,.98)[...,None],tint)
        a=np.where(shape[...,None],tint,a)
    a+=rng.normal(size=a.shape)*rand(.0,.14)[...,None]+rng.normal(size=(n,side,side,1))*.045
    a=gaussian_filter(a,(0,.5,.5,0)).clip(0,1)
    if ray:
        a=a.mean(axis=3)
        a=(a-a.mean((1,2),keepdims=True))/np.maximum(.055,a.std((1,2),keepdims=True))
    return a.reshape(n,-1).astype('f'),np.zeros(n,int)
if __name__=='__main__':
    rng=np.random.default_rng(5642)
    fit('xray.bin',[patch(rng,1000) for _ in range(76)]+[negatives(rng,1000,17,True) for _ in range(32)])
    fit('surface.bin',[surface.sample(rng,1000) for _ in range(55)]+[negatives(rng,1000,13,False) for _ in range(65)])
