package es.ivsu.ondia;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Un cambio de cola invalida únicamente los elementos que han cambiado de posición. */
final class SourceWindow {
    private final List<String> ids=new ArrayList<>(),keys=new ArrayList<>();
    private int start;
    int size(){return ids.size();}
    String key(int offset){return keys.get(offset);}
    void sync(List<String> queue,int first){
        int n=first>=0?Math.max(0,Math.min(10,queue.size()-first)):0;
        List<String> updated=new ArrayList<>(n);
        for(int i=0;i<n;i++){
            int old=first+i-start;
            updated.add(old>=0 && old<size() && ids.get(old).equals(queue.get(first+i))
                ?keys.get(old):UUID.randomUUID().toString());
        }
        ids.clear();keys.clear();start=first;
        if(n>0)ids.addAll(queue.subList(first,first+n));
        keys.addAll(updated);
    }
    int find(String key,List<String> queue){
        int i=keys.indexOf(key),position=start+i;
        return i>=0&&position<queue.size()&&ids.get(i).equals(queue.get(position))?position:-1;
    }
}
