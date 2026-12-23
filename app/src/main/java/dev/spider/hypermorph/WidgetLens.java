package dev.spider.hypermorph;

import android.graphics.*;

/** Rounded glass with a narrow refracting edge. The shader runs only inside the widget. */
final class WidgetLens {
    private static final String SOURCE="""
        uniform shader scene;
        uniform float4 box;
        uniform float radius;
        uniform float tint;
        half4 main(float2 p){
            float2 v=p-box.xy;
            float2 q=abs(v)-box.zw+radius;
            float2 edge=max(q,0.);
            float d=radius-length(edge)-min(max(q.x,q.y),0.);
            float2 normal=sign(v)*edge/max(length(edge),.01);
            float rim=1.-smoothstep(0.,box.w*.39,d);
            float2 pos=p-v*.055-normal*box.w*rim*.33;
            float2 s=float2(box.w*.064,0.);
            half3 c=(scene.eval(pos).rgb*2.+scene.eval(pos+s).rgb+scene.eval(pos-s).rgb+
                scene.eval(pos+s.yx).rgb+scene.eval(pos-s.yx).rgb)/6.;
            float spec=clamp(dot(normal,float2(-.45,-.82)),0.,1.);
            float y=v.y/box.w;
            float l=dot(c,float3(.2126,.7152,.0722));
            half3 glass=mix(c,half3(.045,.055,.083),max(tint,smoothstep(.24,.95,l)*.67));
            glass+=.062-.049*y+rim*(.026+spec*.20);
            return half4(clamp(glass,0.,1.),1.);
        }
        """;
    private final RuntimeShader[] lenses=new RuntimeShader[3];
    private final Shader[] source=new Shader[3];
    private final RectF[] boxes={new RectF(),new RectF(),new RectF()};
    private final float[] corners=new float[3];
    private final int[] tints=new int[3];
    private boolean failed;
    Shader get(int slot,Shader scene,RectF area,float radius,int tint){
        if(scene==null || failed)return null;
        try{
            RuntimeShader fx=lenses[slot];
            if(fx==null)lenses[slot]=fx=new RuntimeShader(SOURCE);
            if(scene!=source[slot] || !area.equals(boxes[slot]) || radius!=corners[slot] || tints[slot]!=tint){
                if(scene!=source[slot])fx.setInputShader("scene",scene);
                fx.setFloatUniform("box",area.centerX(),area.centerY(),area.width()/2,area.height()/2);
                fx.setFloatUniform("radius",radius);fx.setFloatUniform("tint",.13f+.0075f*tint);
                boxes[slot].set(area);source[slot]=scene;corners[slot]=radius;tints[slot]=tint;
            }
            return fx;
        }catch(Throwable error){
            failed=true;android.util.Log.w("HyperMorph","Widget glass unavailable",error);return null;
        }
    }
}
