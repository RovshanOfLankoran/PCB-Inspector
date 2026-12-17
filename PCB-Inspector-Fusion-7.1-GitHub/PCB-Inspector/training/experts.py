"""Extra patch classifiers, generated entirely from procedural examples."""
from train import np, fit, gaussian_filter

def samples(rng,n,ray):
    def r(lo,hi):return rng.uniform(lo,hi,(n,1,1))
    half=8 if ray else 6
    y,x=np.mgrid[-half:half+1,-half:half+1]/(6 if ray else 6.)
    kind=rng.integers(0,13,(n,1,1))
    theta=r(-np.pi,np.pi)
    scale=r(.89,1.12)
    u=(x*np.cos(theta)+y*np.sin(theta))*scale
    v=(y*np.cos(theta)-x*np.sin(theta))*scale
    if ray:
        u+=r(-.115,.115)
        v+=r(-.115,.115)
        u+=np.where(kind>=6,r(-.5,.5),0)
        v+=np.where(kind>=6,r(-.5,.5),0)
        rad=r(.235,.36)
        def grid(a):return np.hypot(a-np.rint(a),v-np.rint(v))<rad
        balls=grid(u)
        pair=grid(u+.5)
        bridge=pair|((abs(u)<.5)&(abs(v+r(-.05,.05))<r(.055,.14)))
        void=balls&(np.hypot(u+r(-.04,.04),v+r(-.04,.04))>r(.095,.17))
        missing=balls&(np.hypot(u,v)>.48)
        smd=pair|((abs(u)<r(.54,.9))&(abs(v)<r(.19,.38)))
        a=np.select([kind<2,kind<4,kind<6,kind==6,kind==7,kind==8],
            [bridge,void,missing,smd,abs(v-np.rint(v))<.16,np.hypot(u,v)<rad],balls)
        labels=np.select([kind<2,kind<4,kind<6],[1,2,3],0)
        image=r(.49,.92)-a*r(.26,.58)
    else:
        u+=r(-.105,.105)
        v+=r(-.11,.11)
        width=r(.066,.235)
        line=abs(v)<width
        gap=line&(abs(u)>r(.065,.225))
        pads=(abs(u)<.84)&(abs(u)>.25)&(abs(v)<.34)
        turn=(line&(u<0))|((abs(u)<width)&(v>0))
        disc=np.hypot(u,v)<r(.13,.72)
        shape=np.select([kind<3,kind==3,kind==4,kind==5,kind==6,kind==7,kind==8,kind==9,kind==10,kind==11],
          [gap,pads,disc,turn,line|(abs(v-.52)<width),line&(u>r(-.6,.6)),
           line|(abs(u)<width),abs(v-r(-.8,.8))<width,abs(u)<.54,rng.random(u.shape)<.4],line)
        labels=np.select([kind<3,kind==3],[1,2],0)
        image=r(.05,.5)+shape*r(.19,.55)
    image+=x*r(-.045,.045)+y*r(-.045,.045)+rng.normal(size=image.shape)*r(.004,.061)
    image=gaussian_filter(np.clip(image,0,1),(0,rng.uniform(.12,.58),rng.uniform(.12,.58)))
    image=(image-image.mean((1,2),keepdims=True))/np.maximum(.045,image.std((1,2),keepdims=True))
    return image.reshape(n,-1).astype('f'),labels.ravel()

if __name__=='__main__':
    for ray,name in enumerate(['trace2','grid2']):
        rng=np.random.default_rng(71923+ray)
        fit(name+'.bin',[samples(rng,1000,ray) for _ in range(48)])
