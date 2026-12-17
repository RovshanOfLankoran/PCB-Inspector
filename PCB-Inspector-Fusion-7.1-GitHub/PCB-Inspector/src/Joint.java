import java.awt.Rectangle;
import java.io.IOException;
import java.util.List;

final class Joint {
    private final Networks.Dense net=new Networks.Dense("joint");
    private final float[] features=new float[28], light=new float[225];
    Joint() throws IOException {}

    private void moment(int offset,float value){
        features[offset]+=value;
        features[offset+1]+=value*value;
    }

    private void normalize(int offset,int count){
        float mean=features[offset]/count;
        features[offset]=mean;
        features[offset+1]=(float)Math.sqrt(Math.max(0,features[offset+1]/count-mean*mean));
    }

    private float[] predict(Detector.Frame frame,int x,int y,float spacing){
        java.util.Arrays.fill(features,0);
        int center=0;
        for(int v=-7;v<=7;v++)for(int u=-7;u<=7;u++){
            int rgb=frame.pixels[(y+Math.round(v*spacing))*frame.w+x+Math.round(u*spacing)];
            float r=((rgb>>16)&255)/255f,g=((rgb>>8)&255)/255f,b=(rgb&255)/255f;
            float l=(r+g+b)/3,spread=Math.max(r,Math.max(g,b))-Math.min(r,Math.min(g,b));
            int i=(v+7)*15+u+7;
            light[i]=l;
            if(v>-7)moment(24,Math.abs(l-light[i-15]));
            if(u>-7)moment(26,Math.abs(l-light[i-1]));
            int offset=u*u+v*v<=.36*49?0:12;
            if(offset==0)center++;
            moment(offset,l);
            moment(offset+2,r-g);
            moment(offset+4,g-b);
            moment(offset+6,spread);
            if(l<.28)features[offset+8]++;
            if(l>.78)features[offset+9]++;
            if(r-g>.033&&g-b>.067)features[offset+10]++;
            if(spread<.12)features[offset+11]++;
        }
        for(int offset=0;offset<24;offset+=12){
            int count=offset==0?center:225-center;
            for(int j=0;j<8;j+=2)normalize(offset+j,count);
            for(int j=8;j<12;j++)features[offset+j]/=count;
        }
        normalize(24,210);
        normalize(26,210);
        return net.predict(features);
    }

    void scan(Detector.Frame frame,List<Detector.Hit> hits,boolean detailed){
        for(int radius:new int[]{14,22,34,52}){
            int step=radius/3;
            for(int y=radius;y<frame.h-radius;y+=step)for(int x=radius;x<frame.w-radius;x+=step){
                float[] scores=predict(frame,x,y,radius/7f);
                int type=scores[1]>scores[2]?1:2;
                float score=scores[type];
                if(score<(detailed?.75f:.90f))continue;
                float across=0;
                for(float factor:new float[]{.84f,.93f,1.07f,1.16f}){
                    int reach=(int)Math.ceil(radius*factor);
                    if(x<reach||x+reach>=frame.w||y<reach||y+reach>=frame.h)continue;
                    across+=predict(frame,x,y,radius*factor/7f)[type];
                }
                score=(score+across)/5;
                if(score<(detailed?.88f:.99f))continue;
                int side=Math.round(radius*1.32f/frame.scale);
                Rectangle box=new Rectangle(Math.round(x/frame.scale)-side/2,Math.round(y/frame.scale)-side/2,side,side);
                hits.add(new Detector.Hit(type+9,score,box));
            }
        }
    }
}
