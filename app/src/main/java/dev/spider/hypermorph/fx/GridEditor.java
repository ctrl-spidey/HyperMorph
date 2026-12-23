package dev.spider.hypermorph.fx;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;
import dev.spider.hypermorph.fx.xp.*;
import java.util.*;


/** The launcher keeps ownership of every original shortcut and occupied cell. */
final class GridEditor {
    static SharedPreferences prefs;
    static boolean folders,widgets,editing;
    static final String BASE="com.miui.home.launcher.";
    static final WeakHashMap<ViewGroup,Boolean> pages=new WeakHashMap<>();
    static final WeakHashMap<View,Slot> slots=new WeakHashMap<>();
    static final android.os.Handler handler=new android.os.Handler(android.os.Looper.getMainLooper());
    static final Runnable finish=()->edit(false);
    static View pressed;
    static float x,y;
    static boolean resizing,hasStacks;
    static final String[] sizes={"Compact · 75%","Original","Large · 2 × 2","Extra large · 3 × 3"};
    static final Rect hit=new Rect();
    static void install(Context context,ClassLoader cl,boolean f,boolean w){
        prefs=context.getSharedPreferences("hypermorph_grid",0);
        folders=f;widgets=w;
        Class<?> cell=XposedHelpers.findClass(BASE+"CellLayout",cl);
        Class<?> launcher=XposedHelpers.findClass(BASE+"Launcher",cl);
        XC_MethodHook layout=new XC_MethodHook(){
            protected void afterHookedMethod(MethodHookParam p){
                ViewGroup g=(ViewGroup)p.thisObject;
                if(!pages.containsKey(g))pages.put(g,false);
                schedule(g);
            }
        };
        if(XposedBridge.hookAllMethods(cell,"onLayout",layout).isEmpty())throw new IllegalStateException("CellLayout");
        XposedBridge.hookAllMethods(cell,"setEditMode",layout);
        if(XposedBridge.hookAllMethods(launcher,"dispatchTouchEvent",new XC_MethodHook(){
            protected void beforeHookedMethod(MethodHookParam p){
                try{if(touch((Activity)p.thisObject,(MotionEvent)p.args[0]))p.setResult(true);}
                catch(Throwable t){pressed=null;Log.e("Grid touch",t);}
            }
        }).isEmpty())throw new IllegalStateException("Launcher touch");
        if(w)XposedBridge.hookAllMethods(XposedHelpers.findClass(BASE+"LauncherModel",cl),"deleteItemFromDatabase",new XC_MethodHook(){
            protected void afterHookedMethod(MethodHookParam p){
                if(p.getThrowable()!=null||p.args.length!=2||p.args[1]==null)return;
                try{
                    long id=((Number)XposedHelpers.getObjectField(p.args[1],"id")).longValue();
                    if(id>=0)handler.post(()->WidgetPages.deleted(context,id));
                }catch(Throwable t){Log.e("Grid cleanup",t);}
            }
        });
        context.registerReceiver(new BroadcastReceiver(){
            public void onReceive(Context c,Intent i){edit(true);}
        },new IntentFilter("dev.spider.hypermorph.EDIT_GRID"),"dev.spider.hypermorph.CONFIGURE",null,Context.RECEIVER_EXPORTED);
        Log.i("Grid editor folders="+f+" stacks="+w);
    }
    static void schedule(ViewGroup g){
        if(Boolean.TRUE.equals(pages.get(g)))return;
        pages.put(g,true);
        g.post(()->{
            pages.put(g,false);
            if(!g.isAttachedToWindow())return;
            try{refresh(g);}catch(Throwable t){Log.e("Grid refresh",t);}
        });
    }
    static void edit(boolean value){
        editing=value;pressed=null;
        handler.removeCallbacks(finish);
        if(value)handler.postDelayed(finish,60000);
        for(ViewGroup page:new ArrayList<>(pages.keySet()))if(page!=null)schedule(page);
    }
    static class Slot{
        String key;
        boolean folder;
        Badge badge;
        WidgetPages stack;
        float scale=1;
        Slot(String k,boolean f){key=k;folder=f;}
    }
    static void refresh(ViewGroup page){
        boolean nativeEdit=Boolean.TRUE.equals(XposedHelpers.callMethod(page,"isInEditMode"));
        ArrayList<Rect> used=new ArrayList<>();
        ArrayList<View> items=new ArrayList<>();
        for(int i=0;i<page.getChildCount();i++){
            View v=page.getChildAt(i);
            if(v.getWidth()==0||v.getVisibility()==View.GONE)continue;
            used.add(rect(v));
            String n=v.getClass().getName();
            boolean folder=n.startsWith(BASE+"folder.FolderIcon");
            if(folder?!folders:!widgets||!(n.equals(BASE+"maml.MaMlWidgetView")||n.equals(BASE+"LauncherWidgetView")))continue;
            Object info=v.getTag();
            if(info==null)continue;
            long id;
            try{id=((Number)XposedHelpers.getObjectField(info,"id")).longValue();}catch(Throwable ignore){continue;}
            if(id<0)continue;
            String key=(folder?"folder_":"widget_")+id;
            Slot s=slots.get(v);
            if(s==null||!key.equals(s.key)){
                if(s!=null){
                    if(s.badge!=null)v.getOverlay().remove(s.badge);
                    if(s.stack!=null)s.stack.hide();
                    if(s.scale!=1)scale(v,s,1);
                }
                slots.put(v,new Slot(key,folder));
            }
            items.add(v);
        }
        for(View v:items){
            Slot s=slots.get(v);
            if(s.folder){
                int requested=prefs.getInt(s.key,1);
                int size=nativeEdit?1:fit(v,page,used,requested);
                if(size>1)used.add(area(v,size));
                scale(v,s,size);
            }else{
                if(s.stack==null && prefs.contains(s.key))s.stack=new WidgetPages(v,s.key);
                if(s.stack!=null){s.stack.show(!nativeEdit&&!editing);if(s.stack.count()>1)hasStacks=true;}
            }
            boolean dots=s.stack!=null&&s.stack.count()>1&&!nativeEdit;
            if(editing||dots){
                if(s.badge==null){s.badge=new Badge();v.getOverlay().add(s.badge);}
                s.badge.label=editing?(s.folder?"↘":"+"):s.stack.index+1+"/"+s.stack.count();
                s.badge.setBounds(0,0,v.getWidth(),v.getHeight());
                s.badge.invalidateSelf();
            }else if(s.badge!=null){v.getOverlay().remove(s.badge);s.badge=null;}
        }
    }
    static Rect rect(View v){return new Rect(v.getLeft(),v.getTop(),v.getRight(),v.getBottom());}
    static Rect area(View v,int size){
        return new Rect(v.getLeft(),v.getTop(),v.getLeft()+size*v.getWidth(),v.getTop()+size*v.getHeight());
    }
    static int fit(View v,ViewGroup page,List<Rect> used,int size){
        if(size==0)return 0;
        if(size<2||size>3)return 1;
        Rect a=area(v,size);
        if(a.right>page.getWidth()-page.getPaddingRight()||a.bottom>page.getHeight()-page.getPaddingBottom())return 1;
        Rect self=rect(v);
        for(Rect other:used)if(!other.equals(self)&&Rect.intersects(other,a))return 1;
        return size;
    }
    static void scale(View v,Slot s,int size){
        float factor=size==0?.75f:size;
        if(s.scale==factor && (factor==1 || (v.getScaleX()==factor&&v.getScaleY()==factor)))return;
        if(size>1){v.setPivotX(0);v.setPivotY(0);}
        else v.resetPivot();
        v.setScaleX(factor);v.setScaleY(factor);
        s.scale=factor;
    }
    static boolean touch(Activity a,MotionEvent e){
        int action=e.getActionMasked();
        if(action==MotionEvent.ACTION_DOWN){
            pressed=null;x=e.getRawX();y=e.getRawY();
            if(!editing&&!hasStacks)return false;
            Rect r=hit;
            for(Map.Entry<View,Slot> entry:slots.entrySet()){
                View v=entry.getKey();Slot s=entry.getValue();
                if(v==null||(!editing&&(s.stack==null||s.stack.count()<2)))continue;
                if(!v.isShown()||v.getRootView()!=a.getWindow().getDecorView()||!v.getGlobalVisibleRect(r)||!r.contains((int)x,(int)y))continue;
                if(!editing&&(x<r.right-r.width()*.20f||!s.stack.active))continue;
                pressed=v;resizing=editing;return true;
            }
            if(editing) { handler.removeCallbacks(finish); handler.postDelayed(finish,15000); }
            return false;
        }
        if(pressed==null)return false;
        if(action==MotionEvent.ACTION_CANCEL){pressed=null;return true;}
        if(action!=MotionEvent.ACTION_UP)return true;
        View v=pressed;pressed=null;
        Slot s=slots.get(v);
        if(s==null||!v.isAttachedToWindow())return true;
        float dx=e.getRawX()-x,dy=e.getRawY()-y;
        if(!resizing){
            if(Math.abs(dy)>v.getHeight()*.07f||Math.abs(dx)<12)s.stack.turn(dy>0?-1:1);
            return true;
        }
        edit(false);
        if(s.folder){
            if(Math.max(Math.abs(dx),Math.abs(dy))>v.getWidth()*.22f){
                float delta=Math.abs(dx)>Math.abs(dy)?dx:dy;
                resize(v,s,Math.max(0,Math.min(3,(int)s.scale+(delta>0?1:-1))));
            }else new AlertDialog.Builder(a).setTitle("Folder size").setItems(sizes,(d,i)->resize(v,s,i)).show();
        }else{
            if(s.stack==null)s.stack=new WidgetPages(v,s.key);
            s.stack.menu(a);
        }
        return true;
    }
    static void resize(View v,Slot s,int size){
        if(!(v.getParent() instanceof ViewGroup page))return;
        int old=prefs.getInt(s.key,1);
        if(size==1)prefs.edit().remove(s.key).apply();else prefs.edit().putInt(s.key,size).apply();
        try{refresh(page);}catch(Throwable t){Log.e("Folder resize",t);}
        if(s.scale!=(size==0?.75f:size)){
            if(old==1)prefs.edit().remove(s.key).apply();else prefs.edit().putInt(s.key,old).apply();
            schedule(page);
            Toast.makeText(v.getContext(),"Make space to the right and below the folder",Toast.LENGTH_SHORT).show();
        }
    }
    static class Badge extends Drawable{
        final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        String label="";
        public void draw(Canvas c){
            Rect b=getBounds();
            float r=Math.min(b.width(),b.height())*(label.length()==1?.108f:.067f);
            float cx=b.right-r*1.25f,cy=label.length()==1?b.bottom-r*1.25f:b.centerY();
            paint.setColor(0xed254ddc);c.drawCircle(cx,cy,r,paint);
            paint.setColor(Color.WHITE);paint.setTextAlign(Paint.Align.CENTER);
            paint.setTextSize(r*(label.length()==1?1.45f:.8f));
            c.drawText(label,cx,cy-(paint.ascent()+paint.descent())/2,paint);
        }
        public void setAlpha(int a){}
        public void setColorFilter(ColorFilter f){}
        public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    }
}
