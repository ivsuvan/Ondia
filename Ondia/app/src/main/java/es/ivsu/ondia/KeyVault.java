package es.ivsu.ondia;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.util.Arrays;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Almacén privado de API. Solo se persisten sobres cifrados. Ejecutar fuera del
 * hilo de interfaz, ya que el almacén del sistema y la escritura son síncronos.
 */
final class KeyVault {
    private static final String PROVIDER="AndroidKeyStore";
    private static final String CIPHER="AES/GCM/NoPadding";
    private static final String PREFIX="es.ivsu.ondia.api.v1.";
    private static final int IV=12,TAG=16;
    private static int limit(String id){return "chatgpt".equals(id)?65536:8192;}
    private static final Object LOCK=new Object();
    private final SharedPreferences prefs;
    private final Keys keys;

    // Cada servicio tiene su propia clave no exportable. Borrar una no afecta
    // a las demás. El identificador también se autentica con el mensaje.
    interface Keys {
        SecretKey get(String alias,boolean create) throws Exception;
        void delete(String alias) throws Exception;
    }

    private static final class AndroidKeys implements Keys {
        private KeyStore store() throws Exception {
            KeyStore store=KeyStore.getInstance(PROVIDER);
            store.load(null);
            return store;
        }
        @Override public SecretKey get(String alias,boolean create) throws Exception {
            KeyStore store=store();
            SecretKey key=(SecretKey)store.getKey(alias,null);
            if(key!=null)return key;
            if(!create || store.containsAlias(alias))throw unavailable();
            KeyGenerator gen=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,PROVIDER);
            gen.init(new KeyGenParameterSpec.Builder(alias,
                    KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                    .setKeySize(256)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setRandomizedEncryptionRequired(true)
                    .build());
            return gen.generateKey();
        }
        @Override public void delete(String alias) throws Exception {
            KeyStore store=store();
            if(store.containsAlias(alias))store.deleteEntry(alias);
        }
    }

    KeyVault(Context c){
        this(c.getSharedPreferences("api_vault",Context.MODE_PRIVATE),new AndroidKeys());
    }
    KeyVault(SharedPreferences prefs,Keys keys){
        this.prefs=prefs;
        this.keys=keys;
    }

    private static String alias(String id){
        if(!"openai".equals(id) && !"magnific".equals(id) && !"eleven".equals(id) && !"gemini".equals(id) && !"subsonic".equals(id) && !"studio".equals(id) && !"grok".equals(id) && !"chatgpt".equals(id) && !"google".equals(id))
            throw new IllegalArgumentException("Servicio desconocido.");
        return PREFIX+id;
    }
    private static GeneralSecurityException unavailable(){
        return new GeneralSecurityException("No se pudo recuperar la clave guardada.");
    }

    // Formato v1 en Base64: versión, IV generado por el proveedor, cifrado y etiqueta.
    String read(String id) throws Exception {
        String alias=alias(id);
        synchronized(LOCK){
            String saved=prefs.getString(id,null);
            if(saved==null)return "";
            if(saved.length()>((1+IV+limit(id)+TAG+2)/3)*4)throw unavailable();
            byte[] box;
            try{box=Base64.getDecoder().decode(saved);}
            catch(IllegalArgumentException ex){throw unavailable();}
            if(box.length<=1+IV+TAG || box.length>1+IV+limit(id)+TAG || box[0]!=1)throw unavailable();
            Cipher cipher=Cipher.getInstance(CIPHER);
            cipher.init(Cipher.DECRYPT_MODE,keys.get(alias,false),new GCMParameterSpec(TAG*8,box,1,IV));
            cipher.updateAAD(alias.getBytes(StandardCharsets.UTF_8));
            byte[] bytes=cipher.doFinal(box,1+IV,box.length-1-IV);
            try{return new String(bytes,StandardCharsets.UTF_8);}
            finally{Arrays.fill(bytes,(byte)0);}
        }
    }

    void write(String id,String secret) throws Exception {
        String alias=alias(id);
        if(secret==null || secret.length()>limit(id))throw new IllegalArgumentException("Clave no válida.");
        synchronized(LOCK){
            if(secret.isEmpty()){
                // Permite olvidar una clave aunque el sobre esté dañado o falte el alias.
                boolean removed;
                try{removed=prefs.edit().remove(id).commit();}
                finally{keys.delete(alias);}
                if(!removed)throw new IOException("No se pudo borrar la clave.");
                return;
            }
            byte[] bytes=secret.getBytes(StandardCharsets.UTF_8);
            byte[] encrypted,iv;
            try{
                if(bytes.length>limit(id))throw new IllegalArgumentException("Clave no válida.");
                Cipher cipher=Cipher.getInstance(CIPHER);
                cipher.init(Cipher.ENCRYPT_MODE,keys.get(alias,true));
                iv=cipher.getIV();
                if(iv==null || iv.length!=IV)throw new GeneralSecurityException("IV no válido.");
                cipher.updateAAD(alias.getBytes(StandardCharsets.UTF_8));
                encrypted=cipher.doFinal(bytes);
            }finally{Arrays.fill(bytes,(byte)0);}
            byte[] box=new byte[1+IV+encrypted.length];
            box[0]=1;
            System.arraycopy(iv,0,box,1,IV);
            System.arraycopy(encrypted,0,box,1+IV,encrypted.length);
            String before=prefs.getString(id,null);
            if(!prefs.edit().putString(id,Base64.getEncoder().encodeToString(box)).commit()){
                // Android puede haber aplicado en memoria un cambio fallido en disco.
                prefs.edit().putString(id,before).commit();
                throw new IOException("No se pudo guardar la clave.");
            }
        }
    }
}
