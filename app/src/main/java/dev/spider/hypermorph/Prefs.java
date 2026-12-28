package dev.spider.hypermorph;

import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.*;

public class Prefs extends ContentProvider {
    static final String ACTION="dev.spider.hypermorph.REFRESH";
    static final Uri URI=Uri.parse("content://dev.spider.hypermorph.config");
    static SharedPreferences data(Context c) {
        return c.createDeviceProtectedStorageContext().getSharedPreferences("effects",0);
    }
    public ParcelFileDescriptor openFile(Uri uri,String mode)throws java.io.FileNotFoundException{
        int uid=Binder.getCallingUid();
        if((uid!=1000 && uid!=android.os.Process.myUid()) || !ClockFont.URI.equals(uri) || !"r".equals(mode))
            throw new java.io.FileNotFoundException();
        return ParcelFileDescriptor.open(ClockFont.file(getContext()),ParcelFileDescriptor.MODE_READ_ONLY);
    }
    public boolean onCreate(){return true;}
    public Bundle call(String method,String arg,Bundle extras){
        if("style".equals(method)){
            if(Binder.getCallingUid()!=1000)return null;
            long id=Binder.clearCallingIdentity();
            try{
                SharedPreferences prefs=data(getContext());
                if("tools".equals(arg)){
                    Bundle flags=new Bundle();flags.putBoolean("tools",prefs.getBoolean("editorTools",true));
                    return flags;
                }
                if("saved".equals(arg) && extras!=null)return SavedStyles.read(getContext(),extras.getLong("setId"));
                int face=Math.max(0,Math.min(Faces.NAMES.length-1,extras==null?0:extras.getInt("face")));
                String prefix="face"+face+".";
                if("immersive".equals(arg)||"xiaomi".equals(arg)||("stockApplied".equals(arg)&&prefs.getBoolean("immersive",false))){
                    boolean on="immersive".equals(arg);
                    SharedPreferences.Editor edit=prefs.edit().putBoolean("dial",on).putBoolean("immersive",on);
                    if(on && extras!=null){
                        int old=prefs.getInt("face",0);
                        if(face!=old && prefs.contains("font")){
                            String previous="face"+old+".";
                            for(String k:new String[]{"immersiveSize","slot0","slot1","slot2"})
                                if(prefs.contains(k))edit.putInt(previous+k,prefs.getInt(k,0));
                            edit.putBoolean(previous+"depth",prefs.getBoolean("depth",true));
                        }
                        edit.putInt("face",face);
                        for(String key:DialLayout.WIDGET_KEYS){
                            int value=DialLayout.widgetValue(key,extras.getInt(key,DialLayout.widgetDefault(key)));
                            edit.putInt(key,value).putInt(prefix+key,value);
                        }
                        edit.putBoolean("hideMissing",extras.getBoolean("hideMissing",true))
                            .putBoolean(prefix+"hideMissing",extras.getBoolean("hideMissing",true));
                        int stroke=Math.max(-300,Math.min(450,extras.getInt("stroke")));
                        edit.putInt("stroke",stroke).putInt(prefix+"stroke",stroke);
                        for(String key:new String[]{"layout","font","tint"}){
                            int max="font".equals(key)?Faces.FONT_NAMES.length:"layout".equals(key)?Faces.LAYOUT_NAMES.length:Faces.COLORS.length;
                            int val=Math.max(0,Math.min(max-1,extras.getInt(key)));
                            edit.putInt(key,val).putInt(prefix+key,val);
                        }
                        ClockFinish.save(edit,prefix,extras);Studio.save(edit,prefix,extras);
                        int offset=Math.max(-120,Math.min(440,extras.getInt("offset")));
                        edit.putInt("offset",offset).putInt(prefix+"offset",offset);
                        edit.putInt("maskWallpaper",extras.getInt("maskWallpaper",-1));
                        int maskId=extras.getInt("maskId");
                        String mask=extras.getString("mask","");
                        if(mask.length()<=88000){
                            edit.putString("mask",mask).putString(prefix+"mask",mask);
                            edit.putInt("maskId",maskId).putInt(prefix+"maskId",maskId);
                        }
                        boolean depth=extras.getBoolean("depth");
                        edit.putBoolean("depth",depth).putBoolean(prefix+"depth",depth);
                        int size=DialLayout.clampSize(extras.getInt("immersiveSize",100));
                        edit.putInt(prefix+"immersiveSize",size).putInt("immersiveSize",size);
                        for(int i=0;i<3;i++){
                            int slot=extras.getInt("slot"+i,-1);
                            if(slot>=0 && slot<GlassDial.CHOICES.length)edit.putInt("slot"+i,slot).putInt(prefix+"slot"+i,slot);
                        }
                    }
                    edit.apply();
                    getContext().sendBroadcast(new Intent(ACTION).setPackage("com.android.systemui"));
                }
                Bundle result=new Bundle();
                GlassDial.settings(prefs,result);
                if(("immersive".equals(arg)||"active".equals(arg)) && extras!=null){
                    SavedStyles.save(getContext(),extras.getLong("setId"),result);
                }
                if("read".equals(arg)){
                    result.putBoolean("immersive",true);
                    if(result.getInt("face")!=face || !prefs.contains("font")){
                        for(String key:DialLayout.WIDGET_KEYS)
                            result.putInt(key,prefs.getInt(prefix+key,DialLayout.widgetDefault(key)));
                        result.putBoolean("hideMissing",prefs.getBoolean(prefix+"hideMissing",true));
                        result.putInt("offset",prefs.getInt(prefix+"offset",0));
                        result.putInt("maskId",prefs.getInt(prefix+"maskId",0));
                        result.putString("mask",prefs.getString(prefix+"mask",""));
                        result.putInt("stroke",prefs.getInt(prefix+"stroke",0));
                        result.putInt("layout",prefs.getInt(prefix+"layout",face));
                        result.putInt("font",prefs.getInt(prefix+"font",Faces.FONTS[face]));
                        result.putInt("tint",prefs.getInt(prefix+"tint",Faces.TINTS[face]));
                        ClockFinish.read(prefs,prefix,result);Studio.read(prefs,prefix,result);
                        result.putInt("immersiveSize",prefs.getInt(prefix+"immersiveSize",100));
                        result.putBoolean("depth",prefs.getBoolean(prefix+"depth",true));
                        for(int i=0;i<3;i++)result.putInt("slot"+i,prefs.getInt(prefix+"slot"+i,result.getInt("slot"+i)));
                    }
                    result.putInt("face",face);
                }
                return result;
            }finally{Binder.restoreCallingIdentity(id);}
        }
        if("launcher".equals(method)){
            String[] pkgs=getContext().getPackageManager().getPackagesForUid(Binder.getCallingUid());
            if(pkgs==null || !java.util.Arrays.asList(pkgs).contains("com.miui.home"))return null;
            SharedPreferences p=data(getContext());
            Bundle out=new Bundle();
            for(String k:new String[]{"resize","genie","curtain","folder_glass","icon_glass","dock_glass","folder_morph","menu","drawer","press"}){
                String key="icehome_"+k+"_on";
                out.putString(key,p.getBoolean(key,false)?"1":"0");
            }
            // Keep saved groups intact while stacks are unavailable, including on older hooks.
            out.putString("icehome_widgets_on", "0");
            out.putString("icehome_stack_on", "0");
            out.putString("recentDeck",p.getBoolean("recentDeck",true)?"1":"0");
            out.putString("deckTop",p.getBoolean("deckTop",false)?"1":"0");
            out.putString("privateTasks",p.getString("privateTasks",""));
            out.putString("icehome_dark_icons_on",p.getBoolean("darkIcons",false)?"1":"0");
            out.putString("icehome_dark_icons_live",p.getBoolean("darkIconsLive",false)?"1":"0");
            String iconPack=p.getString("iconPack","");
            out.putString("icehome_icon_pack",iconPack==null?"":iconPack.trim());
            out.putString("icehome_icon_pack_on",(iconPack!=null && !iconPack.trim().isEmpty())?"1":"0");
            out.putString("icehome_icon_pack_mask",p.getBoolean("iconPackMask",true)?"1":"0");
            boolean gaming=p.getBoolean("gaming",true);
            out.putString("icehome_auto_game",gaming?"1":"0");
            out.putString("icehome_exclude",gaming?p.getString("games",""):"");
            int quality=p.getInt("genieQuality",60);
            if(p.getBoolean("frameBudget",true) && p.getBoolean("highRefresh",true)){
                android.util.DisplayMetrics dm=getContext().getResources().getDisplayMetrics();
                long pixels=(long)dm.widthPixels*dm.heightPixels;
                if(pixels>1250000L)quality=Math.min(quality,Math.max(50,(int)(100*Math.sqrt(1250000d/pixels))));
            }
            out.putString("icehome_genie_quality",String.valueOf(quality));
            out.putString("icehome_genie_fps",p.getBoolean("highRefresh",true)?"4":"2");
            out.putString("icehome_anim_speed",String.valueOf(p.getInt("launcherSpeed",100)/100f));
            out.putString("icehome_anim_bounce",String.valueOf(p.getInt("launcherBounce",10)/100f));
            return out;
        }
        if("centre".equals(method)){
            if(Binder.getCallingUid()!=1000 || extras==null)return null;
            long token=Binder.clearCallingIdentity();
            try{
                String key=CentreProfile.KEY;
                CentreProfile profile=CentreProfile.read(extras.getString(key));
                SharedPreferences.Editor editor=data(getContext()).edit().putString(key,profile.toString());
                for(int i=0;i<CentreProfile.SLOTS;i++){
                    String k=CentreProfile.slot(i);
                    if(extras.containsKey(k))editor.putString(k,CentreProfile.read(extras.getString(k)).toString());
                }
                if(!editor.commit())return null;
                getContext().sendBroadcast(new Intent(ACTION).setPackage("com.android.systemui"));
                return new Bundle();
            }finally{Binder.restoreCallingIdentity(token);}
        }
        if (!"read".equals(method) && !"event".equals(method)) return null;
        int uid=Binder.getCallingUid();
        if(uid!=android.os.Process.myUid()){
            String[] packages=getContext().getPackageManager().getPackagesForUid(uid);
            if(packages==null || !java.util.Arrays.asList(packages).contains("com.android.systemui")) return null;
        }
        SharedPreferences p=data(getContext());
        Bundle b=new Bundle();
        b.putString(CentreProfile.KEY,p.getString(CentreProfile.KEY,CentreProfile.DEFAULT));
        for(int i=0;i<CentreProfile.SLOTS;i++){
            String key=CentreProfile.slot(i);if(p.contains(key))b.putString(key,p.getString(key,null));
        }
        b.putBoolean("gaming",p.getBoolean("gaming",true));
        b.putString("games",p.getString("games",""));
        GlassDial.settings(p,b);
        b.putBoolean("editorTools",p.getBoolean("editorTools",true));
        for(String k:new String[]{"ccGlass","bannerGlass","curtain","keys"})b.putBoolean(k,p.getBoolean(k,false));
        b.putBoolean("pinFace",p.getBoolean("pinFace",p.getBoolean("keys",false)));
        b.putBoolean("lightCC",p.getBoolean("lightCC",true));
        b.putInt("ccBlur",p.getInt("ccBlur",8));
        b.putInt("lens",p.getInt("lens",20));
        b.putInt("veil",p.getInt("veil",35));
        b.putInt("bend",p.getInt("bend",100));
        boolean events=false;
        for(int i=0;i<3;i++)events|=b.getInt("slot"+i)==6 || (b.getInt("side")!=0 && b.getInt("alt.slot"+i)==6);
        b.putBoolean("eventEnabled",events && b.getBoolean("dial"));
        if("event".equals(method)){
            Bundle out=new Bundle();
            if(!b.getBoolean("eventEnabled") || getContext().checkSelfPermission(android.Manifest.permission.READ_CALENDAR)!=0)return out;
            long token=Binder.clearCallingIdentity();
            try{
                long now=System.currentTimeMillis();
                Uri uri=android.provider.CalendarContract.Instances.CONTENT_URI.buildUpon()
                    .appendPath(""+now).appendPath(""+(now+86400000L)).build();
                try(Cursor c=getContext().getContentResolver().query(uri,new String[]{"begin"},
                    "begin>? AND allDay=0 AND visible=1",new String[]{""+now},"begin ASC")){
                    if(c!=null && c.moveToFirst())out.putString("time",android.text.format.DateFormat.getTimeFormat(getContext()).format(new java.util.Date(c.getLong(0))));
                }
            }catch(RuntimeException ignored){}finally{Binder.restoreCallingIdentity(token);}
            return out;
        }
        b.putBoolean("glass",p.getBoolean("glass",p.getBoolean("stack",false)));
        b.putBoolean("blur",p.getBoolean("blur",p.getBoolean("stack",false)));
        b.putInt("opacity",Math.max(65,Math.min(100,p.getInt("opacity",82))));
        b.putBoolean("lockStack",p.getBoolean("lockStack",false));
        b.putBoolean("player",p.getBoolean("player",p.getBoolean("lockStack",false)));
        b.putBoolean("playerLarge",p.getBoolean("playerLarge",false));
        b.putBoolean("playerArt",p.getBoolean("playerArt",true));
        b.putInt("playerWidth",p.getInt("playerWidth",400));
        b.putInt("playerLift",p.getInt("playerLift",84));
        for(String key:new String[]{"volume","volHaptic","volHide"})b.putBoolean(key,p.getBoolean(key,false));
        for(String key:new String[]{"follow","trap","stretch"})b.putInt(key,p.getInt(key,100));
        b.putInt("volSize",p.getInt("volSize",82));
        b.putInt("drop",p.getInt("drop",20));
        b.putInt("rowBlur",p.getInt("rowBlur",0));
        b.putInt("depthZoom",p.getInt("depthZoom",12));
        b.putInt("panelDim",p.getInt("panelDim",40));
        b.putInt("bannerBlur",p.getInt("bannerBlur",70));
        b.putBoolean("wave",p.getBoolean("wave",false));
        b.putBoolean("popup",p.getBoolean("popup",false));
        b.putInt("waveTime",p.getInt("waveTime",390));
        b.putInt("waveBounce",p.getInt("waveBounce",48));
        b.putInt("waveGap",p.getInt("waveGap",32));
        b.putInt("popTime",p.getInt("popTime",420));
        b.putInt("popBounce",p.getInt("popBounce",60));
        b.putBoolean("motion",p.getBoolean("motion",false));
        b.putInt("gap",p.getInt("gap",5));
        b.putInt("inset",p.getInt("inset",5));
        b.putInt("duration",p.getInt("duration",260));
        b.putLong("reset",p.getLong("reset",0));
        return b;
    }
    public Cursor query(Uri u,String[] a,String s,String[] b,String o){return null;}
    public String getType(Uri u){return null;}
    public Uri insert(Uri u,ContentValues v){return null;}
    public int update(Uri u,ContentValues v,String s,String[] a){return 0;}
    public int delete(Uri u,String s,String[] a){return 0;}
}
