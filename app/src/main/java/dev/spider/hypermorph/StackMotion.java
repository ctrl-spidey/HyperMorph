package dev.spider.hypermorph;

/** Continuous position from count (-1) through the folded stack (0) to the native list (1). */
final class StackMotion {
    private static final float DECAY = 8.5f;
    private static final float END_DECAY = (float)Math.exp(-DECAY);
    private final int minimum;
    StackMotion() { this(-1); }
    // Media shares the same gesture curve with only two positions.
    StackMotion(int minimum) { this.minimum = minimum; }
    private float start, travel, speed;
    private int stop, nearest;
    float position;

    void reset() {
        start = position = speed = 0;
        nearest = stop = 0;
    }

    void begin(float travelPixels) {
        // Keep the precise rendered position if the user catches a moving card.
        start = position;
        nearest = Math.round(start);
        travel = Math.max(1f, travelPixels);
    }

    void drag(float pixelsUp) {
        position = limit(start + pixelsUp / travel);
    }

    private float limit(float p) {
        // Go through the stack before transitioning between count and the full list.
        return Math.max(nearest > 0 ? 0f : minimum, Math.min(nearest < 0 ? 0f : 1f, p));
    }

    int rest() { return stop; }

    int release(float velocityUp, float dp) {
        float velocity = velocityUp / travel;
        float offset = position - nearest;
        // Project a short distance ahead. A quick flick can commit with little travel.
        if (Math.abs(velocityUp) >= 610f * dp) {
            if (offset * velocity < 0 && Math.abs(offset) > .08f) return nearest;
            return (int)limit(nearest + Math.signum(velocity));
        }
        float projected = offset + Math.max(-.24f, Math.min(.24f, velocity * .095f));
        return Math.abs(projected) < .34f ? nearest : (int)limit(nearest + Math.signum(projected));
    }

    int settle(int target, float velocityUp) {
        stop = Math.max(minimum, Math.min(1, target));
        start = position;
        float distance = Math.abs(stop - start);
        if (distance <= .001f) {
            position = stop;
            return 0;
        }
        float v = velocityUp / Math.max(1, travel);
        int duration = Math.round(195 + 172 * (float)Math.sqrt(Math.min(1f, distance)) - Math.min(64, Math.abs(v) * 10));
        // Bound the initial derivative so a fast release never flies through the next stop.
        float toward = (stop - start) * v > 0 ? v : 0;
        float max = distance * DECAY;
        speed = Math.max(-max, Math.min(max, toward * duration * .001f));
        return duration;
    }

    void sample(float t) {
        if (t <= 0) { position = start; return; }
        if (t >= 1) { position = stop; return; }
        // Analytic critically damped spring. Correct the tiny residual at the end of the
        // finite animation, keeping the same curve at 60, 90, 120 and 144 Hz.
        float delta = start - stop;
        float slope = speed + DECAY * delta;
        float error = (delta + slope * t) * (float)Math.exp(-DECAY * t);
        position = stop + error - (delta + slope) * END_DECAY * t * t;
    }
}
