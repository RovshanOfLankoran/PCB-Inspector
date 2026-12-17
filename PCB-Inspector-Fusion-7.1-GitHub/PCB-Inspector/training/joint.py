"""Train the joint surface head on synthetic deposits and component controls."""
from train import np, gaussian_filter, fit
rng=np.random.default_rng(3121)
def sample(n):
    def rand(a,b): return rng.uniform(a,b,(n,1,1))
    def field(sigma):
        z=gaussian_filter(rng.normal(size=(n,15,15)),(0,sigma,sigma))
        return z/z.std((1,2),keepdims=True)
    y,x=np.mgrid[-7:8,-7:8]/7
    angle=rand(0,6.28)
    u=x*np.cos(angle)+y*np.sin(angle)
    v=y*np.cos(angle)-x*np.sin(angle)
    k=rng.integers(0,16,(n,1,1))
    background=rng.uniform(.03,.65,(n,1,1,3))
    substrate=(u+rand(-.3,.3))**2+(v+rand(-.3,.3))**2<rand(.55,2.2)
    metal=rand(.57,.92)+.14*field(2)+.06*field(.45)
    a=np.where(substrate[...,None],metal[...,None]+rng.normal(0,.022,(n,1,1,3)),background)
    ridge=abs(v)<rand(.08,.27)
    edge=(abs(v)<rand(.12,.75))&(abs(u)<rand(.32,1.3))
    circle=np.hypot(u,v)<rand(.12,.42)
    irregular=field(1.2)+field(.45)*.45
    blob=(u*u+v*v+irregular*.18<rand(.13,.41))
    mask=np.select([k<3,k==3,k==4,k==5,k==6,k==7,k==8,k==9,k==10],
        [blob,ridge,edge,circle,ridge,edge,field(2)<-.9,blob,abs(v)>.6],False)
    tint=rand(.07,.48)[...,None]+field(.7)[...,None]*.09
    brown=rand(.28,.88)[...,None]*np.array([1,.75,.38])+field(.7)[...,None]*.08
    color=np.where(((k==0)|(k==2)|(k==6)|(k==7))[...,None],brown,tint)
    color=np.where(((k==1)|(k==2))[...,None],np.where((irregular<-.5)[...,None],brown,tint),color)
    color=np.where((k==9)[...,None],background,color)
    a=np.where(mask[...,None],color,a)
    # Broad plated areas with straight copper edges or a regular opening.
    stripe=abs(v+rand(-.43,.43))
    gold=rand(.38,.84)[...,None]*np.array([1,.80,.38])+field(.7)[...,None]*.058
    a=np.where(((k==12)|(k==13))[...,None],metal[...,None],a)
    a=np.where(((k==12)|(k==13))[...,None]&(stripe<.36)[...,None],tint,a)
    a=np.where(((k==12)|(k==13))[...,None]&(stripe<.25)[...,None],gold,a)
    a=np.where(((k==14)&(np.hypot(u,v*.7)<rand(.13,.43)))[...,None],rand(.01,.12)[...,None],a)
    a=np.where(((k==15)&edge)[...,None],rand(.01,.25)[...,None],a)
    a=(a+rng.normal(0,.018,a.shape)).clip(0,1)
    r,g,b=a.transpose(3,0,1,2)
    l=(r+g+b)/3
    spread=a.max(3)-a.min(3)
    features=[]
    for region in [x*x+y*y<=.36,x*x+y*y>.36]:
        for channel in (l,r-g,g-b,spread):
            t=channel[:,region]
            features.extend([t.mean(1),t.std(1)])
        for channel in (l<.28,l>.78,(r-g>.033)&(g-b>.067),spread<.12):
            features.append(channel[:,region].mean(1))
    for direction in [1,2]:
        diff=np.abs(np.diff(l,axis=direction))
        features.extend([diff.mean((1,2)),diff.std((1,2))])
    return np.stack(features,1).astype('f'),np.select([k==0,(k==1)|(k==2)],[1,2],0).ravel()
fit('joint.bin',[sample(1000) for _ in range(36)])
