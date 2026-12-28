package dev.spider.hypermorph;

/** Lock screen media geometry in dp relative to the notification panel. */
final class PlayerLayout {
    float center, bottom, base, shortWidth, fullWidth, folded, opened;
    float left, right, top, width, artX, artY, artSize, controls, playX, spacing, timeline;
    boolean wide, stacked, largeArt;

    boolean fit(float start, float end, float safeTop, float safeBottom, float preferred, boolean tablet, boolean hasArt) {
        float margin = end-start < 360 ? 12 : 16;
        float room = end-start-2*margin;
        float available = safeBottom-safeTop;
        if (room < 260 || available < 178) return false;
        center = (start+end)*.5f;
        bottom = safeBottom;
        wide = tablet && available >= 320 && room >= 340;
        shortWidth = Math.min(room, wide ? Math.max(340, (end-start)*.385f) : preferred);
        fullWidth = Math.min(room, Math.max(shortWidth, 430));
        // On the smallest phones one row would leave under 84 dp for the title.
        stacked = wide || shortWidth < 316;
        folded = wide ? 148 : stacked ? 124 : 72;
        base = bottom-folded;
        largeArt = available >= 312 && hasArt;
        opened = largeArt ? Math.min(available, Math.min(574, fullWidth+174)) : 178;
        return true;
    }

    void position(float p) {
        width = mix(shortWidth, fullWidth, p);
        left = center-width*.5f;
        right = center+width*.5f;
        top = bottom-mix(folded, opened, p);
        float fullSize = largeArt ? Math.min(fullWidth-48, opened-224) : 64;
        // Reserve the label and timeline space before growing the square cover.
        artSize = largeArt ? Math.max(48,Math.min(fullSize,bottom-top-224)) : mix(48,fullSize,p);
        float move = StackGeometry.smooth((p-.18f)/.55f);
        artX = mix(left+12, largeArt ? center-artSize*.5f : left+18, move);
        artY = top+mix(12, largeArt ? 21 : 14, p);
        controls = bottom-mix(35, largeArt ? 51 : 34, p);
        playX = mix(stacked ? center : right-80, center, p);
        spacing = mix(stacked ? 68 : 48, Math.min(90, fullWidth*.27f), p);
        timeline = bottom-mix(77, largeArt ? 118 : 77, p);
    }

    static float notificationAlpha(float expansion) {
        return 1-StackGeometry.smooth(expansion/.36f);
    }

    float button(int index) { return playX+(index-1)*spacing; }
    float travel() { return Math.max(94, Math.min(290, (opened-folded)*.77f)); }
    static float mix(float a, float b, float p) { return a+(b-a)*p; }
    static float fraction(float x, float left, float right) {
        return Math.max(0,Math.min(1,(x-left)/Math.max(1,right-left)));
    }
}
