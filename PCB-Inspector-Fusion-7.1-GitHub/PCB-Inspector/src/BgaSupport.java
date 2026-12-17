/** Veto only: a neural candidate must lie inside a locally supported ball array.
 * No occupancy is inferred for empty sites without a package layout. */
final class BgaSupport {
    private final Detector.Frame frame;
    BgaSupport(Detector.Frame frame){this.frame=frame;}

    private int light(double x,double y){
        int i=(int)Math.round(x),j=(int)Math.round(y);
        int rgb=frame.pixels[j*frame.w+i];
        return (77*((rgb>>16)&255)+150*((rgb>>8)&255)+29*(rgb&255))>>8;
    }
    // A dark centre with brighter surround. Long lines and pads fail this test.
    private boolean ball(double x,double y,double p){
        double d=.13*p, r=.43*p;
        int center=(light(x,y)+light(x+d,y)+light(x-d,y)+light(x,y+d)+light(x,y-d))/5;
        int count=0;
        for(int k=0;k<8;k++){
            if(light(x+r*COS[k*3],y+r*SIN[k*3])>=center+23)count++;
        }
        return count>=6;
    }
    private static final double[] COS=new double[24],SIN=new double[24];
    static {
        for(int i=0;i<24;i++){COS[i]=Math.cos(i*Math.PI/12);SIN[i]=Math.sin(i*Math.PI/12);}
    }
    boolean monochrome(){
        int color=0,count=0;
        for(int i=0;i<frame.pixels.length;i+=31){
            int rgb=frame.pixels[i],g=(rgb>>8)&255;
            if(Math.abs(((rgb>>16)&255)-g)>10||Math.abs((rgb&255)-g)>10)color++;
            count++;
        }
        return color<=.05*count;
    }

    // Resolve a coarse pitch estimate that locked onto a multiple of the ball spacing.
    float refine(float pitch){
        for(int divisor=4;divisor>=2;divisor--){
            float p=pitch/divisor;
            if(p<8)continue;
            int border=(int)Math.ceil(1.6*p),step=Math.max(2,Math.round(p*.42f)),matches=0;
            for(int y=border;y<frame.h-border;y+=step)for(int x=border;x<frame.w-border;x+=step){
                if(!ball(x,y,p))continue;
                for(int a=0;a<6;a++){
                    double u=p*COS[a],v=p*SIN[a];
                    if(ball(x+u,y+v,p)&&ball(x-u,y-v,p)&&ball(x-v,y+u,p)&&ball(x+v,y-u,p)){
                        if(++matches>=8)return p;
                        break;
                    }
                }
            }
        }
        return pitch;
    }
    private boolean supported(double x,double y,double p,boolean bridge){
        if(x<2.4*p||y<2.4*p||x>=frame.w-2.4*p||y>=frame.h-2.4*p)return false;
        for(int a=0;a<(bridge?12:6);a++){
            double u=p*COS[a],v=p*SIN[a];
            if(bridge){
                // Both ends must be visible, with a narrower connecting shadow.
                if(!ball(x-u*.5,y-v*.5,p)||!ball(x+u*.5,y+v*.5,p))continue;
                int neck=light(x,y);
                if(light(x-v*.21,y+u*.21)<neck+18||light(x+v*.21,y-u*.21)<neck+18)continue;
            }else{
                int core=light(x,y),ring=0;
                int contrast=0;
                for(int j=0;j<8;j++){
                    double dx=p*COS[j*3],dy=p*SIN[j*3];
                    int rim=light(x+.215*dx,y+.215*dy);
                    int outer=light(x+.435*dx,y+.435*dy);
                    contrast+=outer-rim;
                    if(rim<core-22&&rim<outer-20)ring++;
                }
                if(ring<5||contrast<8*32)return false;
            }
            int n=0,positive=0,negative=0;
            for(int i=-1;i<=(bridge?2:1);i++)for(int j=-1;j<=1;j++){
                if(j==0&&(i==0||(bridge&&i==1)))continue;
                double column=bridge?i-.5:i;
                if(ball(x+column*u-j*v,y+column*v+j*u,p)){
                    n++;
                    if(j>0)positive++;
                    if(j<0)negative++;
                }
            }
            if(n>=(bridge?8:6)&&positive>=2&&negative>=2)return true;
        }
        return false;
    }
    boolean accepts(Detector.Hit h,float pitch){
        if(h.type()!=8&&h.type()!=9)return false;
        double x=h.area().getCenterX()*frame.scale,y=h.area().getCenterY()*frame.scale;
        // Allow for quantisation of the network stride and estimated pitch.
        for(double factor:new double[]{1,1.08,.92,1.16,.84}){
            double p=pitch*factor;
            for(int i=-1;i<=1;i++)for(int j=-1;j<=1;j++)
                if(supported(x+i*p*.08,y+j*p*.08,p,h.type()==8))return true;
        }
        return false;
    }
}
