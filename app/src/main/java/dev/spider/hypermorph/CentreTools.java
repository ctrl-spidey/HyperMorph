package dev.spider.hypermorph;

import android.app.KeyguardManager;
import android.content.*;
import android.graphics.*;
import android.view.*;

/** Two extra actions inside Xiaomi's header. They follow its visibility during shade switches. */
final class CentreTools extends View {
    private final Paint lens=new Paint(3),rim=new Paint(3),ink=new Paint(3);
    private final boolean gear;
    private float reveal=1f,scale=1f,rise;
    private float anchorX,anchorY;
    private final Path pencil=new Path();
    private static final int KEY=0x7e427110;
    static void update(View date,boolean enabled){
        if(date==null || !(date.getParent() instanceof ViewGroup header))return;
        CentreTools[] tools=(CentreTools[])header.getTag(KEY);
        if(!enabled){
            if(tools!=null)date.setTranslationX(0f);
            if(tools!=null){
                for(View tool:tools)header.removeView(tool);
                header.setTag(KEY,null);
            }
            return;
        }
        date.setTranslationX(ControlStudio.headerInset(header));
        if(tools!=null){tools[0].requestLayout();return;}
        tools=new CentreTools[]{new CentreTools(date.getContext(),false),new CentreTools(date.getContext(),true)};
        header.setTag(KEY,tools);
        for(CentreTools tool:tools){
            int px=Math.round(42*header.getResources().getDisplayMetrics().density);
            header.addView(tool,px,px);
            tool.setOnClickListener(v->{
                try{
                    Context c=v.getContext();
                    if(c.getSystemService(KeyguardManager.class).isKeyguardLocked())return;
                    if(!tool.gear){date.performLongClick();return;}
                    c.startActivity(new Intent(android.provider.Settings.ACTION_SETTINGS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    Object status=c.getSystemService("statusbar");
                    de.robv.android.xposed.XposedHelpers.callMethod(status,"collapsePanels");
                }catch(Throwable ignored){}
            });
        }
        PanelChain.syncTools();
    }
    static void motion(View date,float alpha,float scale,float riseDp){
        if(date==null || !(date.getParent() instanceof ViewGroup header) ||
            !(header.getTag(KEY) instanceof CentreTools[] buttons))return;
        float rise=riseDp*header.getResources().getDisplayMetrics().density;
        if(alpha>0f && (alpha<1f || scale!=1f || rise!=0f)){
            // The date and carrier slide up inside the header while the panel
            // expands. Keep their clearance even when the blur and pull diverge.
            float shift=Math.min(0f,date.getTranslationY());
            for(int i=0;i<header.getChildCount();i++){
                View child=header.getChildAt(i);
                if(child instanceof CentreTools || child.getVisibility()!=VISIBLE)continue;
                shift=Math.min(shift,child.getTranslationY());
            }
            rise=Math.min(rise,shift);
        }
        for(CentreTools button:buttons){
            if(button.reveal==alpha && button.scale==scale && button.rise==rise)continue;
            button.reveal=alpha;button.scale=scale;button.rise=rise;
            button.applyMotion();
        }
    }
    private void applyMotion(){
        setScaleX(scale);setScaleY(scale);
        setTranslationY(anchorY-getTop()+rise);
        setAlpha(reveal*(isPressed()?.58f:1f));
    }
    CentreTools(Context c,boolean gear){
        super(c);this.gear=gear;
        setContentDescription(gear?"Open Settings":"Edit Control Centre");
        setFocusable(true);
        ink.setColor(Color.WHITE);ink.setStyle(Paint.Style.STROKE);
        ink.setStrokeCap(Paint.Cap.ROUND);ink.setStrokeJoin(Paint.Join.ROUND);ink.setStrokeWidth(2);
        rim.setColor(0x61ffffff);rim.setStrokeWidth(.7f);rim.setStyle(Paint.Style.STROKE);
        lens.setShader(new LinearGradient(6,4,33,40,new int[]{0x50f5f4ff,0x25626384,0x5af3f1ff},null,Shader.TileMode.CLAMP));
        pencil.moveTo(14,24);pencil.lineTo(24,14);pencil.lineTo(27,17);
        pencil.lineTo(17,27);pencil.lineTo(13,28);pencil.close();
    }
    protected void onLayout(boolean changed,int l,int t,int r,int b){
        super.onLayout(changed,l,t,r,b);
        if(!(getParent() instanceof ViewGroup header))return;
        float size=r-l;
        anchorX=gear?header.getWidth()-size*1.24f:size*.24f+ControlStudio.headerInset(header);
        anchorY=Math.max(0,header.getHeight()*.34f-size*.5f);
        // Keep the resting hit positions independent of the spring and relayouts.
        setTranslationX(anchorX-l);
        setPivotX(header.getWidth()*.5f-anchorX);
        setPivotY(-anchorY);
        applyMotion();
    }
    protected void onDraw(Canvas c){
        c.save();c.scale(getWidth()/42f,getHeight()/42f);
        c.drawCircle(21,21,17.5f,lens);c.drawCircle(21,21,17.5f,rim);
        if(gear){
            c.drawCircle(21,21,6.5f,ink);c.drawCircle(21,21,1.6f,ink);
            for(int i=0;i<8;i++){c.drawLine(21,12.4f,21,14.6f,ink);c.rotate(45,21,21);}
        }else{c.drawPath(pencil,ink);c.drawLine(22,16,25,19,ink);}
        c.restore();
    }
    @Override public boolean onTouchEvent(MotionEvent e){
        if(e.getActionMasked()==MotionEvent.ACTION_DOWN && reveal<.25f)return false;
        return super.onTouchEvent(e);
    }
    protected void drawableStateChanged(){
        super.drawableStateChanged();
        setAlpha(reveal*(isPressed()?.58f:1f));
    }
}
