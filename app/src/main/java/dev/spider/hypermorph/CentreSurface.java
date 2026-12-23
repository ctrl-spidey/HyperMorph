package dev.spider.hypermorph;

import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.text.*;
import static dev.spider.hypermorph.CentreProfile.*;

/** A material drawn over the existing frosted shade. No sampling of the window. */
final class CentreSurface extends Drawable {
    static final int TILE=0,CARD=1,MEDIA=2,BAR=3,HUB=4;
    private final Paint fill=new Paint(3),edge=new Paint(3);
    private final TextPaint label=new TextPaint(3);
    private final RectF box=new RectF();
    private float radius;
    int shape;
    static float corner(int shape){return shape==1?.29f:shape==2?.14f:.5f;}
    private String name="";
    private float x;
    private int alpha=255;
    private StaticLayout caption;
    private float captionX,captionY;
    private boolean badge;
    private String sub="";
    private final TextPaint secondary=new TextPaint(3);
    private final Paint glint=new Paint(3);
    private final Paint dot=new Paint(3);
    private static final int[] RIM={0x99ffffff,0x17ffffff,0x09ffffff,0x27ffffff,0x8affffff};
    private void colour(CentreProfile p,int w,int h,float d,boolean active,CharSequence title,int art){
        boolean wide=kind==TILE && w>h*1.4f,round=kind==TILE && !wide;
        int opacity=p.get(OPACITY);
        float unit=Math.min(w,h),margin=Math.max(1,d*.55f);
        if(round){
            float r=w*(.437f-p.get(GAP)*.0075f);
            box.set(w*.5f-r,w*.449f-r,w*.5f+r,w*.449f+r);
        }else if(wide){
            float inset=unit*.083f;
            box.set(inset,inset,w-inset,h-inset);
        }else box.set(margin,margin,w-margin,h-margin);
        radius=kind==MEDIA?unit*.205f:kind==BAR?unit*corner(shape):box.height()*.5f;
        int tint=art==0?p.accent():art;
        boolean solid=round && active;
        int body=kind==TILE||kind==CARD?opacity+7:opacity/2;
        int[] colours=solid?new int[]{0xffffffff,0xfffcfdff,0xfffcfdff,0xffedf2ff}:
            new int[]{tone(tint,body+24),tone(mix(tint,0xff232136,.25f),body),tone(art==0?mix(tint,0xff231c35,.52f):art,body),tone(tint,body+38)};
        fill.setShader(new LinearGradient(box.left,box.top,box.left+box.width()*.06f,box.bottom,colours,new float[]{0,.22f,.77f,1},Shader.TileMode.CLAMP));
        edge.setShader(new LinearGradient(box.left,box.top,box.left+box.width()*.32f,box.bottom,RIM,null,Shader.TileMode.CLAMP));
        edge.setStrokeWidth(Math.max(1,d*.92f));
        glint.setStyle(Paint.Style.STROKE);
        glint.setStrokeWidth(d*2.3f);
        glint.setShader(new LinearGradient(0,box.top,0,box.bottom,new int[]{0x23ffffff,0x00ffffff,0x10ffffff},null,Shader.TileMode.CLAMP));
        label.setColor(Color.WHITE);
        label.setShadowLayer(d*1.6f,0,d*.5f,0x70000000);
        if(round && title!=null){
            label.setTextSize(Math.min(12*d,w*.137f));
            caption=StaticLayout.Builder.obtain(title,0,title.length(),label,w-4)
              .setAlignment(Layout.Alignment.ALIGN_CENTER).setIncludePad(false)
              .setMaxLines(2).setEllipsize(TextUtils.TruncateAt.END).build();
            captionX=2;captionY=Math.min(box.bottom+d*2,h-caption.getHeight()-1);
        }
        if(wide){
            if("Mute".contentEquals(title==null?"":title)){
                sub=active?"Off":"On";
                title="Ring";
                secondary.setColor(0xcaffffff);secondary.setTextSize(Math.min(13*d,h*.15f));
            }
            badge=true;dot.setColor(active?0xffffffff:0x35ffffff);
            x=h*.94f;label.setTextSize(Math.min(15*d,h*.178f));
            int room=Math.max(1,(int)(w-x-h*.18f));
            if(title!=null && sub.isEmpty() && label.measureText(title.toString())>room){
                label.setTextSize(Math.min(13*d,h*.143f));
                caption=StaticLayout.Builder.obtain(title,0,title.length(),label,room)
                    .setIncludePad(false).setMaxLines(2).setEllipsize(TextUtils.TruncateAt.END).build();
                captionX=x;captionY=(h-caption.getHeight())*.5f;
            }else name=title==null?"":TextUtils.ellipsize(title,label,room,TextUtils.TruncateAt.END).toString();
        }
    }
    private final int kind;
    CentreSurface(int kind){
        this.kind=kind;
        edge.setStyle(Paint.Style.STROKE);
        label.setTypeface(Typeface.create("sans-serif-medium",0));
    }
    static int tone(int c,int a){return (c&0xffffff)|(Math.min(255,Math.max(0,a))<<24);}
    static int mix(int a,int b,float v){
        return Color.rgb(Math.round(Color.red(a)*(1-v)+Color.red(b)*v),
            Math.round(Color.green(a)*(1-v)+Color.green(b)*v),
            Math.round(Color.blue(a)*(1-v)+Color.blue(b)*v));
    }
    void configure(CentreProfile p,int w,int h,float d,boolean active,CharSequence title,int art){
        setBounds(0,0,w,h);
        caption=null;name="";sub="";badge=false;glint.setShader(null);label.clearShadowLayer();
        if(p.color()){
            colour(p,w,h,d,active,title,art);invalidateSelf();return;
        }
        float unit=Math.min(h,w), inset=kind==TILE?unit*p.get(GAP)/100f+.026f*unit:d*.55f;
        float height=kind==TILE?unit:h;
        box.set(inset,(h-height)*.5f+inset,w-inset,(h+height)*.5f-inset);
        radius=kind==TILE?box.height()*p.get(RADIUS)/100f:
            Math.min(unit*.34f,unit*(kind==MEDIA?.15f:kind==BAR?.34f:.32f));
        int tint=art==0?p.accent():art;
        int opacity=p.get(OPACITY);
        int top,bottom,middle;
        if(kind==TILE){
            if(active){
                top=0xffffffff;
                bottom=mix(0xfff7faff,tint,.29f);
                middle=mix(0xffffffff,tint,.08f);
            }else{
                top=tone(mix(p.base(),tint,.35f),opacity*2+30);
                middle=tone(p.base(),opacity*2+22);
                bottom=tone(mix(p.base(),tint,.12f),opacity*2+32);
            }
        }else{
            top=tone(tint,opacity*(art!=0?2:1));
            middle=tone(tint,art!=0?opacity/2:3);
            bottom=tone(tint,art!=0?opacity:opacity/3);
        }
        fill.setShader(new LinearGradient(0,0,w*.35f,h,new int[]{top,middle,bottom},new float[]{0,.62f,1},Shader.TileMode.CLAMP));
        edge.setShader(new LinearGradient(0,0,w*.42f,h,new int[]{0x99ffffff,0x14ffffff,0x09ffffff,tone(tint,86)},null,Shader.TileMode.CLAMP));
        edge.setStrokeWidth(Math.max(1,d*.72f));
        label.setColor(active?0xff172338:Color.WHITE);
        label.setTextSize(Math.min(14*d,height*.166f));
        x=height*.72f;
        if(title!=null && label.measureText(title.toString())>w-x-inset-height*.1f)label.setTextSize(label.getTextSize()*.89f);
        name=title==null?"":TextUtils.ellipsize(title,label,Math.max(1,w-x-inset-height*.10f),TextUtils.TruncateAt.END).toString();
        invalidateSelf();
    }
    void large(CentreProfile p,int w,int h,float d,boolean active,String text,float unit){
        float inset=unit*(.055f+p.get(GAP)*.006f);
        box.set(inset,inset,w-inset,h-inset);
        radius=Math.min(box.width()*.46f,unit*.345f);
        int opacity=p.get(OPACITY)+41;
        int tint=active?0xfff6faff:p.accent();
        fill.setShader(new LinearGradient(0,0,w,h,new int[]{tone(tint,active?255:opacity+1),
            tone(active?0xffe5edff:p.base(),active?255:opacity),tone(tint,active?255:opacity-5)},null,Shader.TileMode.CLAMP));
        badge=false;name="";sub="";
        label.setShadowLayer(0,0,0,0);
        label.setColor(active?0xff202b3d:Color.WHITE);
        label.setTextSize(Math.min(w>unit*1.5f?16*d:12*d,unit*.17f));
        int room=Math.max(1,(int)(w-2*inset-d*5));
        if(p.color() && text.equals("Mute"))text="Ring";
        if(w<unit*1.5f){
            float longest=0;
            for(String word:text.split(" "))longest=Math.max(longest,label.measureText(word));
            if(longest>room-1)label.setTextSize(label.getTextSize()*Math.max(.84f,(room-1)/longest));
        }
        caption=StaticLayout.Builder.obtain(text,0,text.length(),label,room)
            .setAlignment(Layout.Alignment.ALIGN_CENTER).setIncludePad(false)
            .setMaxLines(2).setEllipsize(TextUtils.TruncateAt.END).build();
        captionX=(w-room)*.5f;captionY=h*.5f+unit*.31f;
    }
    public void draw(Canvas canvas){
        canvas.drawRoundRect(box,radius,radius,fill);
        canvas.drawRoundRect(box,radius,radius,edge);
        if(caption!=null){
            int n=canvas.save();canvas.translate(captionX,captionY);caption.draw(canvas);canvas.restoreToCount(n);
        }
        if(badge)canvas.drawCircle(box.left+box.height()*.48f,box.centerY(),box.height()*.34f,dot);
        if(glint.getShader()!=null)canvas.drawRoundRect(box,radius,radius,glint);
        if(!name.isEmpty())canvas.drawText(name,x,box.centerY()-(label.ascent()+label.descent())*.5f-(sub.isEmpty()?0:label.getTextSize()*.56f),label);
        if(!sub.isEmpty())canvas.drawText(sub,x,box.centerY()+secondary.getTextSize()*.93f,secondary);
    }
    public void setAlpha(int a){if(alpha!=a){alpha=a;fill.setAlpha(a);edge.setAlpha(a);label.setAlpha(a);invalidateSelf();}}
    public void setColorFilter(ColorFilter f){fill.setColorFilter(f);}
    public int getOpacity(){return PixelFormat.TRANSLUCENT;}
}
