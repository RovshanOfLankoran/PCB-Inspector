import java.awt.image.BufferedImage;
import java.util.Random;
import java.util.Locale;

/** Whole images generated independently of the Python training patches.
 * One expected centre per positive image. Extra boxes count as false alarms. */
public class Evaluate {
    static final String[] cases={"intact","bridge","void","unpopulated","smd","tracks","gap"};
    static final int[] classes={-1,8,9,-1,-1,-1,2};
    static BufferedImage draw(int kind,long seed){
        Random r=new Random(seed);
        int side=168,pitch=13+r.nextInt(10);
        double angle=r.nextDouble()*.94-.47,c=Math.cos(angle),s=Math.sin(angle);
        double radius=.255+r.nextDouble()*.072,neck=.066+r.nextDouble()*.064;
        double hole=.105+r.nextDouble()*.062,noise=2+9*r.nextDouble();
        double line=.10+r.nextDouble()*.078,cut=.10+r.nextDouble()*.12;
        int shade=145+r.nextInt(50),contrast=85+r.nextInt(51);
        BufferedImage im=new BufferedImage(side,side,BufferedImage.TYPE_INT_RGB);
        for(int y=0;y<side;y++)for(int x=0;x<side;x++){
            double a=(x-84.)/pitch,b=(y-84.)/pitch;
            double u=a*c+b*s,v=b*c-a*s;
            if(kind==1||kind==4)u+=.5;
            boolean metal=Math.hypot(u-Math.rint(u),v-Math.rint(v))<radius;
            if(kind==1&&u>0&&u<1&&Math.abs(v)<neck)metal=true;
            if(kind==4&&u>-.18&&u<1.18&&Math.abs(v)<.255)metal=true;
            if(kind==2&&Math.hypot(u,v)<hole||kind==3&&Math.hypot(u,v)<.45)metal=false;
            int n=(int)(r.nextGaussian()*noise+10*a/5);
            int l=Math.max(0,Math.min(255,shade+n-(metal?contrast:0)));
            int rgb=l*0x010101;
            if(kind>=5){
                boolean wire=Math.abs(v-Math.rint(v))<line;
                if(kind==6&&Math.abs(u)<cut&&Math.abs(v)<.4)wire=false;
                rgb=(wire?0xbac787:0x256b38)+Math.max(-32,Math.min(32,n))*0x010101;
            }
            im.setRGB(x,y,rgb);
        }
        return im;
    }
    public static void main(String[] args)throws Exception{
        int count=Integer.parseInt(args[0]),seed=Integer.parseInt(args[1]);
        Detector model=new Detector();
        System.out.println("kind,version,images,tp,fp,fn,rejected");
        for(int k=0;k<cases.length;k++){
            if(args.length>2&&Integer.parseInt(args[2])!=k)continue;
            {
                int tp=0,fp=0,fn=0,rejected=0;
                for(int j=0;j<count;j++){
                    var res=model.analyze(draw(k,seed+997L*j+100003L*k),0);
                    if(res.mode()==0)rejected++;
                    boolean matched=false;
                    for(var hit:res.hits()){
                        if(!matched&&hit.type()==classes[k]&&hit.area().contains(84,84))matched=true;
                        else fp++;
                    }
                    if(matched)tp++;else if(classes[k]>=0)fn++;
                }
                System.out.printf(Locale.ROOT,"%s,%s,%d,%d,%d,%d,%d%n",cases[k],"7.1",count,tp,fp,fn,rejected);
            }
        }
    }
}
