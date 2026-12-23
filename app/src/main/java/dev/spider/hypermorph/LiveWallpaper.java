package dev.spider.hypermorph;

import android.app.WallpaperInfo;
import android.app.WallpaperManager;
import android.content.Context;
import android.os.Build;
import android.provider.Settings;
import org.json.JSONObject;

/** A Xiaomi video can have a normal wallpaper file. That file is only its cover. */
final class LiveWallpaper {
    static final String SETTING="constant_template_editor_info";
    static boolean moving(String type,int video,boolean depth,String origin){
        return "video".equalsIgnoreCase(type) || "live".equalsIgnoreCase(type) ||
            "motion".equalsIgnoreCase(type) || depth || video>0 ||
            (origin!=null && (origin.endsWith("/videoWallpaper") || origin.endsWith(".mp4")));
    }
    static boolean template(String json){
        if(json==null || json.isEmpty())return false;
        try{
            JSONObject info=new JSONObject(json).getJSONObject("lockscreenInfo").getJSONObject("wallpaperInfo");
            return moving(info.optString("resourceType"),info.optInt("videoType"),
                info.optBoolean("isDepthVideo"),info.optString("originResourcePath"));
        }catch(Exception ignored){return false;}
    }
    static boolean active(Context context){
        try{
            if(template(Settings.Secure.getString(context.getContentResolver(),SETTING)))return true;
        }catch(RuntimeException ignored){}
        try{
            WallpaperManager wm=WallpaperManager.getInstance(context);
            WallpaperInfo info=Build.VERSION.SDK_INT>=34?wm.getWallpaperInfo(WallpaperManager.FLAG_LOCK):null;
            if(info==null && wm.getWallpaperId(WallpaperManager.FLAG_LOCK)<0)info=wm.getWallpaperInfo();
            if(info==null)return false;
            String service=info.getServiceName();
            return service!=null && !service.endsWith(".ImageWallpaper") &&
                !service.endsWith(".MiuiKeyguardPictorialWallpaper");
        }catch(RuntimeException ignored){return false;}
    }
    // Runs in Xiaomi's editor. Inspect the draft, since the applied set may still be a photo.
    static boolean draft(Object info,boolean fallback){
        if(info==null)return fallback;
        String type=null,origin=null;
        int video=0;
        boolean depth=false;
        try{type=(String)info.getClass().getMethod("getResourceType").invoke(info);}catch(Exception ignored){}
        try{origin=(String)info.getClass().getMethod("getOriginResourcePath").invoke(info);}catch(Exception ignored){}
        try{video=(Integer)info.getClass().getMethod("getVideoType").invoke(info);}catch(Exception ignored){}
        try{depth=(Boolean)info.getClass().getMethod("isDepthVideo").invoke(info);}catch(Exception ignored){}
        if(moving(type,video,depth,origin))return true;
        return (type==null || type.isEmpty()) && fallback;
    }
}
