package dev.spider.hypermorph;

/**
 * OriginOS 7 Workbench geometry with independently scrollable strip & deck peek.
 * - Up to 4 full tilted edge cards + subtle leading/trailing peek when > 5 tasks are open.
 * - Hero card stays pinned while scrolling the strip; tapping any visible strip card swaps it
 *   directly into the hero slot without disturbing any neighbour.
 * - Zero enclosing boxes — depth comes from perspective fan, occlusion and real shadows.
 */
final class DeckMath {
    static final float CAM_FACTOR = 2.9f;
    static final float PEEK_OFFSET_FRAC = .26f;
    static final float PEEK_SCALE = .86f;
    static final float PEEK_ALPHA = .44f;
    static final float PEEK_FADE_END = 1.55f;

    static final class Order {
        private int[] items = new int[32];
        private int[] posOf = new int[32];
        private int count;
        private int source, target;
        private boolean moving;
        private float stripScroll;
        private int frozenFromSlot = -1, frozenToSlot = -1;

        private void ensureCapacity(int n) {
            if (items.length < n) {
                int cap = Math.max(n, items.length * 2);
                items = new int[cap];
                posOf = new int[cap];
            }
        }

        void reset(int n) {
            ensureCapacity(n);
            count = n;
            for (int i = 0; i < n; i++) {
                items[i] = i;
                posOf[i] = i;
            }
            stripScroll = 0f;
            moving = false;
            frozenFromSlot = -1;
            frozenToSlot = -1;
        }

        void check(int n) {
            if (count == n) return;
            if (n > 0 && count > 0 && n < count) {
                // Keep the user's scrolled strip position after dismissing a card instead of jumping to 0.
                float keepScroll = stripScroll;
                reset(n);
                stripScroll = clampStripScroll(keepScroll);
            } else {
                reset(n);
            }
        }

        float maxStripScroll() {
            return Math.max(0f, count - 5f);
        }

        float stripScroll() {
            return stripScroll;
        }

        void setStripScroll(float s) {
            stripScroll = s;
        }

        float clampStripScroll(float s) {
            return Math.max(0f, Math.min(maxStripScroll(), s));
        }

        /** Soft rubber-band overscroll resistance past either end of the deck. */
        float rubberBand(float s) {
            float max = maxStripScroll();
            if (s < 0f) return s * .32f;
            if (s > max) return max + (s - max) * .32f;
            return s;
        }

        /**
         * Position (0 .. count-2) of task `index` among non-hero tasks in the stable strip order.
         * Returns -1 when index == focus or out of bounds.
         */
        int stripIndex(int index, int focus) {
            if (index < 0 || index >= count || index == focus) return -1;
            int pi = posOf[index];
            int pf = (focus >= 0 && focus < count) ? posOf[focus] : -1;
            return (pf >= 0 && pi > pf) ? pi - 1 : pi;
        }

        /**
         * Continuous slot coordinate for task `index` given hero `focus`:
         *   0.0            -> hero card
         *   [1.0, 4.0]     -> 4 fully visible strip cards
         *   (-0.55, 1.0)   -> leading (top/left) peeking card
         *   (4.0, 5.55)    -> trailing (bottom/right) peeking card
         *   NaN            -> hidden off-deck
         */
        float relSlot(int index, int focus) {
            if (index < 0 || index >= count) return Float.NaN;
            if (index == focus) return 0f;
            int si = stripIndex(index, focus);
            float rel = 1f + (si - stripScroll);
            if (rel <= 1f - PEEK_FADE_END || rel >= 4f + PEEK_FADE_END) return Float.NaN;
            return rel;
        }

        /** Exact slot of `index` during a frozen direct exchange (old hero lands in target's slot). */
        float exchangeRelSlot(int index, boolean atTarget) {
            if (!moving) return Float.NaN;
            if (!atTarget) return relSlot(index, source);
            if (index == target) return 0f;
            if (index == source) return 1f + (frozenToSlot - stripScroll);
            // All other strip cards remain strictly anchored in their exact scrolled slots.
            int si = stripIndex(index, source);
            float rel = 1f + (si - stripScroll);
            if (rel <= 1f - PEEK_FADE_END || rel >= 4f + PEEK_FADE_END) return Float.NaN;
            return rel;
        }

        /** Begin direct swap between hero `from` and tapped strip card `to`. */
        boolean begin(int from, int to) {
            if (from < 0 || from >= count || to < 0 || to >= count || from == to) return false;
            float r = relSlot(to, from);
            if (Float.isNaN(r) || r < .3f || r > 4.7f) return false;
            source = from;
            target = to;
            frozenFromSlot = posOf[from];
            frozenToSlot = stripIndex(to, from);
            moving = true;
            return true;
        }

        void finish() {
            if (moving && source >= 0 && source < count && target >= 0 && target < count && source != target) {
                // Swap the two entries in items/posOf so the previous hero permanently occupies
                // the exact strip slot vacated by the newly promoted hero card.
                int ps = posOf[source];
                int pt = posOf[target];
                items[ps] = target;
                items[pt] = source;
                posOf[target] = ps;
                posOf[source] = pt;
            }
            moving = false;
            frozenFromSlot = -1;
            frozenToSlot = -1;
        }

        /** Cancel an interrupted exchange without altering the underlying strip permutation. */
        void cancel() {
            moving = false;
            frozenFromSlot = -1;
            frozenToSlot = -1;
        }

        boolean exchanging(float pos) {
            return moving && pos >= Math.min(source, target) - .001f && pos <= Math.max(source, target) + .001f;
        }

        int from() { return source; }
        int to() { return target; }
        int count() { return count; }

        float progress(float pos) {
            return Math.max(0f, Math.min(1f, (pos - source) / (target - source)));
        }

        /** Backwards-compatible discrete slot helper for existing invariants & tests. */
        int slot(int index, int focus) {
            float r = relSlot(index, focus);
            if (Float.isNaN(r)) return -1;
            if (r == 0f) return 0;
            if (r < 1f || r > 4f) return -1;
            return Math.round(r);
        }
    }

    static float clamp01(float v) { return v < 0f ? 0f : v > 1f ? 1f : v; }

    /** Smooth cubic ease for continuous horizontal scrolling. */
    static float ease(float t) {
        t = clamp01(t);
        return t * t * (3f - 2f * t);
    }

    /** C2-continuous quintic ease for silky 3D curve → 2D flat transitions with zero velocity cliff. */
    static float exchangeEase(float t) {
        t = clamp01(t);
        return t * t * t * (t * (t * 6f - 15f) + 10f);
    }

    /** Normalized [0, 1] progress along an animated LTRB property transition. */
    static float morphProgress(float start, float end, float cur) {
        float span = end - start;
        if (Math.abs(span) < 1e-3f) return 1f;
        return clamp01((cur - start) / span);
    }

    static float fraction(boolean top, boolean wide) {
        return top ? (wide ? .68f : .82f) : (wide ? .78f : .80f);
    }

    static float maxHeroHeight(boolean top, boolean wide) {
        return top ? (wide ? .62f : .62f) : (wide ? .75f : .74f);
    }

    static float offset(float slot, int count) {
        return slot - (Math.min(5, count) * .5f);
    }

    static float smallWidth(boolean top, boolean wide) {
        return top ? (wide ? .168f : .204f) : (wide ? .202f : .222f);
    }

    static float smallHeight(boolean top, boolean wide) {
        return top ? (wide ? .156f : .156f) : (wide ? .180f : .178f);
    }

    static float xStep(boolean wide) { return wide ? .180f : .216f; }
    static float yStep(boolean wide) { return wide ? .186f : .184f; }

    /** Normalized peek alpha outside slots 1..4 along the strip axis. */
    static float stripAlpha(float relSlot, boolean isHero) {
        if (isHero) return 1f;
        if (Float.isNaN(relSlot)) return 0f;
        if (relSlot >= 1f && relSlot <= 4f) return 1f;
        float d = relSlot < 1f ? 1f - relSlot : relSlot - 4f;
        if (d <= 1f) return mix(1f, PEEK_ALPHA, d);
        if (d >= PEEK_FADE_END) return 0f;
        return PEEK_ALPHA * (1f - (d - 1f) / (PEEK_FADE_END - 1f));
    }

    static float stripScale(float relSlot, boolean isHero) {
        if (isHero || Float.isNaN(relSlot) || (relSlot >= 1f && relSlot <= 4f)) return 1f;
        float d = Math.min(1f, relSlot < 1f ? 1f - relSlot : relSlot - 4f);
        return mix(1f, PEEK_SCALE, d);
    }

    /** Relative Z priority: hero (high) > full strip cards (2.0) > peeking deck cards (1.0). */
    static float stripZBias(float relSlot, boolean isHero) {
        if (isHero || (relSlot >= 1f && relSlot <= 4f)) return 0f;
        float d = Math.min(1f, relSlot < 1f ? 1f - relSlot : relSlot - 4f);
        return -1.0f * d;
    }

    static float stripAlpha(float relSlot) { return stripAlpha(relSlot, false); }
    static float stripScale(float relSlot) { return stripScale(relSlot, false); }
    static float stripZBias(float relSlot) { return stripZBias(relSlot, false); }

    private static float clampedSlotForArc(float relSlot) {
        return relSlot < 1f ? 1f : relSlot > 4f ? 4f : relSlot;
    }

    static float x(float relSlot, int count, boolean top, boolean wide) {
        return x(relSlot, count, top, wide, relSlot == 0f);
    }

    static float x(float relSlot, int count, boolean top, boolean wide, boolean isHero) {
        if (top) {
            if (isHero) return .5f;
            float baseSlot = clampedSlotForArc(relSlot);
            float baseX = .5f + offset(baseSlot, count) * xStep(wide);
            if (relSlot >= 1f && relSlot <= 4f) return baseX;
            float dir = relSlot < 1f ? -1f : 1f;
            float d = Math.min(PEEK_FADE_END, relSlot < 1f ? 1f - relSlot : relSlot - 4f);
            return baseX + dir * xStep(wide) * PEEK_OFFSET_FRAC * Math.min(1.15f, d);
        }
        if (count == 1) return .5f;
        if (isHero) return wide ? .574f : .568f;
        float arcSlot = clampedSlotForArc(relSlot);
        float off = offset(arcSlot, count);
        float tuck = .006f * Math.max(0f, Math.abs(off) - .5f);
        float peekExtra = (relSlot < 1f || relSlot > 4f) ? .008f * Math.min(1f, relSlot < 1f ? 1f - relSlot : relSlot - 4f) : 0f;
        return (wide ? .132f : .134f) + tuck + peekExtra;
    }

    static float y(float relSlot, int count, boolean top, boolean wide) {
        return y(relSlot, count, top, wide, relSlot == 0f);
    }

    static float y(float relSlot, int count, boolean top, boolean wide, boolean isHero) {
        if (top) return isHero ? .550f : .146f;
        float base = .472f;
        if (isHero) return base;
        float baseSlot = clampedSlotForArc(relSlot);
        float baseY = base + offset(baseSlot, count) * yStep(wide);
        if (relSlot >= 1f && relSlot <= 4f) return baseY;
        float dir = relSlot < 1f ? -1f : 1f;
        float d = Math.min(PEEK_FADE_END, relSlot < 1f ? 1f - relSlot : relSlot - 4f);
        return baseY + dir * yStep(wide) * PEEK_OFFSET_FRAC * Math.min(1.15f, d);
    }

    static float tiltY(float relSlot, int count, boolean top, boolean wide) {
        return tiltY(relSlot, count, top, wide, relSlot == 0f);
    }

    static float tiltY(float relSlot, int count, boolean top, boolean wide, boolean isHero) {
        if (isHero) return 0f;
        float arcSlot = clampedSlotForArc(relSlot);
        float off = offset(arcSlot, count);
        if (top) return -3.2f * off;
        float base = wide ? 44f : 48f;
        return base + 2.5f * Math.max(0f, Math.abs(off) - .5f);
    }

    static float tiltX(float relSlot, int count, boolean top, boolean wide) {
        return tiltX(relSlot, count, top, wide, relSlot == 0f);
    }

    static float tiltX(float relSlot, int count, boolean top, boolean wide, boolean isHero) {
        if (isHero) return 0f;
        if (top) return 6f;
        float arcSlot = clampedSlotForArc(relSlot);
        float peekTilt = 0f;
        if (relSlot < 1f) peekTilt = 4.5f * Math.min(1f, 1f - relSlot);
        else if (relSlot > 4f) peekTilt = -4.5f * Math.min(1f, relSlot - 4f);
        return -7.5f * offset(arcSlot, count) + peekTilt;
    }

    static float sideCenterX(float relSlot, int count, boolean wide, float actualHeroW) {
        float heroCenterX = x(0f, count, false, wide, true);
        float actualMainLeft = heroCenterX - actualHeroW * .5f;
        float w = smallWidth(false, wide) * stripScale(relSlot, false);
        float angle = tiltY(relSlot, count, false, wide, false);
        float desiredRight = actualMainLeft + .026f;
        double a = Math.toRadians(angle);
        double half = w * .5;
        float projHalfRight = (float) (half * Math.cos(a) / (1.0 + half * Math.sin(a) / CAM_FACTOR));
        float cx = desiredRight - projHalfRight;
        float minCx = .028f + (float) (half * Math.cos(a) / Math.max(.2, 1.0 - half * Math.sin(a) / CAM_FACTOR));
        float peekPush = (relSlot < 1f || relSlot > 4f) ? .012f * Math.min(1f, relSlot < 1f ? 1f - relSlot : relSlot - 4f) : 0f;
        return Math.max(minCx, cx) + peekPush;
    }

    static float projectedLeftEdge(float cx, float w, float angleDeg) {
        double a = Math.toRadians(Math.max(0f, angleDeg));
        double half = w * .5;
        double denom = 1.0 - half * Math.sin(a) / CAM_FACTOR;
        return (float) (cx - half * Math.cos(a) / Math.max(.2, denom));
    }

    static float projectedRightEdge(float cx, float w, float angleDeg) {
        double a = Math.toRadians(Math.max(0f, angleDeg));
        double half = w * .5;
        return (float) (cx + half * Math.cos(a) / (1.0 + half * Math.sin(a) / CAM_FACTOR));
    }

    /** Compute exact hero card bounds (w, h) for a given layout mode and task aspect ratio. */
    static float heroWidth(int bw, int bh, float taskAspect, boolean top, boolean wide) {
        if (bw <= 0 || bh <= 0 || !(taskAspect > 0f)) return bw * fraction(top, wide);
        float w = bw * fraction(top, wide);
        float h = w * taskAspect;
        float shrink = Math.min(1f, bh * maxHeroHeight(top, wide) / h);
        return w * shrink;
    }

    static float heroHeight(int bw, int bh, float taskAspect, boolean top, boolean wide) {
        if (bw <= 0 || bh <= 0 || !(taskAspect > 0f)) return bh * maxHeroHeight(top, wide);
        float w = bw * fraction(top, wide);
        float h = w * taskAspect;
        float shrink = Math.min(1f, bh * maxHeroHeight(top, wide) / h);
        return h * shrink;
    }

    static float mix(float a, float b, float t) { return a + (b - a) * t; }

    static float snap(float scroll, float step, int count) {
        if (!(step > 0) || count < 1 || !Float.isFinite(scroll)) return scroll;
        return -Math.min(count - 1, Math.max(0, Math.round(-scroll / step))) * step;
    }

    static int delay(int index) { return 22 * Math.min(5, Math.max(0, index)); }
}
