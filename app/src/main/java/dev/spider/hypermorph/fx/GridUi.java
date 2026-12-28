package dev.spider.hypermorph.fx;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.Window;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * Native-style HyperOS 4 frosted glass sheets (uses Xiaomi MiBlur + FLAG_BLUR_BEHIND)
 * for folder size selection and the expanded widget stack layer.
 */
final class GridUi {
    static final class Colors {
        final boolean dark;
        final int card, divider, text, sub, accent, danger, chipBg, stroke, subtleBtn;

        Colors(Context ctx) {
            dark = (ctx.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
            card = dark ? 0xB81F2229 : 0xCCF7F9FC;
            divider = dark ? 0x1FFFFFFF : 0x12000000;
            text = dark ? 0xFFF5F7FA : 0xFF14161A;
            sub = dark ? 0xFFA7AEBA : 0xFF666E7C;
            accent = dark ? 0xFF4D94FF : 0xFF2B6BFF;
            danger = dark ? 0xFFFF6961 : 0xFFE53935;
            chipBg = dark ? 0x264D94FF : 0x182B6BFF;
            stroke = dark ? 0x2EFFFFFF : 0x60FFFFFF;
            subtleBtn = dark ? 0x1EFFFFFF : 0x10000000;
        }
    }

    static int dp(Context ctx, float v) {
        return Math.round(v * ctx.getResources().getDisplayMetrics().density);
    }

    static float dpf(Context ctx, float v) {
        return v * ctx.getResources().getDisplayMetrics().density;
    }

    static GradientDrawable round(int fill, float radiusPx, int strokeColor, float strokePx) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(radiusPx);
        if (strokePx > 0f) d.setStroke(Math.max(1, Math.round(strokePx)), strokeColor);
        return d;
    }

    private static void applyGlassWindow(Dialog dlg, Context ctx, View card, int maxW) {
        dlg.setContentView(card);
        Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setDimAmount(0.28f);
            if (Build.VERSION.SDK_INT >= 31) {
                w.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND);
                WindowManager.LayoutParams lp = w.getAttributes();
                lp.setBlurBehindRadius(dp(ctx, 26f));
                w.setAttributes(lp);
            }
            int screenW = ctx.getResources().getDisplayMetrics().widthPixels;
            w.setLayout(Math.min(screenW - dp(ctx, 36), dp(ctx, maxW)), ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.CENTER);
        }
        MiBlur.set(card, 95, 0);
    }

    static Dialog sheet(Activity a, String title, String subtitle,
                        String[] labels, String[] subs, int checkedIndex,
                        int dangerIndex, java.util.function.IntConsumer onPick) {
        Colors c = new Colors(a);
        Dialog dlg = new Dialog(a);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout outer = new LinearLayout(a);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setPadding(dp(a, 18), dp(a, 18), dp(a, 18), dp(a, 14));
        outer.setBackground(round(c.card, dpf(a, 28), c.stroke, dpf(a, 0.8f)));
        outer.setClipToOutline(true);

        TextView head = new TextView(a);
        head.setText(title);
        head.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f);
        head.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        head.setTextColor(c.text);
        outer.addView(head);

        if (subtitle != null && !subtitle.isEmpty()) {
            TextView st = new TextView(a);
            st.setText(subtitle);
            st.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.2f);
            st.setTextColor(c.sub);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            slp.topMargin = dp(a, 3);
            outer.addView(st, slp);
        }

        ScrollView scroll = new ScrollView(a);
        LinearLayout list = new LinearLayout(a);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, dp(a, 12), 0, dp(a, 6));

        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            boolean active = i == checkedIndex;
            boolean danger = i == dangerIndex;
            LinearLayout row = new LinearLayout(a);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(dp(a, 46));
            row.setPadding(dp(a, 14), dp(a, 9), dp(a, 14), dp(a, 9));
            row.setBackground(round(active ? c.chipBg : Color.TRANSPARENT, dpf(a, 15), 0, 0));

            LinearLayout texts = new LinearLayout(a);
            texts.setOrientation(LinearLayout.VERTICAL);
            TextView tv = new TextView(a);
            tv.setText(labels[i]);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
            tv.setTypeface(Typeface.create(active ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
            tv.setTextColor(danger ? c.danger : active ? c.accent : c.text);
            texts.addView(tv);
            if (subs != null && i < subs.length && subs[i] != null && !subs[i].isEmpty()) {
                TextView sv = new TextView(a);
                sv.setText(subs[i]);
                sv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.8f);
                sv.setTextColor(c.sub);
                texts.addView(sv);
            }
            row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            if (active) {
                TextView dot = new TextView(a);
                dot.setText("✓");
                dot.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
                dot.setTypeface(Typeface.DEFAULT_BOLD);
                dot.setTextColor(c.accent);
                row.addView(dot);
            }

            row.setOnClickListener(v -> { dlg.dismiss(); onPick.accept(idx); });
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.bottomMargin = dp(a, 2);
            list.addView(row, rlp);

            if (i + 1 < labels.length && !active && i + 1 != checkedIndex) {
                View div = new View(a);
                div.setBackgroundColor(c.divider);
                LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(a, 0.6f)));
                dlp.leftMargin = dp(a, 14);
                dlp.rightMargin = dp(a, 14);
                list.addView(div, dlp);
            }
        }
        scroll.addView(list);
        outer.addView(scroll, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView cancel = new TextView(a);
        cancel.setText("Cancel");
        cancel.setGravity(Gravity.CENTER);
        cancel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        cancel.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        cancel.setTextColor(c.sub);
        cancel.setMinimumHeight(dp(a, 42));
        cancel.setBackground(round(c.subtleBtn, dpf(a, 15), 0, 0));
        cancel.setOnClickListener(v -> dlg.dismiss());
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(a, 42));
        clp.topMargin = dp(a, 6);
        outer.addView(cancel, clp);

        applyGlassWindow(dlg, a, outer, 400);
        dlg.show();
        int maxH = Math.round(a.getResources().getDisplayMetrics().heightPixels * 0.56f);
        outer.post(() -> {
            if (scroll.getHeight() > maxH) {
                ViewGroup.LayoutParams lp = scroll.getLayoutParams();
                lp.height = maxH;
                scroll.setLayoutParams(lp);
            }
        });
        return dlg;
    }

    static void folderPicker(Activity a, int current, boolean[] enabled, java.util.function.IntConsumer pick) {
        Colors c = new Colors(a);
        Dialog dialog = new Dialog(a);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout rows = new LinearLayout(a);
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.setGravity(Gravity.CENTER_HORIZONTAL);
        rows.setBackground(round(c.card, dpf(a, 28), 0, 0));
        rows.setPadding(dp(a, 12), dp(a, 14), dp(a, 12), dp(a, 14));
        LinearLayout row = null;
        int index = 0;
        for (int size : FreeGridMath.PRESETS) {
            if (index == 0 || index == 3) {
                row = new LinearLayout(a);
                row.setGravity(Gravity.CENTER);
                rows.addView(row, new LinearLayout.LayoutParams(-1, -2));
            }
            index++;
            boolean selected = current == size;
            View preview = new View(a) {
                final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
                @Override protected void onDraw(Canvas canvas) {
                    int cols = FreeGridMath.iconCols(size), lines = FreeGridMath.iconRows(size);
                    float w = getWidth() * 0.78f, h = getHeight() * 0.72f;
                    float aspect = (float) FreeGridMath.spanX(size) / FreeGridMath.spanY(size);
                    w = Math.min(w, h * aspect);
                    h = w / aspect;
                    float left = (getWidth()-w)/2, top = (getHeight()-h)/2;
                    paint.setColor(selected ? c.accent : c.subtleBtn);
                    float radius = Math.min(w,h)*.24f;
                    canvas.drawRoundRect(left,top,left+w,top+h,radius,radius,paint);
                    float side = Math.min(w/cols, h/lines)*.68f;
                    paint.setColor(selected ? Color.WHITE : c.sub);
                    for (int y = 0; y < lines; y++) for (int x = 0; x < cols; x++) {
                        float l = left + (x+.5f)*w/cols - side/2;
                        float t = top + (y+.5f)*h/lines - side/2;
                        canvas.drawRoundRect(l,t,l+side,t+side,side*.29f,side*.29f,paint);
                    }
                }
            };
            preview.setContentDescription(FreeGridMath.spanX(size)+" × "+FreeGridMath.spanY(size)+", "+FreeGridMath.capacity(size));
            preview.setSelected(selected);
            preview.setOnClickListener(v -> { dialog.dismiss(); pick.accept(size); });
            preview.setEnabled(enabled[size]);
            preview.setAlpha(enabled[size] ? 1f : 0.28f);
            row.addView(preview, new LinearLayout.LayoutParams(0, dp(a, 78), 1f));
        }
        applyGlassWindow(dialog, a, rows, 382);
        dialog.show();
    }

    static Dialog stackExpandLayer(Activity a, int activeIndex, String[] titles, int original,
                                   Bitmap[] thumbs,
                                   java.util.function.IntConsumer onSelect,
                                   java.util.function.BiConsumer<Integer, Integer> onMove,
                                   java.util.function.IntConsumer onRemove,
                                   Runnable onAdd) {
        Colors c = new Colors(a);
        Dialog dlg = new Dialog(a);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout outer = new LinearLayout(a);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setPadding(dp(a, 18), dp(a, 18), dp(a, 18), dp(a, 14));
        outer.setBackground(round(c.card, dpf(a, 30), c.stroke, dpf(a, 0.8f)));
        outer.setClipToOutline(true);

        LinearLayout headRow = new LinearLayout(a);
        headRow.setOrientation(LinearLayout.HORIZONTAL);
        headRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout headText = new LinearLayout(a);
        headText.setOrientation(LinearLayout.VERTICAL);
        TextView head = new TextView(a);
        head.setText("Widget stack");
        head.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17.5f);
        head.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        head.setTextColor(c.text);
        headText.addView(head);
        headRow.addView(headText, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView addBtn = new TextView(a);
        addBtn.setText("Add");
        addBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        addBtn.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        addBtn.setTextColor(Color.WHITE);
        addBtn.setPadding(dp(a, 14), dp(a, 7), dp(a, 14), dp(a, 7));
        addBtn.setBackground(round(c.accent, dpf(a, 16), 0, 0));
        addBtn.setOnClickListener(v -> { dlg.dismiss(); onAdd.run(); });
        if (onAdd != null) headRow.addView(addBtn);
        outer.addView(headRow);

        ScrollView scroll = new ScrollView(a);
        LinearLayout list = new LinearLayout(a);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, dp(a, 14), 0, dp(a, 6));

        for (int i = 0; i < titles.length; i++) {
            final int idx = i;
            boolean active = i == activeIndex;
            LinearLayout card = new LinearLayout(a);
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setPadding(dp(a, 10), dp(a, 10), dp(a, 10), dp(a, 10));
            card.setBackground(round(active ? c.chipBg : (c.dark ? 0x16FFFFFF : 0x0A000000),
                dpf(a, 18), active ? c.accent : c.stroke, dpf(a, active ? 1.2f : 0.6f)));

            ImageView thumb = new ImageView(a);
            thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
            thumb.setBackground(round(c.dark ? 0x28FFFFFF : 0x18000000, dpf(a, 12), 0, 0));
            thumb.setClipToOutline(true);
            thumb.setOutlineProvider(new ViewOutlineProvider() {
                @Override public void getOutline(View view, Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dpf(a, 12));
                }
            });
            if (thumbs != null && i < thumbs.length && thumbs[i] != null && !thumbs[i].isRecycled()) {
                thumb.setImageBitmap(thumbs[i]);
                LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(dp(a, 62), dp(a, 54));
                tlp.rightMargin = dp(a, 12);
                card.addView(thumb, tlp);
            }

            LinearLayout meta = new LinearLayout(a);
            meta.setOrientation(LinearLayout.VERTICAL);
            TextView tv = new TextView(a);
            tv.setText(titles[i]);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
            tv.setTypeface(Typeface.create(active ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
            tv.setTextColor(active ? c.accent : c.text);
            tv.setSingleLine(true);
            meta.addView(tv);
            card.addView(meta, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            card.setMinimumHeight(dp(a, 60));
            card.setOnLongClickListener(v -> v.startDragAndDrop(null, new View.DragShadowBuilder(v), v, 0));
            card.setOnDragListener((v, event) -> {
                if (!(event.getLocalState() instanceof View source) || source.getParent() != list) return false;
                switch (event.getAction()) {
                    case android.view.DragEvent.ACTION_DRAG_ENTERED -> v.animate().scaleX(.96f).scaleY(.96f).setDuration(120).start();
                    case android.view.DragEvent.ACTION_DRAG_EXITED, android.view.DragEvent.ACTION_DRAG_ENDED ->
                        v.animate().scaleX(1).scaleY(1).setDuration(150).start();
                    case android.view.DragEvent.ACTION_DROP -> {
                        int from = list.indexOfChild(source);
                        if (from != idx) { dlg.dismiss(); onMove.accept(from, idx); }
                    }
                }
                return true;
            });
            if (idx != original) {
                TextView remove = miniPill(a, "−", c.danger, c.subtleBtn);
                remove.setContentDescription("Remove " + titles[idx]);
                remove.setOnClickListener(v -> { dlg.dismiss(); onRemove.accept(idx); });
                card.addView(remove, new LinearLayout.LayoutParams(dp(a,42),dp(a,42)));
            }

            card.setOnClickListener(v -> { dlg.dismiss(); onSelect.accept(idx); });
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.bottomMargin = dp(a, 8);
            list.addView(card, clp);
        }
        scroll.addView(list);
        outer.addView(scroll, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout footer = new LinearLayout(a);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setPadding(0, dp(a, 6), 0, 0);
        TextView done = new TextView(a);
        done.setText("Done");
        done.setGravity(Gravity.CENTER);
        done.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        done.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        done.setTextColor(c.text);
        done.setBackground(round(c.subtleBtn, dpf(a, 15), 0, 0));
        done.setOnClickListener(v -> dlg.dismiss());
        footer.addView(done, new LinearLayout.LayoutParams(0, dp(a, 42), 1f));
        outer.addView(footer);

        applyGlassWindow(dlg, a, outer, 440);
        dlg.show();
        int maxH = Math.round(a.getResources().getDisplayMetrics().heightPixels * 0.56f);
        outer.post(() -> {
            if (scroll.getHeight() > maxH) {
                ViewGroup.LayoutParams lp = scroll.getLayoutParams();
                lp.height = maxH;
                scroll.setLayoutParams(lp);
            }
        });
        return dlg;
    }

    private static TextView miniPill(Context ctx, String label, int color, int bg) {
        TextView tv = new TextView(ctx);
        tv.setText(label);
        tv.setGravity(Gravity.CENTER);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tv.setTextColor(color);
        tv.setBackground(round(bg, dpf(ctx, 11), 0, 0));
        return tv;
    }

    private GridUi() {}
}
