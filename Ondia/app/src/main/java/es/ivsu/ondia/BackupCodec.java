package es.ivsu.ondia;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/** Formato compartido con Mac/backup-codec.cjs. El llamante trabaja fuera
 * del hilo principal y borra sus propios datos y contraseña cuando termina.
 * v1 = ONDIABK + 01 | sal (16) | IV (12) | JSON UTF-8 cifrado | etiqueta (16).
 * La cabecera completa se autentica. El archivo no elige el coste de derivación. */
final class BackupCodec {
    private static final byte[] MAGIC = {'O','N','D','I','A','B','K',1};
    private static final int SALT=16, IV=12, TAG=16, HEADER=MAGIC.length+SALT+IV;
    private static final int ITERATIONS=600_000;
    static final int MAX_BYTES=32*1024*1024, MAX_PLAIN=MAX_BYTES-HEADER-TAG;
    private static final String INVALID="Contraseña incorrecta o copia dañada.";
    private static final String SIZE="La copia supera el límite de 32 MB.";
    private BackupCodec(){}

    private static void validate(char[] password) throws IOException {
        if(password==null || password.length<8 || password.length>1024)
            throw new IOException("Usa una contraseña de entre 8 y 1024 caracteres.");
        for(int i=0;i<password.length;i++){
            if(!Character.isSurrogate(password[i]))continue;
            if(i+1==password.length || !Character.isSurrogatePair(password[i],password[i+1]))
                throw new IOException("Vuelve a escribir la contraseña.");
            i++;
        }
    }

    private static Cipher cipher(int mode,byte[] file,char[] password) throws GeneralSecurityException {
        byte[] salt=Arrays.copyOfRange(file,MAGIC.length,MAGIC.length+SALT);
        PBEKeySpec spec=new PBEKeySpec(password,salt,ITERATIONS,256);
        byte[] key=null;
        try{
            key=SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(mode,new SecretKeySpec(key,"AES"),new GCMParameterSpec(TAG*8,file,HEADER-IV,IV));
            cipher.updateAAD(file,0,HEADER);
            return cipher;
        }finally{
            spec.clearPassword();
            if(key!=null)Arrays.fill(key,(byte)0);
        }
    }

    static byte[] encrypt(byte[] json,char[] password) throws IOException {
        validate(password);
        if(json==null || json.length==0)throw new IOException("No hay datos para guardar.");
        if(json.length>MAX_PLAIN)throw new IOException(SIZE);
        byte[] file=new byte[HEADER+json.length+TAG];
        System.arraycopy(MAGIC,0,file,0,MAGIC.length);
        try{
            byte[] random=new byte[SALT+IV];
            new SecureRandom().nextBytes(random);
            System.arraycopy(random,0,file,MAGIC.length,random.length);
            int length=cipher(Cipher.ENCRYPT_MODE,file,password).doFinal(json,0,json.length,file,HEADER);
            if(length!=json.length+TAG)throw new GeneralSecurityException();
            return file;
        }catch(GeneralSecurityException|RuntimeException e){
            throw new IOException("No se pudo cifrar la copia de Ondia.");
        }
    }

    static byte[] decrypt(byte[] file,char[] password) throws IOException {
        validate(password);
        if(file==null || file.length<=HEADER+TAG)throw new IOException("La copia está incompleta.");
        if(file.length>MAX_BYTES)throw new IOException(SIZE);
        for(int i=0;i<MAGIC.length;i++)if(file[i]!=MAGIC[i])
            throw new IOException("El archivo no es una copia compatible de Ondia.");
        try{
            // Devolver el texto solo si el proveedor ha validado la etiqueta.
            return cipher(Cipher.DECRYPT_MODE,file,password).doFinal(file,HEADER,file.length-HEADER);
        }catch(GeneralSecurityException|RuntimeException e){
            throw new IOException(INVALID);
        }
    }
}
