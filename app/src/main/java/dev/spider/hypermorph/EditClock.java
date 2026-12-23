package dev.spider.hypermorph;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.view.*;
import android.widget.*;
import dev.spider.hypermorph.ui.Miuix;

/** Sleek HyperOS 3 / Miuix quick clock editor invoked from the lock screen. */
public final class EditClock extends Activity {
    private Bundle draft;
    private View preview;
    private LinearLayout panel;
    private TextView save;
    private Miuix.Palette pal;

    private int dp(float value) { return Miuix.dp(this, value); }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putBundle("draft", draft);
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setShowWhenLocked(true);
        pal = Miuix.Palette.of(this);
        draft = state == null ? null : state.getBundle("draft");
        if (draft == null) {
            draft = new Bundle();
            GlassDial.settings(Prefs.data(this), draft);
        }
        android.content.res.Configuration cfg = getResources().getConfiguration();
        boolean wide = cfg.screenWidthDp >= 700 && cfg.screenWidthDp > cfg.screenHeightDp;

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(pal.dark ? 0xFF0A0C10 : 0xFFF2F2F7);
        root.setOnApplyWindowInsetsListener((v, in) -> {
            Insets i = in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            v.setPadding(i.left + dp(18), i.top + dp(10), i.right + dp(18), i.bottom + dp(14));
            return in;
        });

        LinearLayout nav = new LinearLayout(this);
        nav.setGravity(Gravity.CENTER_VERTICAL);
        TextView cancel = Miuix.button(this, pal, "Cancel", pal.surfaceAlt, pal.textPrimary, v -> finish());
        nav.addView(cancel, new LinearLayout.LayoutParams(dp(92), dp(40)));
        TextView title = Miuix.text(this, "Edit clock", 19, pal.textPrimary, true);
        title.setGravity(Gravity.CENTER);
        nav.addView(title, new LinearLayout.LayoutParams(0, -1, 1f));
        save = Miuix.button(this, pal, "Save", pal.accent, pal.accentOn, v -> authenticate());
        nav.addView(save, new LinearLayout.LayoutParams(dp(92), dp(40)));
        root.addView(nav, new LinearLayout.LayoutParams(-1, dp(52)));

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-1, 0, 1f);
        blp.topMargin = dp(10);
        root.addView(body, blp);

        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        left.setGravity(Gravity.CENTER);
        body.addView(left, new LinearLayout.LayoutParams(wide ? 0 : -1, wide ? -1 : 0, wide ? 1.15f : .58f));

        preview = new View(this) {
            final GlassDial dial = new GlassDial();
            @Override protected void onDraw(Canvas canvas) {
                int w = getWidth(), h = getHeight();
                if (w <= 0 || h <= 0) return;
                dial.draw(canvas, getContext(), w, h, draft, null, 0, h,
                    new String[]{"", "82", "Sat 17", "07:30", "24°", "65%", "10:30"}, true);
            }
        };
        GradientDrawable wall = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
            new int[]{0xFF0A2442, 0xFF1D627B, 0xFF121E3D});
        wall.setCornerRadius(Miuix.dpf(this, 24));
        preview.setBackground(wall);
        left.addView(preview, new LinearLayout.LayoutParams(-1, 0, 1f));
        TextView note = Miuix.text(this, "Sample preview  ·  Unlock to save changes", 12, pal.textSecondary, false);
        note.setGravity(Gravity.CENTER);
        note.setPadding(0, dp(8), 0, dp(8));
        left.addView(note);

        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(wide ? 0 : -1, wide ? -1 : 0, 1f);
        if (wide) slp.leftMargin = dp(16);
        body.addView(scroll, slp);

        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(panel);
        rebuildPanel();
        setContentView(root);
    }

    private void rebuildPanel() {
        panel.removeAllViews();
        if (draft.getBoolean("immersive")) {
            panel.addView(Miuix.sectionHeader(this, pal, "Clock style"));
            panel.addView(chipStrip(Faces.LAYOUT_NAMES, draft.getInt("layout", draft.getInt("face")), i -> {
                draft.putInt("layout", i);
                draft.putInt("font", Faces.FONTS[i]);
                draft.putInt("stroke", 0);
                preview.invalidate();
                rebuildPanel();
            }));
            panel.addView(Miuix.sectionHeader(this, pal, "Font"));
            panel.addView(chipStrip(Faces.FONT_NAMES, draft.getInt("font", 0), i -> {
                draft.putInt("font", i);
                draft.putInt("customFont", 0);
                draft.putInt("stroke", 0);
                preview.invalidate();
                rebuildPanel();
            }));
            panel.addView(Miuix.sectionHeader(this, pal, "Finish"));
            panel.addView(chipStrip(ClockFinish.MODES, ClockFinish.mode(draft), i -> {
                draft.putInt("finish", i);
                preview.invalidate();
                rebuildPanel();
            }));
            panel.addView(Miuix.sectionHeader(this, pal, "Colour"));
            panel.addView(colorStrip("tint", false));
        }

        panel.addView(Miuix.sectionHeader(this, pal, "Dimensions"));
        Miuix.Card dims = new Miuix.Card(this, pal);
        if (draft.getBoolean("immersive")) {
            dims.addRow(sliderRow("Size", "immersiveSize", DialLayout.MIN_SIZE, DialLayout.MAX_SIZE, "%"));
            dims.addRow(sliderRow("Weight", "stroke", -300, 450, ""));
        } else {
            dims.addRow(Miuix.switchRow(this, pal, "Stack hours above minutes", null,
                draft.getBoolean("vertical"), on -> { draft.putBoolean("vertical", on); preview.invalidate(); }));
            dims.addRow(sliderRow("Size", "size", 55, 115, "%"));
            dims.addRow(sliderRow("Weight", "weight", 300, 900, ""));
        }
        dims.addRow(sliderRow("Glass opacity", "frost", 15, 90, "%"));
        panel.addView(dims);

        panel.addView(Miuix.sectionHeader(this, pal, "Widgets"));
        Miuix.Card widgets = new Miuix.Card(this, pal);
        String[] choices = checkSelfPermission(android.Manifest.permission.READ_CALENDAR) == 0
            ? GlassDial.CHOICES : java.util.Arrays.copyOf(GlassDial.CHOICES, 6);
        for (int i = 0; i < 3; i++) {
            final String key = "slot" + i;
            int idx = Math.max(0, Math.min(GlassDial.CHOICES.length - 1, draft.getInt(key)));
            widgets.addRow(Miuix.actionRow(this, pal, "Slot " + (i + 1), null, GlassDial.CHOICES[idx], pal.accent, false, v -> {
                new AlertDialog.Builder(this).setTitle("Widget slot")
                    .setSingleChoiceItems(idx == 6 ? GlassDial.CHOICES : choices, idx, (d, n) -> {
                        d.dismiss();
                        draft.putInt(key, n);
                        preview.invalidate();
                        rebuildPanel();
                    }).show();
            }));
        }
        panel.addView(widgets);
    }

    private View chipStrip(String[] labels, int selected, java.util.function.IntConsumer onPick) {
        HorizontalScrollView sc = new HorizontalScrollView(this);
        sc.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        sc.addView(row);
        for (int i = 0; i < labels.length; i++) {
            final int k = i;
            boolean sel = i == selected;
            TextView tv = Miuix.text(this, labels[i], 13, sel ? pal.accentOn : pal.textPrimary, sel);
            tv.setBackground(Miuix.round(this, sel ? pal.accent : pal.surface, 14));
            tv.setPadding(dp(14), dp(9), dp(14), dp(9));
            tv.setOnClickListener(v -> onPick.accept(k));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.rightMargin = dp(8);
            row.addView(tv, lp);
        }
        return sc;
    }

    private View colorStrip(String key, boolean allowMatch) {
        HorizontalScrollView sc = new HorizontalScrollView(this);
        sc.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        sc.addView(row);
        int cur = draft.getInt(key, allowMatch ? -1 : 0);
        for (int i = allowMatch ? -1 : 0; i < Faces.COLORS.length; i++) {
            final int k = i;
            boolean sel = i == cur;
            FrameLayout wrap = new FrameLayout(this);
            GradientDrawable ring = Miuix.round(this, 0, 99);
            if (sel) ring.setStroke(dp(2.5f), pal.accent);
            wrap.setBackground(ring);
            wrap.setPadding(dp(4), dp(4), dp(4), dp(4));
            int cBg = k > 0 ? Faces.COLORS[k] : pal.surface;
            TextView dot = Miuix.text(this, k < 0 ? "=" : k == 0 ? "A" : "", 13, pal.textPrimary, true);
            dot.setGravity(Gravity.CENTER);
            GradientDrawable fill = Miuix.round(this, cBg, 99);
            fill.setStroke(Math.max(1, dp(0.7f)), pal.divider);
            dot.setBackground(fill);
            wrap.addView(dot, new FrameLayout.LayoutParams(-1, -1));
            wrap.setOnClickListener(v -> {
                draft.putInt(key, k);
                if (draft.getInt("finish", -1) < 0) draft.putInt("finish", ClockFinish.mode(draft));
                preview.invalidate();
                rebuildPanel();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(42), dp(42));
            lp.rightMargin = dp(6);
            row.addView(wrap, lp);
        }
        return sc;
    }

    private View sliderRow(String title, String key, int low, int high, String unit) {
        return Miuix.sliderRow(this, pal, title, draft.getInt(key), low, high, unit, (v, done) -> {
            draft.putInt(key, v);
            preview.invalidate();
        });
    }

    private void authenticate() {
        KeyguardManager km = getSystemService(KeyguardManager.class);
        if (!km.isKeyguardLocked()) { commit(); return; }
        save.setEnabled(false);
        km.requestDismissKeyguard(this, new KeyguardManager.KeyguardDismissCallback() {
            public void onDismissCancelled() { save.setEnabled(true); }
            public void onDismissError() { save.setEnabled(true); }
            public void onDismissSucceeded() { commit(); }
        });
    }

    private void commit() {
        if (isDestroyed() || isFinishing() || getSystemService(KeyguardManager.class).isDeviceLocked()) {
            save.setEnabled(true);
            return;
        }
        SharedPreferences.Editor e = Prefs.data(this).edit();
        for (String k : new String[]{"placement", "slot0", "slot1", "slot2", "weight", "stroke", "immersiveSize", "size", "frost", "layout", "font", "tint", "finish", "customFont"})
            e.putInt(k, draft.getInt(k));
        e.putBoolean("vertical", draft.getBoolean("vertical")).putLong("dialEdit", System.currentTimeMillis()).apply();
        sendBroadcast(new Intent(Prefs.ACTION).setPackage("com.android.systemui"));
        finish();
    }
}
