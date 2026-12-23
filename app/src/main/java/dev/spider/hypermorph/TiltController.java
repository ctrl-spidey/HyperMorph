package dev.spider.hypermorph;

import android.content.Context;
import android.hardware.*;
import android.view.*;

/** Relative to the orientation at wake. A dead zone suppresses stationary redraws. */
final class TiltController implements SensorEventListener {
    private final SensorManager manager;
    private final DepthBackdrop backdrop;
    private View host;
    private boolean active,unsupported,first;
    private float initialX,initialY,x,y,range;
    private int orientation;
    TiltController(Context context,DepthBackdrop backdrop){
        manager=context.getSystemService(SensorManager.class);
        this.backdrop=backdrop;
    }
    void sync(View view,int power){
        if(unsupported || manager==null)return;
        if(view==null || power<=0){stop();return;}
        host=view;range=power*.01f;
        if(active)return;
        try{
            Sensor sensor=manager.getDefaultSensor(Sensor.TYPE_GRAVITY);
            if(sensor==null)sensor=manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
            first=true;
            active=sensor!=null && manager.registerListener(this,sensor,33333);
            unsupported=!active;
        }catch(RuntimeException e){unsupported=true;}
    }
    void stop(){
        if(active){
            manager.unregisterListener(this);active=false;
            x=y=0;backdrop.tilt(0,0);
        }
        host=null;
    }
    public void onAccuracyChanged(Sensor sensor,int accuracy){}
    public void onSensorChanged(SensorEvent e){
        if(!active || host==null || !host.isShown() || host.getWindowVisibility()!=View.VISIBLE || host.getDisplay()==null){stop();return;}
        int rotation=host.getDisplay().getRotation();
        if(first || orientation!=rotation){
            first=false;orientation=rotation;
            initialX=e.values[0];initialY=e.values[1];x=y=0;backdrop.tilt(0,0);return;
        }
        float a=e.values[0]-initialX,b=e.values[1]-initialY;
        float u=switch(rotation){case 1->-b;case 2->-a;case 3->b;default->a;};
        float v=switch(rotation){case 1->a;case 2->-b;case 3->-a;default->b;};
        float nextX=x*.76f+.24f*Math.min(1,Math.max(-1,u*.32f));
        float nextY=y*.76f+.24f*Math.min(1,Math.max(-1,-v*.32f));
        if(Math.abs(nextX-x)+Math.abs(nextY-y)<.009f)return;
        x=nextX;y=nextY;backdrop.tilt(x*range,y*range);
    }
}
