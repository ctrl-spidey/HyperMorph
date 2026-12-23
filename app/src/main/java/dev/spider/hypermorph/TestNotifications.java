package dev.spider.hypermorph;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;

final class TestNotifications {
    static final String LOCK_CHANNEL="lock_screen_samples";
    private static android.os.PowerManager.WakeLock wake;
    private static void release(){
        if(wake!=null && wake.isHeld())wake.release();
        wake=null;
    }
    static final String CHANNEL="notification_tests";
    private static final String GROUP="dev.spider.hypermorph.samples";
    private static final String TAG="hypermorph.test";
    private static final Handler pending=new Handler(Looper.getMainLooper());
    private static final int SUMMARY=0, MOTION=4;

    static void clear(Context context){
        pending.removeCallbacksAndMessages(null);
        release();
        NotificationManager manager=context.getSystemService(NotificationManager.class);
        for(int id=SUMMARY;id<=12;id++) manager.cancel(TAG,id);
    }

    private static Notification.Builder sample(Context app,String channel,String title,String text){
        return new Notification.Builder(app,channel)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setSmallIcon(R.drawable.notification)
            .setColor(0xff3155da)
            .setContentTitle(title).setContentText(text)
            .setTimeoutAfter(120000)
            .setGroupAlertBehavior(Notification.GROUP_ALERT_SUMMARY);
    }

    static void banner(Context app){
        NotificationManager manager=app.getSystemService(NotificationManager.class);
        String key="banner_sample";
        manager.createNotificationChannel(new NotificationChannel(key,"Banner tests",NotificationManager.IMPORTANCE_HIGH));
        manager.notify(TAG,12,sample(app,key,"HyperMorph","Floating notification test").setTimeoutAfter(9000).build());
    }
    static boolean send(Context app){
        NotificationManager manager=app.getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(CHANNEL,
            "Notification tests",NotificationManager.IMPORTANCE_LOW));
        if(manager.getNotificationChannel(CHANNEL).getImportance()==NotificationManager.IMPORTANCE_NONE)
            return false;
        clear(app);
        postGroup(app,CHANNEL);
        pending.postDelayed(()->{
            try{
                if(manager.areNotificationsEnabled())
                    manager.notify(TAG,MOTION,sample(app,CHANNEL,"Motion test","This card arrived after 5 seconds.").build());
            }catch(SecurityException ignored){/* Permission was revoked during the delay. */}
        },5000);
        return true;
    }

    static void createLockChannel(Context app){
        NotificationChannel channel=new NotificationChannel(LOCK_CHANNEL,
            "Lock screen tests",NotificationManager.IMPORTANCE_DEFAULT);
        channel.setDescription("Sample messages sent only when you start a lock screen test");
        app.getSystemService(NotificationManager.class).createNotificationChannel(channel);
    }

    static boolean scheduleLocked(Context app){
        createLockChannel(app);
        NotificationManager manager=app.getSystemService(NotificationManager.class);
        if(manager.getNotificationChannel(LOCK_CHANNEL).getImportance()==NotificationManager.IMPORTANCE_NONE)
            return false;
        clear(app);
        android.app.KeyguardManager keyguard=app.getSystemService(android.app.KeyguardManager.class);
        wake=app.getSystemService(android.os.PowerManager.class).newWakeLock(
            android.os.PowerManager.PARTIAL_WAKE_LOCK,"HyperMorph:LockTest");
        wake.setReferenceCounted(false);
        wake.acquire(22000);
        long deadline=android.os.SystemClock.elapsedRealtime()+20000;
        pending.postDelayed(new Runnable(){
            public void run(){
                if(android.os.SystemClock.elapsedRealtime()>=deadline){
                    release();
                    return;
                }
                if(!keyguard.isKeyguardLocked()){
                    pending.postDelayed(this,500);
                    return;
                }
                try{
                    if(manager.areNotificationsEnabled()){
                        String[] titles={"Browser","Home","Screen recording","Themes"};
                        String[] lines={"Page saved for later","Device status changed","Recording saved","New theme available"};
                        for(int id=1;id<=4;id++){
                            String group=GROUP+".lock."+id;
                            manager.notify(TAG,id,sample(app,LOCK_CHANNEL,titles[id-1],lines[id-1])
                                .setGroup(group).setGroupSummary(true).build());
                            manager.notify(TAG,id+4,sample(app,LOCK_CHANNEL,titles[id-1],lines[id-1])
                                .setGroup(group).build());
                        }
                    }
                }catch(SecurityException ignored){/* Permission changed during the test. */}
                finally{release();}
            }
        },3000);
        return true;
    }

    private static void postGroup(Context app,String channel){
        NotificationManager manager=app.getSystemService(NotificationManager.class);
        String[] texts={"Project notes updated","A photo was shared","Meeting moved to Friday"};
        Notification.InboxStyle inbox=new Notification.InboxStyle();
        for(int i=0;i<texts.length;i++){
            inbox.addLine(texts[i]);
            manager.notify(TAG,i+1,sample(app,channel,"Sample message "+(i+1),texts[i])
                .setGroup(GROUP).build());
        }
        manager.notify(TAG,SUMMARY,sample(app,channel,"3 test messages","Expand to read all three messages")
            .setGroup(GROUP).setGroupSummary(true).setStyle(inbox).build());
    }
}
