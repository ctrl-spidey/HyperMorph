package dev.spider.hypermorph;

import android.content.*;
import android.graphics.*;
import android.os.Bundle;
import java.util.*;
import java.text.SimpleDateFormat;

final class GlassDial {
    static final String[] CHOICES = LockWidgets.NAMES;
    static final String[] LAYOUTS={"Below clock","Left of clock","Right of clock"};
    final DialLayout.Widgets widgets=new DialLayout.Widgets();
    final RectF widgetBounds=new RectF();
    final int[] slots=new int[3];
    final DepthMask mask=new DepthMask();
    final RectF touchBounds=new RectF();
    final PhotoStyle photo=new PhotoStyle();
    final Studio.Resolver orientation=new Studio.Resolver();
    float positionX,positionY;
    private RuntimeShader lens;
    private Typeface imported;

    static final int[] DEFAULT={1,2,3};
    static void settings(SharedPreferences p,Bundle b){
        for(String key:new String[]{"face","font","tint","stroke"})b.putInt(key,p.getInt(key,0));
        ClockFinish.read(p,"",b);Studio.read(p,"",b);
        b.putInt("layout",p.getInt("layout",p.getInt("face",0)));
        for(String key:DialLayout.WIDGET_KEYS)b.putInt(key,p.getInt(key,DialLayout.widgetDefault(key)));
        b.putBoolean("hideMissing",p.getBoolean("hideMissing",true));
        b.putInt("offset",p.getInt("offset",0));
        b.putString("mask",p.getString("mask",""));
        b.putInt("maskWallpaper",p.getInt("maskWallpaper",-1));
        b.putInt("maskId",p.getInt("maskId",0));
        b.putInt("immersiveSize",p.getInt("immersiveSize",100));
        b.putBoolean("immersive",p.getBoolean("immersive",false));
        b.putInt("placement",p.getInt("placement",2));
        b.putBoolean("dial",p.getBoolean("dial",false));
        b.putBoolean("vertical",p.getBoolean("vertical",false));
        b.putBoolean("depth",p.getBoolean("depth",true));
        b.putInt("size",p.getInt("size",86));
        b.putInt("weight",p.getInt("weight",620));
        b.putInt("frost",p.getInt("frost",48));
        for(int i=0;i<3;i++)b.putInt("slot"+i,p.getInt("slot"+i,DEFAULT[i]));
    }
    // Gradients of the softened glyph mask give the bevel direction at each edge.
    private static final String GLASS="""
        uniform shader scene;
        uniform shader mask;
        uniform float frost;
        uniform float liquid;
        uniform float softness;
        uniform float radius;
        half4 main(float2 p){
          float2 d = float2(2.0,0.0);
          float2 n = float2(mask.eval(p+d).a-mask.eval(p-d).a,
                            mask.eval(p+d.yx).a-mask.eval(p-d.yx).a)*radius*0.55;
          float2 q = p - clamp(n,float2(-1.),float2(1.))*radius*(2.8+liquid*5.5);
          float2 s = float2(radius*0.55,0.);
          float3 col = (scene.eval(q).rgb*2.0+scene.eval(q+s).rgb+scene.eval(q-s).rgb+
                        scene.eval(q+s.yx).rgb+scene.eval(q-s.yx).rgb)/6.0;
          float shine=clamp(dot(n,float2(.43,.8)),-.25,.42);
          float light=clamp(frost*(1.-liquid*.56)+shine*(softness+liquid*1.45)+liquid*.4*pow(abs(shine)*2.,3.)+0.09*sin(p.y/radius*.16+p.x/radius*.055),.04,1.);
          return half4(mix(col,float3(.95,.99,1.),light),1.);
        }
        """;
    private final Paint ink=new Paint(3);
    private final Path digits=new Path(),ghost=new Path();
    private final RectF bounds=new RectF();
    private Shader glass,widgetScene;
    private final WidgetLens widgetLens=new WidgetLens();
    private final RectF widgetRect=new RectF();
    private long minute=-1;
    private int dateLayout;
    private boolean immersiveDate,sampleTime;
    private String time,dateText;
    boolean live;
    int musicColor;
    float sideSpace,expanded;
    void resetTime(){minute=-1;}
    private final ClockFinish finish=new ClockFinish();
    private String last="";
    private Bitmap cached;
    private boolean fallback;
    private void build(String time,float cx,float y,float width,float height,Bundle b,Shader scene,float dp){
        digits.reset();
        digits.setFillType(Path.FillType.WINDING);
        ink.reset();ink.setAntiAlias(true);ink.setTextSize(300);
        ink.setTypeface(b.getBoolean("immersive")?Typeface.SERIF:Typeface.create(Typeface.create("sans-serif",0),b.getInt("weight",620),false));
        int font=b.getInt("font"),face=b.getInt("layout",b.getInt("face"));
        if(b.getBoolean("immersive")){
            Typeface f=imported!=null?imported:Faces.font(font,face);
            if(imported==null && font>=8 && b.getInt("stroke")!=0){
                int baseW=Math.max(100,f.getWeight());
                int weight=Math.max(100,Math.min(950,baseW+b.getInt("stroke")));
                ink.setTypeface(Typeface.create(f,weight,false));
            }else if(imported!=null || font<8){
                int weight=Math.max(100,Math.min(950,f.getWeight()+b.getInt("stroke")));
                ink.setTypeface(Typeface.create(f,weight,false));
            }else{
                ink.setTypeface(f);
            }
        }
        ghost.reset();
        boolean stacked=b.getBoolean("immersive") && Faces.stacked(face);
        float split=cx,colonHalf=width*.04f;
        String[] lines=time.split(":");
        if((b.getBoolean("immersive")?!stacked:!b.getBoolean("vertical"))||lines.length!=2)lines=new String[]{time};
        float h=(height-(lines.length-1)*dp*9)/lines.length;
        boolean custom=b.getBoolean("immersive") && Faces.special(digits,ink,face,time,cx,y,width,height,b.getInt("stroke"));
        if(custom && face==Faces.CHRONO){
            float thickScale=Math.max(.65f,Math.min(1.38f,1+b.getInt("stroke")*.0013f));
            Faces.addSevenSegment(ghost,"88:88",cx,y,width,height,thickScale);
        }
        if(custom && (face==Faces.FLIP || face==Faces.RIBBON)){
            split=cx;colonHalf=width*(face==Faces.FLIP?.0225f:.04f);
        }
        if(!custom && b.getBoolean("immersive") && font==0 && !stacked)ImmersiveDigits.add(digits,time,cx,y,width,height);
        else if(!custom)for(int i=0;i<lines.length;i++){
            String t=lines[i];
            Path path=new Path();
            if(b.getBoolean("immersive") && font==0){
                ImmersiveDigits.add(path,t+":00",278,0,556,520);
                Path clip=new Path();clip.addRect(-4,-4,250,525,Path.Direction.CW);path.op(clip,Path.Op.INTERSECT);
            }else ink.getTextPath(t,0,t.length(),0,0,path);
            RectF src=new RectF();path.computeBounds(src,true);
            RectF nominal=src;
            if(b.getBoolean("immersive") && font!=0 && b.getInt("stroke")!=0){
                Paint base=new Paint(ink);
                base.setTypeface(imported!=null?imported:Faces.font(font,face));
                Path regular=new Path();
                base.getTextPath(t,0,t.length(),0,0,regular);
                nominal=new RectF();regular.computeBounds(nominal,true);
            }
            float w=Math.min(width,h*nominal.width()/Math.max(1,nominal.height())*1.05f);
            if(stacked && font==0)w=Math.min(width,h*.52f);
            float top=y+i*(h+9*dp);
            Matrix fit=new Matrix();
            fit.setRectToRect(src,new RectF(cx-w/2,top,cx+w/2,top+h),Matrix.ScaleToFit.FILL);
            if(stacked && font==0)digits.setFillType(Path.FillType.EVEN_ODD);
            if(b.getBoolean("immersive") && !stacked && t.length()==5){
                float colon=ink.measureText(t,2,3);
                split=cx-w/2+(ink.measureText(t,0,2)+colon*.5f-src.left)*w/src.width();
                colonHalf=colon*.5f*w/src.width();
            }
            digits.addPath(path,fit);
        }
        digits.computeBounds(bounds,true);
        if(b.getBoolean("immersive")){
            if(custom){
                // The dots and hands can change thickness without moving the handle.
                bounds.set(cx-width/2,y,cx+width/2,y+height);
            }else if(font==0){
                // Bezier control points extend past the caps of 2, 3, 5, 6 and 9.
                // Fit to the type grid, never to those off-curve control points.
                if(!stacked)bounds.set(cx-width/2,y,cx+width/2,y+height);
                if(b.getInt("stroke")!=0)adjustTallWeight(b.getInt("stroke"),Math.min(h,width/1.075f));
            }
        }
        float frost=b.getInt("frost",48)/100f;
        if(b.getBoolean("immersive"))frost=.58f+.34f*frost;
        glass=null;
        int tint=b.getBoolean("immersive")?b.getInt("tint"):0;
        int effect=ClockFinish.mode(b);
        if(tint>0 && effect!=ClockFinish.GLASS){
            int color=Faces.COLORS[tint];
            glass=new LinearGradient(0,y,0,y+height,color,(color & 0xffffff)|0xc9000000,Shader.TileMode.CLAMP);
        }
        if(effect==ClockFinish.GLASS && scene!=null && !fallback)try{
            float r=Math.max(4,h*(b.getBoolean("immersive")?.014f:.055f));
            int x=(int)bounds.left-40,top=(int)bounds.top-40;
            int div=r>=10?3:2;
            int mw=Math.max(8,(int)bounds.width()/div+42);
            int mh=Math.max(8,(int)bounds.height()/div+42);
            Bitmap m=Bitmap.createBitmap(mw,mh,Bitmap.Config.ALPHA_8);
            Canvas c=new Canvas(m);c.scale(1f/div,1f/div);c.translate(-x,-top);
            ink.setMaskFilter(new BlurMaskFilter(r,BlurMaskFilter.Blur.NORMAL));
            c.drawPath(digits,ink);ink.setMaskFilter(null);
            BitmapShader mask=new BitmapShader(m,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP);
            mask.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
            Matrix mat=new Matrix();mat.setScale(div,div);mat.postTranslate(x,top);mask.setLocalMatrix(mat);
            if(lens==null)lens=new RuntimeShader(GLASS);
            RuntimeShader shader=lens;
            shader.setFloatUniform("liquid",b.getBoolean("immersive")?b.getInt("liquid")*.01f:0f);
            shader.setInputShader("scene",scene);shader.setInputShader("mask",mask);
            shader.setFloatUniform("frost",frost);shader.setFloatUniform("radius",r);
            shader.setFloatUniform("softness",b.getBoolean("immersive")?.22f:1f);
            glass=shader;
        }catch(Throwable error){fallback=true;android.util.Log.w("HyperMorph","Glass fallback",error);}
        // Translucency lets the real moving frame show through the digits.
        if(live && effect==ClockFinish.GLASS){
            int centre=Math.round(190-1.1f*b.getInt("liquid",0));
            glass=new LinearGradient(bounds.left,y,bounds.right,y+height,
                new int[]{0xedffffff,Color.argb(centre,208,234,255),0xbadcedff,0xf5ffffff},
                new float[]{0,.42f,.73f,1},Shader.TileMode.CLAMP);
        }
        if(glass==null)glass=new LinearGradient(0,y,0,y+height,
            new int[]{0xeeffffff,Color.argb((int)(frost*225),205,235,255),0xcce8fcff},null,Shader.TileMode.CLAMP);
        finish.prepare(b,digits,bounds,stacked,stacked?y+height/2:split,colonHalf,glass,scene,dp);
    }
    // Outset or inset the drawn glyphs, including their counters. Keep the
    // layout box from the original path so changing weight cannot resize it.
    private void adjustTallWeight(int stroke,float height){
        Paint edge=new Paint(Paint.ANTI_ALIAS_FLAG);
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeJoin(Paint.Join.ROUND);
        edge.setStrokeWidth(height*(stroke<0?-stroke*.009f/300:stroke*.019f/450));
        Path border=new Path(),result=new Path();
        if(!edge.getFillPath(digits,border) ||
           !result.op(digits,border,stroke<0?Path.Op.DIFFERENCE:Path.Op.UNION))return;
        RectF src=new RectF();result.computeBounds(src,true);
        if(src.isEmpty())return;
        Matrix fit=new Matrix();fit.setRectToRect(src,bounds,Matrix.ScaleToFit.FILL);
        result.transform(fit,digits);
    }
    private void type(Canvas c,String t,float x,float y,float size,float width){
        ink.setTextSize(size);ink.setTextAlign(Paint.Align.CENTER);
        ink.setTextScaleX(Math.min(1,width/Math.max(1,ink.measureText(t))));
        c.drawText(t,x,y-(ink.ascent()+ink.descent())*.5f,ink);
        ink.setTextScaleX(1);
    }
    void draw(Canvas c,Context ctx,int w,int h,Bundle b,Bitmap wallpaper,float compact,float limit,String[] data,boolean preview){
        touchBounds.setEmpty();widgetBounds.setEmpty();
        if(w<=0 || h<=0)return;
        if(b.getBoolean("immersive"))b=orientation.get(b,w,h);
        float dp=ctx.getResources().getDisplayMetrics().density;
        if(preview)dp=Math.min(w/450f,h/355f);
        float cx=w*.5f;
        boolean tall=h>w || preview,vertical=b.getBoolean("vertical");
        float top=preview?18*dp:Math.max(82*dp,h*(tall?.103f:.105f));
        float height=Math.min(h*(vertical?(tall?.38f:.32f):(tall?.212f:.205f)),
            Math.min(w*(vertical?.85f:.32f),dp*(vertical?480:245)))*b.getInt("size",86)/100f;
        if(preview)height=(vertical?213:145)*dp*b.getInt("size",86)/100f;
        int count=0;
        for(int i=0;i<3;i++)if(b.getInt("slot"+i)>0)count++;
        int side=count==0?0:b.getInt("placement");
        float step=Math.min(w*.30f,132*dp);
        float gap=18*dp;
        float width=Math.min(w*.89f,dp*760);
        if(side!=0){
            width=Math.min(width,w*.94f-step-gap);
            cx+=(side==1?1:-1)*(step+gap)/2;
        }
        boolean immersive=b.getBoolean("immersive");
        boolean wide=immersive && w>h;
        if(immersive){
            dp=Math.min(h/800f,w/440f);
            top=h*(wide?.105f:.135f);
            height=Math.min(h*(wide?.505f:.39f),w*.84f)*b.getInt("immersiveSize",100)/100f;
            width=Math.min(w*(wide?.54f:.86f),height*1.075f);
            cx=w*.5f;
            float factor=b.getInt("immersiveSize",100)/100f;
            switch(b.getInt("layout",b.getInt("face"))){
                case Faces.SPIRE,Faces.MARGIN -> {
                    height=DialLayout.scaled(DialLayout.stackHeight(w,h),h*.74f,factor);
                    width=Math.min(height*.56f,w*(wide?.34f:.53f));
                    if(b.getInt("layout")==Faces.MARGIN)cx=w*.075f+(b.getInt("font")==0?height*.13f:width*.5f);
                }
                case 4,8,Faces.ROMAN -> {height=DialLayout.scaled(Math.min(h*(wide?.45f:.32f),w*.72f),w*.85f,factor);width=height;top=h*.13f;}
                case 5 -> {height=DialLayout.scaled(Math.min(h*.21f,w*.255f),w*(wide?.59f:.86f)/3.4f,factor);width=height*3.4f;top=h*.18f;}
                case 6 -> {height=Math.min(h*.16f,w*.23f)*factor;width=w*(wide?.55f:.86f);cx=w*(wide?.32f:.5f);top=h*.16f;}
                case 7 -> {height=Math.min(h*.185f,w*.24f)*factor;width=w*(wide?.45f:.8f);top=h*.155f;}
                case 1 -> {height=Math.min(h*.211f,w*.25f)*factor;width=w*(wide?.56f:.84f);top=h*.15f;}
                case 2 -> {height=Math.min(h*.51f,w*.74f)*factor;width=w*(wide?.39f:.80f);cx=w*(wide?.235f:.5f);}
                case 3 -> {height=Math.min(h*.32f,w*.32f)*factor;width=w*(wide?.58f:.84f);cx=w*(wide?.425f:.5f);top=h*.18f;}
                case Faces.FLIP -> {
                    width=DialLayout.scaled(Math.min(w*(wide?.48f:.84f),h*(wide?.56f:.40f)*2.1f),w*(wide?.68f:.92f),factor);
                    height=width*.46f;
                    top=h*(wide?.20f:.17f);
                }
                case Faces.DUO -> {
                    height=DialLayout.scaled(Math.min(h*(wide?.50f:.42f),w*.68f),h*.72f,factor);
                    width=Math.min(w*(wide?.42f:.68f),height*.72f);
                    cx=w*(wide?.30f:.5f);
                    top=h*(wide?.12f:.14f);
                }
                case Faces.RIBBON -> {
                    width=DialLayout.scaled(Math.min(w*(wide?.50f:.84f),h*(wide?.42f:.34f)*2.45f),w*(wide?.70f:.92f),factor);
                    height=width*.39f;
                    top=h*(wide?.18f:.16f);
                }
                case Faces.PROSE -> {
                    height=DialLayout.scaled(Math.min(h*(wide?.42f:.32f),w*.72f),h*.64f,factor);
                    width=Math.min(w*(wide?.54f:.86f),height*1.75f);
                    cx=w*(wide?.36f:.5f);
                    top=h*(wide?.16f:.15f);
                }
                case Faces.CHRONO -> {
                    width=DialLayout.scaled(Math.min(w*(wide?.52f:.86f),h*(wide?.30f:.24f)*3.1f),w*(wide?.74f:.92f),factor);
                    height=width*.31f;
                    top=h*(wide?.19f:.175f);
                }
            }
            if(b.getBoolean("sample")){
                int kind=b.getInt("layout");
                cx=w*(kind==Faces.MARGIN?.24f:.5f);
                boolean round=Faces.roundDial(kind);
                height=Math.min(h*(round?.84f:Faces.stacked(kind)||kind==0?.74f:kind==Faces.FLIP||kind==Faces.PROSE?.56f:.36f),w*.78f);
                width=Math.min(w*.78f,kind==0?height*1.075f:Faces.stacked(kind)?height*.66f:kind==Faces.FLIP?height*2.15f:kind==Faces.RIBBON?height*2.4f:kind==Faces.CHRONO?height*3.0f:kind==Faces.PROSE?height*1.55f:w*.78f);
                if(kind==Faces.FLIP && width/2.15f<height)height=width/2.15f;
                if(kind==Faces.RIBBON && width/2.4f<height)height=width/2.4f;
                if(kind==Faces.CHRONO && width/3.0f<height)height=width/3.0f;
                top=(h-height)/2-(kind==Faces.FLIP||kind==Faces.RIBBON||kind==Faces.CHRONO?10:26)*dp;
                if(kind==7)top-=35*dp;
            }else{
                if(b.getInt("clockX",-1)>=0){
                    float edge=width*.5f+Math.min(w*.03f,18*dp);
                    cx=Math.max(edge,Math.min(w-edge,b.getInt("clockX")*.001f*w));
                }
                if(b.getInt("clockY",-1)>=0)top=b.getInt("clockY")*.001f*h;
                else if(wide)top+=b.getInt("offset")*.001f*h;
                float extra=Faces.extraBottomDp(b.getInt("layout"))+(b.getString("signature","").isEmpty()?0:30);
                top=Math.max(h*.077f,Math.min(h*.935f-height-(35+extra)*dp,top));
                positionX=cx;positionY=top;
            }
            side=wide?2:0;
            step=wide?Math.min(w*.15f,155*dp):w*.30f;
            vertical=false;
        }
        int layout=b.getInt("layout",b.getInt("face"));
        long now=System.currentTimeMillis()/60000;
        if(now!=minute || immersiveDate!=immersive || layout!=dateLayout || sampleTime!=b.getBoolean("sample")){
            minute=now;dateLayout=layout;immersiveDate=immersive;sampleTime=b.getBoolean("sample");
            Date date=new Date();
            time=sampleTime?"05:36":new SimpleDateFormat(android.text.format.DateFormat.is24HourFormat(ctx)?"HH:mm":"hh:mm",Locale.US).format(date);
            String pattern=!immersive?"EEEE, d MMMM":layout==3?"EEEE   /   d MMMM":layout==7?"MMMM   /   yyyy":layout==6?"EEEE, d MMMM":"MMM d  EEE";
            dateText=new SimpleDateFormat(pattern,Locale.getDefault()).format(date);
            if(immersive && (layout==3 || layout==7))dateText=dateText.toUpperCase(Locale.getDefault());
        }
        float y=top+35*dp;
        Bitmap alpha=immersive && !live?mask.get(b,wallpaper):null;
        if(immersive && b.getInt("adaptive")==1){
            photo.inspect(wallpaper,alpha,w,h);
            b.putInt("autoColor",photo.color(Math.min(2,(int)(cx*3/w))));
        }
        int music=b.getInt("musicTint")==1?musicColor:0;
        String key=live+"/"+music+"/"+c.isHardwareAccelerated()+"/"+cx+"/"+b.getInt("customFont")+"/"+b.getInt("fontRevision")+"/"+b.getInt("liquid")+"/"+b.getInt("adaptive")+"/"+b.getInt("autoColor")+"/"+b.getInt("stroke")+"/"+top+"/"+b.getInt("layout",b.getInt("face"))+"/"+b.getInt("font")+"/"+b.getInt("tint")+"/"+immersive+"/"+side+"/"+time+"/"+w+"/"+h+"/"+height+"/"+b.getInt("weight")+"/"+b.getInt("frost")+"/"+vertical;
        if(!key.equals(last)||cached!=wallpaper||finish.changed(b)){

            Shader scene=null;
            if(!live && wallpaper!=null && c.isHardwareAccelerated()){
                BitmapShader s=new BitmapShader(wallpaper,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP);
                RectF crop=DepthMask.crop(wallpaper,w,h);
                Matrix m=new Matrix();
                m.setRectToRect(new RectF(0,0,wallpaper.getWidth(),wallpaper.getHeight()),crop,Matrix.ScaleToFit.FILL);
                s.setLocalMatrix(m);scene=s;
            }else if(preview && c.isHardwareAccelerated())scene=new LinearGradient(0,0,w,h,new int[]{0xff092440,0xff277f96,0xff162347},null,Shader.TileMode.CLAMP);
            b.putInt("musicAccent",music);
            imported=immersive && b.getInt("customFont")==1?ClockFont.get(ctx,b.getInt("fontRevision")):null;
            widgetScene=scene;
            build(time,cx,y,width,height,b,scene,dp);last=key;cached=wallpaper;
        }
        int save=c.save();
        float rowHeight=count==0?0:(count*66-8)*dp;
        float block=side==0?height+120*dp:Math.max(height+35*dp,rowHeight);
        if(immersive && !b.getString("signature","").isEmpty())block+=32*dp;
        if(immersive)block+=Faces.extraBottomDp(b.getInt("layout"))*dp;
        float ratio=b.getBoolean("sample")?1:DialLayout.scale(block,limit-top,compact);
        int visibleSlots=immersive && !b.getBoolean("sample") ? selectWidgets(b,data) : 0;
        if(visibleSlots>0 && !wide && limit<h && b.getInt("rowY",-1)<0){
            // Portrait widgets keep their physical size while digits shrink.
            // Measure the lowest allowed row, then leave it clear of the actual glyphs.
            widgets.place(w,h,limit,0,visibleSlots,b.getInt("rowSize",80),-1,1000);
            float extra=Faces.extraBottomDp(layout)+(b.getString("signature","").isEmpty()?0:32);
            ratio=Math.min(ratio,widgets.clockScale(top,bounds.bottom,extra*dp,12*dp));
        }
        float dock=wide && sideSpace>0?LivingMotion.clamp(expanded*1.6f):0;
        float shift=0;
        if(dock>0){
            // Move before the player reaches full height. Preserve the editor coordinates.
            float extent=Math.max(bounds.width(),layout==7?width:0);
            float fit=Math.min(ratio,Math.max(0,(sideSpace-52*dp)/Math.max(1,extent)));
            ratio+=(fit-ratio)*dock;
            float target=b.getInt("columnX",-1)>=0 && b.getInt("columnX")<500?w-sideSpace*.5f:sideSpace*.5f;
            shift=(target-cx)*dock;
        }
        if(ratio<.18f){c.restoreToCount(save);return;}
        int layer=0;
        if(alpha!=null && b.getInt("cutAmount",100)==0)alpha=null;
        float pivot=immersive?cx:w*.5f;
        if(alpha!=null){
            float left=shift+pivot+(bounds.left-pivot)*ratio;
            float right=shift+pivot+(bounds.right-pivot)*ratio;
            if(b.getInt("layout")==Faces.MARGIN)right=Math.max(right,w*.96f);
            layer=c.saveLayer(left-12*dp,top-12*dp,right+12*dp,top+block*ratio+12*dp,null);
            c.save();
        }
        c.translate(shift,0);
        c.scale(ratio,ratio,pivot,top);
        float offset=side==0 || immersive?0:(block-height-35*dp)/2;
        c.translate(0,offset);
        touchBounds.set(shift+pivot+(bounds.left-pivot)*ratio,top+(bounds.top-top+offset)*ratio,
                        shift+pivot+(bounds.right-pivot)*ratio,top+(bounds.bottom-top+offset)*ratio);
        ink.reset();ink.setAntiAlias(true);ink.setTypeface(Typeface.create("sans-serif-medium",0));
        ink.setColor(Color.WHITE);ink.setShadowLayer(5*dp,0,dp,0xaf000000);
        String label=dateText;
        if(immersive && Faces.roundDial(layout)){
            boolean dark=b.getInt("tint")==5 || b.getInt("tint")==17;
            float r=height*.528f,mid=y+height*.5f;
            ink.clearShadowLayer();
            ink.setShader(new LinearGradient(cx-r,mid-r,cx+r,mid+r,dark?0xddffffff:layout==Faces.ROMAN?0xb810131d:0xae121622,dark?0xbaf4f5fa:layout==Faces.ROMAN?0x94070910:0x8c090b14,Shader.TileMode.CLAMP));
            ink.setColor(Color.WHITE);c.drawCircle(cx,mid,r,ink);
            ink.setShader(null);ink.setStyle(Paint.Style.STROKE);ink.setStrokeWidth((layout==Faces.ROMAN?1.8f:1.2f)*dp);
            ink.setColor(layout==Faces.ROMAN?0x88ead7b7:0x65ffffff);c.drawCircle(cx,mid,r,ink);
            if(layout==Faces.ROMAN && !b.getBoolean("sample")){
                ink.setStyle(Paint.Style.FILL);
                String dayChip=new SimpleDateFormat("EEE d",Locale.getDefault()).format(new Date()).toUpperCase(Locale.getDefault());
                float cw=r*.52f,ch=r*.18f,cyChip=mid+r*.42f;
                ink.setColor(dark?0x22000000:0x42ffffff);
                c.drawRoundRect(cx-cw*.5f,cyChip-ch*.5f,cx+cw*.5f,cyChip+ch*.5f,ch*.5f,ch*.5f,ink);
                ink.setColor(dark?0xff1d202b:0xf2fff6e5);
                type(c,dayChip,cx,cyChip,r*.11f,cw*.86f);
            }
            ink.setStyle(Paint.Style.FILL);ink.setColor(Color.WHITE);ink.setShadowLayer(dp*4,0,dp,0xaa000000);
        }
        if(immersive && layout==Faces.FLIP){
            // Smoked HyperOS split-flap cards with central hinge line.
            float cGap=width*.045f,cardW=(width-cGap)*.5f,rad=Math.min(cardW,height)*.18f;
            boolean lightCard=b.getInt("tint")==5 || b.getInt("tint")==17;
            ink.clearShadowLayer();
            for(int i=0;i<2;i++){
                float left=cx-width*.5f+(i==0?0:cardW+cGap);
                RectF card=new RectF(left,y,left+cardW,y+height);
                ink.setShader(new LinearGradient(left,y,left,y+height,
                    lightCard?0xddffffff:0xbd1d212b,lightCard?0xbdeaeef6:0xd40c0f15,Shader.TileMode.CLAMP));
                ink.setColor(Color.WHITE);c.drawRoundRect(card,rad,rad,ink);
                ink.setShader(null);
                ink.setStyle(Paint.Style.STROKE);ink.setStrokeWidth(Math.max(1f,1.2f*dp));
                ink.setColor(lightCard?0x44000000:0x52ffffff);
                c.drawRoundRect(card,rad,rad,ink);
                ink.setStyle(Paint.Style.FILL);
                // Crisp middle split-flap hinge line.
                float midY=y+height*.5f;
                ink.setColor(lightCard?0x26000000:0x6e000000);
                c.drawRect(left+rad*.18f,midY-dp*.9f,left+cardW-rad*.18f,midY+dp*.9f,ink);
                ink.setColor(0x24ffffff);
                c.drawRect(left+rad*.18f,midY+dp*.9f,left+cardW-rad*.18f,midY+dp*1.7f,ink);
            }
            ink.setColor(Color.WHITE);ink.setShadowLayer(dp*3,0,dp,0x77000000);
        }
        if(immersive && layout==Faces.CHRONO && !ghost.isEmpty()){
            ink.clearShadowLayer();
            ink.setStyle(Paint.Style.FILL);
            ink.setShader(null);
            ink.setColor(b.getInt("tint")==5 || b.getInt("tint")==17?0x1f000000:0x1effffff);
            c.drawPath(ghost,ink);
        }
        if(immersive && (b.getInt("adaptive")==1?Color.luminance(b.getInt("autoColor",Color.WHITE))<.3:(b.getInt("tint")==5 || b.getInt("tint")==17))){
            ink.clearShadowLayer();ink.setColor(0xff232536);
        }
        if(immersive && data[4]!=null && !"—".equals(data[4]) && !data[4].isEmpty())label+="   "+data[4];
        if(b.getBoolean("sample") && layout==Faces.MARGIN){
            ink.setColor(0xbaffffff);
            c.drawRoundRect(w*.47f,y,w*.86f,y+h*.055f,3,3,ink);
        }
        if(!b.getBoolean("sample")){
            if(immersive && layout==Faces.MARGIN && dock==0 && b.getInt("clockX",-1)<0)type(c,label,w*(wide?.59f:.765f),y+12*dp,20*dp,w*(wide?.29f:.36f));
            else type(c,label,cx,top+(immersive && Faces.roundDial(layout)?1f:8f)*dp,side!=0 && vertical?15*dp:20*dp,Math.max(140*dp,side==0?width:bounds.width()+gap));
        }
        if(finish.active)finish.draw(c,ink);
        else{
        if(immersive)ink.setShadowLayer(3*dp,0,dp,0x88000000);
        ink.setColor(0x4600192c);c.drawPath(digits,ink);ink.clearShadowLayer();
        ink.setColor(Color.WHITE);ink.setShader(glass);c.drawPath(digits,ink);
        ink.setStyle(Paint.Style.STROKE);ink.setStrokeWidth((immersive?.65f:1.25f)*dp);
        ink.setShader(new LinearGradient(bounds.left,bounds.top,bounds.right,bounds.bottom,
            new int[]{0xffffffff,0x58ffffff,0xeaffffff,0x55ffffff,0xffffffff},null,Shader.TileMode.CLAMP));
        if(!immersive||b.getInt("tint")==0)c.drawPath(digits,ink);
        ink.setShader(null);ink.setStyle(Paint.Style.FILL);
        }
        if(immersive && layout==Faces.FLIP){
            // Mechanical split-flap seam drawn across the front of the numerals.
            float fGap=width*.045f,cardW=(width-fGap)*.5f,midY=y+height*.5f;
            float seam=Math.max(1f,dp*1.25f);
            ink.clearShadowLayer();
            for(int i=0;i<2;i++){
                float left=cx-width*.5f+(i==0?0:cardW+fGap);
                ink.setColor(0xba000000);
                c.drawRect(left+dp*1.5f,midY-seam*.65f,left+cardW-dp*1.5f,midY+seam*.45f,ink);
                ink.setColor(0x28ffffff);
                c.drawRect(left+dp*1.5f,midY+seam*.45f,left+cardW-dp*1.5f,midY+seam*1.15f,ink);
            }
        }
        if(immersive && layout==7){
            Calendar cal=Calendar.getInstance();
            int weekday=cal.get(Calendar.DAY_OF_WEEK);
            cal.add(Calendar.DAY_OF_MONTH,1-weekday);
            float stepDay=Math.min(width/7,49*dp),base=bounds.bottom+41*dp;
            boolean lightChip=b.getInt("tint")==5 || b.getInt("tint")==17;
            ink.setColor(lightChip?0xbaffffff:0x69000000);
            c.drawRoundRect(cx-stepDay*3.52f,base-18*dp,cx+stepDay*3.52f,base+50*dp,20*dp,20*dp,ink);
            for(int i=0;i<7;i++){
                float x=cx+(i-3)*stepDay;
                int fg=lightChip?0xff20212a:0xffffffff;
                ink.setColor(fg);
                type(c,new SimpleDateFormat("EE",Locale.getDefault()).format(cal.getTime()),x,base,12*dp,stepDay*.9f);
                if(i==weekday-1){c.drawCircle(x,base+28*dp,16*dp,ink);ink.setColor(fg==0xffffffff?0xff222222:0xffffffff);}
                type(c,""+cal.get(Calendar.DAY_OF_MONTH),x,base+28*dp,16*dp,stepDay*.85f);
                cal.add(Calendar.DAY_OF_MONTH,1);
            }
        }
        if(alpha!=null){
            c.restore();
            mask.cut(c,alpha,wallpaper,w,h,b.getInt("cutAmount",100));
            c.restoreToCount(layer);
        }
        c.restoreToCount(save);
        if(immersive){
            float widgetAnchor=touchBounds.bottom+Faces.extraBottomDp(layout)*dp;
            if(!b.getBoolean("sample")){
                String text=b.getString("signature","");
                if(!text.isEmpty()){
                    float span=Math.min(w*.62f,Math.max(180*dp,touchBounds.width()));
                    float x=Math.max(span/2,Math.min(w-span/2,touchBounds.centerX()));
                    ink.reset();ink.setAntiAlias(true);ink.setColor(Color.WHITE);ink.setShadowLayer(4*dp,0,dp,0xab000000);
                    type(c,text,x,widgetAnchor+22*dp,17*dp,span);
                    widgetAnchor+=32*dp;
                }
                drawWidgets(c,b,data,w,h,limit,widgetAnchor,visibleSlots);
            }
            return;
        }
        save=c.save();
        float widgetRatio=Math.max(ratio,Math.min(.94f,(limit-top-(height+35*dp)*ratio)/(85*dp)));
        float mid=top+(height+35*dp)*ratio/widgetRatio+55*dp,x=cx-(count-1)*step/2;
        if(side==0)c.scale(widgetRatio,widgetRatio,cx,top);
        else{
            c.scale(ratio,ratio,pivot,top);
            x=cx+(side==1?-1:1)*(bounds.width()/2+gap+step/2);
            mid=top+block/2-(count-1)*33*dp;
        }
        for(int i=0;i<3;i++){
            int slot=b.getInt("slot"+i);
            if(slot<=0||slot>=data.length)continue;
            RectF chip=new RectF(x-step*.46f,mid-29*dp,x+step*.46f,mid+29*dp);
            ink.setColor(0xa00d1c2d);c.drawRoundRect(chip,30*dp,30*dp,ink);
            ink.setColor(0x66ffffff);ink.setStyle(Paint.Style.STROKE);ink.setStrokeWidth(.85f*dp);
            c.drawRoundRect(chip,30*dp,30*dp,ink);ink.setStyle(Paint.Style.FILL);
            ink.setColor(Color.WHITE);
            if(slot==1){
                float pct=LockWidgets.parsePercent(data[1]);
                ink.setStyle(Paint.Style.STROKE);ink.setStrokeWidth(3*dp);ink.setStrokeCap(Paint.Cap.ROUND);
                ink.setColor(0x50ffffff);c.drawCircle(x,mid,22*dp,ink);
                ink.setColor(0xffacffdb);c.drawArc(x-22*dp,mid-22*dp,x+22*dp,mid+22*dp,-90,pct*3.6f,false,ink);
                ink.setStyle(Paint.Style.FILL);ink.setColor(Color.WHITE);type(c,data[1]+"%",x,mid,14*dp,36*dp);
            }else if(LockWidgets.isBarSlot(slot)){
                float pct=LockWidgets.parsePercent(data[slot]);
                ink.setStyle(Paint.Style.STROKE);ink.setStrokeWidth(3*dp);ink.setStrokeCap(Paint.Cap.ROUND);
                ink.setColor(0x50ffffff);c.drawCircle(x,mid,22*dp,ink);
                ink.setColor(slot==15?0xff9fc7ff:0xffacffdb);
                c.drawArc(x-22*dp,mid-22*dp,x+22*dp,mid+22*dp,-90,pct*3.6f,false,ink);
                ink.setStyle(Paint.Style.FILL);ink.setColor(Color.WHITE);type(c,data[slot],x,mid,12*dp,38*dp);
            }else{
                ink.setColor(0xeaffffff);type(c,CHOICES[slot].toUpperCase(Locale.getDefault()),x,mid-10*dp,10*dp,step*.76f);
                ink.setColor(Color.WHITE);type(c,data[slot],x,mid+9*dp,17*dp,step*.78f);
            }
            if(side==0)x+=step;else mid+=66*dp;
        }
        c.restoreToCount(save);
    }

    private int selectWidgets(Bundle b,String[] data){
        int count=0;
        for(int i=0;i<3;i++){
            int slot=b.getInt("slot"+i);
            if(slot<=0 || slot>=data.length)continue;
            if(b.getBoolean("hideMissing",true) &&
               (data[slot]==null || data[slot].isEmpty() || "—".equals(data[slot])))continue;
            slots[count++]=i;
        }
        return count;
    }
    private void drawWidgets(Canvas c,Bundle b,String[] data,int w,int h,float limit,float bottom,int count){
        if(count==0)return;
        boolean wide=w>h;
        String key=wide?"column":"row";
        widgets.place(w,h,limit,bottom,count,b.getInt(key+"Size",wide?100:80),
            b.getInt(key+"X",-1),b.getInt(key+"Y",-1));
        if(wide && sideSpace>0 && expanded>0){
            float side=b.getInt("columnX",-1)>=0 && b.getInt("columnX")<500?sideSpace*.5f:w-sideSpace*.5f;
            widgets.left+=(side-widgets.width*.5f-widgets.left)*LivingMotion.clamp(expanded*1.6f);
        }
        float u=widgets.unit;
        if(u<.15f)return;
        float width=(wide?142:114)*u,height=(wide?58:48)*u;
        widgetBounds.set(widgets.left,widgets.top,widgets.left+widgets.width,widgets.top+widgets.height);
        ink.reset();ink.setAntiAlias(true);ink.setTypeface(Typeface.create("sans-serif-medium",0));
        for(int i=0;i<count;i++){
            int slot=b.getInt("slot"+slots[i]);
            float left=widgets.left+(wide?0:i*widgets.step),top=widgets.top+(wide?i*widgets.step:0);
            float x=left+width/2,y=top+height/2,rad=(wide?19:16)*u;
            RectF chip=widgetRect;chip.set(left,top,left+width,top+height);
            Shader material=null;
            if(b.getInt("widgetGlass",1)==1){
                rad=height*(.10f+.004f*b.getInt("widgetRadius",58));
                material=widgetLens.get(i,widgetScene,chip,rad,b.getInt("widgetTint",46));
            }
            if(live && b.getInt("widgetGlass",1)!=0){
                int density=68+b.getInt("widgetTint",46);
                material=new LinearGradient(left,top,left,chip.bottom,Color.argb(Math.min(220,density+16),110,122,138),
                    Color.argb(Math.min(235,density+48),20,25,36),Shader.TileMode.CLAMP);
            }
            ink.setColor(Color.WHITE);
            ink.setShader(material!=null?material:new LinearGradient(left,top,left,chip.bottom,0x7048464d,0x93242630,Shader.TileMode.CLAMP));
            c.drawRoundRect(chip,rad,rad,ink);ink.setShader(null);
            // Top-lit glass border rim matching HyperOS 3 lock screen capsules.
            ink.setShader(new LinearGradient(left,top,left,chip.bottom,0x99ffffff,0x2effffff,Shader.TileMode.CLAMP));
            ink.setStyle(Paint.Style.STROKE);ink.setStrokeWidth(.95f*u);
            c.drawRoundRect(chip,rad,rad,ink);ink.setShader(null);ink.setStyle(Paint.Style.FILL);
            ink.setColor(Color.WHITE);
            if(LockWidgets.isBarSlot(slot)){
                float pct=LockWidgets.parsePercent(data[slot]);
                String mainTxt=slot==1?data[1]+"%":CHOICES[slot]+"  "+data[slot];
                type(c,mainTxt,x,y-6*u,(wide?(slot==1?22:13):(slot==1?19:11.5f))*u,width*.86f);
                float track=width*.76f;
                ink.setColor(0x46ffffff);
                c.drawRoundRect(x-track/2,y+9*u,x+track/2,y+14*u,3*u,3*u,ink);
                ink.setColor(Color.WHITE);
                c.drawRoundRect(x-track/2,y+9*u,x-track/2+track*pct/100f,y+14*u,3*u,3*u,ink);
            }else{
                ink.setColor(0xcdffffff);
                type(c,CHOICES[slot],x,y-10*u,11*u,width*.86f);
                ink.setColor(Color.WHITE);type(c,data[slot],x,y+8*u,(wide?17:16)*u,width*.86f);
            }
        }
    }
}
