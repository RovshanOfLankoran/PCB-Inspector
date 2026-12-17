import java.awt.Rectangle;
import java.io.IOException;
import java.util.List;

/** Local branches fed by luminance patches with per-window normalization. */
final class Experts {
    private final Networks.Dense trace = new Networks.Dense("trace2");
    private final Networks.Dense grid = new Networks.Dense("grid2");
    Experts() throws IOException {}

    static void extract(Detector.Frame f,float[] data,int x,int y,float size,int turn){
        int half=data.length==169?6:8;
        float sum=0,sq=0;
        int i=0;
        for(int v=-half;v<=half;v++)for(int u=-half;u<=half;u++){
            int a=turn%2==0?u:v,b=turn%2==0?v:-u;
            if(turn>=2){a=-a;b=-b;}
            int px=x+Math.round(a*size/6),py=y+Math.round(b*size/6);
            int rgb=f.pixels[py*f.w+px];
            float value=(.299f*((rgb>>16)&255)+.587f*((rgb>>8)&255)+.114f*(rgb&255))/255;
            data[i++]=value;sum+=value;sq+=value*value;
        }
        float mean=sum/i,sd=(float)Math.sqrt(Math.max(.045*.045,sq/i-mean*mean));
        for(int j=0;j<i;j++)data[j]=(data[j]-mean)/sd;
    }

    // Only rescue borderline gap candidates corroborated by the RGB branch.
    float gap(Detector.Frame f,int x,int y,float size){
        float[] patch=new float[169];
        float sum=0;
        for(int t=0;t<4;t++){
            extract(f,patch,x,y,size/2,t);
            sum+=trace.predict(patch)[1];
        }
        return sum/4;
    }

    // Search at half steps of the RGB scan to recover narrow gaps.
    void scanTrace(Detector.Frame f,List<Detector.Hit> hits,Networks.Dense surface){
        float[] patch=new float[169],rgb=new float[507];
        for(int size:new int[]{14,22,34,52}){
            int border=(int)Math.ceil(size*.6),stride=Math.max(2,size/8);
            for(int y=border;y<f.h-border;y+=stride)for(int x=border;x<f.w-border;x+=stride){
                extract(f,patch,x,y,size/2f,0);
                if(trace.predict(patch)[1]<.999f)continue;
                float support=0,score=0;
                for(float s:new float[]{.9f,1,1.1f})for(int t=0;t<4;t++){
                    extract(f,patch,x,y,size*s/2,t);
                    score+=trace.predict(patch)[1];
                    f.patch(rgb,x,y,size*s/12,false,t);
                    support+=surface.predict(rgb)[1];
                }
                if(score/12<.997f||support/12<.52f)continue;
                int side=Math.round(size*.68f/f.scale);
                hits.add(new Detector.Hit(2,(score+support)/24,new Rectangle(
                    Math.round(x/f.scale)-side/2,Math.round(y/f.scale)-side/2,side,side)));
            }
        }
    }
    void scanGrid(Detector.Frame f,float pitch,List<Detector.Hit> hits,Networks.Dense focus){
        float[] patch=new float[289];
        int stride=Math.max(2,Math.round(pitch*.16f));
        for(float factor:new float[]{.90f,1,1.10f}){
            float size=pitch*factor;
            int border=(int)Math.ceil(size*1.5);
            for(int y=border;y<f.h-border;y+=stride)for(int x=border;x<f.w-border;x+=stride){
                extract(f,patch,x,y,size,0);
                float[] p=grid.predict(patch);
                int k=p[1]>p[2]?1:2;
                // Empty locations can be intentional. Keep class 12 for manual review only.
                if(p[3]>=p[k])continue;
                if(p[k]<.992f)continue;
                float sum=0;
                for(float s:new float[]{.94f,1,1.06f})for(int t=0;t<4;t++){
                    extract(f,patch,x,y,size*s,t);
                    sum+=grid.predict(patch)[k];
                }
                if(sum/12<.993f)continue;
                {
                    float support=0;
                    for(int t=0;t<4;t++){
                        f.patch(patch,x,y,size/6.4f,true,t);
                        support+=focus.predict(patch)[k+1];
                    }
                    if(support/4<.92f)continue;
                }
                int cls=k+7;
                int side=Math.round(size*(k==1?1.8f:.88f)/f.scale);
                hits.add(new Detector.Hit(cls,sum/12,new Rectangle(Math.round(x/f.scale)-side/2,
                    Math.round(y/f.scale)-side/2,side,side)));
            }
        }
    }
}
