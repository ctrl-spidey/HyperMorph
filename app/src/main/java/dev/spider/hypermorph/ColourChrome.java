package dev.spider.hypermorph;

import android.graphics.*;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;
import android.content.res.ColorStateList;
import static dev.spider.hypermorph.CentreSurface.*;
import static de.robv.android.xposed.XposedHelpers.callMethod;

/** Reversible geometry for the ColorOS layout. The original views keep all gestures. */
final class ColourChrome {
    final View v;
    final int kind;
    private final int originalHeight;
    private final ViewOutlineProvider outline;
    private final boolean clip;
    private View inner;
    private Drawable background,innerBg;
    private TextView title,status;
    private ColorStateList titleColor,statusColor;
    private int forced;
    private View hubIcon;
    private TextView hubTitle;
    private CharSequence original;
    private final View.OnLayoutChangeListener hubLayout=(view,l,t,r,b,ol,ot,or,ob)->fitHub(view);
    private void fitHub(View view){
        if(!(view instanceof ViewGroup group) || group.getWidth()==0)return;
        if(group.getChildCount()!=1 || (!BoardLayout.active(v) && group.getWidth()>3*group.getHeight()) ||
            !(group.getChildAt(0) instanceof ViewGroup item) ||
            !(item.getChildAt(0) instanceof ImageView img) ||
            !(item.getChildAt(1) instanceof TextView text)){
            restoreHub();return;
        }
        if(text!=hubTitle){
            restoreHub();
            hubTitle=text;hubIcon=img;
            if("Xiaomi Smart Hub".contentEquals(text.getText())){
                original=text.getText();text.setText("My devices");
            }
        }
        float w=group.getWidth();
        if(BoardLayout.active(v)){
            float cell=BoardLayout.cell(v);
            boolean narrow=w<1.25f*cell;
            boolean stacked=group.getHeight()>1.45f*cell;
            float mid=group.getHeight()*.5f;
            float cx=narrow || stacked?w*.5f:Math.min(cell*.46f,w*.22f);
            img.setTranslationX(cx-item.getLeft()-img.getLeft()-img.getWidth()*.5f);
            img.setTranslationY(mid-(stacked?cell*.2f:0)-item.getTop()-img.getTop()-img.getHeight()*.5f);
            text.setAlpha(narrow && !stacked?0f:1f);
            text.setPivotX(0);
            float left=cx+cell*.32f;
            float room=stacked?w*.83f:w-left-cell*.08f;
            float size=Math.min(1f,Math.max(.4f,room/Math.max(1,text.getWidth())));
            text.setScaleX(size);text.setScaleY(size);
            text.setTranslationX((stacked?(w-size*text.getWidth())*.5f:left)-item.getLeft()-text.getLeft());
            text.setTranslationY(mid+(stacked?cell*.23f:0)-item.getTop()-text.getTop()-text.getHeight()*.5f);
            return;
        }
        img.setTranslationY(0);text.setTranslationY(0);text.setAlpha(1f);
        img.setTranslationX(w*.196f-item.getLeft()-img.getLeft()-img.getWidth()*.5f);
        text.setTranslationX(w*.35f-item.getLeft()-text.getLeft());
        text.setPivotX(0);
        float scale=Math.min(1f,w*.58f/Math.max(1,text.getWidth()));
        text.setScaleX(scale);text.setScaleY(scale);
    }
    private void restoreHub(){
        if(hubTitle!=null){
            hubIcon.setTranslationX(0);hubIcon.setTranslationY(0);hubTitle.setAlpha(1f);hubTitle.setTranslationY(0);
            hubTitle.setTranslationX(0);hubTitle.setScaleX(1);hubTitle.setScaleY(1);hubTitle.resetPivot();
            if(original!=null && "My devices".contentEquals(hubTitle.getText()))hubTitle.setText(original);
            original=null;hubIcon=null;hubTitle=null;
        }
    }
    private boolean bright;
    private ImageView radio;
    private float savedAlpha;
    private BluetoothMark mark;
    private static class BluetoothMark extends Drawable {
        private final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path=new Path();
        private boolean enabled;
        BluetoothMark(){
            path.moveTo(-7,-7);path.lineTo(7,6);path.lineTo(0,12);
            path.lineTo(0,-12);path.lineTo(7,-6);path.lineTo(-7,7);
        }
        public void draw(Canvas canvas){
            Rect b=getBounds();
            int save=canvas.save();
            float scale=Math.min(b.width(),b.height())/64f;
            canvas.translate(b.exactCenterX(),b.exactCenterY());canvas.scale(scale,scale);
            pen.setStyle(Paint.Style.FILL);
            pen.setColor(enabled?Color.WHITE:0x36ffffff);
            canvas.drawCircle(0,0,22.7f,pen);
            pen.setStyle(Paint.Style.STROKE);pen.setStrokeWidth(2.25f);
            pen.setStrokeJoin(Paint.Join.ROUND);pen.setStrokeCap(Paint.Cap.ROUND);
            pen.setColor(enabled?0xff1374ff:Color.WHITE);
            canvas.drawPath(path,pen);canvas.restoreToCount(save);
        }
        public void setAlpha(int a){}
        public void setColorFilter(ColorFilter f){}
        public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    }
    private void radioIcon(ImageView image,boolean on){
        boolean bluetooth=title!=null && "Bluetooth".contentEquals(title.getText());
        if(!bluetooth)try{
            Object data=de.robv.android.xposed.XposedHelpers.getObjectField(v,"state");
            if(data!=null)bluetooth="bt".equals(de.robv.android.xposed.XposedHelpers.getObjectField(data,"spec"));
        }catch(Throwable ignored){}
        if(!bluetooth || radio!=image)restoreRadio();
        if(!bluetooth)return;
        if(mark==null){
            radio=image;savedAlpha=image.getImageAlpha();mark=new BluetoothMark();
            image.getOverlay().add(mark);
        }
        // View alpha affects overlays too. Hide only the animated vector.
        image.setBackground(null);
        if(image.getImageAlpha()!=0)image.setImageAlpha(0);
        mark.setBounds(0,0,image.getWidth(),image.getHeight());
        if(mark.enabled!=on){mark.enabled=on;mark.invalidateSelf();}
    }
    private void restoreRadio(){
        if(mark==null)return;
        radio.getOverlay().remove(mark);radio.setImageAlpha(Math.round(savedAlpha));radio=null;mark=null;
    }
    private final GradientDrawable disc=new GradientDrawable();
    private int shape,tint;
    private View progress,artwork,track;
    private Object sliderHolder;
    private float outlineRadius,progressRadius;
    private int appliedSize;
    private void applySliderShape(int next){
        int size=Math.min(v.getWidth(),v.getHeight());
        if(next==shape && (next==0 || appliedSize==size))return;
        shape=next;appliedSize=size;
        try{
            if(next!=0 && sliderHolder==null && v.getParent() instanceof ViewGroup rv){
                Object holder=callMethod(rv,"getChildViewHolder",v);
                outlineRadius=(float)callMethod(holder,"getOutlineRadius");
                progressRadius=(float)callMethod(holder,"getProgressRadius");
                sliderHolder=holder;
            }
            if(sliderHolder!=null){
                float radius=size*CentreSurface.corner(next);
                callMethod(sliderHolder,"setOutlineRadius",next==0?outlineRadius:radius);
                callMethod(sliderHolder,"setProgressRadius",next==0?progressRadius:radius);
            }
        }catch(Throwable ignored){
            // Different System UI versions can expose just the outer outline.
        }finally{
            if(next==0)sliderHolder=null;
        }
        v.invalidateOutline();
        if(track instanceof ViewGroup group){
            group.invalidateOutline();
            for(int i=0;i<group.getChildCount();i++)group.getChildAt(i).invalidateOutline();
        }
    }
    private Drawable originalFill;
    private final ViewOutlineProvider pill=new ViewOutlineProvider(){
        public void getOutline(View view,Outline out){
            int w=view.getWidth(),h=view.getHeight();
            out.setRoundRect(0,0,w,h,Math.min(w,h)*CentreSurface.corner(shape));
        }
    };
    ColourChrome(View view,int kind){
        v=view;this.kind=kind;originalHeight=v.getLayoutParams().height;
        clip=v.getClipToOutline();outline=v.getOutlineProvider();
        if(kind==MEDIA && v.isLongClickable() && v instanceof ViewGroup player &&
                player.getChildAt(0) instanceof ImageView cover && !cover.isClickable()){
            artwork=cover;
            cover.setOnClickListener(img->v.performLongClick());
            cover.setOnLongClickListener(img->v.performLongClick());
        }
        if(kind==BAR){
            int id=v.getResources().getIdentifier("progress","id",v.getResources().getResourcePackageName(v.getId()));
            if(id!=0)progress=v.findViewById(id);
            if(progress!=null){
                originalFill=progress.getForeground();
                if(progress.getParent() instanceof View innerTrack){
                    track=innerTrack;
                }
            }
        }
        if(kind==BAR || kind==HUB || kind==CARD){
            v.setOutlineProvider(pill);v.setClipToOutline(true);
        }
        if(kind==HUB && v instanceof ViewGroup hub && hub.getChildAt(0)!=null){
            inner=hub.getChildAt(0);inner.addOnLayoutChangeListener(hubLayout);
            fitHub(inner);
        }
        if(kind==CARD && v instanceof ViewGroup group && group.getChildAt(0) instanceof ViewGroup content){
            inner=content;
            if(content.getChildAt(1)!=null)content.getChildAt(1).setTranslationX(v.getHeight()*.11f);
            disc.setShape(GradientDrawable.OVAL);
            if(content.getChildAt(0) instanceof ViewGroup g && g.getChildAt(0) instanceof ImageView img){
                int inset=Math.round(Math.min(v.getHeight(),v.getResources().getDisplayMetrics().density*74)*.139f);
                img.setBackground(new InsetDrawable(disc,inset));
            }
            background=v.getBackground();innerBg=content.getBackground();
            if(content.getChildAt(1) instanceof ViewGroup names){
                if(names.getChildAt(0) instanceof TextView t){title=t;titleColor=t.getTextColors();}
                if(names.getChildAt(1) instanceof TextView t){status=t;statusColor=t.getTextColors();}
            }
        }
    }
    private boolean cardAdjusted;
    private void fitCard(){
        if(!(inner instanceof ViewGroup content) || content.getChildCount()<2)return;
        View icon=content.getChildAt(0),names=content.getChildAt(1);
        if(!BoardLayout.active(v)){
            if(cardAdjusted){
                resetCard(icon,names);
                icon.setTranslationX(0);icon.setTranslationY(0);
                names.setAlpha(1);names.setTranslationX(v.getHeight()*.11f);names.setTranslationY(0);
                cardAdjusted=false;
            }
            return;
        }
        cardAdjusted=true;
        float unit=BoardLayout.cell(v);
        float w=v.getWidth(),h=v.getHeight();
        boolean narrow=w<unit*1.25f,tall=h>unit*1.45f;
        float cx=narrow||tall?w*.5f:unit*.45f;
        float cy=h*.5f-(tall && !narrow?unit*.27f:0);
        icon.setTranslationX(cx-content.getLeft()-icon.getLeft()-icon.getWidth()*.5f);
        icon.setTranslationY(cy-content.getTop()-icon.getTop()-icon.getHeight()*.5f);
        float scale=Math.min(1f,unit/(87f*v.getResources().getDisplayMetrics().density));
        icon.setScaleX(scale);icon.setScaleY(scale);
        float width=tall?w*.85f:w-unit*.93f;
        float fit=narrow?1f:Math.min(1f,width/Math.max(1,names.getWidth()));
        names.setPivotX(tall?names.getWidth()*.5f:0);
        names.setScaleX(fit);names.setScaleY(fit);
        names.setAlpha(narrow?0:1);
        names.setTranslationX((tall?(w-names.getWidth())*.5f:unit*.84f)-content.getLeft()-names.getLeft());
        names.setTranslationY(h*.5f+(tall?unit*.29f:0)-content.getTop()-names.getTop()-names.getHeight()*.5f);
    }
    private void resetCard(View icon,View names){
        icon.setScaleX(1);icon.setScaleY(1);
        names.setScaleX(1);names.setScaleY(1);names.resetPivot();
    }
    void sync(boolean on,Board.Slot style){
        if(kind==BAR){
            int next=style==null?0:style.shape;
            applySliderShape(next);
            int color=style==null?0:style.tint;
            if(tint!=color && progress!=null){
                tint=color;
                progress.setForeground(tint==0?originalFill:new ColorDrawable(CentreSurface.tone(CentreProfile.TINT[tint-1],205)));
            }
        }
        if(kind==HUB && inner!=null && BoardLayout.active(v))fitHub(inner);
        if(kind==CARD)fitCard();
        if(kind==TILE && !BoardLayout.active(v)){
            int cell=v.getParent() instanceof ViewGroup g?Math.round(g.getWidth()/4f):v.getWidth();
            int height=v.getWidth()>cell*1.4f?cell:Math.round(cell*1.18f);
            if(cell>0 && height!=forced){
                forced=height;
                if(v.getLayoutParams().height!=height){
                    v.getLayoutParams().height=height;
                    v.post(v::requestLayout);
                }
            }
        }
        if(kind==CARD && inner!=null){
            disc.setColor(on?0xffffffff:0x36ffffff);
            if(v.getBackground()!=null){background=v.getBackground();v.setBackground(null);}
            if(inner.getBackground()!=null){innerBg=inner.getBackground();inner.setBackground(null);}
            if(title!=null && title.getCurrentTextColor()!=Color.WHITE)title.setTextColor(Color.WHITE);
            if(status!=null && status.getCurrentTextColor()!=0xbfffffff)status.setTextColor(0xbfffffff);
            if(inner instanceof ViewGroup holder && holder.getChildAt(0) instanceof ViewGroup icon){
                if(icon.getChildAt(0) instanceof ImageView image && (!on || bright!=on)){
                    if(on)image.clearColorFilter();else image.setColorFilter(Color.WHITE);
                }
                if(icon.getChildAt(0) instanceof ImageView image)radioIcon(image,on);
                bright=on;
            }
        }
    }
    void restore(){
        if(shape!=0)applySliderShape(0);
        if(progress!=null && tint!=0)progress.setForeground(originalFill);
        if(artwork!=null){
            artwork.setOnClickListener(null);artwork.setClickable(false);
            artwork.setOnLongClickListener(null);artwork.setLongClickable(false);
        }
        restoreRadio();
        if(kind==HUB && inner!=null){
            inner.removeOnLayoutChangeListener(hubLayout);restoreHub();
        }
        if(kind==TILE && forced>0 && v.getLayoutParams().height==forced){
            v.getLayoutParams().height=originalHeight;
            v.post(v::requestLayout);
        }
        if(v.getOutlineProvider()==pill){
            v.setOutlineProvider(outline);v.setClipToOutline(clip);
        }
        if(kind==CARD && inner!=null){
            if(inner instanceof ViewGroup content && content.getChildAt(1)!=null){
                content.getChildAt(1).setTranslationX(0);
                if(cardAdjusted){
                    resetCard(content.getChildAt(0),content.getChildAt(1));
                    content.getChildAt(0).setTranslationX(0);content.getChildAt(0).setTranslationY(0);
                    content.getChildAt(1).setAlpha(1);content.getChildAt(1).setTranslationY(0);
                }
            }
            if(v.getBackground()==null)v.setBackground(background);
            if(inner.getBackground()==null)inner.setBackground(innerBg);
            if(title!=null)title.setTextColor(titleColor);
            if(status!=null)status.setTextColor(statusColor);
            if(inner instanceof ViewGroup holder && holder.getChildAt(0) instanceof ViewGroup icon &&
                    icon.getChildAt(0) instanceof ImageView image){image.clearColorFilter();image.setBackground(null);}
        }
    }
}
