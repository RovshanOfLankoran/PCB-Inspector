from train import fit, np, gaussian_filter
def sample(rng,n):
    def rand(a,b):return rng.uniform(a,b,(n,1,1))
    def rgb(a,b):return rng.uniform(a,b,(n,1,1,3))
    y,x=np.mgrid[-6:7,-6:7]/6
    angle=rand(0,np.pi)
    u=x*np.cos(angle)+y*np.sin(angle)+rand(-.1,.1)
    v=y*np.cos(angle)-x*np.sin(angle)+rand(-.1,.1)
    kind=rng.integers(0,13,(n,1,1))
    bg=rgb(.02,.63)
    metal=rand(.56,.96)[...,None]+rgb(-.08,.08)
    track=rgb(.36,.89)
    line=abs(v)<rand(.1,.24)
    pads=(abs(u)>.36)&(abs(u)<.88)&(abs(v)<rand(.24,.44))
    gap=line&(abs(u)>rand(.085,.22))
    solder=pads|((abs(u)<.49)&(abs(v+rand(-.08,.08)*np.cos(5*u))<rand(.068,.14)))
    spot=(abs(u)<rand(.34,.61))&line
    shape=np.select([kind==0,kind==1,kind==2,kind==3,kind==4,kind==5,kind==6,
        kind==7,kind==8,kind==9,kind==10,kind==11],
        [line,pads,(u*u+v*v<.21)&(u*u+v*v>.05),abs(v)<.42,gap,
         (abs(u)<.5)&(abs(v)<.21),solder,line,line,pads|line,
         (abs(v)<.14)|(abs(v-.45)<.12),rng.random(line.shape)>.6],default=False)
    copper=np.where(((kind==0)|(kind==7)|(kind==8))[...,None],track,metal)
    a=np.where(shape[...,None],copper,bg)
    rust=rand(.4,.88)[...,None]*np.array([1,.69,.45])+rng.normal(0,.085,a.shape)
    a=np.where(((kind==7)&spot)[...,None],rust,a)
    a=np.where(((kind==5)&shape)[...,None],rgb(.1,.95),a)
    a=np.where(((kind==9)&(abs(u)<.38))[...,None],rgb(.04,.53),a)
    a+=rng.normal(size=a.shape)*rand(.015,.082)[...,None]
    a=gaussian_filter(a,(0,.39,.39,0))
    return np.clip(a,0,1).reshape(n,-1).astype('f'),np.select([kind==4,kind==6,kind==7],[1,2,3],0).ravel()
