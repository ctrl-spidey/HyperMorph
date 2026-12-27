package dev.spider.hypermorph;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.os.*;
import android.view.*;
import android.widget.TextView;
import java.util.*;
import de.robv.android.xposed.*;

final class ClockLayer extends Drawable implements ViewTreeObserver.OnPreDrawListener {
    private final Hook hook;
    private final Handler worker;
    private final Context app;
    private final GlassDial dial=new GlassDial();
    private ViewGroup clock,front,host;
    private View root;
    private final Map<View,Float> hidden=new IdentityHashMap<>();
    private Bitmap wallpaper;
    private final DepthBackdrop backdrop=new DepthBackdrop();
    private int generation;
    private boolean requested,backdropFailed;
    private int retries;
    private float compact,limit=Float.MAX_VALUE;
    private boolean broken;
    private final QuickActions actions=new QuickActions();
    private int pressed;
    private boolean swallow;
    private final TiltController tilt;
    private final LivingMotion room=new LivingMotion();
    private final RenderNode entry=new RenderNode("HyperMorphClock");
    private final PowerManager pm;
    private boolean asleep,batterySaver,present,dozing,dreaming;
    private float dozeAmount;
    private long motionStart;
    private float reveal,phase;
    private float pendingPressure,pendingBottom=Float.MAX_VALUE;
    private int lastHeight;
    static boolean isAodState(boolean dozing,boolean dreaming,float dozeAmount){
        return dozing || dreaming || dozeAmount>0.01f;
    }
    static boolean isAwake(boolean interactive,boolean dozing,boolean dreaming){
        return interactive && !dozing && !dreaming;
    }
    private boolean isAod(){return isAodState(dozing,dreaming,dozeAmount);}
    private boolean motionAllowed(){
        return !asleep && !isAod() && !batterySaver && !hook.effects().getBoolean("motionPaused") &&
            android.animation.ValueAnimator.areAnimatorsEnabled();
    }
    private void stopVisuals(){
        motionStart=0;pressed=0;swallow=false;
        tilt.stop();entry.discardDisplayList();room.reset();backdrop.clear();
    }
    private void enterAod(){
        asleep=true;stopVisuals();restore();invalidateSelf();
        if(root!=null)root.invalidate();
    }
    private void runMain(Runnable task){
        if(Looper.myLooper()==Looper.getMainLooper())task.run();
        else main.post(task);
    }
    void setDozing(boolean value){
        runMain(()->{
            if(dozing==value)return;
            dozing=value;
            if(value){
                enterAod();
            }else{
                dozeAmount=0f;
                boolean awake=isAwake(pm.isInteractive(),false,dreaming);
                asleep=!awake;
                if(awake)motion(false);
                invalidateSelf();
                if(root!=null)root.invalidate();
            }
        });
    }
    void setDreaming(boolean value){
        runMain(()->{
            if(dreaming==value)return;
            dreaming=value;
            if(value){
                enterAod();
            }else{
                boolean awake=isAwake(pm.isInteractive(),dozing,false);
                asleep=!awake;
                if(awake)motion(false);
                invalidateSelf();
                if(root!=null)root.invalidate();
            }
        });
    }
    void setDozeAmount(float amount){
        runMain(()->{
            boolean wasAod=isAod();
            dozeAmount=amount;
            boolean nowAod=isAod();
            if(nowAod && !wasAod){
                enterAod();
            }else if(!nowAod && wasAod){
                boolean awake=isAwake(pm.isInteractive(),dozing,dreaming);
                asleep=!awake;
                if(awake)motion(false);
                invalidateSelf();
                if(root!=null)root.invalidate();
            }
        });
    }
    private boolean exiting;
    private final Handler main=new Handler(Looper.getMainLooper());
    void exit(){main.post(()->motion(true));}
    private void motion(boolean exit){
        exiting=exit;
        if(hook.effects().getInt("wake")==0 || !motionAllowed())return;
        entry.discardDisplayList();
        motionStart=SystemClock.uptimeMillis();invalidateSelf();
        if(host!=null)host.postInvalidateOnAnimation();
    }
    private long tick=-1;
    private final String[] data=LockWidgets.empty();
    ClockLayer(Hook hook,Context app,Handler worker){
        this.hook=hook;this.app=app;this.worker=worker;
        tilt=new TiltController(app,backdrop);
        pm=app.getSystemService(PowerManager.class);
        asleep=!pm.isInteractive();batterySaver=pm.isPowerSaveMode();
        present=!app.getSystemService(KeyguardManager.class).isKeyguardLocked();
        IntentFilter f=new IntentFilter(Intent.ACTION_TIME_TICK);
        for(String a:new String[]{Intent.ACTION_TIME_CHANGED,Intent.ACTION_TIMEZONE_CHANGED,Intent.ACTION_BATTERY_CHANGED,
            Intent.ACTION_SCREEN_ON,Intent.ACTION_SCREEN_OFF,Intent.ACTION_USER_PRESENT,PowerManager.ACTION_POWER_SAVE_MODE_CHANGED,Intent.ACTION_WALLPAPER_CHANGED,AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED,
            "android.bluetooth.device.action.BATTERY_LEVEL_CHANGED","android.bluetooth.device.action.ACL_DISCONNECTED"})f.addAction(a);
        app.registerReceiver(new BroadcastReceiver(){
            public void onReceive(Context c,Intent i){
                String action=i.getAction();
                if(Intent.ACTION_SCREEN_ON.equals(action)){
                    // AMOLED AOD fires ACTION_SCREEN_ON while policy=DOZE; only wake when interactive and not dozing.
                    boolean awake=isAwake(pm.isInteractive(),dozing,dreaming);
                    asleep=!awake;present=false;
                    if(awake)motion(false);else stopVisuals();
                }
                if(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED.equals(action)){
                    batterySaver=pm.isPowerSaveMode();
                    if(batterySaver){tilt.stop();motionStart=0;}
                }
                if(Intent.ACTION_USER_PRESENT.equals(action)){
                    present=true;tilt.stop();
                }
                if(Intent.ACTION_SCREEN_OFF.equals(action)){
                    asleep=true;stopVisuals();
                }
                if(Intent.ACTION_BATTERY_CHANGED.equals(action)){
                    data[1]=""+Math.max(0,i.getIntExtra("level",0)*100/Math.max(1,i.getIntExtra("scale",100)));
                    int tempTenths=i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE,Integer.MIN_VALUE);
                    if(tempTenths!=Integer.MIN_VALUE)data[13]=Math.round(tempTenths/10f)+"°C";
                }
                if(action.endsWith("BATTERY_LEVEL_CHANGED")){
                    int level=i.getIntExtra("android.bluetooth.device.extra.BATTERY_LEVEL",-1);
                    data[5]=level>=0?level+"%":"—";
                }
                if(action.endsWith("ACL_DISCONNECTED"))data[5]="—";
                if(Intent.ACTION_WALLPAPER_CHANGED.equals(action))wallpaperChanged();
                if(!Intent.ACTION_BATTERY_CHANGED.equals(action)){tick=-1;dial.resetTime();}
                if(host!=null && host.isShown())invalidateSelf();
            }
        },f,Context.RECEIVER_EXPORTED);
        // Xiaomi updates real DeskClock alarm in Settings.Global independently of AlarmManager.getNextAlarmClock().
        try{
            app.getContentResolver().registerContentObserver(android.provider.Settings.Global.getUriFor("next_alarm_clock_long"),
                false,new android.database.ContentObserver(main){
                    public void onChange(boolean self){data[3]=LockWidgets.nextAlarm(app);tick=-1;invalidateSelf();}
                });
        }catch(RuntimeException ignored){}
        // Xiaomi may update video metadata after ACTION_WALLPAPER_CHANGED.
        try{
            app.getContentResolver().registerContentObserver(android.provider.Settings.Secure.getUriFor(LiveWallpaper.SETTING),
                false,new android.database.ContentObserver(main){
                    public void onChange(boolean self){wallpaperChanged();}
                });
        }catch(RuntimeException ignored){}
    }
    private void wallpaperChanged(){
        generation++;requested=false;retries=0;wallpaper=null;backdrop.clear();
        tilt.stop();dial.live=true;dial.mask.wallpaperId=-1;entry.discardDisplayList();
        if(host!=null && host.isShown())loadWallpaper();else restore();
        if(root!=null)root.invalidate();
    }
    private void loadWallpaper(){
        if(requested)return;
        requested=true;
        int token=++generation;
        worker.post(()->{
            try{
                boolean live=LiveWallpaper.active(app);
                main.post(()->{
                    if(token!=generation)return;
                    dial.live=live;
                    if(live){backdrop.clear();tilt.stop();}
                    invalidateSelf();
                    if(root!=null)root.invalidate();
                });
                WallpaperManager wm=WallpaperManager.getInstance(app);
                int wallpaperId=wm.getWallpaperId(WallpaperManager.FLAG_LOCK);
                ParcelFileDescriptor file=wm.getWallpaperFile(WallpaperManager.FLAG_LOCK);
                if(file==null && wallpaperId<0)file=wm.getWallpaperFile(WallpaperManager.FLAG_SYSTEM);
                final int activeId=wallpaperId<0?wm.getWallpaperId(WallpaperManager.FLAG_SYSTEM):wallpaperId;
                if(file==null)return;
                BitmapFactory.Options opts=new BitmapFactory.Options();
                // Bound the decode without softening an ordinary tablet-size photo.
                opts.inJustDecodeBounds=true;
                try(ParcelFileDescriptor input=file){
                    BitmapFactory.decodeFileDescriptor(input.getFileDescriptor(),null,opts);
                    opts.inJustDecodeBounds=false;
                    opts.inSampleSize=1;
                    while((long)opts.outWidth*opts.outHeight/opts.inSampleSize/opts.inSampleSize>(live?300000L:4500000L))
                        opts.inSampleSize*=2;
                    Bitmap surface=BitmapFactory.decodeFileDescriptor(input.getFileDescriptor(),null,opts);
                    Bitmap bitmap=live?surface:fullPhoto(surface);
                    if(bitmap!=null)new Handler(Looper.getMainLooper()).post(()->{
                        if(token!=generation)return;
                        dial.mask.wallpaperId=activeId;wallpaper=bitmap;invalidateSelf();
                        if(root!=null)root.invalidate();
                    });
                }
            }catch(Throwable t){XposedBridge.log("HyperMorph: wallpaper fallback "+t);}
            finally{
                // The wallpaper-changed broadcast can precede the new file.
                new Handler(Looper.getMainLooper()).postDelayed(()->{
                    if(token!=generation || dial.live || wallpaper!=null || retries>=2)return;
                    retries++;requested=false;
                    if(root!=null)root.invalidate();
                },750);
            }
        });
    }
    // Some tablet templates deliver only the centre square to WallpaperManager.
    // Never take a saved template from another wallpaper or from a different user.
    private Bitmap fullPhoto(Bitmap surface){
        if(surface==null || Math.abs(surface.getWidth()-surface.getHeight())>3)return surface;
        try{
            Context aod=app.createPackageContext("com.miui.aod",0).createDeviceProtectedStorageContext();
            java.io.File file=new java.io.File(aod.getFilesDir(),"templates/current/wallpaper");
            if(!file.isFile())return surface;
            BitmapFactory.Options o=new BitmapFactory.Options();
            o.inJustDecodeBounds=true;
            BitmapFactory.decodeFile(file.getPath(),o);
            if(o.outWidth<=0 || o.outHeight<=0 || Math.abs(o.outWidth-o.outHeight)<10)return surface;
            o.inJustDecodeBounds=false;o.inSampleSize=1;
            while((long)o.outWidth*o.outHeight/o.inSampleSize/o.inSampleSize>4500000L)o.inSampleSize*=2;
            Bitmap full=BitmapFactory.decodeFile(file.getPath(),o);
            if(full==null)return surface;
            if(PhotoStyle.sameCentre(surface,full)){
                surface.recycle();
                android.util.Log.i("HyperMorph","Matched full lock wallpaper");
                return full;
            }
            full.recycle();
        }catch(Exception ignored){}
        return surface;
    }
    private View lookup(String name){
        int id=root.getResources().getIdentifier(name,"id","com.android.systemui");
        return id==0?null:root.findViewById(id);
    }
    void attach(View v){
        View r=v.getRootView();
        if(root==r)return;
        if(root!=null && root.getViewTreeObserver().isAlive())root.getViewTreeObserver().removeOnPreDrawListener(this);
        restore();root=r;clock=front=null;backdrop.attach(r);
        r.getViewTreeObserver().addOnPreDrawListener(this);
    }
    private void restore(){
        if(root!=null){root.removeCallbacks(openEditor);root.removeCallbacks(openShortcut);pressed=0;swallow=false;}
        tilt.stop();entry.discardDisplayList();room.reset();
        if(host!=null){host.removeCallbacks(nextFrame);host.getOverlay().remove(this);}
        host=null;
        for(Map.Entry<View,Float> entry:hidden.entrySet())
            if(entry.getKey().getAlpha()==0)entry.getKey().setAlpha(entry.getValue());
        hidden.clear();
    }
    private void mute(ViewGroup group){
        if(group==null)return;
        for(int i=0;i<group.getChildCount();i++){
            View v=group.getChildAt(i);
            if(v.getAlpha()!=0){hidden.put(v,v.getAlpha());v.setAlpha(0);}
        }
    }
    void compact(float value,float bottom,float media,int color,float free,float expanded){
        Bundle b=hook.effects();
        if(b.getInt("responsive",1)!=0 && b.getBoolean("immersive")){
            if(media<Float.MAX_VALUE)value=Math.max(value,.57f);
            if(bottom<Float.MAX_VALUE)value=Math.max(value,.43f);
            bottom=Math.min(bottom,media);
        }else free=expanded=0;
        if(pendingPressure!=value || pendingBottom!=bottom || dial.musicColor!=color ||
                free!=dial.sideSpace || expanded!=dial.expanded){
            dial.sideSpace=free;dial.expanded=expanded;
            pendingPressure=value;pendingBottom=bottom;dial.musicColor=color;
            if(host!=null)invalidateSelf();
        }
    }
    private void scene(Bundle b){
        boolean aod=isAod();
        if(aod || asleep){
            tilt.stop();backdrop.clear();dial.mask.pose(0,0,1);
            return;
        }
        boolean live=b.getBoolean("immersive") && b.getBoolean("dial") && !broken;
        boolean visible=live && !present && host!=null && host.isShown() &&
                host.getWindowVisibility()==View.VISIBLE;
        boolean animate=visible && motionAllowed();
        if(motionStart>0){
            phase=LivingMotion.clamp((SystemClock.uptimeMillis()-motionStart)/(exiting?245f:540f));
            if(phase>=1 || !motionAllowed()){motionStart=0;entry.discardDisplayList();}
        }
        reveal=motionStart==0?0:exiting?phase*phase:1-LivingMotion.ease(phase);
        if(dial.live){
            tilt.stop();backdrop.clear();dial.mask.pose(0,0,1);
            return;
        }
        int power=animate && !exiting && b.getInt("tilt")==1?b.getInt("tiltPower",48):0;
        tilt.sync(host,power);
        boolean moving=motionStart>0 || power>0;
        if(live && (moving || (!present && b.getInt("texture")>0))){
            if(wallpaper==null){loadWallpaper();return;}
            backdrop.syncEffect(wallpaper,b);
            float zoom=power*.0004f;
            float glow=motionStart==0?0:exiting?phase:(float)Math.sin(phase*Math.PI);
            backdrop.frame(dial.mask.get(b,wallpaper),1+zoom*.5f+.023f*reveal,
                1+zoom+reveal*(exiting?.115f:.056f),glow,glow>0?phase*2-.38f:0);
        }else if(!present && b.getBoolean("editorTools") && backdrop.needsImage()){
            if(wallpaper==null)loadWallpaper();
            else backdrop.sync(wallpaper);
        }else backdrop.clear();
        if(host!=null && backdrop.align(dial.mask,host.getWidth(),host.getHeight()) && motionStart==0)invalidateSelf();
    }
    public boolean onPreDraw(){
        try{
            Bundle b=hook.effects();
            if(!backdropFailed)try{
                if(root!=null)scene(dial.orientation.get(b,root.getWidth(),root.getHeight()));
            }catch(Throwable t){backdropFailed=true;tilt.stop();backdrop.clear();XposedBridge.log(t);}
            if(broken||!b.getBoolean("dial")){if(host!=null)restore();return true;}
            // Restore stock clock children during AOD so Xiaomi's native AOD clock shows on black.
            if(isAod()){if(host!=null || !hidden.isEmpty())restore();return true;}
            if(clock==null || !clock.isAttachedToWindow()){
                restore();
                clock=(ViewGroup)lookup("miui_keyguard_clock_container");
                front=(ViewGroup)lookup("miui_keyguard_foreground_clock_container");
            }
            if(clock==null || !clock.isShown() || clock.getWidth()==0){
                tilt.stop();return true;
            }
            // A wallpaper-bound mask already clips just the numerals. Draw this
            // composition in front so wallpaper subjects cannot cover the widgets.
            boolean clipped=dial.live || b.getBoolean("immersive") && wallpaper!=null && !b.getString("mask","").isEmpty()
                && dial.mask.wallpaperId>0 && b.getInt("maskWallpaper",-1)==dial.mask.wallpaperId;
            ViewGroup target=(!b.getBoolean("depth") || clipped) && front!=null && front.isShown()?front:clock;
            if(host!=target){
                restore();host=target;host.getOverlay().add(this);
                tick=-1;
                if(!backdropFailed)root.postInvalidateOnAnimation();
            }
            if(wallpaper==null)loadWallpaper();
            mute(clock);mute(front);
            setBounds(0,0,host.getWidth(),host.getHeight());
            long minute=System.currentTimeMillis()/60000;
            if(tick!=minute){
                tick=minute;
                LockWidgets.refresh(app,data);
                refreshWeather();
                if(b.getBoolean("eventEnabled"))worker.post(()->{
                    try{
                        Bundle res=app.getContentResolver().call(Prefs.URI,"event",null,null);
                        String text=res==null?"—":res.getString("time","—");
                        new Handler(Looper.getMainLooper()).post(()->{data[6]=text;invalidateSelf();});
                    }catch(Throwable ignored){}
                });else data[6]="—";
                invalidateSelf();
            }
        }catch(Throwable t){broken=true;restore();XposedBridge.log(t);}
        return true;
    }
    private TextView weather;
    private final android.text.TextWatcher watcher=new android.text.TextWatcher(){
        public void beforeTextChanged(CharSequence s,int start,int count,int after){}
        public void onTextChanged(CharSequence s,int start,int before,int count){}
        public void afterTextChanged(android.text.Editable e){refreshWeather();}
    };
    private long lastQuery;
    private String fallbackTemp="—";
    private void refreshWeather(){
        if(weather==null || !weather.isAttachedToWindow()){
            if(weather!=null)weather.removeTextChangedListener(watcher);
            weather=null;
            for(String id:new String[]{"pad_c_temperature","temperature","weather_temperature"}){
                if(lookup(id) instanceof TextView v){weather=v;v.addTextChangedListener(watcher);break;}
            }
        }
        String temp=weather==null?"":weather.getText().toString().trim();
        if(temp.isEmpty() || temp.equals("—") || temp.startsWith("--")){
            temp=fallbackTemp;
            long now=SystemClock.elapsedRealtime();
            if(lastQuery==0 || now-lastQuery>=300000){
                lastQuery=now;
                worker.post(()->{
                    String result="—";
                    try(android.database.Cursor rows=app.getContentResolver().query(
                        android.net.Uri.parse("content://weather/actualWeatherData/1"),null,null,null,null)){
                        if(rows!=null && rows.moveToFirst()){
                            int index=rows.getColumnIndex("temperature");
                            if(index>=0 && !rows.isNull(index)){
                                float value=Float.parseFloat(rows.getString(index));
                                if(value>=-100 && value<=70)result=Math.round(value)+"°";
                            }
                        }
                    }catch(Exception ignored){}
                    final String value=result;
                    main.post(()->{fallbackTemp=value;if(host!=null)refreshWeather();});
                });
            }
        }
        if(!temp.equals(data[4])){data[4]=temp;invalidateSelf();}
    }
    private final int[] origin=new int[2];
    private float downX,downY;
    private final Runnable openEditor=this::launchEditor;
    private void launchEditor(){
        if(!app.getSystemService(KeyguardManager.class).isKeyguardLocked())return;
        if(host==null || !host.isShown() || !root.hasWindowFocus() || !hook.effects().getBoolean("dial"))return;
        try{
            long now=SystemClock.uptimeMillis();
            MotionEvent cancel=MotionEvent.obtain(now,now,MotionEvent.ACTION_CANCEL,downX,downY,0);
            try{root.dispatchTouchEvent(cancel);}finally{cancel.recycle();}
            host.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            app.startActivity(new Intent().setClassName("dev.spider.hypermorph","dev.spider.hypermorph.EditClock")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS));
        }catch(Throwable t){XposedBridge.log(t);}
    };
    private final Runnable openShortcut=this::launchShortcut;
    private void launchShortcut(){
        if(pressed==0 || host==null || !host.isShown() || !root.hasWindowFocus() ||
           !app.getSystemService(KeyguardManager.class).isKeyguardLocked())return;
        try{
            host.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            app.startActivity(new Intent().setClassName("dev.spider.hypermorph","dev.spider.hypermorph.ShortcutActivity")
                .putExtra("id",pressed).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS));
        }catch(Throwable t){XposedBridge.log(t);}
        pressed=0;
    }
    boolean watch(View window,MotionEvent e){
        if(root!=window || host==null)return false;
        int action=e.getActionMasked();
        if(action==MotionEvent.ACTION_DOWN){pressed=0;swallow=false;root.removeCallbacks(openShortcut);}
        if(swallow){
            if(action!=MotionEvent.ACTION_MOVE || Math.hypot(e.getRawX()-downX,e.getRawY()-downY)>ViewConfiguration.get(app).getScaledTouchSlop()){
                root.removeCallbacks(openShortcut);pressed=0;
            }
            if(action==MotionEvent.ACTION_UP || action==MotionEvent.ACTION_CANCEL)swallow=false;
            return true;
        }
        if(action!=MotionEvent.ACTION_MOVE || Math.hypot(e.getRawX()-downX,e.getRawY()-downY)>ViewConfiguration.get(app).getScaledTouchSlop())
            root.removeCallbacks(openEditor);
        if(action!=MotionEvent.ACTION_DOWN || !host.isShown() || host.getAlpha()<.8f || !root.hasWindowFocus())return false;
        host.getLocationOnScreen(origin);
        downX=e.getRawX();downY=e.getRawY();
        pressed=actions.at(downX-origin[0],downY-origin[1]);
        if(pressed!=0 && app.getSystemService(KeyguardManager.class).isKeyguardLocked()){
            swallow=true;root.postDelayed(openShortcut,420);return true;
        }
        if(dial.touchBounds.contains(downX-origin[0],downY-origin[1]))root.postDelayed(openEditor,380);
        return false;
    }
    private final Runnable nextFrame=this::invalidateSelf;
    void refresh(){tick=-1;entry.discardDisplayList();dial.resetTime();invalidateSelf();}
    @Override public void draw(Canvas canvas){
        int save=canvas.save();
        try{
            if(host==null || isAod())return;
            int w=getBounds().width(),h=getBounds().height();
            Bundle b=hook.effects();
            actions.draw(canvas,app,b,w,h);
            boolean dynamic=b.getInt("responsive",1)==1 && b.getBoolean("immersive");
            if(h!=lastHeight){room.reset();lastHeight=h;}
            long now=SystemClock.uptimeMillis();
            room.set(Math.min(h,pendingBottom),pendingPressure,now,dynamic && motionAllowed());
            boolean changing=room.sample(now);
            compact=room.amount;limit=room.space;
            if(motionStart>0 || changing){
                host.removeCallbacks(nextFrame);host.postOnAnimation(nextFrame);
            }
            if(motionStart>0 && canvas.isHardwareAccelerated() && !backdropFailed){
                if(!entry.hasDisplayList() || entry.getWidth()!=w || entry.getHeight()!=h || changing){
                    entry.setPosition(0,0,w,h);
                    RecordingCanvas recording=entry.beginRecording();
                    try{dial.draw(recording,app,w,h,b,wallpaper,compact,limit,data,false);}
                    finally{entry.endRecording();}
                }
                entry.setPivotX(w*.5f);entry.setPivotY(h*.37f);
                entry.setAlpha(1-reveal*.95f);
                entry.setTranslationY(h*(exiting?-.046f:.041f)*reveal);
                entry.setScaleX(1-.05f*reveal);entry.setScaleY(1-.05f*reveal);
                canvas.drawRenderNode(entry);
            }else dial.draw(canvas,app,w,h,b,wallpaper,compact,limit,data,false);
        }catch(Throwable t){broken=true;XposedBridge.log(t);root.post(this::restore);}
        finally{canvas.restoreToCount(save);}
    }
    public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    public void setAlpha(int a){}
    public void setColorFilter(ColorFilter f){}
}
