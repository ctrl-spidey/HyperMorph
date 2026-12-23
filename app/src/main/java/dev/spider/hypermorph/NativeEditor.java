package dev.spider.hypermorph;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.view.*;
import android.widget.*;


final class NativeEditor {
    static void failure(Activity a,Throwable t){
        android.util.Log.w("HyperMorph","Style unavailable",t);
        Toast.makeText(a,"HyperMorph style unavailable",Toast.LENGTH_SHORT).show();
    }
    static Bundle style(Activity a,String arg,Bundle draft){
        Bundle b=a.getContentResolver().call(Prefs.URI,"style",arg,draft);
        if(b==null)throw new IllegalStateException("No style provider");
        return b;
    }
    static final class Preview extends View {
        final GlassDial dial=new GlassDial();
        final Bundle b;
        final String[] values={"","0","","Off","—","—","—"};
        Bitmap bg;
        Preview(Activity a,Bundle b){
            super(a);this.b=b;
            values[1]=""+Math.max(0,a.getSystemService(BatteryManager.class).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY));
            values[2]=new java.text.SimpleDateFormat("EEE d",java.util.Locale.getDefault()).format(new java.util.Date());
            AlarmManager.AlarmClockInfo alarm=a.getSystemService(AlarmManager.class).getNextAlarmClock();
            if(alarm!=null)values[3]=android.text.format.DateFormat.getTimeFormat(a).format(new java.util.Date(alarm.getTriggerTime()));
        }
        final Paint outline=new Paint(3);
        final RectF frame=new RectF(),rail=new RectF();
        final DepthEditor depth=new DepthEditor(this);
        boolean resizing,card,moving,dragWidgets,saved;
        String initialSource;
        float widgetLeft,widgetTop;
        float posX,posY;
        boolean marked;
        final Studio.History history=new Studio.History();
        final PhotoStyle.Filter filter=new PhotoStyle.Filter();
        final QuickActions actions=new QuickActions();
        float startY,startWidth,startHeight;
        int startSize;
        ViewGroup clock;
        View switcher,sheet;
        Object template;
        int tab,widget;
        float startX;
        boolean tapped;
        final RectF done=new RectF();
        private android.animation.ValueAnimator replay;
        private float animated=1;
        private boolean demoAlert;
        void replay(boolean alert){
            if(!isAttachedToWindow() || !android.animation.ValueAnimator.areAnimatorsEnabled())return;
            if(replay!=null)replay.cancel();
            demoAlert=alert;
            replay=android.animation.ValueAnimator.ofFloat(0,1);
            replay.setDuration(alert?2300:970);
            replay.setInterpolator(new android.view.animation.LinearInterpolator());
            replay.addUpdateListener(v->{animated=(float)v.getAnimatedValue();invalidate();});
            replay.start();
        }
        private final Runnable tick=new Runnable(){
            public void run(){
                if(!isAttachedToWindow())return;
                values[2]=new java.text.SimpleDateFormat("EEE d",java.util.Locale.getDefault()).format(new java.util.Date());
                invalidate();postDelayed(this,60030-System.currentTimeMillis()%60000);
            }
        };
        protected void onAttachedToWindow(){super.onAttachedToWindow();tick.run();}
        protected void onDetachedFromWindow(){if(replay!=null)replay.cancel();animated=1;removeCallbacks(tick);super.onDetachedFromWindow();}
        boolean atCorner(float x,float y){
            float radius=42*Math.min(getHeight()/800f,getWidth()/440f);
            return !frame.isEmpty() && Math.abs(x-frame.right)<radius && Math.abs(y-frame.bottom)<radius;
        }
        // Claim only handle gestures before the editor can start its long press / pager.
        boolean dispatchCorner(MotionEvent event){
            boolean down=event.getActionMasked()==MotionEvent.ACTION_DOWN;
            if(down)resizing=dragWidgets=moving=false;
            if(!down&&!resizing&&!dragWidgets&&!moving)return false;
            if(card || dial.mask.editing!=null || !isAttachedToWindow() || !isShown() || !hasWindowFocus())return false;
            Matrix global=new Matrix(),local=new Matrix();
            transformMatrixToGlobal(global);
            if(!global.invert(local))return false;
            float[] point={event.getRawX(),event.getRawY()};
            local.mapPoints(point);
            if(down && sheet!=null && sheet.isShown()){
                Rect hit=new Rect();
                if(sheet.getGlobalVisibleRect(hit) && hit.contains((int)event.getRawX(),(int)event.getRawY()))return false;
            }
            if(down && switcher!=null && switcher.isShown()){
                Rect hit=new Rect();
                if(switcher.getGlobalVisibleRect(hit) && hit.contains((int)event.getRawX(),(int)event.getRawY()))return false;
            }
            if(down && (!(frame.contains(point[0],point[1]) || atCorner(point[0],point[1]) || rail.contains(point[0],point[1])) || !getGlobalVisibleRect(new Rect())))return false;
            MotionEvent copy=MotionEvent.obtain(event);
            try{
                copy.setLocation(point[0],point[1]);
                return onTouchEvent(copy);
            }finally{copy.recycle();}
        }
        public boolean onTouchEvent(MotionEvent e){
            if(card)return false;
            float w=getWidth(),h=getHeight(),d=h/800;
            float x=e.getX(),y=e.getY();
            if(dial.mask.editing!=null){
                if(done.contains(x,y)){if(e.getActionMasked()==MotionEvent.ACTION_UP)depth.finish();return true;}
                depth.stroke(e.getActionMasked(),x,y);return true;
            }
            switch(e.getActionMasked()){
                case MotionEvent.ACTION_DOWN:
                    resizing=atCorner(x,y);
                    dragWidgets=!resizing && rail.contains(x,y);
                    if(dragWidgets){
                        DialLayout.Widgets g=dial.widgets;
                        widgetLeft=g.left;widgetTop=g.top;
                        float along=g.wide?y-g.top:x-g.left;
                        widget=dial.slots[Math.max(0,Math.min(2,(int)((along+5*g.unit)/g.step)))];
                    }
                    startWidth=dial.touchBounds.width();startHeight=dial.touchBounds.height();
                    if(resizing)performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    moving=!resizing && frame.contains(x,y);
                    marked=false;posX=dial.positionX;posY=dial.positionY;
                    startY=y;startSize=b.getInt("immersiveSize",100);
                    tapped=frame.contains(x,y)||rail.contains(x,y);
                    startX=x;
                    if(!tapped&&!resizing)return false;
                    if(rail.contains(x,y))moving=false;
                    getParent().requestDisallowInterceptTouchEvent(true);
                    return true;
                case MotionEvent.ACTION_UP:
                    if(tapped && !resizing){
                        StyleCarousel.showSheet(this,dragWidgets?3:0);
                    }
                    if(resizing)android.util.Log.i("HyperMorph","Corner size "+startSize+" -> "+b.getInt("immersiveSize",100));
                    getParent().requestDisallowInterceptTouchEvent(false);
                    moving=resizing=tapped=dragWidgets=false;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if(Math.hypot(x-startX,y-startY)>10*d)tapped=false;
                    if(tapped&&!resizing)return true;
                    if(!marked){history.mark(b);marked=true;}
                    if(dragWidgets){
                        DialLayout.Widgets g=dial.widgets;
                        b.putInt(g.prefix+"X",g.position(widgetLeft+x-startX,true));
                        b.putInt(g.prefix+"Y",g.position(widgetTop+y-startY,false));
                        postInvalidateOnAnimation();
                    }else if(moving){
                        b.putInt("clockX",Math.max(0,Math.min(1000,Math.round((posX+x-startX)*1000/w))));
                        b.putInt("clockY",Math.max(0,Math.min(1000,Math.round((posY+y-startY)*1000/h))));
                        postInvalidateOnAnimation();
                    }else if(resizing){
                        int value=DialLayout.resize(startSize,startWidth,startHeight,x-startX,y-startY);
                        if(value!=b.getInt("immersiveSize",100)){
                            b.putInt("immersiveSize",value);postInvalidateOnAnimation();
                        }
                    }
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    getParent().requestDisallowInterceptTouchEvent(false);
                    resizing=moving=tapped=dragWidgets=false;
                    return true;
                default:return true;
            }
        }
        protected void onDraw(Canvas c){
            try{
                int w=getWidth(),h=getHeight();
                int save=c.save();
                
                float d=Math.min(h/800f,w/440f);
                if(card){
                    Path edge=new Path();
                edge.addRoundRect(0,0,w,h,42*d,42*d,Path.Direction.CW);
                c.clipPath(edge);c.drawColor(0xff192736);
                if(bg!=null){
                    c.drawBitmap(bg,null,DepthMask.crop(bg,w,h),new Paint(3));
                }
                }
                if(!card)Studio.orient(b,Studio.side(w,h));
                Bundle visible=dial.orientation.get(b,w,h);
                boolean watching=animated<1;
                float t=demoAlert?1:animated;
                float pressure=!demoAlert?0:LivingMotion.ease(Math.min(animated*6,(1-animated)*4));
                float reveal=1-LivingMotion.ease(t),near=1+reveal*.056f;
                if(!dial.live && dial.mask.editing==null)filter.draw(c,bg,w,h,visible,dial.mask.get(visible,bg),0,0,1+reveal*.023f,near,
                    t==1?0:(float)Math.sin(t*Math.PI),t==1?0:t*2-.38f);
                int pose=c.save();
                if(reveal>0){
                    c.translate(0,h*.041f*reveal);
                    c.scale(1-.05f*reveal,1-.05f*reveal,w*.5f,h*.37f);
                }
                dial.draw(c,getContext(),w,h,visible,bg,.57f*pressure,h*(1-.345f*pressure),values,false);
                c.restoreToCount(pose);
                if(pressure>0){
                    outline.reset();outline.setAntiAlias(true);
                    float mid=h*(1.12f-pressure*.37f);
                    outline.setColor(0xe61d2026);
                    c.drawRoundRect(w*.31f,mid-d*48,w*.69f,mid+d*48,d*24,d*24,outline);
                    outline.setColor(Color.WHITE);outline.setTextAlign(Paint.Align.CENTER);outline.setTextSize(18*d);
                    c.drawText("Notification preview",w*.5f,mid+6*d,outline);
                }
                actions.draw(c,getContext(),visible,w,h);
                if(!card && dial.mask.editing!=null && bg!=null){
                    Paint overlay=new Paint(3);overlay.setColor(0x6655dfff);
                    c.drawBitmap(dial.mask.editing,null,DepthMask.crop(bg,w,h),overlay);
                    done.set(w/2f-65*d,h-86*d,w/2f+65*d,h-32*d);
                    overlay.setColor(0xff3482ff);c.drawRoundRect(done,27*d,27*d,overlay);
                    overlay.setColor(Color.WHITE);overlay.setTextSize(22*d);overlay.setTextAlign(Paint.Align.CENTER);
                    c.drawText("Done",w/2f,done.centerY()+8*d,overlay);
                    c.restoreToCount(save);return;
                }
                if(card && saved){c.restoreToCount(save);return;}
                if(card){
                    outline.setStyle(Paint.Style.FILL);outline.setColor(0xeeffffff);
                    outline.setTextSize(24*d);outline.setTextAlign(Paint.Align.CENTER);
                    outline.setShadowLayer(5*d,0,d,0xff000000);
                    c.drawText(StyleCarousel.NAMES[b.getInt("face")],w*.5f,dial.touchBounds.bottom>h*.73f?h*.065f:h*.77f,outline);
                    c.restoreToCount(save);return;
                }
                if(watching){c.restoreToCount(save);return;}
                frame.set(dial.touchBounds);frame.inset(-16*d,-16*d);frame.top-=32*d;
                frame.bottom+=Math.max(0,Faces.extraBottomDp(b.getInt("layout"))-4)*d;
                if(!b.getString("signature","").isEmpty())frame.bottom+=32*d;
                outline.setStyle(Paint.Style.STROKE);outline.setColor(0x75ffffff);outline.setStrokeWidth(3*d);
                c.drawRoundRect(frame,24*d,24*d,outline);
                rail.set(dial.widgetBounds);
                if(!rail.isEmpty()){
                    rail.inset(-7*d,-7*d);
                    c.drawRoundRect(rail,23*d,23*d,outline);
                }
                outline.setStrokeCap(Paint.Cap.ROUND);outline.setStrokeWidth(5*d);outline.setColor(Color.WHITE);
                c.drawArc(frame.right-48*d,frame.bottom-48*d,frame.right,frame.bottom,0,90,false,outline);
                c.restoreToCount(save);
            }catch(Throwable t){android.util.Log.w("HyperMorph","Preview failed",t);}
        }
    }
}
