package dev.spider.hypermorph;

import android.util.Log;
import android.view.*;
import de.robv.android.xposed.*;
import java.lang.ref.WeakReference;
import java.util.*;
import static de.robv.android.xposed.XposedHelpers.*;

/** Selects real host tiles for the two connectivity cards. Never writes sysui_qs_tiles. */
final class ColourPanel {
    private static final String ROOT="miui.systemui.controlcenter.";
    private static final String TAG="HyperMorph.Centre";
    private static WeakReference<Object> owner=new WeakReference<>(null);
    private static boolean active,hasMute,failed;
    private static volatile boolean swap;
    private static int generation;
    static void verify(ViewGroup rv,Object adapter,boolean enabled){
        if(!failed && (owner.get()!=adapter || enabled!=active))request(rv,enabled);
    }
    static boolean split(){return active && hasMute;}
    private static boolean normal(){
        Object a=owner.get();
        return a!=null && "NORMAL".equals(String.valueOf(getObjectField(a,"mode")));
    }
    static void install(ClassLoader cl){
        Class<?> qs=findClassIfExists(ROOT+"qs.QSController",cl);
        if(qs!=null)XposedBridge.hookAllMethods(qs,"getCardStyleTileSpecs",new XC_MethodHook(){
            protected void afterHookedMethod(MethodHookParam p){
                if(swap && p.getResult() instanceof List<?> specs && specs.size()==2 &&
                        specs.contains("wifi") && specs.contains("cell"))
                    p.setResult(new ArrayList<>(Arrays.asList("wifi","bt")));
            }
        });
        Class<?> device=findClassIfExists(ROOT+"panel.main.devicecenter.entry.DeviceCenterEntryController",cl);
        if(device!=null)XposedBridge.hookAllMethods(device,"getSpanSize",new XC_MethodHook(){
            protected void afterHookedMethod(MethodHookParam p){
                if(split() && normal() && Integer.valueOf(4).equals(p.getResult()))p.setResult(2);
            }
        });
        Class<?> list=findClassIfExists(ROOT+"panel.main.qs.QSListController",cl);
        if(list!=null)XposedBridge.hookAllMethods(list,"getListItems",new XC_MethodHook(){
            protected void afterHookedMethod(MethodHookParam p){
                if((!active && order.isEmpty()) || !(p.getResult() instanceof List<?> items))return;
                try{
                    if(!normal() || p.thisObject!=getObjectField(owner.get(),"qsListController"))return;
                    ArrayList<Object> display=new ArrayList<>(items);
                    ArrayList<Object> tiles=new ArrayList<>();
                    ArrayList<Integer> indices=new ArrayList<>();
                    hasMute=false;
                    for(int i=0;i<items.size();i++){
                        Object item=items.get(i);
                        if(item==null || !item.getClass().getName().endsWith(".QSRecord"))continue;
                        indices.add(i);tiles.add(item);
                        if(active && "mute".equals(getObjectField(item,"spec")))hasMute=true;
                    }
                    // Keep non-tile items, hidden controls and Xiaomi's own edit list untouched.
                    tiles.sort(Comparator.comparingInt(item->{
                        String id=(String)getObjectField(item,"spec");
                        if(active && "mute".equals(id))return -1;
                        int pos=order.indexOf(id);
                        return pos<0?Integer.MAX_VALUE:pos;
                    }));
                    for(int i=0;i<tiles.size();i++)display.set(indices.get(i),tiles.get(i));
                    p.setResult(display);
                }catch(Throwable t){Log.w(TAG,"Keeping native order",t);}
            }
        });
    }
    private static List<String> order=List.of();
    private static boolean pending;
    static void order(ViewGroup rv,List<String> next){
        if(order.equals(next))return;
        order=next;
        pending=true;
        rv.post(()->{
            try{
                if(!pending || !rv.isAttachedToWindow() || !normal())return;
                Object adapter=callMethod(rv,"getAdapter");
                if(adapter!=owner.get())return;
                pending=false;
                callMethod(adapter,"notifyChanged",false,false);
                rv.requestLayout();
            }catch(Throwable t){Log.w(TAG,"Order update unavailable",t);}
        });
    }
    static void request(ViewGroup rv,boolean enabled){
        final int ticket=++generation;
        rv.post(()->{
            if(ticket!=generation)return;
            try{
                Object a=callMethod(rv,"getAdapter");
                if(a==null || !rv.isAttachedToWindow())return;
                if(a!=owner.get()){owner=new WeakReference<>(a);failed=false;active=false;hasMute=false;}
                if((enabled==active && enabled==swap) || failed || !normal())return;
                Object list=getObjectField(a,"qsListController");
                Object cards=callMethod(list,"getQsCardsController");
                Object qs=callMethod(getObjectField(cards,"qsController"),"get");
                List<?> records=(List<?>)getObjectField(cards,"cardRecords");
                if(records.size()!=2){
                    if(records.size()>0)failed=true;
                    return;
                }
                active=enabled;
                boolean change=swap!=enabled;
                if(enabled && !swap){
                    List<?> specs=(List<?>)callMethod(qs,"getCardStyleTileSpecs");
                    change=specs.size()==2 && specs.contains("wifi") && specs.contains("cell");
                }
                if(change){
                    swap=enabled;
                    callMethod(qs,"updateExcludeTileSpecs");
                    callMethod(cards,"createCardTiles");
                    if(records.size()!=2 && swap){
                        swap=false;
                        callMethod(qs,"updateExcludeTileSpecs");
                        callMethod(cards,"createCardTiles");
                    }
                    if(rv.isShown())callMethod(cards,"onStart");
                    callMethod(list,"distributeTiles",true);
                    callMethod(cards,"distributeTiles");
                }
                pending=false;callMethod(a,"notifyChanged",false,false);
                rv.requestLayout();
                Log.i(TAG,"Colour panel "+active+", Bluetooth card "+swap+", mute "+hasMute);
            }catch(Throwable err){
                failed=true;
                Log.w(TAG,"Panel composition unavailable",err);
            }
        });
    }
}
