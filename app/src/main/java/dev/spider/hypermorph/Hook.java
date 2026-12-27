package dev.spider.hypermorph;

import android.animation.ValueAnimator;
import android.content.*;
import android.graphics.*;
import android.os.*;
import android.view.*;
import java.util.*;
import java.lang.reflect.Field;
import de.robv.android.xposed.*;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

public final class Hook implements IXposedHookLoadPackage {
    Bundle effects(){return failed?Bundle.EMPTY:config;}
    private Class<?> row;
    private Field keyguard,actual,scroll;
    private final ArrayList<View> rows=new ArrayList<>();
    private float progress,downX,downY;
    private boolean tracking,wasLocked;
    private Shade shade;
    private LockPlayer player;
    private ClockLayer clockLayer;
    private ValueAnimator animation;
    private float density;
    private final RectF region=new RectF();

    private float anchor,shift,peek,origin;
    private boolean lockMode,nativeTouch,swallow;
    private final int[] screen=new int[2];
    private final Paint counter=new Paint(Paint.ANTI_ALIAS_FLAG);

    private void prepareLock(ViewGroup parent,View first,Bundle b) throws Exception{
        parent.getLocationOnScreen(screen);
        float screenH=parent.getRootView().getHeight();
        View last=rows.get(rows.size()-1);
        float end=last.getY()+actual.getInt(last);
        anchor=Math.min(parent.getHeight()-42*density,screenH*.865f-screen[1]);
        if(player!=null)anchor=player.limit(anchor,progress<0?36*density:0);
        if(anchor<first.getY()+actual.getInt(first)+24*density){rows.clear();return;}
        shift=Math.max(0,anchor-end);
        anchor=end+shift;
        peek=Math.min(actual.getInt(first)*.48f,(25+b.getInt("gap"))*density);
        float top=anchor-actual.getInt(first)-StackGeometry.tail(peek,rows.size()-1);
        lockMode=true;
        if(progress<-.5f)region.set(first.getX(),anchor-14*density,first.getX()+first.getWidth(),anchor+40*density);
        else region.set(first.getX(),top+(first.getY()+shift-top)*Math.max(0,progress),
            first.getX()+first.getWidth(),anchor+8*density);
    }

    private void drawLock(Canvas c,View v,int i,Bundle b)throws Exception{
        float t=Math.max(0,progress), hide=Math.max(0,-progress);
        if(hide>=1){c.clipRect(0,0,0,0);return;}
        float bottom=v.getY()+actual.getInt(v);
        float tail=StackGeometry.tail(peek,rows.size()-1);
        float compact=anchor-tail+StackGeometry.tail(peek,i);
        float dest=compact+(bottom+shift-compact)*t;
        float edge=dest-actual.getInt(v)-2;
        if(i>0){
            View prev=rows.get(i-1);
            float low=anchor-tail+StackGeometry.tail(peek,i-1);
            edge=low+(prev.getY()+actual.getInt(prev)+shift-low)*t;
        }
        float pivot=anchor+18*density;
        float s=1-.8f*hide;
        if(hide>0){
            c.saveLayerAlpha(0,0,c.getWidth(),c.getHeight(),Math.round(255*(1-hide)));
            c.scale(s,s,region.centerX(),pivot);
        }
        c.clipRect(0,edge,c.getWidth(),dest);
        c.translate(0,dest-bottom);
        float width=StackGeometry.scale(Math.min(i,2),b.getInt("inset"),t);
        c.scale(width,width,v.getX()+v.getWidth()/2,bottom);
    }

    private void drawCount(Canvas c){
        if(!lockMode || progress>=0 || rows.isEmpty())return;
        counter.setTextSize(15*density);
        counter.setTextAlign(Paint.Align.CENTER);
        counter.setColor(Color.WHITE);
        counter.setAlpha(Math.round(-progress*255));
        counter.setShadowLayer(4*density,0,density,0xaa000000);
        c.drawText(rows.size()+(rows.size()==1?" notification":" notifications"),region.centerX(),anchor+19*density,counter);
    }
    private void lockTouch(XC_MethodHook.MethodHookParam h,ViewGroup parent,MotionEvent e){
        int action=e.getActionMasked();
        boolean finish=action==MotionEvent.ACTION_UP || action==MotionEvent.ACTION_CANCEL;
        if(action==MotionEvent.ACTION_DOWN){
            tracking=nativeTouch=swallow=false;
            if(!region.contains(e.getX(),e.getY())){
                // Block touches on the old positions of cards moved toward the bottom.
                if(!rows.isEmpty() && e.getY()>=rows.get(0).getY() && e.getY()<region.top &&
                    e.getX()>=region.left && e.getX()<=region.right){
                    swallow=true;
                    h.setResult(true);
                }
                return;
            }
            if(animation!=null)animation.cancel();
            origin=Math.round(progress);downX=e.getX();downY=e.getY();
            nativeTouch=progress==1;tracking=!nativeTouch;
            parent.requestDisallowInterceptTouchEvent(true);
        }
        if(swallow){h.setResult(true);if(finish)swallow=false;return;}
        float dy=downY-e.getY();
        if(nativeTouch){
            MotionEvent mapped=MotionEvent.obtain(e);
            mapped.offsetLocation(0,-shift);
            h.args[0]=mapped;
            h.setObjectExtra("mapped",mapped);
            if(action==MotionEvent.ACTION_MOVE && dy < -10*density && -dy>Math.abs(e.getX()-downX)){
                mapped.setAction(MotionEvent.ACTION_CANCEL);
                nativeTouch=false;tracking=true;
            }
            if(finish){nativeTouch=false;parent.requestDisallowInterceptTouchEvent(false);}
            return;
        }
        if(!tracking)return;
        if(action==MotionEvent.ACTION_MOVE){
            progress=Math.max(-1,Math.min(1,origin+dy/(115*density)));
            parent.invalidate();
        }
        if(finish){
            tracking=false;parent.requestDisallowInterceptTouchEvent(false);
            boolean tap=Math.abs(dy)<10*density && Math.abs(e.getX()-downX)<10*density;
            float next=origin;
            if(action==MotionEvent.ACTION_UP){
                if(tap || dy>26*density)next++;
                else if(dy < -26*density)next--;
            }
            reveal(parent,Math.max(-1,Math.min(1,next)));
        }
        h.setResult(true);
    }

    private void resetDeck(){
        if(animation!=null)animation.cancel();
        routing=lockMode=nativeTouch=swallow=false;tracking=false;progress=0;rows.clear();region.setEmpty();
    }
    private float stockTop=Float.MAX_VALUE;
    private void prepare(ViewGroup parent) throws Exception{
        stockTop=Float.MAX_VALUE;
        lockMode=false;rows.clear();region.setEmpty();
        Bundle b=config;
        if(failed || !stackReady)return;
        if(player!=null)try{player.prepare(parent,b);}catch(Throwable t){player.fail(t);}
        if(!b.getBoolean("lockStack")){
            if(b.getInt("responsive",1)!=0 && b.getBoolean("dial") && parent.isShown()){
                for(int i=0;i<parent.getChildCount();i++){
                    View v=parent.getChildAt(i);
                    if(row.isInstance(v) && v.isShown() && v.getAlpha()>.1f && actual.getInt(v)>0 && keyguard.getBoolean(v) && v.getY()>0){
                        v.getLocationOnScreen(screen);
                        stockTop=Math.min(stockTop,screen[1]-12*parent.getResources().getDisplayMetrics().density);
                    }
                }
            }
            return;
        }
        if(scroll.getInt(parent)!=0 || parent.getContext().getSystemService(
            android.view.accessibility.AccessibilityManager.class).isTouchExplorationEnabled())return;
        for(int i=0;i<parent.getChildCount();i++){
            View v=parent.getChildAt(i);
            if(row.isInstance(v) && v.getVisibility()==View.VISIBLE && v.getAlpha()>.05f &&
                v.getWidth()>0 && actual.getInt(v)>0 && v.getY()>=0 && v.getY()<parent.getHeight())
                rows.add(v);
        }
        if(rows.isEmpty())return;
        rows.sort(Comparator.comparingDouble(View::getY));
        View first=rows.get(0);
        boolean lock=keyguard.getBoolean(first);
        if(lock!=wasLocked){wasLocked=lock;resetDeck();parent.postInvalidateOnAnimation();return;}
        if(!lock){rows.clear();return;}
        density=parent.getResources().getDisplayMetrics().density;
        prepareLock(parent,first,b);
    }
    private void reveal(View parent,float end){
        if(animation!=null)animation.cancel();
        ValueAnimator a=ValueAnimator.ofFloat(progress,end);
        animation=a;
        a.setDuration(lockMode?320:240);
        a.setInterpolator(new android.view.animation.DecelerateInterpolator());
        a.addUpdateListener(value->{
            progress=(Float)value.getAnimatedValue();

            parent.invalidate();
        });
        a.start();
    }
    private boolean routing;
    private void hookDeck(Class<?> layout){
        Class<?> window=XposedHelpers.findClass("com.android.systemui.shade.NotificationShadeWindowView",layout.getClassLoader());
        XposedHelpers.findAndHookMethod(window,"dispatchTouchEvent",MotionEvent.class,new XC_MethodHook(){
            protected void beforeHookedMethod(MethodHookParam h){
                View parent=target.get();
                MotionEvent event=(MotionEvent)h.args[0];
                try{ControlStudio.watch((View)h.thisObject,event);}catch(Throwable ignored){}
                if(!failed && player!=null)try{
                    if(player.touch((View)h.thisObject,event)){h.setResult(true);return;}
                }catch(Throwable t){player.fail(t);}
                if(!failed && clockLayer!=null)try{
                    if(clockLayer.watch((View)h.thisObject,event)){h.setResult(true);return;}
                }catch(Throwable t){XposedBridge.log(t);}
                int action=event.getActionMasked();
                if(action==MotionEvent.ACTION_DOWN){
                    routing=false;
                    if(failed || !lockMode || parent==null || !parent.isShown() ||
                        parent.getRootView()!=h.thisObject || !region.contains(
                        event.getRawX()-screen[0],event.getRawY()-screen[1]))return;
                    routing=true;
                }
                if(!routing || parent==null)return;
                if(action==MotionEvent.ACTION_CANCEL || action==MotionEvent.ACTION_UP)routing=false;
                MotionEvent local=MotionEvent.obtain(event);
                try{
                    local.setLocation(event.getRawX()-screen[0],event.getRawY()-screen[1]);
                    parent.dispatchTouchEvent(local);
                    h.setResult(true);
                }finally{local.recycle();}
            }
        });
        XposedHelpers.findAndHookMethod(layout,"dispatchDraw",Canvas.class,new XC_MethodHook(){
            protected void beforeHookedMethod(MethodHookParam h){
                try{
                    prepare((ViewGroup)h.thisObject);
                    if(clockLayer!=null)clockLayer.compact(lockMode?Math.max(0,progress):0,
                        lockMode?region.top+screen[1]-16*density:stockTop,
                        player==null?Float.MAX_VALUE:player.clockLimit(),player==null?0:player.clockAccent(),
                        player==null?0:player.sideSpace(),player==null?0:player.expansion());
                }
                catch(Throwable t){resetDeck();failed=true;Tune.apply(Bundle.EMPTY);XposedBridge.log(t);}
            }
            protected void afterHookedMethod(MethodHookParam h){
                if(!failed){
                    drawCount((Canvas)h.args[0]);
                    if(player!=null)player.draw((Canvas)h.args[0]);

                }
            }
        });
        XposedHelpers.findAndHookMethod(layout,"dispatchTouchEvent",MotionEvent.class,new XC_MethodHook(){
            protected void beforeHookedMethod(MethodHookParam h){
                if(failed || !stackReady)return;
                MotionEvent down=(MotionEvent)h.args[0];
                if(player!=null && player.hiddenTarget((View)h.thisObject,down) &&
                    (!lockMode || !region.contains(down.getX(),down.getY()))){h.setResult(false);return;}
                if(lockMode)lockTouch(h,(ViewGroup)h.thisObject,(MotionEvent)h.args[0]);
            }
            protected void afterHookedMethod(MethodHookParam h){
                MotionEvent mapped=(MotionEvent)h.getObjectExtra("mapped");
                if(mapped!=null)mapped.recycle();
            }
        });
        XposedHelpers.findAndHookMethod(layout,"setIsExpanded",boolean.class,new XC_MethodHook(){
            protected void afterHookedMethod(MethodHookParam h){
                if(!(Boolean)h.args[0])resetDeck();
            }
        });
    }
    private java.lang.ref.WeakReference<View> target=new java.lang.ref.WeakReference<>(null);
    private Handler worker;
    private final Gaming gaming=new Gaming();
    private Bundle saved=Bundle.EMPTY;
    private void applyGaming(){
        config=gaming.effective(blocked||failed?Bundle.EMPTY:saved);
        Tune.apply(config);
    }
    private volatile Bundle config=Bundle.EMPTY;
    private volatile boolean failed,blocked;
    private boolean counted,stackReady,motionReady;

    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam p){
        if("com.miui.aod".equals(p.packageName)){StyleCarousel.install(p.classLoader);return;}
        if("com.miui.home".equals(p.packageName) && p.packageName.equals(p.processName)){
            Tune.engine();
            dev.spider.hypermorph.fx.MainHook.onPackage(p.packageName,p.processName,p.classLoader,p.appInfo==null?null:p.appInfo.dataDir);
            return;
        }
        if(!"com.android.systemui".equals(p.processName) || !"com.android.systemui".equals(p.packageName)) return;
        // Vector can report a resource-only LoadedApk before SystemUI creates its views.
        // Resolve classes from the real view hierarchy, then remove the bootstrap hook.
        bootstrap=XposedBridge.hookAllMethods(ViewGroup.class,"addViewInner",new XC_MethodHook(){
            protected void beforeHookedMethod(MethodHookParam h){
                if(installed || !(h.args[0] instanceof View))return;
                Class<?> cls=h.args[0].getClass();
                if(!cls.getName().startsWith("com.android.systemui."))return;
                install(cls.getClassLoader());
            }
        });
        install(p.classLoader);
    }
    private Set<XC_MethodHook.Unhook> bootstrap;
    private volatile boolean installed;
    private final Set<ClassLoader> tried=Collections.newSetFromMap(new IdentityHashMap<>());
    private synchronized void install(ClassLoader loader){
        if(installed || !tried.add(loader))return;
        try {
            String base="com.android.systemui.statusbar.notification.";
            Class<?> layout=XposedHelpers.findClassIfExists(base+"stack.NotificationStackScrollLayout",loader);
            if(layout==null)return;
            row=XposedHelpers.findClass(base+"row.ExpandableNotificationRow",loader);
            installed=true;
            Tune.install(loader);
            try{
                Class<?> mediator=XposedHelpers.findClassIfExists("com.android.systemui.keyguard.KeyguardViewMediator",loader);
                if(mediator!=null)XposedBridge.hookAllMethods(mediator,"startKeyguardExitAnimation",new XC_MethodHook(){
                    protected void beforeHookedMethod(MethodHookParam h){
                        if(clockLayer!=null)clockLayer.exit();
                    }
                });
                Class<?> sbs=XposedHelpers.findClassIfExists("com.android.systemui.statusbar.StatusBarStateControllerImpl",loader);
                if(sbs!=null){
                    XposedBridge.hookAllMethods(sbs,"setIsDozing",new XC_MethodHook(){
                        protected void afterHookedMethod(MethodHookParam h){
                            if(clockLayer!=null && h.args.length>0 && h.args[0] instanceof Boolean b)clockLayer.setDozing(b);
                        }
                    });
                    XposedBridge.hookAllMethods(sbs,"setDozeAmountInternal",new XC_MethodHook(){
                        protected void afterHookedMethod(MethodHookParam h){
                            if(clockLayer!=null && h.args.length>0 && h.args[0] instanceof Float f)clockLayer.setDozeAmount(f);
                        }
                    });
                }
                Class<?> dozeSvc=XposedHelpers.findClassIfExists("com.android.keyguard.doze.MiuiDozeService",loader);
                if(dozeSvc!=null){
                    XposedBridge.hookAllMethods(dozeSvc,"onDreamingStarted",new XC_MethodHook(){
                        protected void afterHookedMethod(MethodHookParam h){
                            if(clockLayer!=null)clockLayer.setDreaming(true);
                        }
                    });
                    XposedBridge.hookAllMethods(dozeSvc,"onDreamingStopped",new XC_MethodHook(){
                        protected void afterHookedMethod(MethodHookParam h){
                            if(clockLayer!=null)clockLayer.setDreaming(false);
                        }
                    });
                }
            }catch(Throwable ignored){}
            try{gaming.install(loader);}catch(Throwable t){Tune.error("Game detection",t);}
            if(bootstrap!=null)for(XC_MethodHook.Unhook hook:bootstrap)hook.unhook();
            XposedBridge.log("HyperMorph: resolved notification views");
            try {
                keyguard=XposedHelpers.findField(row,"mOnKeyguard");
                actual=XposedHelpers.findField(row,"mActualHeight");
                scroll=XposedHelpers.findField(layout,"mOwnScrollY");
                try{player=new LockPlayer(layout);}catch(Throwable t){XposedBridge.log(t);}
                hookDeck(layout);
                stackReady=true;
            } catch(Throwable t){XposedBridge.log(t);}
            try {
                shade=new Shade(this,layout,row,keyguard,actual);
                motionReady=true;
            } catch(Throwable t){XposedBridge.log(t);}
            // Quick settings can open before the first notification is drawn.
            XposedBridge.hookAllConstructors(layout,new XC_MethodHook(){
                protected void afterHookedMethod(MethodHookParam h){
                    View panel=(View)h.thisObject;
                    panel.post(()->{
                        if(!panel.isAttachedToWindow() || target.get()==panel)return;
                        try{bindPanel(panel);}catch(Throwable t){XposedBridge.log(t);}
                    });
                }
            });
            XposedHelpers.findAndHookMethod(layout,"drawChild",Canvas.class,View.class,long.class,new XC_MethodHook(){
                protected void beforeHookedMethod(MethodHookParam h){
                    if(failed)return;
                    try{
                        View parent=(View)h.thisObject;
                        if(target.get()!=parent)bindPanel(parent);
                        View v=(View)h.args[1];
                        Bundle b=config;
                        if(player!=null && player.replaces(v)){h.setResult(false);return;}
                        if(!row.isInstance(v) || b==Bundle.EMPTY)return;
                        Canvas canvas=(Canvas)h.args[0];
                        int index=rows.indexOf(v);
                        if(lockMode && index>=0){
                            h.setObjectExtra("save",canvas.save());
                            drawLock(canvas,v,index,b);
                        }else if(!lockMode && shade!=null)shade.draw(parent,v,canvas,h,b);
                    } catch(Throwable t){failed=true;Tune.apply(Bundle.EMPTY);XposedBridge.log(t);}
                }
                protected void afterHookedMethod(MethodHookParam h){
                    Integer save=(Integer)h.getObjectExtra("save");
                    if(save!=null){
                        Canvas canvas=(Canvas)h.args[0];
                        canvas.restoreToCount(save);
                    }
                }
            });
        } catch(Throwable t){XposedBridge.log(t);}
    }

    private void bindPanel(View parent){
        if(worker==null)connect(parent.getContext().getApplicationContext());
        target=new java.lang.ref.WeakReference<>(parent);
        parent.post(()->{
            if(target.get()!=parent)return;
            try{
                if(clockLayer!=null)clockLayer.attach(parent);
                Tune.attach(parent);
                parent.postDelayed(()->{
                    if(target.get()==parent && parent.isAttachedToWindow()){
                        try{Tune.attach(parent);}catch(Throwable t){XposedBridge.log(t);}
                    }
                },1500);
            }catch(Throwable t){XposedBridge.log(t);}
        });
    }
    private void connect(Context app){
        HandlerThread thread=new HandlerThread("HyperMorph");
        thread.start();
        worker=new Handler(thread.getLooper());
        gaming.connect(app,worker,this::applyGaming);
        try{clockLayer=new ClockLayer(this,app,worker);}catch(Throwable t){XposedBridge.log(t);}
        app.registerReceiver(new BroadcastReceiver(){
            public void onReceive(Context c,Intent i){refresh(app);}
        },new IntentFilter(Prefs.ACTION),"dev.spider.hypermorph.CONFIGURE",worker,Context.RECEIVER_EXPORTED);
        app.registerReceiver(new BroadcastReceiver(){
            public void onReceive(Context c,Intent i){
                android.os.Process.killProcess(android.os.Process.myPid());
            }
        },new IntentFilter("dev.spider.hypermorph.RELOAD_SYSUI"),"dev.spider.hypermorph.CONFIGURE",worker,Context.RECEIVER_EXPORTED);
        // Keyguard stays expanded across sleep, so setIsExpanded(false) may never run.
        app.registerReceiver(new BroadcastReceiver(){
            @Override public void onReceive(Context context,Intent intent){
                resetDeck();
                if(player!=null)player.reset();
                View parent=target.get();
                if(parent!=null)parent.invalidate();
            }
        },new IntentFilter(Intent.ACTION_SCREEN_OFF),Context.RECEIVER_NOT_EXPORTED);
        worker.post(()->refresh(app));
    }
    private void refresh(Context app){
        try {
            Bundle b=app.getContentResolver().call(Prefs.URI,"read",null,null);
            if(b==null)throw new IllegalStateException("Config unavailable");
            SharedPreferences p=app.createDeviceProtectedStorageContext().getSharedPreferences("hypermorph_guard",0);
            boolean reset=p.getLong("reset",0)!=b.getLong("reset");
            if(reset){p.edit().clear().putLong("reset",b.getLong("reset")).commit(); counted=false;blocked=false;failed=false;}
            if(!counted && (CentreProfile.read(b.getString(CentreProfile.KEY)).enabled() || b.getBoolean("pinFace") || b.getBoolean("ccGlass") || b.getBoolean("bannerGlass") || b.getBoolean("keys") || b.getBoolean("curtain") || b.getBoolean("volume") || b.getBoolean("wave") || b.getBoolean("popup") || b.getBoolean("dial") || b.getBoolean("player") || b.getBoolean("glass") || b.getBoolean("blur") || b.getBoolean("lockStack") || b.getBoolean("motion"))){
                long now=SystemClock.elapsedRealtime();
                int count=Guard.next(p.getLong("last",0),now,p.getInt("count",0));
                blocked=count>=3;
                p.edit().putLong("last",now).putInt("count",count).commit();
                counted=true;
            }

            saved=b;
            gaming.configure(b);
            applyGaming();
            new Handler(Looper.getMainLooper()).post(()->{
                View v=target.get();
                if(clockLayer!=null)clockLayer.refresh();
                if(v!=null){
                    resetDeck();
                    v.invalidate();
                    try{XposedHelpers.callMethod(v,"requestChildrenUpdate");}catch(Throwable ignored){}
                }
            });
            app.sendBroadcast(new Intent(Prefs.ACTION+".STATUS").setPackage("dev.spider.hypermorph")
                .putExtra("status",blocked||failed?"Effects paused · reset to restore":
                "Connected  ·  "+(stackReady?"Lock screen ready":"Lock screen unavailable")+"  ·  "+(motionReady?"Shade ready":"Shade unavailable"))
                .putExtra("sysuiHooked",true)
                .putExtra("stackReady",stackReady)
                .putExtra("motionReady",motionReady)
                .putExtra("blocked",blocked)
                .putExtra("failed",failed));
        } catch(Throwable t){saved=Bundle.EMPTY;config=Bundle.EMPTY;Tune.apply(config);XposedBridge.log(t);}
    }
}
