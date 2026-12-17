from train import *
from refine import negatives
def focus(rng,n):
    def rand(a,b):return rng.uniform(a,b,(n,1,1))
    y,x=np.mgrid[-8:9,-8:9]/6.4
    kind=rng.integers(0,16,(n,1,1))
    angle=rand(0,np.pi)
    u=(x*np.cos(angle)+y*np.sin(angle))*rand(.83,1.19)+rand(-.095,.095)
    v=(y*np.cos(angle)-x*np.sin(angle))*rand(.83,1.19)+rand(-.095,.095)
    def mod(z):return z-z.round()
    radius=rand(.235,.348)
    aligned=(kind<=6)
    dx=mod(u+np.where(aligned,.5,0))
    dy=mod(v)
    balls=np.hypot(dx,dy)<radius
    neck=(abs(u)<.5)&(abs(v+rand(-.06,.06)*np.cos(u*4))<rand(.082,.147))
    smd=(abs(u)<rand(.50,.93))&(abs(v)<rand(.18,.35))
    smd|=(abs(abs(v)-1)<.26)&(abs(u)<.8)&(rand(0,1)<.6)
    void=balls&(np.hypot(u,v)>rand(.105,.185))
    random_grid=np.hypot(mod(u+rand(-.5,.5)),mod(v+rand(-.5,.5)))<radius
    a=np.select([kind<=1,kind<=3,kind<=6,kind<=8,kind==9],
       [balls|neck,balls|smd,balls,void,balls],default=random_grid)
    # Cut-off packages, routing, and holes projected through a second layer.
    foreign=(abs(u+rand(-1.2,1.2))<rand(.24,1.15))&(abs(v+rand(-1,1))<rand(.18,.42))
    a=np.where(kind>=12,random_grid|foreign,a)
    a=rand(.52,.9)-a*rand(.25,.56)
    rings=abs(np.hypot(.5-abs(dx),.5-abs(dy))-rand(.08,.23))<.054
    a-=rings*rand(0,.4)
    a-=rand(0,.26)*(abs(mod(u+rand(-.5,.5)))<rand(.025,.12))*(kind>=10)
    a+=rng.normal(size=a.shape)*rand(.008,.065)+rand(-.063,.063)*x+rand(-.063,.063)*y
    a=gaussian_filter(a,(0,rng.uniform(.05,.56),rng.uniform(.05,.56)))
    a=(a-a.mean((1,2),keepdims=True))/a.std((1,2),keepdims=True)
    return a.reshape(n,-1).astype('f'),np.select([kind<=1,kind<=3,(kind==7)|(kind==8)],[2,1,3],0).ravel()
rng=np.random.default_rng(84279)
fit('focus.bin',[focus(rng,1000) for _ in range(98)]+[negatives(rng,1000,17,True) for _ in range(42)])
