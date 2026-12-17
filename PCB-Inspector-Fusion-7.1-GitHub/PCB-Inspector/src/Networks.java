import java.io.*;
import java.util.*;
import java.awt.image.BufferedImage;

final class Networks {
    private static DataInputStream open(String name) throws IOException {
        var stream=Networks.class.getResourceAsStream("/models/fusion.pcb");
        if(stream==null)throw new IOException("Missing fusion.pcb");
        try(var zip=new java.util.zip.ZipInputStream(stream)){
            for(var entry=zip.getNextEntry();entry!=null;entry=zip.getNextEntry()){
                if(entry.getName().equals(name+".bin"))
                    return new DataInputStream(new ByteArrayInputStream(zip.readAllBytes()));
            }
        }
        throw new IOException("Missing branch "+name);
    }
    static float[] read(DataInputStream in,int n)throws IOException{
        float[] a=new float[n];
        for(int i=0;i<n;i++)a[i]=in.readFloat();
        return a;
    }
    static float sigmoid(float x){return (float)(1/(1+Math.exp(-x)));}
    static class Dense {
        final float[][] weights=new float[3][],bias=new float[3][];
        final float[][] buffer=new float[3][];
        Dense(String name)throws IOException{
            try(var in=open(name)){
                for(int i=0;i<3;i++){
                    int inputs=in.readInt(),outputs=in.readInt();
                    weights[i]=read(in,inputs*outputs);
                    bias[i]=read(in,outputs);
                    buffer[i]=new float[outputs];
                }
            }
        }
        // Reuse scratch space within a single analysis thread.
        float[] predict(float[] a){
            for(int l=0;l<3;l++){
                float[] w=weights[l],b=bias[l],y=buffer[l];
                for(int j=0;j<y.length;j++){
                    float sum=b[j];
                    int k=j*a.length;
                    for(float v:a)sum+=v*w[k++];
                    y[j]=l<2?Math.max(sum,0):sum;
                }
                a=y;
            }
            float max=a[0],sum=0;
            for(float v:a)max=Math.max(v,max);
            for(int i=0;i<a.length;i++){
                a[i]=(float)Math.exp(a[i]-max);
                sum+=a[i];
            }
            for(int i=0;i<a.length;i++)a[i]/=sum;
            return a;
        }
    }
    static class Layer {
        final int inputs,outputs,stride,dilation;
        final float[] weights,bias;
        Layer(DataInputStream in)throws IOException{
            inputs=in.readInt();outputs=in.readInt();stride=in.readInt();dilation=in.readInt();
            int count=dilation==0?1:9;
            float[] stored=read(in,inputs*outputs*count);
            weights=new float[stored.length];
            for(int o=0;o<outputs;o++)for(int i=0;i<inputs;i++)for(int k=0;k<count;k++)
                weights[(o*count+k)*inputs+i]=stored[(o*inputs+i)*count+k];
            bias=read(in,outputs);
        }
        float[] forward(float[] x,int side,boolean residual){
            int n=(side+stride-1)/stride;
            float[] y=new float[n*n*outputs];
            int radius=dilation==0?0:1;
            for(int row=0;row<n;row++)for(int col=0;col<n;col++){
                int dst=(row*n+col)*outputs,offset=0;
                for(int o=0;o<outputs;o++){
                    float sum=bias[o];
                    for(int j=-radius;j<=radius;j++)for(int k=-radius;k<=radius;k++){
                        int r=row*stride+j*dilation,c=col*stride+k*dilation;
                        if(r<0||c<0||r>=side||c>=side){offset+=inputs;continue;}
                        int start=(r*side+c)*inputs;
                        for(int i=0;i<inputs;i++)sum+=x[start+i]*weights[offset++];
                    }
                    y[dst+o]=(radius==0?sum:Math.max(0,sum))+(residual?x[dst+o]:0);
                }
            }
            return y;
        }
    }
    record MapOutput(int side,float probability,float[] heat){}
    static class CNN {
        final int size;
        final Layer[] layers=new Layer[7];
        final float[] gate;
        final float bias;
        CNN(String name)throws IOException{
            try(var in=open(name)){
                size=in.readInt();
                for(int i=0;i<layers.length;i++)layers[i]=new Layer(in);
                gate=read(in,64);bias=in.readFloat();
            }
        }
        MapOutput predict(BufferedImage image){
            BufferedImage input=Detector.resize(image,size,size);
            float[] x=new float[size*size*3];
            for(int i=0;i<size*size;i++){
                int rgb=input.getRGB(i%size,i/size);
                for(int j=0;j<3;j++)x[i*3+j]=((rgb>>(16-j*8))&255)/255f;
            }
            int side=size;
            for(int i=0;i<6;i++){
                x=layers[i].forward(x,side,i==4||i==5);
                side=(side+layers[i].stride-1)/layers[i].stride;
            }
            float logit=bias;
            for(int j=0;j<32;j++){
                float sum=0,peak=0;
                for(int i=j;i<x.length;i+=32){sum+=x[i];peak=Math.max(peak,x[i]);}
                logit+=sum/(side*side)*gate[j]+peak*gate[j+32];
            }
            return new MapOutput(side,sigmoid(logit),layers[6].forward(x,side,false));
        }
    }
}
