import javax.imageio.ImageIO;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.*;
import java.awt.event.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.concurrent.ExecutionException;

public final class Inspector extends JFrame {
    static final Color INK=new Color(22,48,47),ACCENT=new Color(174,233,119),PAPER=new Color(246,248,244);
    final JButton open=new JButton("Открыть снимок"),save=new JButton("Сохранить PNG"),csv=new JButton("Выгрузить CSV");
    final JComboBox<String> mode=new JComboBox<>(Detector.MODES);
    final JLabel status=new JLabel("Откройте фото платы или рентгеновский снимок BGA");
    final JLabel heading=new JLabel("Результаты"),fileLabel=new JLabel("Снимок не выбран");
    final DefaultListModel<String> rows=new DefaultListModel<>();
    final JList<String> list=new JList<>(rows);
    final Preview preview=new Preview();
    final JScrollPane scroll=new JScrollPane(preview);
    final JCheckBox detailed=new JCheckBox("Подробно · фото");
    final JCheckBox show=new JCheckBox("Разметка",true);
    BufferedImage image;
    File file;
    Detector.Result result;
    Detector detector;
    boolean busy;
    double zoom=1;
    static String score(float value){return String.format(java.util.Locale.ROOT,"%.3f",value);}
    static JLabel label(String name,int size){
        JLabel text=new JLabel(name);
        text.setFont(new Font("SansSerif",Font.BOLD,size));text.setForeground(INK);
        return text;
    }
    static JPanel strip(Color color){
        JPanel panel=new JPanel(new FlowLayout(FlowLayout.LEFT,10,10));
        panel.setBackground(color);
        return panel;
    }
    Inspector(){
        super("PCB Inspector Fusion 7.1");
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setSize(1200,790);setMinimumSize(new Dimension(950,560));setLocationRelativeTo(null);
        var header=strip(INK);
        var title=label("PCB Inspector  /  Neural",20);
        title.setForeground(Color.WHITE);title.setBorder(new EmptyBorder(3,8,3,26));
        open.setBackground(ACCENT);open.setForeground(INK);
        header.add(title);header.add(open);header.add(mode);
        header.add(save);header.add(csv);add(header,BorderLayout.NORTH);
        JPanel center=new JPanel(new BorderLayout());
        var toolbar=strip(PAPER);
        var minus=new JButton("−");var plus=new JButton("+");var fit=new JButton("По размеру");
        toolbar.add(minus);toolbar.add(fit);toolbar.add(plus);
        show.setOpaque(false);toolbar.add(show);detailed.setOpaque(false);toolbar.add(detailed);toolbar.add(fileLabel);
        center.add(toolbar,BorderLayout.NORTH);
        scroll.getViewport().setBackground(INK);
        scroll.setBorder(null);center.add(scroll);
        JPanel review=new JPanel(new BorderLayout(0,12));
        review.setBackground(PAPER);review.setBorder(new EmptyBorder(16,12,12,12));
        heading.setFont(new Font("SansSerif",Font.BOLD,17));review.add(heading,BorderLayout.NORTH);
        list.setFixedCellHeight(42);list.setSelectionBackground(ACCENT);list.setSelectionForeground(INK);
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        review.add(new JScrollPane(list));review.setPreferredSize(new Dimension(344,0));
        review.add(new JLabel("<html>Балл сети от 0 до 1 не равен вероятности брака.<br>Проверьте отмеченные участки под увеличением.</html>"),BorderLayout.SOUTH);
        add(center);add(review,BorderLayout.EAST);
        status.setBorder(new EmptyBorder(12,16,12,16));status.setForeground(INK);add(status,BorderLayout.SOUTH);
        open.addActionListener(e->choose());
        mode.addActionListener(e->{if(!busy&&file!=null)analyze(file);});
        detailed.addActionListener(e->{if(!busy&&file!=null)analyze(file);});
        show.addActionListener(e->preview.repaint());
        minus.addActionListener(e->scale(zoom/1.4));plus.addActionListener(e->scale(zoom*1.4));
        fit.addActionListener(e->scale(1));
        scroll.getViewport().addComponentListener(new ComponentAdapter(){
            public void componentResized(ComponentEvent e){scale(zoom);}
        });
        save.addActionListener(e->export(false));csv.addActionListener(e->export(true));
        list.addListSelectionListener(e->{
            int i=list.getSelectedIndex();
            if(result!=null&&i>=0&&i<result.hits().size()){
                Rectangle r=preview.box(result.hits().get(i).area());
                r.grow(50,50);preview.scrollRectToVisible(r);
            }
            preview.repaint();
        });
        setWorking(false);
    }
    void choose(){
        JFileChooser picker=new JFileChooser(file==null?null:file.getParentFile());
        picker.setFileFilter(new FileNameExtensionFilter("Фото и рентген (JPEG, PNG, BMP, TIFF)","jpg","jpeg","png","bmp","tif","tiff"));
        if(picker.showOpenDialog(this)==JFileChooser.APPROVE_OPTION)analyze(picker.getSelectedFile());
    }
    void setWorking(boolean on){
        busy=on;detailed.setEnabled(!on);open.setEnabled(!on);mode.setEnabled(!on);
        boolean ready=!on&&result!=null&&result.mode()!=0;
        save.setEnabled(ready);csv.setEnabled(ready);
    }
    static BufferedImage read(File file)throws IOException{
        try(var in=ImageIO.createImageInputStream(file)){
            if(in==null)throw new IOException("Не удалось открыть файл.");
            var readers=ImageIO.getImageReaders(in);
            if(!readers.hasNext())throw new IOException("Используйте JPEG, PNG, BMP или TIFF.");
            var reader=readers.next();
            try{
                reader.setInput(in);
                int w=reader.getWidth(0),h=reader.getHeight(0);
                if(Math.min(w,h)<48||Math.max(w,h)>20000||(long)w*h>32000000)
                    throw new IOException("Нужен снимок от 48 пикселей по каждой стороне, до 32 Мп и 20 000 пикселей по длинной стороне.");
                return reader.read(0);
            }finally{reader.dispose();}
        }
    }
    void analyze(File source){
        if(busy)return;
        result=null;file=null;image=null;rows.clear();setWorking(true);
        preview.repaint();heading.setText("Анализ…");fileLabel.setText(source.getName());
        int requested=mode.getSelectedIndex();
        boolean extra=detailed.isSelected();
        status.setText("Идёт локальный анализ снимка…");
        new SwingWorker<Detector.Result,BufferedImage>(){
            protected Detector.Result doInBackground()throws Exception{
                BufferedImage input=read(source);
                publish(input);
                if(detector==null)detector=new Detector();
                return detector.analyze(input,requested,extra);
            }
            protected void process(List<BufferedImage> frames){
                image=frames.get(0);file=source;scale(1);
                fileLabel.setText(source.getName()+"   "+image.getWidth()+" × "+image.getHeight());
            }
            protected void done(){
                try{
                    result=get();
                    if(result.mode()==0){
                        heading.setText("Снимок отклонён");
                        status.setText("Сеть не распознала плату в выбранном режиме. Проверьте ракурс или выберите другой режим.");
                        return;
                    }
                    int n=0;
                    for(var hit:result.hits()){
                        rows.addElement("   "+(++n)+"    "+Detector.LABELS[hit.type()]+"    "+score(hit.score()));
                    }
                    heading.setText("К проверке  ·  "+n);
                    status.setText(Detector.MODES[result.mode()]+"    /    "+(n==0?"Сеть не выделила участков. Осмотрите снимок вручную.":"Выберите строку, чтобы подсветить участок."));
                    if(n>0)list.setSelectedIndex(0);
                }catch(InterruptedException e){Thread.currentThread().interrupt();}
                catch(ExecutionException e){
                    heading.setText("Ошибка");status.setText("Ошибка обработки. "+e.getCause().getMessage());
                }finally{setWorking(false);}
            }
        }.execute();
    }
    void scale(double z){
        zoom=Math.max(1,Math.min(16,z));
        if(image==null)return;
        Dimension size=scroll.getViewport().getExtentSize();
        double ratio=Math.min(size.width/(double)image.getWidth(),size.height/(double)image.getHeight())*zoom;
        preview.setPreferredSize(new Dimension((int)(image.getWidth()*ratio),(int)(image.getHeight()*ratio)));
        preview.revalidate();preview.repaint();
    }
    static void annotate(Graphics2D g,Detector.Result result,int selected,double scale,int x,int y){
        int index=0;
        for(var hit:result.hits()){
            var r=transform(hit.area(),scale,x,y);
            g.setColor(index==selected?new Color(49,233,250):new Color(255,142,77));
            g.setStroke(new BasicStroke(2));g.draw(r);
            String number=""+(++index);
            int top=Math.max(0,r.y-17);
            int width=g.getFontMetrics().stringWidth(number)+8;
            g.fillRect(r.x,top,width,17);
            g.setColor(Color.BLACK);g.drawString(number,r.x+4,top+13);
        }
    }
    static Rectangle transform(Rectangle r,double scale,int x,int y){
        return new Rectangle(x+(int)(r.x*scale),y+(int)(r.y*scale),Math.max(2,(int)(r.width*scale)),Math.max(2,(int)(r.height*scale)));
    }
    class Preview extends JPanel{
        Preview(){setBackground(INK);}
        double ratio(){return Math.min(getWidth()/(double)image.getWidth(),getHeight()/(double)image.getHeight());}
        Rectangle box(Rectangle r){
            double s=ratio();
            return transform(r,s,(getWidth()-(int)(image.getWidth()*s))/2,(getHeight()-(int)(image.getHeight()*s))/2);
        }
        protected void paintComponent(Graphics graphics){
            super.paintComponent(graphics);
            Graphics2D g=(Graphics2D)graphics.create();
            try{
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                if(image==null){
                    g.setColor(ACCENT);g.setFont(new Font("SansSerif",Font.BOLD,22));
                    String text=busy?"Загрузка…":"Откройте снимок платы";
                    g.drawString(text,(getWidth()-g.getFontMetrics().stringWidth(text))/2,getHeight()/2);return;
                }
                Rectangle r=box(new Rectangle(image.getWidth(),image.getHeight()));
                g.drawImage(image,r.x,r.y,r.width,r.height,null);
                if(result!=null&&show.isSelected())annotate(g,result,list.getSelectedIndex(),ratio(),r.x,r.y);
            }finally{g.dispose();}
        }
    }
    static String report(Detector.Result result){
        StringBuilder output=new StringBuilder("\ufeff№;Гипотеза;Оценка модели;X;Y;Ширина;Высота\r\n");
        int n=0;
        for(var hit:result.hits()){
            Rectangle r=hit.area();
            output.append(++n).append(';').append(Detector.LABELS[hit.type()]).append(';').append(score(hit.score()))
              .append(';').append(r.x).append(';').append(r.y).append(';').append(r.width).append(';').append(r.height).append("\r\n");
        }
        return output.toString();
    }
    void export(boolean table){
        String suffix=table?".csv":".png";
        JFileChooser picker=new JFileChooser(file.getParentFile());
        picker.setSelectedFile(new File(file.getName()+"-inspection"+suffix));
        if(picker.showSaveDialog(this)!=JFileChooser.APPROVE_OPTION)return;
        File dst=picker.getSelectedFile();
        if(!dst.getName().toLowerCase().endsWith(suffix))dst=new File(dst.getPath()+suffix);
        if(dst.exists()&&JOptionPane.showConfirmDialog(this,"Заменить файл?","Сохранение",JOptionPane.YES_NO_OPTION)!=JOptionPane.YES_OPTION)return;
        try{
            if(dst.getCanonicalFile().equals(file.getCanonicalFile()))throw new IOException("Выберите другое имя для отчёта.");
            if(table)Files.writeString(dst.toPath(),report(result),StandardCharsets.UTF_8);
            else{
                var output=Detector.resize(image,image.getWidth(),image.getHeight());
                Graphics2D g=output.createGraphics();annotate(g,result,-1,1,0,0);g.dispose();
                ImageIO.write(output,"png",dst);
            }
            status.setText("Сохранено  ·  "+dst.getName());
        }catch(IOException e){status.setText("Ошибка сохранения. "+e.getMessage());}
    }
    public static void main(String[] args)throws Exception{
        if(args.length==1&&args[0].equals("--self-test")){
            Smoke.main(new String[0]);
            return;
        }
        UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        SwingUtilities.invokeLater(()->{
            Inspector window=new Inspector();
            window.setVisible(true);
            if(args.length>0)window.analyze(new File(args[0]));
        });
    }
}
