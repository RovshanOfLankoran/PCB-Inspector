import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.Random;
import java.util.List;

class Smoke {
    static BufferedImage board(String type){
        BufferedImage im=new BufferedImage(360,360,BufferedImage.TYPE_INT_RGB);
        Random noise=new Random(711);
        for(int y=0;y<360;y++)for(int x=0;x<360;x++){
            double u=(x-180)/24.,v=(y-180)/24.;
            boolean metal=Math.hypot(u-Math.rint(u),v-Math.rint(v))<.29;
            if(type.equals("bridge")&&u>=0&&u<=1&&Math.abs(v)<.11)metal=true;
            if(type.equals("smd")&&u>=-.16&&u<=1.16&&Math.abs(v-Math.rint(v))<.25&&Math.abs(v)<5)metal=true;
            if(type.equals("void")&&Math.hypot(u,v)<.165)metal=false;
            int intensity=(int)((metal?53:177)+noise.nextGaussian()*3);
            int color=intensity*0x010101;
            if(type.equals("gap")||type.equals("tracks")){
                boolean track=Math.abs(v-Math.rint(v))<.15;
                if(type.equals("gap")&&Math.abs(x-180)<=3&&Math.abs(y-180)<=3)track=false;
                color=track?0xbac787:0x196b2e;
            }
            im.setRGB(x,y,color);
        }
        return im;
    }
    public static void main(String[] args)throws Exception{
        var detector=new Detector();
        for(String type:List.of("clean","bridge","void","smd","gap","tracks")){
            BufferedImage image=board(type);
            var r=detector.analyze(image,0);
            System.out.println(type+" "+r.mode()+" "+r.hits());
            int expected=switch(type){case "bridge"->8;case "void"->9;case "gap"->2;default->-1;};
            if(r.mode()==0)throw new AssertionError(type);
            if(expected==-1&&!r.hits().isEmpty())throw new AssertionError(type);
            if(expected>=0&&r.hits().stream().noneMatch(hit->hit.type()==expected&&
               hit.area().contains(type.equals("bridge")?192:180,180)))throw new AssertionError(type);
            Graphics2D g=image.createGraphics();
            Inspector.annotate(g,r,-1,1,0,0);g.dispose();
            if(Inspector.report(r).lines().count()!=r.hits().size()+1)throw new AssertionError("CSV");
        }
        if(detector.analyze(new BufferedImage(200,200,BufferedImage.TYPE_INT_RGB),0).mode()!=0)
            throw new AssertionError("blank");
    }
}
