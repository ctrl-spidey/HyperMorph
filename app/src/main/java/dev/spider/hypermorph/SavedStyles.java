package dev.spider.hypermorph;

import android.content.*;
import android.os.Bundle;
import android.provider.Settings;
import java.util.*;
import org.json.JSONObject;

/** Xiaomi moves the old current set to a new history folder on every Apply.
 *  updateTemplate inside the copied config survives that move. */
final class SavedStyles {
    static long activeId(Context context){
        try{
            String raw=Settings.Secure.getString(context.getContentResolver(),"constant_template_editor_info");
            return new JSONObject(raw).optLong("updateTemplate");
        }catch(Exception ignored){return 0;}
    }
    private static SharedPreferences sets(Context context){
        return context.createDeviceProtectedStorageContext().getSharedPreferences("clock_sets",0);
    }
    static void save(Context context,long id,Bundle b){
        if(id<=0 || !b.getBoolean("immersive") || !b.getBoolean("dial"))return;
        try{
            JSONObject data=new JSONObject();
            for(String key:b.keySet())data.put(key,b.get(key));
            SharedPreferences store=sets(context);
            String key=Long.toString(id),value=data.toString();
            if(value.equals(store.getString(key,null)))return;
            SharedPreferences.Editor edit=store.edit().putString(key,value);
            TreeSet<String> old=new TreeSet<>(store.getAll().keySet());
            old.remove(key);
            while(old.size()>=40)edit.remove(old.pollFirst());
            edit.apply();
        }catch(Exception e){android.util.Log.w("HyperMorph","Cannot save set",e);}
    }
    static Bundle read(Context context,long id){
        Bundle b=new Bundle();
        String raw=sets(context).getString(Long.toString(id),null);
        if(raw!=null)try{
            JSONObject data=new JSONObject(raw);
            for(Iterator<String> it=data.keys();it.hasNext();){
                String key=it.next();
                Object value=data.get(key);
                if(value instanceof Number n)b.putInt(key,n.intValue());
                else if(value instanceof Boolean flag)b.putBoolean(key,flag);
                else if(value instanceof String text)b.putString(key,text);
            }
        }catch(Exception ignored){b.clear();}
        if(!b.isEmpty())b.putInt("fontRevision",Prefs.data(context).getInt("fontRevision",0));
        return b;
    }
}
