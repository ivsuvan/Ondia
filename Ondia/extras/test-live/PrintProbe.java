package es.ivsu.ondia;

import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import javax.imageio.ImageIO;

/** Prueba sobre las portadas reales de muestra. No requiere permisos de Android. */
public final class PrintProbe {
    public static void main(String[] args)throws Exception{
        final int size=320;
        BufferedImage sheet=ImageIO.read(new File(args[0]));
        int prints=(int)Arrays.stream(PlayerLook.values()).filter(AlbumPrint::enabled).count();
        BufferedImage proof=new BufferedImage(size*(prints+1),size*3,BufferedImage.TYPE_INT_RGB);
        Set<Integer> variants=new HashSet<>();
        for(int track=0;track<3;track++){
            BufferedImage original=new BufferedImage(size,size,BufferedImage.TYPE_INT_RGB);
            java.awt.Graphics2D painter=original.createGraphics();
            int edge=sheet.getHeight();
            painter.drawImage(sheet,0,0,size,size,track*edge,0,(track+1)*edge,edge,null);
            painter.dispose();
            int[] src=original.getRGB(0,0,size,size,null,0,size), saved=src.clone();
            proof.setRGB(0,track*size,size,size,src,0,size);
            int x=size;
            for(PlayerLook look:PlayerLook.values()){
                int[] out=AlbumPrint.paint(src,size,look);
                assert Arrays.equals(src,saved);
                if(!AlbumPrint.enabled(look)){assert out==src;continue;}
                assert !Arrays.equals(src,out)&&out.length==src.length;
                assert variants.add(Arrays.hashCode(out));
                assert Arrays.equals(out,AlbumPrint.paint(src,size,look));
                assert Arrays.stream(out).allMatch(p->(p>>>24)==255);
                if(look==PlayerLook.PIXEL){
                    assert Arrays.stream(out).distinct().count()<=32;
                    assert out[0]==out[5*size+5];
                }
                if(look==PlayerLook.WINAMP){
                    assert Arrays.stream(out).allMatch(p->(p>>8&255)>=(p&255) && (p&255)>=(p>>16&255));
                }
                proof.setRGB(x,track*size,size,size,out,0,size);x+=size;
            }
        }
        assert prints>=5 && variants.size()==3*prints;
        if(args.length>1)ImageIO.write(proof,"png",new File(args[1]));
        System.out.printf("OK 3 portadas × %d diseños. %d impresiones distintas.%n",PlayerLook.values().length,variants.size());
    }
}
