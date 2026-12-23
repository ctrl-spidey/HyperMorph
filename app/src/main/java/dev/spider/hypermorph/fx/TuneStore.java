package dev.spider.hypermorph.fx;
import android.content.Context;
import java.util.*;
public final class TuneStore {
    static volatile Map<String,String> current=Collections.emptyMap();
    public static Map<String,String> read(Context c){return current;}
    static boolean failed(){return current.isEmpty();}
    public static void set(Map<String,String> values){current=values;}
    static boolean launcher(Context c){
        android.os.Bundle b=c.getContentResolver().call(android.net.Uri.parse("content://dev.spider.hypermorph.config"),"launcher",null,null);
        if(b==null)return false;
        Map<String,String> m=new HashMap<>();
        for(String key:b.keySet())m.put(key,b.getString(key));
        current=m;
        return m.containsValue("1");
    }
}
