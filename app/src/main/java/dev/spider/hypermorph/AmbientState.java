package dev.spider.hypermorph;

/** One decision for clock, backdrop, notification transforms, media and their touch targets. */
final class AmbientState {
    boolean interactive, displayOn, screenOff, dozing, dreaming, fading;
    boolean awake() {
        return interactive && displayOn && !screenOff && !dozing && !dreaming && !fading;
    }

    void amount(float amount) {
        if (Float.isFinite(amount)) fading = amount > .01f;
    }

    // A cancelled doze animation can miss its final zero. A real wake must
    // have completed and neither native doze signal may still be asserted.
    void settled() {
        if (interactive && displayOn && !screenOff && !dozing && !dreaming) fading = false;
    }

    void unlocked() {
        if (interactive && displayOn && !screenOff) dozing = dreaming = fading = false;
    }
}
