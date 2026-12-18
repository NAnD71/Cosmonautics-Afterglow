package dev.afterglowbliss;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;
import javax.imageio.ImageIO;

/** Offline baker for four seamless terrain materials. RGB = regional elevation,
 * fine relief, local slope. Only the generated maps are needed by the renderer. */
final class SurfaceBake {
    static final int SIZE=128;
    static int value(double v){return (int)Math.round(255*Math.clamp(v,0.,1.));}
    static double sample(double[][] h,int x,int z){return h[x & (SIZE-1)][z & (SIZE-1)];}
    public static void main(String[] args) throws IOException {
        Path folder=Path.of(args[0]);
        Files.createDirectories(folder);
        String[] names={"terra","verdigris","cinnabar","gloam"};
        for(int k=0;k<4;k++){
            var rng=new Random(95231+13*k);
            double[][] coarse=new double[SIZE][SIZE],fine=new double[SIZE][SIZE];
            for(int j=0;j<106;j++){
                int span=2+j/5;
                int a=rng.nextInt(2*span+1)-span, b=rng.nextInt(2*span+1)-span;
                if(a==0 && b==0)continue;
                double phase=rng.nextDouble()*Math.PI*2;
                for(int x=0;x<SIZE;x++)for(int y=0;y<SIZE;y++){
                    double v=Math.sin(phase+(a*x+b*y)*(2*Math.PI/SIZE));
                    if(j<21)coarse[x][y]+=v*.066;
                    else fine[x][y]+=v*.028;
                }
            }
            var map=new BufferedImage(SIZE,SIZE,BufferedImage.TYPE_INT_RGB);
            for(int x=0;x<SIZE;x++)for(int y=0;y<SIZE;y++){
                double f=fine[x][y],h=coarse[x][y]+f*.31;
                double slope=sample(fine,x-1,y)-sample(fine,x+1,y);
                double detail=switch(k){
                    case 0 -> .78-2.15*Math.abs(h)+.55*f;
                    case 1 -> .5+f+.11*Math.sin(31*h);
                    case 2 -> .27+Math.exp(-Math.abs(h)*21)+.58*f;
                    default -> .45+f*1.3+.14*Math.cos(26*(h+f));
                };
                map.setRGB(x,y,(value(.5+h)<<16)|(value(detail)<<8)|value(.5+.85*slope));
            }
            var file=folder.resolve(names[k]+".png");
            ImageIO.write(map,"png",file.toFile());
            Files.writeString(folder.resolve(names[k]+".png.mcmeta"),"{\"texture\":{\"blur\":true,\"clamp\":false}}\n");
        }
    }
}
