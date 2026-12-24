package dev.spider.hypermorph.ui;

import android.animation.ValueAnimator;
import android.app.Dialog;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.*;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.util.TypedValue;
import android.view.*;
import android.view.animation.DecelerateInterpolator;
import android.widget.*;
import java.util.function.IntConsumer;

/**
 * Lightweight pure-Java HyperOS 3 / Miuix design system.
 * Automatic light/dark theming, continuous rounded card geometry, MiSans typography,
 * custom capsule switches and sliders, and crisp vector category icons with zero external deps.
 */
public final class Miuix {
    public static final int ICON_COMPAT = 0;
    public static final int ICON_CONTROL = 1;
    public static final int ICON_NOTIF = 2;
    public static final int ICON_LOCK = 3;
    public static final int ICON_RECENTS = 4;
    public static final int ICON_LAUNCHER = 5;
    public static final int ICON_GAMING = 6;
    public static final int ICON_TOOLS = 7;

    private static final DecelerateInterpolator EASE = new DecelerateInterpolator(2.0f);

    public static final class Palette {
        public final boolean dark;
        public final int bg;
        public final int paneBg;
        public final int surface;
        public final int surfaceAlt;
        public final int surfaceSelected;
        public final int divider;
        public final int textPrimary;
        public final int textSecondary;
        public final int textTertiary;
        public final int accent;
        public final int accentSoft;
        public final int accentOn;
        public final int trackOff;
        public final int ripple;
        public final int ok;
        public final int okSoft;
        public final int warn;
        public final int warnSoft;
        public final int danger;
        public final int dangerSoft;

        public static Palette of(Context ctx) {
            boolean night = (ctx.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
            return new Palette(night);
        }

        private Palette(boolean dark) {
            this.dark = dark;
            if (dark) {
                bg = 0xFF000000;
                paneBg = 0xFF0D0D0F;
                surface = 0xFF1F1F21;
                surfaceAlt = 0xFF2B2B2E;
                surfaceSelected = 0xFF243347;
                divider = 0x16FFFFFF;
                textPrimary = 0xFFF2F2F7;
                textSecondary = 0xFF98989F;
                textTertiary = 0xFF6E6E73;
                accent = 0xFF3482FF;
                accentSoft = 0x263482FF;
                accentOn = 0xFFFFFFFF;
                trackOff = 0xFF3A3A3D;
                ripple = 0x1EFFFFFF;
                ok = 0xFF32D74B;
                okSoft = 0x2232D74B;
                warn = 0xFFFFB020;
                warnSoft = 0x24FFB020;
                danger = 0xFFFF453A;
                dangerSoft = 0x24FF453A;
            } else {
                bg = 0xFFF7F7F7;
                paneBg = 0xFFF0F0F2;
                surface = 0xFFFFFFFF;
                surfaceAlt = 0xFFF0F0F3;
                surfaceSelected = 0xFFE4EFFF;
                divider = 0x14000000;
                textPrimary = 0xFF191919;
                textSecondary = 0xFF666666;
                textTertiary = 0xFF8C8C8C;
                accent = 0xFF0D84FF;
                accentSoft = 0x1A0D84FF;
                accentOn = 0xFFFFFFFF;
                trackOff = 0xFFD9D9DE;
                ripple = 0x12000000;
                ok = 0xFF24A148;
                okSoft = 0x1A24A148;
                warn = 0xFFD98200;
                warnSoft = 0x1AD98200;
                danger = 0xFFE53935;
                dangerSoft = 0x1AE53935;
            }
        }
    }

    public static int dp(Context ctx, float n) {
        return Math.round(n * ctx.getResources().getDisplayMetrics().density);
    }

    public static float dpf(Context ctx, float n) {
        return n * ctx.getResources().getDisplayMetrics().density;
    }

    public static Typeface sansMedium() {
        return Typeface.create("sans-serif-medium", Typeface.NORMAL);
    }

    public static Typeface sansRegular() {
        return Typeface.create("sans-serif", Typeface.NORMAL);
    }

    public static GradientDrawable round(Context ctx, int color, float radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dpf(ctx, radiusDp));
        return d;
    }

    public static GradientDrawable roundStroke(Context ctx, int color, int strokeColor, float strokeDp, float radiusDp) {
        GradientDrawable d = round(ctx, color, radiusDp);
        d.setStroke(Math.max(1, dp(ctx, strokeDp)), strokeColor);
        return d;
    }

    public static RippleDrawable ripple(Context ctx, int color, int rippleColor, float radiusDp) {
        GradientDrawable mask = round(ctx, 0xFFFFFFFF, radiusDp);
        GradientDrawable content = color == 0 ? null : round(ctx, color, radiusDp);
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), content, mask);
    }

    public static TextView text(Context ctx, String str, float sp, int color, boolean medium) {
        TextView t = new TextView(ctx);
        t.setText(str);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setTypeface(medium ? sansMedium() : sansRegular());
        t.setIncludeFontPadding(false);
        return t;
    }

    public static TextView pageTitle(Context ctx, Palette p, String title) {
        TextView t = text(ctx, title, 28, p.textPrimary, true);
        t.setLetterSpacing(-0.025f);
        t.setPadding(dp(ctx, 2), dp(ctx, 18), dp(ctx, 2), dp(ctx, 4));
        return t;
    }

    public static TextView sectionHeader(Context ctx, Palette p, String title) {
        TextView t = text(ctx, title, 12.5f, p.textSecondary, true);
        t.setLetterSpacing(0.01f);
        t.setPadding(dp(ctx, 14), dp(ctx, 20), dp(ctx, 14), dp(ctx, 8));
        return t;
    }

    public static TextView footnote(Context ctx, Palette p, String text) {
        TextView t = text(ctx, text, 12.5f, p.textSecondary, false);
        t.setLineSpacing(dpf(ctx, 2), 1f);
        t.setPadding(dp(ctx, 14), dp(ctx, 8), dp(ctx, 14), dp(ctx, 4));
        return t;
    }

    public static TextView statusPill(Context ctx, String label, int textColor, int bgColor) {
        TextView t = text(ctx, label, 11.5f, textColor, true);
        t.setBackground(round(ctx, bgColor, 100));
        t.setPadding(dp(ctx, 9), dp(ctx, 4), dp(ctx, 9), dp(ctx, 4));
        return t;
    }

    /** Grouped Miuix card container that automatically inserts inset hairline dividers between rows. */
    public static final class Card extends LinearLayout {
        private final Palette p;
        private boolean hasRow;

        public Card(Context ctx, Palette p) {
            super(ctx);
            this.p = p;
            setOrientation(VERTICAL);
            setBackground(round(ctx, p.surface, 20));
            setClipToOutline(true);
        }

        public void addRow(View row) {
            addRow(row, true);
        }

        public void addRow(View row, boolean dividerBefore) {
            if (hasRow && dividerBefore) {
                View line = new View(getContext());
                line.setBackgroundColor(p.divider);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(getContext(), 0.6f)));
                lp.leftMargin = dp(getContext(), 18);
                lp.rightMargin = dp(getContext(), 18);
                addView(line, lp);
            }
            addView(row);
            hasRow = true;
        }
    }

    public static View switchRow(Context ctx, Palette p, String title, String summary,
                                 boolean initial, OnToggle listener) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(ctx, summary == null ? 54 : 64));
        row.setPadding(dp(ctx, 18), dp(ctx, 12), dp(ctx, 18), dp(ctx, 12));
        row.setBackground(ripple(ctx, 0, p.ripple, 0));

        LinearLayout copy = new LinearLayout(ctx);
        copy.setOrientation(LinearLayout.VERTICAL);
        TextView tvTitle = text(ctx, title, 15.5f, p.textPrimary, true);
        copy.addView(tvTitle);
        if (summary != null && !summary.isEmpty()) {
            TextView tvSub = text(ctx, summary, 12.5f, p.textSecondary, false);
            tvSub.setLineSpacing(dpf(ctx, 1.5f), 1f);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            slp.topMargin = dp(ctx, 3);
            copy.addView(tvSub, slp);
        }
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        clp.rightMargin = dp(ctx, 14);
        row.addView(copy, clp);

        MiuixSwitch sw = new MiuixSwitch(ctx, p, initial);
        sw.setContentDescription(title);
        row.addView(sw, new LinearLayout.LayoutParams(dp(ctx, 48), dp(ctx, 28)));

        row.setClickable(true);
        row.setOnClickListener(v -> {
            sw.toggle();
            listener.onChanged(sw.isChecked());
        });
        return row;
    }

    public interface OnToggle { void onChanged(boolean checked); }
    public interface OnSlide { void onValue(int value, boolean finalChange); }

    public static View sliderRow(Context ctx, Palette p, String title, int value,
                                 int min, int max, String unit, OnSlide listener) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(ctx, 18), dp(ctx, 13), dp(ctx, 18), dp(ctx, 10));

        LinearLayout top = new LinearLayout(ctx);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView tvTitle = text(ctx, title, 15, p.textPrimary, true);
        top.addView(tvTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView tvVal = text(ctx, value + unit, 13, p.accent, true);
        tvVal.setFontFeatureSettings("tnum");
        top.addView(tvVal);
        row.addView(top);

        MiuixSlider bar = new MiuixSlider(ctx, p, min, max, value);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, 36));
        blp.topMargin = dp(ctx, 4);
        row.addView(bar, blp);

        bar.setListener((v, done) -> {
            tvVal.setText(v + unit);
            listener.onValue(v, done);
        });
        return row;
    }

    public static View actionRow(Context ctx, Palette p, String title, String summary,
                                 String badge, int badgeColor, boolean destructive, View.OnClickListener click) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(ctx, summary == null ? 54 : 64));
        row.setPadding(dp(ctx, 18), dp(ctx, 12), dp(ctx, 16), dp(ctx, 12));
        row.setBackground(ripple(ctx, 0, p.ripple, 0));

        LinearLayout copy = new LinearLayout(ctx);
        copy.setOrientation(LinearLayout.VERTICAL);
        TextView tvTitle = text(ctx, title, 15.5f, destructive ? p.danger : p.textPrimary, true);
        copy.addView(tvTitle);
        if (summary != null && !summary.isEmpty()) {
            TextView tvSub = text(ctx, summary, 12.5f, p.textSecondary, false);
            tvSub.setLineSpacing(dpf(ctx, 1.5f), 1f);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            slp.topMargin = dp(ctx, 3);
            copy.addView(tvSub, slp);
        }
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        clp.rightMargin = dp(ctx, 10);
        row.addView(copy, clp);

        if (badge != null && !badge.isEmpty()) {
            TextView pill = statusPill(ctx, badge, badgeColor, (badgeColor & 0x00FFFFFF) | 0x20000000);
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            plp.rightMargin = dp(ctx, 8);
            row.addView(pill, plp);
        }

        ChevronView chev = new ChevronView(ctx, p.textTertiary);
        row.addView(chev, new LinearLayout.LayoutParams(dp(ctx, 16), dp(ctx, 16)));
        row.setClickable(true);
        row.setOnClickListener(click);
        return row;
    }

    public static View infoRow(Context ctx, Palette p, String title, String subtitle,
                               String statusText, int statusColor) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(ctx, 54));
        row.setPadding(dp(ctx, 18), dp(ctx, 11), dp(ctx, 18), dp(ctx, 11));

        LinearLayout copy = new LinearLayout(ctx);
        copy.setOrientation(VERTICAL_OR_DEF);
        TextView tvTitle = text(ctx, title, 14.5f, p.textPrimary, true);
        copy.addView(tvTitle);
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView tvSub = text(ctx, subtitle, 12.2f, p.textSecondary, false);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            slp.topMargin = dp(ctx, 2);
            copy.addView(tvSub, slp);
        }
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        clp.rightMargin = dp(ctx, 10);
        row.addView(copy, clp);

        if (statusText != null && !statusText.isEmpty()) {
            row.addView(statusPill(ctx, statusText, statusColor, (statusColor & 0x00FFFFFF) | 0x22000000));
        }
        return row;
    }

    private static final int VERTICAL_OR_DEF = LinearLayout.VERTICAL;

    public static TextView button(Context ctx, Palette p, String label, int bg, int fg,
                                  View.OnClickListener click) {
        TextView b = text(ctx, label, 14.5f, fg, true);
        b.setGravity(Gravity.CENTER);
        b.setBackground(ripple(ctx, bg, p.ripple, 14));
        b.setPadding(dp(ctx, 16), dp(ctx, 12), dp(ctx, 16), dp(ctx, 12));
        b.setMinHeight(dp(ctx, 44));
        b.setClickable(true);
        b.setFocusable(true);
        b.setOnClickListener(click);
        return b;
    }

    /** Gentle Mi Blue flash highlighting a setting jumped to from search. */
    public static void pulseHighlight(View target, Palette p) {
        int baseColor = p.accentSoft;
        ValueAnimator anim = ValueAnimator.ofFloat(1f, 0f);
        anim.setDuration(1100);
        anim.setStartDelay(120);
        anim.setInterpolator(EASE);
        int r = Color.red(baseColor), g = Color.green(baseColor), b = Color.blue(baseColor);
        int maxA = Color.alpha(baseColor);
        anim.addUpdateListener(a -> {
            float f = (float) a.getAnimatedValue();
            target.setBackgroundColor(Color.argb(Math.round(maxA * f * 1.4f), r, g, b));
        });
        anim.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator animation) {
                target.setBackground(ripple(target.getContext(), 0, p.ripple, 0));
            }
        });
        anim.start();
    }

    private static Dialog showCardDialog(Context ctx, Palette p, LinearLayout card) {
        Dialog dialog = new Dialog(ctx);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setDimAmount(p.dark ? 0.56f : 0.36f);
        }
        dialog.setContentView(card);
        dialog.show();
        if (w != null) {
            int screenW = ctx.getResources().getDisplayMetrics().widthPixels;
            int width = Math.min(dp(ctx, 420), screenW - dp(ctx, 40));
            w.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        return dialog;
    }

    public static void confirm(Context ctx, String title, String message, String action, Runnable onYes) {
        Palette p = Palette.of(ctx);
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(roundStroke(ctx, p.surface, p.divider, 0.8f, 26));
        card.setPadding(dp(ctx, 22), dp(ctx, 20), dp(ctx, 22), dp(ctx, 18));

        card.addView(text(ctx, title, 19, p.textPrimary, true));
        TextView msg = text(ctx, message, 13.5f, p.textSecondary, false);
        msg.setLineSpacing(0, 1.32f);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(-1, -2);
        mlp.topMargin = dp(ctx, 8);
        card.addView(msg, mlp);

        LinearLayout actions = new LinearLayout(ctx);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(-1, -2);
        alp.topMargin = dp(ctx, 18);

        Dialog[] ref = new Dialog[1];
        TextView cancel = button(ctx, p, "Cancel", p.surfaceAlt, p.textPrimary, v -> {
            if (ref[0] != null) ref[0].dismiss();
        });
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, -2, 1f);
        clp.rightMargin = dp(ctx, 6);
        actions.addView(cancel, clp);

        TextView ok = button(ctx, p, action, p.accent, p.accentOn, v -> {
            if (ref[0] != null) ref[0].dismiss();
            onYes.run();
        });
        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(0, -2, 1f);
        olp.leftMargin = dp(ctx, 6);
        actions.addView(ok, olp);
        card.addView(actions, alp);

        ref[0] = showCardDialog(ctx, p, card);
    }

    public static void singleChoice(Context ctx, Palette p, String title, String[] choices, int current, IntConsumer onPick) {
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(roundStroke(ctx, p.surface, p.divider, 0.8f, 26));
        card.setPadding(dp(ctx, 20), dp(ctx, 20), dp(ctx, 20), dp(ctx, 16));

        TextView tvTitle = text(ctx, title, 19, p.textPrimary, true);
        tvTitle.setPadding(dp(ctx, 4), 0, dp(ctx, 4), dp(ctx, 12));
        card.addView(tvTitle);

        ScrollView sc = new ScrollView(ctx);
        sc.setVerticalScrollBarEnabled(false);
        LinearLayout list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setBackground(round(ctx, p.surfaceAlt, 16));
        list.setClipToOutline(true);

        Dialog[] ref = new Dialog[1];
        for (int i = 0; i < choices.length; i++) {
            final int pos = i;
            if (i > 0) {
                View line = new View(ctx);
                line.setBackgroundColor(p.divider);
                LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-1, Math.max(1, dp(ctx, 0.6f)));
                dlp.leftMargin = dp(ctx, 16);
                dlp.rightMargin = dp(ctx, 16);
                list.addView(line, dlp);
            }
            boolean sel = i == current;
            LinearLayout item = new LinearLayout(ctx);
            item.setOrientation(LinearLayout.HORIZONTAL);
            item.setGravity(Gravity.CENTER_VERTICAL);
            item.setMinimumHeight(dp(ctx, 46));
            item.setPadding(dp(ctx, 16), dp(ctx, 10), dp(ctx, 16), dp(ctx, 10));
            item.setBackground(ripple(ctx, sel ? p.surfaceSelected : 0, p.ripple, 0));
            item.addView(text(ctx, choices[i], 14.5f, sel ? p.accent : p.textPrimary, sel),
                new LinearLayout.LayoutParams(0, -2, 1f));
            if (sel) {
                item.addView(text(ctx, "✓", 15, p.accent, true));
            }
            item.setClickable(true);
            item.setOnClickListener(v -> {
                if (ref[0] != null) ref[0].dismiss();
                onPick.accept(pos);
            });
            list.addView(item);
        }
        sc.addView(list);
        int maxH = Math.min(dp(ctx, 360), Math.round(ctx.getResources().getDisplayMetrics().heightPixels * 0.50f));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-1,
            choices.length > 7 ? maxH : ViewGroup.LayoutParams.WRAP_CONTENT);
        card.addView(sc, slp);

        TextView cancel = button(ctx, p, "Cancel", p.surfaceAlt, p.textPrimary, v -> {
            if (ref[0] != null) ref[0].dismiss();
        });
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, -2);
        clp.topMargin = dp(ctx, 14);
        card.addView(cancel, clp);

        ref[0] = showCardDialog(ctx, p, card);
    }

    /** HyperOS 3 animated capsule switch. */
    public static final class MiuixSwitch extends View {
        private final Palette p;
        private boolean checked;
        private float pos;
        private ValueAnimator anim;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        MiuixSwitch(Context ctx, Palette p, boolean initial) {
            super(ctx);
            this.p = p;
            this.checked = initial;
            this.pos = initial ? 1f : 0f;
        }

        public boolean isChecked() { return checked; }

        public void toggle() {
            setChecked(!checked, true);
        }

        public void setChecked(boolean value, boolean animate) {
            if (checked == value) return;
            checked = value;
            if (anim != null) anim.cancel();
            if (!animate || !ValueAnimator.areAnimatorsEnabled()) {
                pos = checked ? 1f : 0f;
                invalidate();
                return;
            }
            anim = ValueAnimator.ofFloat(pos, checked ? 1f : 0f);
            anim.setDuration(190);
            anim.setInterpolator(EASE);
            anim.addUpdateListener(a -> {
                pos = (float) a.getAnimatedValue();
                invalidate();
            });
            anim.start();
        }

        @Override
        protected void onDetachedFromWindow() {
            if (anim != null) { anim.cancel(); anim = null; }
            super.onDetachedFromWindow();
        }

        private int lerpColor(int c0, int c1, float t) {
            int a = (int) (Color.alpha(c0) + (Color.alpha(c1) - Color.alpha(c0)) * t);
            int r = (int) (Color.red(c0) + (Color.red(c1) - Color.red(c0)) * t);
            int g = (int) (Color.green(c0) + (Color.green(c1) - Color.green(c0)) * t);
            int b = (int) (Color.blue(c0) + (Color.blue(c1) - Color.blue(c0)) * t);
            return Color.argb(a, r, g, b);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            float r = h * .5f;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(lerpColor(p.trackOff, p.accent, pos));
            canvas.drawRoundRect(0, 0, w, h, r, r, paint);

            float pad = h * .125f;
            float thumbR = r - pad;
            float cx = pad + thumbR + (w - (pad + thumbR) * 2f) * pos;
            paint.setColor(0x22000000);
            canvas.drawCircle(cx, r + dpf(getContext(), 0.7f), thumbR, paint);
            paint.setColor(0xFFFFFFFF);
            canvas.drawCircle(cx, r, thumbR, paint);
        }
    }

    /** HyperOS 3 rounded capsule slider with clean circular thumb. */
    public static final class MiuixSlider extends View {
        private final Palette p;
        private final int min, max;
        private int value;
        private boolean dragging;
        private OnSlide listener;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF track = new RectF();

        public MiuixSlider(Context ctx, Palette p, int min, int max, int value) {
            super(ctx);
            this.p = p;
            this.min = min;
            this.max = Math.max(min + 1, max);
            this.value = Math.max(min, Math.min(this.max, value));
            setClickable(true);
        }

        public void setListener(OnSlide listener) { this.listener = listener; }

        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            float pad = dpf(getContext(), 12);
            float usable = Math.max(1f, getWidth() - pad * 2f);
            float frac = Math.max(0f, Math.min(1f, (ev.getX() - pad) / usable));
            int next = min + Math.round(frac * (max - min));
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN -> {
                    dragging = true;
                    if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                    if (next != value) {
                        value = next;
                        if (listener != null) listener.onValue(value, false);
                        invalidate();
                    }
                    return true;
                }
                case MotionEvent.ACTION_MOVE -> {
                    if (next != value) {
                        value = next;
                        if (listener != null) listener.onValue(value, false);
                        invalidate();
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    dragging = false;
                    if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                    if (ev.getActionMasked() == MotionEvent.ACTION_UP && isAttachedToWindow()) {
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    }
                    if (listener != null) listener.onValue(value, true);
                    if (isAttachedToWindow()) invalidate();
                    return true;
                }
            }
            return super.onTouchEvent(ev);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            float pad = dpf(getContext(), 12);
            float cy = h * .5f;
            float th = dpf(getContext(), 5.5f);
            float frac = (float) (value - min) / (max - min);
            float cx = pad + (w - pad * 2f) * frac;

            paint.setStyle(Paint.Style.FILL);
            paint.setColor(p.trackOff);
            track.set(pad, cy - th * .5f, w - pad, cy + th * .5f);
            canvas.drawRoundRect(track, th * .5f, th * .5f, paint);

            paint.setColor(p.accent);
            track.set(pad, cy - th * .5f, Math.max(pad + th, cx), cy + th * .5f);
            canvas.drawRoundRect(track, th * .5f, th * .5f, paint);

            float thumbR = dpf(getContext(), dragging ? 11.5f : 10f);
            paint.setColor(0x28000000);
            canvas.drawCircle(cx, cy + dpf(getContext(), 1f), thumbR, paint);
            paint.setColor(0xFFFFFFFF);
            canvas.drawCircle(cx, cy, thumbR, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dpf(getContext(), 1f));
            paint.setColor(p.dark ? 0x22000000 : 0x1A000000);
            canvas.drawCircle(cx, cy, thumbR, paint);
        }
    }

    public static final class ChevronView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();

        public ChevronView(Context ctx, int color) {
            super(ctx);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dpf(ctx, 1.7f));
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setColor(color);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            path.reset();
            path.moveTo(w * .34f, h * .22f);
            path.lineTo(w * .66f, h * .50f);
            path.lineTo(w * .34f, h * .78f);
            canvas.drawPath(path, paint);
        }
    }

    public static final class BackIconView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();

        public BackIconView(Context ctx, int color) {
            super(ctx);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dpf(ctx, 2.0f));
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setColor(color);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            path.reset();
            path.moveTo(w * .62f, h * .20f);
            path.lineTo(w * .30f, h * .50f);
            path.lineTo(w * .62f, h * .80f);
            canvas.drawPath(path, paint);
        }
    }

    public static final class SearchIconView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        public SearchIconView(Context ctx, int color) {
            super(ctx);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dpf(ctx, 1.7f));
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setColor(color);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            float r = Math.min(w, h) * .28f;
            float cx = w * .44f, cy = h * .44f;
            canvas.drawCircle(cx, cy, r, paint);
            canvas.drawLine(cx + r * .72f, cy + r * .72f, w * .82f, h * .82f, paint);
        }
    }

    /** Crisp vector icons inside rounded-square tinted Xiaomi Settings badges. */
    public static final class CategoryIconView extends View {
        private final int kind, tint;
        private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fg = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rf = new RectF();
        private final Path path = new Path();

        public CategoryIconView(Context ctx, int kind, int tint) {
            super(ctx);
            this.kind = kind;
            this.tint = tint;
            bg.setStyle(Paint.Style.FILL);
            bg.setColor(tint);
            fg.setStyle(Paint.Style.FILL);
            fg.setColor(0xFFFFFFFF);
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setColor(0xFFFFFFFF);
            stroke.setStrokeCap(Paint.Cap.ROUND);
            stroke.setStrokeJoin(Paint.Join.ROUND);
            stroke.setStrokeWidth(dpf(ctx, 1.8f));
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            rf.set(0, 0, w, h);
            float r = Math.min(w, h) * .28f;
            c.drawRoundRect(rf, r, r, bg);
            float m = w * .26f;
            switch (kind) {
                case ICON_COMPAT -> {
                    // Shield + check
                    path.reset();
                    path.moveTo(w * .50f, h * .22f);
                    path.lineTo(w * .76f, h * .32f);
                    path.lineTo(w * .74f, h * .55f);
                    path.quadTo(w * .70f, h * .73f, w * .50f, h * .80f);
                    path.quadTo(w * .30f, h * .73f, w * .26f, h * .55f);
                    path.lineTo(w * .24f, h * .32f);
                    path.close();
                    c.drawPath(path, stroke);
                    path.reset();
                    path.moveTo(w * .39f, h * .51f);
                    path.lineTo(w * .47f, h * .59f);
                    path.lineTo(w * .62f, h * .43f);
                    c.drawPath(path, stroke);
                }
                case ICON_CONTROL -> {
                    // Two rounded toggle tiles + bottom slider bar
                    rf.set(m, h * .27f, w * .47f, h * .48f);
                    c.drawRoundRect(rf, w * .06f, w * .06f, fg);
                    rf.set(w * .53f, h * .27f, w - m, h * .48f);
                    fg.setAlpha(170);
                    c.drawRoundRect(rf, w * .06f, w * .06f, fg);
                    fg.setAlpha(255);
                    rf.set(m, h * .57f, w - m, h * .73f);
                    c.drawRoundRect(rf, h * .08f, h * .08f, fg);
                }
                case ICON_NOTIF -> {
                    // Stacked rounded notification cards
                    rf.set(w * .28f, h * .25f, w * .72f, h * .42f);
                    fg.setAlpha(140);
                    c.drawRoundRect(rf, w * .07f, w * .07f, fg);
                    fg.setAlpha(210);
                    rf.set(w * .24f, h * .40f, w * .76f, h * .58f);
                    c.drawRoundRect(rf, w * .07f, w * .07f, fg);
                    fg.setAlpha(255);
                    rf.set(w * .20f, h * .55f, w * .80f, h * .75f);
                    c.drawRoundRect(rf, w * .08f, w * .08f, fg);
                }
                case ICON_LOCK -> {
                    // Minimal clock dial
                    c.drawCircle(w * .50f, h * .50f, w * .26f, stroke);
                    c.drawLine(w * .50f, h * .50f, w * .50f, h * .34f, stroke);
                    c.drawLine(w * .50f, h * .50f, w * .62f, h * .55f, stroke);
                }
                case ICON_RECENTS -> {
                    // OriginOS Workbench: 3 side bars + main card
                    for (int i = 0; i < 3; i++) {
                        float by = h * (.26f + i * .17f);
                        rf.set(w * .21f, by, w * .34f, by + h * .12f);
                        fg.setAlpha(175);
                        c.drawRoundRect(rf, w * .03f, w * .03f, fg);
                    }
                    fg.setAlpha(255);
                    rf.set(w * .41f, h * .25f, w * .79f, h * .75f);
                    c.drawRoundRect(rf, w * .08f, w * .08f, fg);
                }
                case ICON_LAUNCHER -> {
                    // 2x2 rounded grid
                    float g = w * .08f, s = (w - m * 2f - g) * .5f;
                    for (int rIdx = 0; rIdx < 2; rIdx++) for (int cIdx = 0; cIdx < 2; cIdx++) {
                        float x = m + cIdx * (s + g), y = m + rIdx * (s + g);
                        rf.set(x, y, x + s, y + s);
                        fg.setAlpha(rIdx == 0 && cIdx == 1 ? 180 : 255);
                        c.drawRoundRect(rf, s * .30f, s * .30f, fg);
                    }
                    fg.setAlpha(255);
                }
                case ICON_GAMING -> {
                    // Minimal rounded controller body
                    rf.set(w * .20f, h * .35f, w * .80f, h * .68f);
                    c.drawRoundRect(rf, h * .16f, h * .16f, stroke);
                    c.drawLine(w * .32f, h * .515f, w * .43f, h * .515f, stroke);
                    c.drawLine(w * .375f, h * .46f, w * .375f, h * .57f, stroke);
                    c.drawCircle(w * .63f, h * .485f, w * .035f, fg);
                    c.drawCircle(w * .69f, h * .545f, w * .035f, fg);
                }
                case ICON_TOOLS -> {
                    // Clean three horizontal sliders
                    float[] ys = {.33f, .50f, .67f};
                    float[] xs = {.62f, .38f, .55f};
                    for (int i = 0; i < 3; i++) {
                        c.drawLine(m, h * ys[i], w - m, h * ys[i], stroke);
                        c.drawCircle(w * xs[i], h * ys[i], w * .065f, fg);
                    }
                }
            }
        }
    }
}
