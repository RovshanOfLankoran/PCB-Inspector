import com.sun.net.httpserver.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.StringJoiner;

public class Web {
    static final String HOST="127.0.0.1:8082";
    static final Detector detector=load();
    static Detector load(){
        try {return new Detector();}
        catch(Exception ex){System.err.println("Models unavailable: "+ex);return null;}
    }
    static void send(HttpExchange e,int status,String type,byte[] data)throws IOException{
        e.getResponseHeaders().set("Content-Type",type);
        e.getResponseHeaders().set("Cache-Control","no-store");
        e.getResponseHeaders().set("X-Content-Type-Options","nosniff");
        e.getResponseHeaders().set("X-Frame-Options","DENY");
        e.sendResponseHeaders(status,data.length);
        e.getResponseBody().write(data);
    }
    static void json(HttpExchange e,String value)throws IOException{
        send(e,200,"application/json",value.getBytes(StandardCharsets.UTF_8));
    }
    static void analyze(HttpExchange e)throws IOException{
        if(detector==null){e.sendResponseHeaders(503,-1);return;}
        var stream=new DataInputStream(e.getRequestBody());
        int w=stream.readUnsignedShort(),h=stream.readUnsignedShort();
        int mode=stream.readUnsignedByte(),detail=stream.readUnsignedByte();
        if(w<24||h<24||w>1400||h>1400||mode>2||detail>1)throw new IllegalArgumentException();
        byte[] pixels=stream.readNBytes(w*h*4+1);
        if(pixels.length!=w*h*4)throw new IllegalArgumentException();
        var image=new BufferedImage(w,h,BufferedImage.TYPE_INT_RGB);
        for(int i=0;i<w*h;i++){
            int j=i*4;
            image.setRGB(i%w,i/w,(pixels[j]&255)<<16|(pixels[j+1]&255)<<8|(pixels[j+2]&255));
        }
        var r=detector.analyze(image,mode,detail==1);
        var hits=new StringJoiner(",","[","]");
        for(var hit:r.hits()){
            var b=hit.area();
            hits.add("[%d,%s,%d,%d,%d,%d]".formatted(hit.type(),hit.score(),b.x,b.y,b.width,b.height));
        }
        json(e,"{\"mode\":"+r.mode()+",\"hits\":"+hits+"}");
    }
    static void route(HttpExchange e)throws IOException{
        String path=e.getRequestURI().getPath();
        var headers=e.getRequestHeaders();
        if(!HOST.equals(headers.getFirst("Host"))){e.sendResponseHeaders(403,-1);return;}
        if(e.getRequestMethod().equals("POST")){
            if(!("http://"+HOST).equals(headers.getFirst("Origin"))||!"1".equals(headers.getFirst("X-PCB"))){
                e.sendResponseHeaders(403,-1);return;
            }
            if(path.equals("/api/analyze")){analyze(e);return;}
            if(path.equals("/api/report")){
                int max=16*1024*1024;
                byte[] data=e.getRequestBody().readNBytes(max+1);
                if(data.length>max||data.length==0){e.sendResponseHeaders(413,-1);return;}
                var folder=Files.createDirectories(Path.of("reports"));
                var name="PCB-"+java.time.LocalDateTime.now().withNano(0).toString().replace(':','-')+"-"+UUID.randomUUID().toString().substring(0,6)+".html";
                Files.write(folder.resolve(name),data,StandardOpenOption.CREATE_NEW);
                json(e,"{\"file\":\"reports/"+name+"\"}");return;
            }
        }else if(e.getRequestMethod().equals("GET")){
            if(path.equals("/api/health")){json(e,"{\"neural\":"+(detector!=null)+"}");return;}
            if(path.equals("/"))path="/index.html";
            if(path.equals("/bga.png")){try(var file=Web.class.getResourceAsStream("/public/bga.png")){send(e,200,"image/png",file.readAllBytes());return;}}
            if(path.matches("/[a-z0-9-]+\\.(html|css|js)")){
                try(var file=Web.class.getResourceAsStream("/public"+path)){
                    if(file!=null){
                        String type=path.endsWith(".js")?"text/javascript":path.endsWith(".css")?"text/css":"text/html";
                        send(e,200,type+"; charset=utf-8",file.readAllBytes());return;
                    }
                }
            }
        }
        e.sendResponseHeaders(404,-1);
    }
    public static void main(String[] args)throws IOException{
        var server=HttpServer.create(new InetSocketAddress("127.0.0.1",8082),16);
        server.createContext("/",e->{
            try(e){
                try{route(e);}
                catch(EOFException|IllegalArgumentException ex){e.sendResponseHeaders(400,-1);}
                catch(Exception ex){ex.printStackTrace();if(e.getResponseCode()<0)e.sendResponseHeaders(500,-1);}
            }
        });
        server.start();
        System.out.println("PCB Inspector   http://"+HOST+"/   Ctrl+C to stop");
        if(args.length==0)try{java.awt.Desktop.getDesktop().browse(URI.create("http://"+HOST+"/"));}catch(Exception ignored){}
    }
}
