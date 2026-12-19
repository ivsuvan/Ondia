package es.ivsu.ondia;
import android.content.Context;
import java.io.File;
import java.util.*;
import javax.crypto.*;

final class RadioService extends Context {
    final KeyVault.Keys fakeKeys=new KeyVault.Keys(){
        final Map<String,SecretKey> keys=new HashMap<>();
        public SecretKey get(String alias,boolean create)throws Exception{
            if(create&&!keys.containsKey(alias))keys.put(alias,KeyGenerator.getInstance("AES").generateKey());
            return keys.get(alias);
        }
        public void delete(String alias){keys.remove(alias);}
    };
    CollectionStore store;
    RadioService(File dir){super(dir);store=new CollectionStore(this);}
    void applyBackup(BackupPlan plan)throws Exception{store=plan.commit(this,store).store;}
}
