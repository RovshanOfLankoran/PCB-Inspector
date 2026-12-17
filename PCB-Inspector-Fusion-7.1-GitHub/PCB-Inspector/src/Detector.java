import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.*;
import java.util.List;
import java.io.*;

final class Detector {
    static final String[] LABELS={"Пропуск отверстия","Выкус края","Разрыв дорожки","Перемычка дорожек",
        "Выступ меди","Посторонняя медь","Возможная перемычка припоя","Признаки коррозии",
        "Возможное слияние BGA","Возможная пустота BGA","Возможный налёт на пайке","Потемнение в зоне пайки","Возможный пропуск шарика BGA"};
    static final String[] MODES={"Автовыбор","Оптическое фото","Рентген BGA"};
    record Hit(int type,float score,Rectangle area){}
    record Result(int mode,List<Hit> hits,float optical,float xray){}
    final Networks.Dense xnet=new Networks.Dense("xray"),surface=new Networks.Dense("surface"),
        focus=new Networks.Dense("focus");
    final Networks.CNN first=new Networks.CNN("real"),second=new Networks.CNN("color");
    final Joint joint=new Joint();
    private final Experts experts;
    Detector()throws IOException{this(true);}
    Detector(boolean fusion)throws IOException{experts=fusion?new Experts():null;}
    static BufferedImage resize(BufferedImage src,int w,int h){
        BufferedImage dst=new BufferedImage(w,h,BufferedImage.TYPE_INT_RGB);
        Graphics2D g=dst.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(src,0,0,w,h,null);g.dispose();
        return dst;
    }
    static void decode(Networks.MapOutput result,int w,int h,List<Hit> hits){
        int n=result.side();
        float[] a=result.heat();
        for(int i=0;i<n*n;i++){
            int k=i*10;
            for(int j=0;j<6;j++){
                float score=Networks.sigmoid(a[k+j]);
                if(score<.52)continue;
                double x=(i%n+Math.max(-.5,Math.min(1.5,a[k+6])))*w/n;
                double y=(i/n+Math.max(-.5,Math.min(1.5,a[k+7])))*h/n;
                int bw=(int)Math.ceil(w*Math.exp(Math.min(0,a[k+8])));
                int bh=(int)Math.ceil(h*Math.exp(Math.min(0,a[k+9])));
                Rectangle box=new Rectangle((int)(x-bw*.5),(int)(y-bh*.5),bw,bh).intersection(new Rectangle(w,h));
                if(box.width>=2&&box.height>=2)hits.add(new Hit(j,score,box));
            }
        }
    }
    static class Frame {
        final int w,h;
        final int[] pixels;
        final float scale;
        Frame(BufferedImage image){
            scale=Math.min(1,800f/Math.max(image.getWidth(),image.getHeight()));
            w=Math.round(image.getWidth()*scale);h=Math.round(image.getHeight()*scale);
            pixels=resize(image,w,h).getRGB(0,0,w,h,null,0,w);
        }
        void patch(float[] data,int x,int y,float spacing,boolean ray,int turn){
            int half=ray?8:6,k=0;
            float sum=0,sq=0;
            for(int v=-half;v<=half;v++)for(int u=-half;u<=half;u++){
                int a=(turn%2==0?u:v),b=(turn%2==0?v:-u);
                if(turn>=2){a=-a;b=-b;}
                int rgb=pixels[(y+Math.round(b*spacing))*w+x+Math.round(a*spacing)];
                float r=((rgb>>16)&255)/255f,g=((rgb>>8)&255)/255f,blue=(rgb&255)/255f;
                if(ray){
                    float l=.299f*r+.587f*g+.114f*blue;
                    data[k++]=l;sum+=l;sq+=l*l;
                }else{
                    data[k++]=r;data[k++]=g;data[k++]=blue;
                }
            }
            if(ray){
                float mean=sum/k,sd=(float)Math.sqrt(Math.max(.055*.055,sq/k-mean*mean));
                for(int i=0;i<k;i++)data[i]=(data[i]-mean)/sd;
            }
        }
    }
    record Scale(float pitch,float probability){}
    Scale estimate(Frame frame){
        float[] input=new float[289];
        Scale best=new Scale(0,0);
        for(float pitch=8;pitch<=Math.min(66,Math.min(frame.w,frame.h)/5f);pitch*=1.12f){
            int border=(int)Math.ceil(2*pitch);
            float sum=0;int count=0;
            for(int i=0;i<11;i++)for(int j=0;j<11;j++){
                int x=border+(frame.w-1-2*border)*i/10,y=border+(frame.h-1-2*border)*j/10;
                frame.patch(input,x,y,pitch/4,true,0);
                float[] scores=xnet.predict(input);
                if(scores[1]+scores[2]>.95f)sum++;
                count++;
            }
            if(sum/count>best.probability)best=new Scale(pitch,sum/count);
        }
        return best;
    }
    void scan(Frame f,boolean ray,float pitch,List<Hit> hits,boolean detailed){
        Networks.Dense net=ray?focus:surface;
        float[] input=new float[ray?289:507];
        float[] sizes=ray?new float[]{pitch*.94f,pitch,pitch*1.06f}:new float[]{12,19,30,48,75,110};
        for(float size:sizes){
            float spacing=size/(ray?6.4f:12);
            int margin=(int)Math.ceil((ray?8:6)*spacing);
            int step=Math.max(2,Math.round(size*(ray?.21f:.15f)));
            for(int y=margin;y<f.h-margin;y+=step)for(int x=margin;x<f.w-margin;x+=step){
                f.patch(input,x,y,spacing,ray,0);
                float[] scores=net.predict(input);
                int winner=0;
                for(int i=1;i<scores.length;i++)if(scores[i]>scores[winner])winner=i;
                if(winner<(ray?2:1)||scores[winner]<.70f)continue;
                float sum=scores[winner];
                for(int turn=1;turn<4;turn++){
                    f.patch(input,x,y,spacing,ray,turn);
                    sum+=net.predict(input)[winner];
                }
                float score=sum/4;
                if(score<.55)continue;
                // Retain a hypothesis only when adjacent viewing scales agree.
                float agreement=0;
                for(float factor:new float[]{.9f,1.1f}){
                    int reach=(int)Math.ceil(factor*margin);
                    if(x<reach||y<reach||x+reach>=f.w||y+reach>=f.h)continue;
                    for(int rot=0;rot<4;rot++){
                        f.patch(input,x,y,spacing*factor,ray,rot);
                        agreement+=net.predict(input)[winner];
                    }
                }
                score=(sum+agreement)/12;
                float cutoff=ray?.99f:winner==3?.90f:.985f;
                if(!ray&&detailed)cutoff=winner==2?.72f:.86f;
                if(experts!=null&&!ray&&winner==1&&score>=.66f&&score<cutoff){
                    float gap=experts.gap(f,x,y,size);
                    if(gap>.995f){score=(score+gap)/2;cutoff=.82f;}
                }
                if(score<cutoff)continue;
                if(ray){
                    // Check the prediction in a larger field containing adjacent rows.
                    int context=(int)Math.ceil(2*size);
                    if(x<context||y<context||x+context>=f.w||y+context>=f.h)continue;
                    float support=0;
                    for(int rot=0;rot<4;rot++){
                        f.patch(input,x,y,size/4,true,rot);
                        support+=xnet.predict(input)[winner+1];
                    }
                    if(support/4<.16f)continue;
                }
                int type=ray?winner+6:winner==1?2:winner+4;
                int side=Math.max(4,Math.round(size*(ray?(winner==2?1.8f:.85f):.68f)/f.scale));
                hits.add(new Hit(type,score,new Rectangle(Math.round(x/f.scale)-side/2,Math.round(y/f.scale)-side/2,side,side)));
            }
        }
    }
    static List<Hit> merge(List<Hit> candidates){
        candidates.sort(Comparator.comparingDouble(Hit::score).reversed());
        List<Hit> out=new ArrayList<>();
        for(Hit hit:candidates){
            Rectangle a=hit.area;
            boolean duplicate=false;
            for(Hit prior:out){
                Rectangle b=prior.area,common=a.intersection(b);
                if(!common.isEmpty()&&common.width*common.height>.32*Math.min(a.width*a.height,b.width*b.height)){
                    duplicate=true;break;
                }
            }
            if(!duplicate)out.add(hit);
            if(out.size()==200)break;
        }
        return out;
    }
    Result analyze(BufferedImage image,int mode){
        return analyze(image,mode,false);
    }
    Result analyze(BufferedImage image,int mode,boolean detailed){
        Frame frame=new Frame(image);
        Scale grid=estimate(frame);
        float optical=0;
        List<Hit> hits=new ArrayList<>();
        var a=first.predict(image);
        var b=second.predict(image);
        optical=Math.max(a.probability(),b.probability());
        BgaSupport support=new BgaSupport(frame);
        if(mode==0)mode=((grid.probability>.11&&support.monochrome())||grid.probability>.4||(grid.probability>.115&&optical<.78))?2:1;
        if(mode==2){
            if(grid.probability<.09)return new Result(0,List.of(),0,grid.probability);
            float pitch=support.refine(grid.pitch);
            scan(frame,true,pitch,hits,detailed);
            if(experts!=null)experts.scanGrid(frame,pitch,hits,focus);
            hits.removeIf(hit->!support.accepts(hit,pitch));
        }else{

            if(optical<.78)return new Result(0,List.of(),optical,grid.probability);
            decode(a,image.getWidth(),image.getHeight(),hits);
            decode(b,image.getWidth(),image.getHeight(),hits);
            joint.scan(frame,hits,detailed);
            scan(frame,false,0,hits,detailed);
            if(experts!=null)experts.scanTrace(frame,hits,surface);
        }
        return new Result(mode,merge(hits),optical,grid.probability);
    }
}
