package dev.spider.hypermorph;

import android.graphics.*;
import android.os.Bundle;

/** Small fixed sample grid in the same crop as the foreground mask. */
final class PhotoStyle {
    // Indices 0..4 preserved verbatim; 5..9 add editorial HyperOS wallpaper grades.
    static final String[] NAMES = {
        "Original", "Blur", "Lens", "Reeded", "Ribbed",
        "Vignette", "Mono", "Warm Film", "Cool Dusk", "Horizon"
    };
    static final String[] IDEAS = {"Air", "Frame", "Dusk"};
    private Bitmap source, subject;
    private int width, height;
    private final float[] coverage = new float[3], brightness = new float[3];
    private final int[] palette = new int[3];

    static boolean sameCentre(Bitmap square, Bitmap full) {
        int size = Math.min(full.getWidth(), full.getHeight());
        int dx = (full.getWidth() - size) / 2, dy = (full.getHeight() - size) / 2;
        int difference = 0, matched = 0;
        for (int y = 1; y <= 12; y++) for (int x = 1; x <= 12; x++) {
            int a = square.getPixel(x * square.getWidth() / 13, y * square.getHeight() / 13);
            int b = full.getPixel(dx + x * size / 13, dy + y * size / 13);
            int error = Math.abs(Color.red(a) - Color.red(b)) + Math.abs(Color.green(a) - Color.green(b)) + Math.abs(Color.blue(a) - Color.blue(b));
            difference += error;
            if (error <= 42) matched++;
        }
        return matched >= 118 && difference < 144 * 30;
    }

    void inspect(Bitmap photo, Bitmap mask, int w, int h) {
        if (photo == source && subject == mask && w == width && h == height) return;
        source = photo;
        subject = mask;
        width = w;
        height = h;
        if (photo == null || photo.isRecycled() || photo.getConfig() == Bitmap.Config.HARDWARE || w <= 0 || h <= 0) return;
        RectF crop = DepthMask.crop(photo, w, h);
        float[] hsv = new float[3];
        for (int section = 0; section < 3; section++) {
            float lum = 0, solid = 0, sat = 0, angle = 0;
            float[] hues = new float[24];
            for (int i = 0; i < 12; i++) for (int j = 0; j < 16; j++) {
                float x = ((section * 12 + i + .5f) * w / 36 - crop.left) / crop.width();
                float y = ((.095f + .53f * (j + .5f) / 16) * h - crop.top) / crop.height();
                int c = photo.getPixel(Math.max(0, Math.min(photo.getWidth() - 1, (int) (x * photo.getWidth()))),
                    Math.max(0, Math.min(photo.getHeight() - 1, (int) (y * photo.getHeight()))));
                lum += (Color.red(c) * .2126f + Color.green(c) * .7152f + Color.blue(c) * .0722f) / 255;
                Color.colorToHSV(c, hsv);
                float score = hsv[1] * hsv[2] * (1.2f - hsv[2]);
                int bin = (int) ((hsv[0] + 7.5f) / 15) % 24;
                hues[bin] += score;
                if (hues[bin] > sat) {
                    angle = bin * 15;
                    sat = hues[bin];
                }
                if (mask != null && !mask.isRecycled()) {
                    solid += Color.alpha(mask.getPixel(
                        Math.max(0, Math.min(mask.getWidth() - 1, (int) (x * mask.getWidth()))),
                        Math.max(0, Math.min(mask.getHeight() - 1, (int) (y * mask.getHeight()))))) / 255f;
                }
            }
            brightness[section] = lum / 192;
            coverage[section] = solid / 192;
            palette[section] = Color.HSVToColor(new float[]{angle, sat < 1.5f ? .04f : lum / 192 > .56f ? .58f : .24f, lum / 192 > .56f ? .2f : 1f});
        }
    }

    int color(int section) { return source == null || palette[section] == 0 ? Color.WHITE : palette[section]; }

    int region(int i) {
        int best = 1;
        for (int j = 0; j < 3; j++) if (score(j, i) < score(best, i)) best = j;
        return best;
    }

    float score(int j, int i) {
        float light = brightness[j];
        return coverage[j] * 2.4f + Math.min(light, 1 - light) * .45f + (j == (i == 0 ? 1 : i == 1 ? 0 : 2) ? 0 : .26f);
    }

    void suggest(Bundle b, int i) {
        int region = region(i);
        int layout = i == 0 ? 0 : i == 1 ? Faces.SPIRE : Faces.DUO;
        b.putInt("layout", layout);
        b.putInt("font", Faces.FONTS[layout]);
        b.putInt("customFont", 0);
        b.putInt("stroke", 0);
        b.putInt("adaptive", 1);
        b.putInt("minutes", -1);
        b.putInt("finish", i == 0 ? ClockFinish.GLASS : i == 1 ? ClockFinish.FROSTED : ClockFinish.GRADIENT);
        b.putInt("liquid", i == 0 ? 58 : 0);
        b.putInt("tint", 0);
        b.putInt("outline", 0);
        b.putInt("clockY", 112);
        b.putInt("clockX", region == 0 ? 200 : region == 1 ? 500 : 800);
        b.putInt("immersiveSize", Math.max(50, Math.round((i == 1 ? 97 : 91) - coverage[region] * 53)));
        b.putInt("cutAmount", coverage[region] > .28f ? 38 : 86);
        if (width > height) {
            b.putInt("columnX", region == 2 ? 0 : 1000);
            b.putInt("columnY", 0);
        } else {
            b.putInt("rowX", 500);
            b.putInt("rowY", -1);
        }
        b.putInt("slot0", i == 2 ? 2 : 1);
        b.putInt("slot1", i == 1 ? 3 : i == 2 ? 4 : 2);
        b.putInt("slot2", i == 0 ? 4 : 0);
    }

    private static final String SOURCE = """
        uniform shader photo;
        uniform shader subject;
        uniform float4 motion;
        uniform float2 tilt;
        uniform float depth;
        uniform float2 size;
        uniform float amount;
        const float kind=EFFECT;

        half4 material(float2 p){
            float unit=min(size.x,size.y);
            if(kind<.5 || amount<=0.)return photo.eval(p);
            if(kind<1.5){
                float r=amount*unit*.028;
                half4 s=photo.eval(p)*2.;
                for(int i=0;i<12;i++){
                    float a=float(i)*2.399963;
                    s+=photo.eval(p+float2(cos(a),sin(a))*r*sqrt((float(i)+.5)/12.));
                }
                return s/14.;
            }
            if(kind<2.5){
                float2 q=p-size*.5;
                float d=clamp(length(q)/(unit*.52),0.,1.);
                return photo.eval(p-q*amount*.42*(1.-smoothstep(.25,1.,d)));
            }
            if(kind<4.5){
                float pitch=unit*(kind<3.5?.022:.062);
                float a=fract(p.x/pitch)*6.283185;
                float dx=sin(a)*amount*pitch*.46;
                half4 sampleColor=photo.eval(p+float2(dx,0.));
                return half4(clamp(sampleColor.rgb*(1.+amount*.14*cos(a)),0.,1.),sampleColor.a);
            }
            if(kind<5.5){
                half4 s=photo.eval(p);
                float2 uv=p/size-.5;
                float d=length(uv*float2(1.1,1.0));
                float vig=1.-amount*.78*smoothstep(.24,.88,d);
                return half4(s.rgb*vig,s.a);
            }
            if(kind<6.5){
                half4 s=photo.eval(p);
                float l=dot(s.rgb,float3(.2126,.7152,.0722));
                float bw=clamp((l-.5)*(1.+amount*.45)+.5-.04*amount,0.,1.);
                return half4(mix(s.rgb,float3(bw),amount),s.a);
            }
            if(kind<7.5){
                half4 s=photo.eval(p);
                float3 warm=clamp(s.rgb*float3(1.12,1.02,.84)+float3(.035,.015,-.02),0.,1.);
                float grain=(fract(sin(dot(p,float2(12.9898,78.233)))*43758.5453)-.5)*.055*amount;
                return half4(clamp(mix(s.rgb,warm,amount*.85)+grain,0.,1.),s.a);
            }
            if(kind<8.5){
                half4 s=photo.eval(p);
                float3 dusk=clamp(s.rgb*float3(.84,.93,1.15)+float3(-.02,0.,.05),0.,1.);
                return half4(mix(s.rgb,dusk,amount*.82),s.a);
            }
            half4 s=photo.eval(p);
            float ny=p.y/size.y;
            float scrim=smoothstep(.45,0.,ny)*.42*amount+smoothstep(.65,1.,ny)*.48*amount;
            return half4(s.rgb*(1.-scrim),s.a);
        }
        half4 main(float2 p){
            float2 centre=size*.5;
            float2 dir=tilt*min(size.x,size.y);
            float2 back=(p-centre-dir*.008)/motion.x+centre;
            half4 light=material(back);
            if(depth>.5){
                float2 front=(p-centre-dir*.018)/motion.y+centre;
                float alpha=subject.eval(front).a;
                if(alpha>.001)light=mix(light,photo.eval(front),alpha);
            }
            if(motion.z>0.){
                float shine=max(0.,1.-abs(p.x/size.x+.23*p.y/size.y-motion.w)*2.3);
                float bright=dot(light.rgb,float3(.21,.72,.07));
                light.rgb=light.rgb*(1.-.18*motion.z)+motion.z*shine*shine*(.08+bright*.65);
            }
            return light;
        }
        """;

    static final class Filter {
        private final Paint paint = new Paint(3);
        private RuntimeShader fx;
        private int program = -1;
        private Bitmap last;
        private int w, h, kind, amount;
        private boolean failed;
        void clear() { mask = last = null; paint.setShader(null); fx = null; }
        private Bitmap mask;
        private float lastX, lastY, zoom, front, light, phase;

        boolean draw(Canvas c, Bitmap photo, int width, int height, Bundle b) {
            return draw(c, photo, width, height, b, null, 0, 0, 1, 1, 0, 0);
        }

        boolean draw(Canvas c, Bitmap photo, int width, int height, Bundle b, Bitmap subject,
                     float x, float y, float scale, float near, float glow, float sweep) {
            int k = Math.max(0, Math.min(NAMES.length - 1, b.getInt("texture")));
            int power = b.getInt("texturePower", 55);
            if (!c.isHardwareAccelerated() || ((k == 0 || power == 0) && scale == 1 && near == 1 && glow == 0)
                || photo == null || photo.isRecycled() || failed || width <= 0 || height <= 0) return false;
            try {
                // Specialise before AGSL compilation so unused branches are compiled out.
                if (fx == null || program != k) {
                    fx = new RuntimeShader(SOURCE.replace("EFFECT", k + ".0"));
                    program = k;
                }
                boolean changed = last != photo || mask != subject || w != width || h != height || kind != k || amount != power;
                if (changed) {
                    BitmapShader input = new BitmapShader(photo, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                    Matrix m = new Matrix();
                    m.setRectToRect(new RectF(0, 0, photo.getWidth(), photo.getHeight()), DepthMask.crop(photo, width, height), Matrix.ScaleToFit.FILL);
                    input.setLocalMatrix(m);
                    input.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
                    fx.setInputShader("photo", input);
                    fx.setFloatUniform("size", width, height);
                    mask = subject;
                    if (mask != null) {
                        BitmapShader alpha = new BitmapShader(mask, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                        m.setRectToRect(new RectF(0, 0, mask.getWidth(), mask.getHeight()), DepthMask.crop(photo, width, height), Matrix.ScaleToFit.FILL);
                        alpha.setLocalMatrix(m);
                        alpha.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
                        fx.setInputShader("subject", alpha);
                    } else fx.setInputShader("subject", input);
                    fx.setFloatUniform("depth", mask == null ? 0f : 1f);
                    fx.setFloatUniform("amount", power * .01f);
                    paint.setShader(fx);
                    last = photo;
                    w = width;
                    h = height;
                    kind = k;
                    amount = power;
                }
                if (changed || lastX != x || lastY != y || zoom != scale || front != near || light != glow || phase != sweep) {
                    fx.setFloatUniform("motion", scale, near, glow, sweep);
                    fx.setFloatUniform("tilt", x, y);
                    lastX = x;
                    lastY = y;
                    zoom = scale;
                    front = near;
                    light = glow;
                    phase = sweep;
                }
                c.drawRect(0, 0, w, h, paint);
                return true;
            } catch (Throwable e) {
                failed = true;
                clear();
                android.util.Log.w("HyperMorph", "Wallpaper effect unavailable", e);
                return false;
            }
        }
    }
}
