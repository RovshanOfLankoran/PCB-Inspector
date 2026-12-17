import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.Random;
public class LayoutTest {
    static BufferedImage sample(int seed){
        BufferedImage im=new BufferedImage(480,336,BufferedImage.TYPE_INT_RGB);
        Random rng=new Random(seed);
        for(int y=0;y<336;y++)for(int x=0;x<480;x++){
            double u=(x-240.)/20,v=(y-168.)/20;
            int row=(int)Math.round(v),col=(int)Math.round(u);
            boolean field=Math.abs(col)<=7&&Math.abs(row)<=6;
            boolean empty=(Math.abs(row)<=1&&Math.abs(col)<=1)||(row==4&&col==3);
            boolean dark=field?!empty&&Math.hypot(u-col,v-row)<.29:
                x%21<2||y%28<2||(x%43<14&&y%42<21);
            int shade=(int)((dark?45:187)+rng.nextGaussian()*4);
            im.setRGB(x,y,shade*0x010101);
        }
        return im;
    }
    public static void main(String[] args)throws Exception{
        var d=new Detector();
        for(int m:new int[]{0,2}){
            var result=d.analyze(sample(m),m,true);
            if(result.mode()!=2||!result.hits().isEmpty())throw new AssertionError(result);
        }
        var f=new Detector.Frame(sample(0));
        BgaSupport guard=new BgaSupport(f);
        for(int t:new int[]{8,9,12})
            if(guard.accepts(new Detector.Hit(t,1,new Rectangle(44,105,20,20)),20))
                throw new AssertionError("off-grid candidate accepted");
        System.out.println("Layout tests OK");
    }
}
