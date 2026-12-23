package dev.spider.hypermorph;

import android.app.*;
import android.content.*;
import android.os.Bundle;

public final class ShortcutActivity extends Activity {
    protected void onCreate(Bundle state){
        super.onCreate(state);
        int id=getIntent().getIntExtra("id",0);
        if(state!=null || id<=0 || id>=QuickActions.packages.length){finish();return;}
        KeyguardManager kg=getSystemService(KeyguardManager.class);
        kg.requestDismissKeyguard(this,new KeyguardManager.KeyguardDismissCallback(){
            public void onDismissError(){finish();}
            public void onDismissCancelled(){finish();}
            public void onDismissSucceeded(){
                try{
                    if(!isFinishing() && !isDestroyed() && !kg.isDeviceLocked() && !kg.isKeyguardLocked()){
                        Intent launch=getPackageManager().getLaunchIntentForPackage(QuickActions.packages[id]);
                        if(launch!=null)startActivity(launch);
                    }
                }catch(ActivityNotFoundException ignored){}finally{finish();}
            }
        });
    }
}
