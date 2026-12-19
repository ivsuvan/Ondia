package es.ivsu.ondia;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

public final class BackupProbe {
    private static final char[] PASS="  España 🎧 café e\u0301  ".toCharArray();
    private interface Call {byte[] run() throws IOException;}
    private static void reject(Call attempt,String prefix) throws Exception {
        try{attempt.run();throw new AssertionError("La copia no debía aceptarse.");}
        catch(IOException expected){assert expected.getMessage().startsWith(prefix):expected.getMessage();}
    }
    public static void main(String[] args) throws Exception{
        Path temp=Path.of(args[0]);
        byte[] source=Files.readAllBytes(temp.resolve("source.json"));
        byte[] mac=Files.readAllBytes(temp.resolve("mac.ondia"));
        byte[] opened=BackupCodec.decrypt(mac,PASS);
        assert Arrays.equals(opened,source);
        assert new String(opened,StandardCharsets.UTF_8).contains("Canción de prueba");
        byte[] first=BackupCodec.encrypt(opened,PASS),second=BackupCodec.encrypt(opened,PASS);
        assert first.length==opened.length+52;
        assert !Arrays.equals(first,second);
        assert Arrays.equals(BackupCodec.decrypt(first,PASS),source);
        Files.write(temp.resolve("android.ondia"),first);
        String wrong="Contraseña incorrecta o copia dañada.";
        reject(()->BackupCodec.decrypt(mac,"España 🎧 café e\u0301".toCharArray()),wrong);
        reject(()->BackupCodec.decrypt(mac,new char[0]),"Usa una");
        reject(()->BackupCodec.decrypt(mac,new char[1025]),"Usa una");
        reject(()->BackupCodec.encrypt(opened,"inválida\ud800".toCharArray()),"Vuelve");
        reject(()->BackupCodec.decrypt(new byte[53],PASS),"El archivo");
        reject(()->BackupCodec.decrypt(new byte[52],PASS),"La copia");
        reject(()->BackupCodec.decrypt(new byte[BackupCodec.MAX_BYTES+1],PASS),"La copia supera");
        reject(()->BackupCodec.encrypt(new byte[BackupCodec.MAX_PLAIN+1],PASS),"La copia supera");
        for(int p:new int[]{7,8,24,36,mac.length-1}){
            byte[] altered=mac.clone();altered[p]^=1;
            reject(()->BackupCodec.decrypt(altered,PASS),p==7?"El archivo":wrong);
        }
        reject(()->BackupCodec.decrypt(Arrays.copyOf(mac,mac.length-3),PASS),wrong);
        System.out.println("OK · Mac a Java, Unicode, aleatoriedad, límites e integridad.");
    }
}
