package dev.spider.hypermorph;

import android.content.SharedPreferences;
import android.os.Bundle;
import java.util.ArrayDeque;

/** Only simple per-layout values rotate. A set owns one wallpaper, subject mask and signature. */
final class Studio {
    static final String[] KEYS={"layout","font","stroke","tint","finish","minutes","outline","immersiveSize","offset","clockX","clockY",
        "slot0","slot1","slot2","adaptive","liquid","cutAmount","texture","texturePower","customFont"};
    static final int[] DEFAULTS={0,0,0,0,-1,-1,0,100,0,-1,-1,1,2,3,0,0,100,0,55,0};
    static final String[] EXTRA={"clockX","clockY","adaptive","liquid","cutAmount","texture","texturePower","customFont",
        "side","shortcutL","shortcutR","shortcutMono","wake","tilt","responsive","widgetGlass","widgetTint","widgetRadius","tiltPower","musicTint"};
    static int def(String key){
        for(int i=0;i<KEYS.length;i++)if(KEYS[i].equals(key))return DEFAULTS[i];
        return switch(key){
            case "responsive","widgetGlass" -> 1;
            case "widgetTint" -> 46;
            case "widgetRadius" -> 58;
            case "tiltPower" -> 48;
            default -> 0;
        };
    }
    static void read(SharedPreferences p,String prefix,Bundle b){
        for(String key:EXTRA)b.putInt(key,p.getInt(prefix+key,def(key)));
        if(b.getInt("side")!=0)for(String k:KEYS)b.putInt("alt."+k,p.getInt(prefix+"alt."+k,b.getInt(k,def(k))));
        b.putInt("fontRevision",p.getInt("fontRevision",0));
        b.putString("signature",p.getString(prefix+"signature",""));
    }
    static void save(SharedPreferences.Editor e,String prefix,Bundle b){
        for(String key:EXTRA){
            int val=b.getInt(key,def(key));
            e.putInt(key,val).putInt(prefix+key,val);
        }
        if(b.getInt("side")!=0)for(String k:KEYS){
            int v=b.getInt("alt."+k,b.getInt(k,def(k)));
            e.putInt("alt."+k,v).putInt(prefix+"alt."+k,v);
        }
        String line=b.getString("signature","").replaceAll("[\\p{Cntrl}]+"," ").trim();
        if(line.length()>48)line=line.substring(0,48);
        e.putString("signature",line).putString(prefix+"signature",line);
    }
    static int side(int w,int h){return w>h?2:1;}
    static void separate(Bundle b,int side){
        for(String k:KEYS)b.putInt("alt."+k,b.getInt(k,def(k)));
        b.putInt("side",side);
    }
    static void orient(Bundle b,int side){
        if(b.getInt("side")==0||b.getInt("side")==side)return;
        for(String k:KEYS){
            int v=b.getInt(k,def(k));
            b.putInt(k,b.getInt("alt."+k,v));
            b.putInt("alt."+k,v);
        }
        b.putInt("side",side);
    }
    static final class Resolver{
        private Bundle original,rotated;
        Bundle get(Bundle b,int w,int h){
            if(b.getInt("side")==0 || b.getInt("side")==side(w,h))return b;
            if(original!=b){original=b;rotated=new Bundle(b);orient(rotated,side(w,h));}
            return rotated;
        }
    }
    static final class History {
        final ArrayDeque<Bundle> undo=new ArrayDeque<>(),redo=new ArrayDeque<>();
        void mark(Bundle b){
            if(undo.size()==24)undo.removeFirst();
            undo.addLast(new Bundle(b));redo.clear();
        }
        void step(Bundle b,boolean back){
            ArrayDeque<Bundle> src=back?undo:redo;
            if(src.isEmpty())return;
            (back?redo:undo).addLast(new Bundle(b));
            b.clear();b.putAll(src.removeLast());
        }
        void clear(){undo.clear();redo.clear();}
    }
    static void reset(Bundle b){
        for(String k:KEYS)b.putInt(k,def(k));
        for(String k:DialLayout.WIDGET_KEYS)
            if(b.getInt("side")==0 || k.startsWith(b.getInt("side")==1?"row":"column"))b.putInt(k,DialLayout.widgetDefault(k));
        b.putBoolean("hideMissing",true);
        for(String key:EXTRA)if(!key.equals("side"))b.putInt(key,def(key));
        b.putInt("shortcutL",0);b.putInt("shortcutR",0);b.putInt("wake",0);b.putString("signature","");
    }
}
