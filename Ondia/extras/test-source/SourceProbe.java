package es.ivsu.ondia;
import java.util.*;
public final class SourceProbe {
    public static void main(String[] args) {
        SourceWindow window=new SourceWindow();
        List<String> q=new ArrayList<>(Arrays.asList("a","b","b","d","e","f","g","h","i","j","k","l"));
        window.sync(q,0);
        assert window.size()==10;
        String old=window.key(0),b1=window.key(1),b2=window.key(2);
        assert !b1.equals(b2)&&window.find(b1,q)==1&&window.find(b2,q)==2;
        window.sync(q,1);
        assert window.size()==10&&window.find(old,q)==-1&&window.find(b1,q)==1;
        Collections.swap(q,1,3);
        assert window.find(b1,q)==-1;
        window.sync(q,1);
        assert window.find(b1,q)==-1&&window.find(b2,q)==2;
        window.sync(q,11);
        assert window.size()==1&&window.find(window.key(0),q)==11;
        q.clear();
        assert window.find(window.key(0),q)==-1;
        window.sync(q,-1);
        assert window.size()==0;
        System.out.println("OK ventana de reproducción, duplicados, salto, reordenación e ID caducado");
    }
}
