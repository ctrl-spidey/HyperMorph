package dev.spider.hypermorph;

import android.app.AlertDialog;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.*;
import android.widget.*;
import dev.spider.hypermorph.ui.Miuix;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import static de.robv.android.xposed.XposedHelpers.callMethod;

/**
 * Native HyperOS 3 / Miuix lock screen customizer sheet shown inside com.miui.aod.
 * Five tabs: Clock, Font, Wallpaper, Widgets, More.
 */
final class ClockSheet {
    private static final ExecutorService THUMB_POOL = Executors.newFixedThreadPool(2, r -> {
        Thread t = new Thread(r, "HmWallThumb");
        t.setDaemon(true);
        return t;
    });
    private static final int[] ORDER = {
        0, Faces.SPIRE, Faces.MARGIN, Faces.FLIP, Faces.ROMAN, Faces.DUO,
        Faces.RIBBON, Faces.PROSE, Faces.CHRONO, 1, 2, 3, 4, 5, 6, 7, 8
    };
    private static final String[] TABS = {"Clock", "Font", "Wallpaper", "Widgets", "More"};

    final NativeEditor.Preview panel;
    final Object modal;
    final Context context;
    final Bundle b;
    final Miuix.Palette pal;
    final LinearLayout root, body, tabs;
    View undoBtn, redoBtn;
    boolean renderQueued;
    int page;
    LinearLayout content;
    int fontScroll, wallScroll, moreScroll;
    String wallCategory = "All";
    Wallpapers.Entry previewedWall;
    Bitmap originalBg;
    boolean originalLive;
    Bitmap smallBg;
    Bitmap smallBgSource;

    ClockSheet(NativeEditor.Preview panel, Object modal) {
        this.panel = panel;
        this.modal = modal;
        this.context = panel.getContext();
        this.b = panel.b;
        this.pal = Miuix.Palette.of(context);
        this.page = Math.max(0, Math.min(TABS.length - 1, panel.tab));
        this.originalBg = panel.bg;
        this.originalLive = panel.dial.live;
        root = col();
        body = col();
        tabs = row();
    }

    int dp(float n) { return Miuix.dp(context, n); }
    LinearLayout col() {
        LinearLayout l = new LinearLayout(context);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }
    LinearLayout row() {
        LinearLayout l = new LinearLayout(context);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    GradientDrawable cardBg(int color, float radius, boolean selected) {
        GradientDrawable g = Miuix.round(context, color, radius);
        if (selected) g.setStroke(dp(2.5f), pal.accent);
        else g.setStroke(Math.max(1, dp(0.6f)), pal.divider);
        return g;
    }

    TextView label(String text, float sp, int color, boolean medium) {
        TextView t = Miuix.text(context, text, sp, color, medium);
        t.setGravity(Gravity.CENTER);
        return t;
    }

    View make() {
        panel.sheet = root;
        root.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            public void onViewAttachedToWindow(View v) { panel.sheet = v; }
            public void onViewDetachedFromWindow(View v) {
                if (panel.sheet == v) panel.sheet = null;
                renderQueued = false;
                smallBg = null;
                smallBgSource = null;
            }
        });
        root.setBackground(Miuix.roundStroke(context, pal.dark ? 0xFF1A1A1D : 0xFFF7F7FA, pal.divider, 0.8f, 28));
        root.setPadding(dp(16), dp(8), dp(16), dp(16));

        // Top drag grabber matching HyperOS 3 bottom sheets.
        View grab = new View(context);
        grab.setBackground(Miuix.round(context, pal.dark ? 0x38FFFFFF : 0x26000000, 99));
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(dp(38), dp(4));
        glp.gravity = Gravity.CENTER_HORIZONTAL;
        glp.bottomMargin = dp(10);
        root.addView(grab, glp);

        // Row 1: close button | title | Undo & Redo (never overlaps tabs on narrow tablet sheets)
        FrameLayout header = new FrameLayout(context);
        View close = makeIconButton("Close", true, v -> callMethod(modal, "dismiss"));
        header.addView(close, new FrameLayout.LayoutParams(dp(34), dp(34), Gravity.START | Gravity.CENTER_VERTICAL));

        TextView title = label("Customise", 15, pal.textPrimary, true);
        header.addView(title, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));

        LinearLayout undoRedo = row();
        undoBtn = historyChip("↶", "Undo", true);
        redoBtn = historyChip("↷", "Redo", false);
        undoRedo.addView(undoBtn, new LinearLayout.LayoutParams(dp(34), dp(34)));
        View gap = new View(context);
        undoRedo.addView(gap, new LinearLayout.LayoutParams(dp(5), 1));
        undoRedo.addView(redoBtn, new LinearLayout.LayoutParams(dp(34), dp(34)));
        header.addView(undoRedo, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(34), Gravity.END | Gravity.CENTER_VERTICAL));
        root.addView(header, new LinearLayout.LayoutParams(-1, dp(40)));

        // Row 2: full-width 5-tab segmented bar
        tabs.setBackground(Miuix.round(context, pal.surfaceAlt, 11));
        tabs.setPadding(dp(3), dp(3), dp(3), dp(3));
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(-1, dp(36));
        tlp.topMargin = dp(8);
        tlp.bottomMargin = dp(6);
        root.addView(tabs, tlp);

        int screenH = context.getResources().getDisplayMetrics().heightPixels;
        int bodyH = Math.min(dp(380), Math.max(dp(320), Math.round(screenH * 0.39f)));
        root.addView(body, new LinearLayout.LayoutParams(-1, bodyH));
        render();
        return root;
    }

    private View makeIconButton(String desc, boolean closeIcon, View.OnClickListener click) {
        View v = new View(context) {
            final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(Canvas c) {
                float w = getWidth(), h = getHeight(), cx = w * .5f, cy = h * .5f;
                p.setStyle(Paint.Style.FILL);
                p.setColor(pal.surfaceAlt);
                c.drawCircle(cx, cy, Math.min(w, h) * .46f, p);
                if (closeIcon) {
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeCap(Paint.Cap.ROUND);
                    p.setStrokeWidth(dp(1.8f));
                    p.setColor(pal.textPrimary);
                    float r = w * .15f;
                    c.drawLine(cx - r, cy - r, cx + r, cy + r, p);
                    c.drawLine(cx + r, cy - r, cx - r, cy + r, p);
                }
            }
        };
        v.setContentDescription(desc);
        v.setOnClickListener(click);
        return v;
    }

    private TextView historyChip(String sym, String desc, boolean back) {
        TextView t = label(sym, 18, pal.textPrimary, true);
        t.setContentDescription(desc);
        t.setBackground(Miuix.round(context, pal.surfaceAlt, 99));
        t.setOnClickListener(v -> {
            if ((back ? panel.history.undo : panel.history.redo).isEmpty()) return;
            panel.history.step(b, back);
            Studio.orient(b, Studio.side(panel.getWidth(), panel.getHeight()));
            panel.invalidate();
            scheduleRender();
        });
        return t;
    }

    private void syncHistoryButtons() {
        if (undoBtn == null || redoBtn == null) return;
        boolean canUndo = !panel.history.undo.isEmpty();
        boolean canRedo = !panel.history.redo.isEmpty();
        undoBtn.setAlpha(canUndo ? 1f : 0.32f);
        undoBtn.setEnabled(canUndo);
        redoBtn.setAlpha(canRedo ? 1f : 0.32f);
        redoBtn.setEnabled(canRedo);
    }

    void scheduleRender() {
        if (renderQueued) return;
        renderQueued = true;
        root.post(() -> {
            renderQueued = false;
            if (panel.sheet == root && root.isAttachedToWindow()) render();
        });
    }

    void render() {
        panel.tab = page;
        tabs.removeAllViews();
        body.removeAllViews();
        syncHistoryButtons();
        for (int i = 0; i < TABS.length; i++) {
            final int tab = i;
            boolean active = i == page;
            TextView t = label(TABS[i], 12.2f, active ? pal.textPrimary : pal.textSecondary, active);
            t.setSingleLine(true);
            if (active) t.setBackground(Miuix.round(context, pal.surface, 9));
            tabs.addView(t, new LinearLayout.LayoutParams(0, -1, 1f));
            t.setOnClickListener(v -> { if (page != tab) { page = tab; scheduleRender(); } });
        }
        content = body;
        switch (page) {
            case 0 -> renderClock();
            case 1 -> renderFont();
            case 2 -> renderWallpaper();
            case 3 -> renderWidgets();
            default -> renderMore();
        }
    }

    private ScrollView makeScroll(int restoreY, java.util.function.IntConsumer saveY) {
        ScrollView sc = new ScrollView(context);
        sc.setVerticalScrollBarEnabled(false);
        sc.setOnTouchListener((v, e) -> {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) v.getParent().requestDisallowInterceptTouchEvent(true);
            return false;
        });
        content = col();
        sc.addView(content);
        body.addView(sc, new LinearLayout.LayoutParams(-1, -1));
        sc.setOnScrollChangeListener((v, x, y, px, py) -> saveY.accept(y));
        sc.post(() -> sc.scrollTo(0, restoreY));
        return sc;
    }

    private void renderClock() {
        caption("Clock style  ·  " + Faces.LAYOUT_NAMES.length + " styles");
        strip("layout", ORDER.length, 102, 104);
        caption("Size");
        levelSlider(DialLayout.MIN_SIZE, DialLayout.MAX_SIZE, b.getInt("immersiveSize", 100), "%", false, v -> {
            b.putInt("immersiveSize", v);
            panel.invalidate();
        });
        LinearLayout quick = line();
        if (panel.dial.live) {
            TextView info = label("Live wallpaper  ·  Depth uses static photos", 12.5f, pal.textSecondary, false);
            quick.addView(info, new LinearLayout.LayoutParams(0, -1, 1f));
        } else {
            button(quick, "Depth effect  ·  " + (b.getBoolean("depth") ? "On" : "Off"), b.getBoolean("depth"), () -> {
                callMethod(modal, "dismiss");
                panel.postDelayed(() -> panel.depth.choose(panel::invalidate), 320);
            });
        }
        button(quick, "Reset position", false, () -> update(() -> {
            b.remove("clockX");
            b.remove("clockY");
            b.remove("offset");
        }));
    }

    private void renderFont() {
        makeScroll(fontScroll, y -> fontScroll = y);
        int layout = b.getInt("layout", b.getInt("face"));
        boolean digital = Faces.split(layout);
        if (layout != 5 && layout != Faces.CHRONO) {
            caption("Font  ·  " + Faces.FONT_NAMES.length + " fonts");
            strip("font", Faces.FONT_NAMES.length, 82, 92);
            if (b.getInt("fontRevision") > 0) toggle("Imported font", "customFont", () -> b.putInt("font", 1));
            else content.addView(leftNote("Tip: import any TTF or OTF font in HyperMorph → Lock Screen & Clock"));
        }
        caption("Weight");
        levelSlider(-300, 450, b.getInt("stroke"), "", true, v -> {
            b.putInt("stroke", v);
            panel.invalidate();
        });
        caption("Finish");
        effects(digital);
        caption(digital ? "Hours colour" : "Colour");
        strip("tint", Faces.COLORS.length, 46, 46);
        if (digital) {
            caption("Minutes colour");
            strip("minutes", Faces.COLORS.length + 1, 46, 46);
            caption("Outline style");
            strip("outline", 4, 88, 54);
        }
        content.setPadding(0, 0, 0, dp(16));
    }

    private void renderWallpaper() {
        makeScroll(wallScroll, y -> wallScroll = y);
        boolean ready = panel.bg != null && !panel.bg.isRecycled();
        if (ready && !panel.dial.live) {
            caption("Suggested for this wallpaper");
            PhotoStyle photo = panel.dial.photo;
            photo.inspect(panel.bg, panel.dial.mask.get(b, panel.bg), panel.getWidth(), panel.getHeight());
            LinearLayout picks = line();
            for (int i = 0; i < 3; i++) {
                final int k = i;
                int tint = photo.color(photo.region(k));
                TextView v = button(picks, PhotoStyle.IDEAS[i], false, () -> update(() -> photo.suggest(b, k)));
                v.setBackground(Miuix.roundStroke(context, tint, pal.divider, 0.7f, 13));
                v.setTextColor(Color.luminance(tint) > .5 ? 0xFF17171B : Color.WHITE);
            }
            caption("Wallpaper effect");
            effectThumbStrip();
            if (b.getInt("texture") > 0) level("Intensity", "texturePower", 55);
            LinearLayout depthRow = line();
            button(depthRow, "Depth cutout  ·  " + (b.getBoolean("depth") ? "On" : "Off"), b.getBoolean("depth"), () -> {
                callMethod(modal, "dismiss");
                panel.postDelayed(() -> panel.depth.choose(panel::invalidate), 320);
            });
            if (b.getBoolean("depth") && !b.getString("mask", "").isEmpty()) level("Depth", "cutAmount", 100);
            toggle("Tilt wallpaper", "tilt", null);
            if (b.getInt("tilt") == 1) level("Tilt range", "tiltPower", 48);
        } else {
            content.addView(leftNote("Live video wallpaper keeps its original motion. Pick any HyperOS wallpaper below to preview."));
        }

        caption("HyperOS wallpapers  ·  " + Wallpapers.all().size() + " built-in");
        HorizontalScrollView cats = new HorizontalScrollView(context);
        cats.setHorizontalScrollBarEnabled(false);
        LinearLayout chipRow = row();
        cats.addView(chipRow);
        for (String cat : Wallpapers.CATEGORIES) {
            boolean sel = cat.equals(wallCategory);
            TextView chip = label(cat, 12.2f, sel ? pal.accentOn : pal.textPrimary, sel);
            chip.setBackground(Miuix.round(context, sel ? pal.accent : pal.surfaceAlt, 99));
            chip.setPadding(dp(12), dp(6), dp(12), dp(6));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, dp(32));
            lp.rightMargin = dp(6);
            chip.setOnClickListener(v -> { wallCategory = cat; scheduleRender(); });
            chipRow.addView(chip, lp);
        }
        content.addView(cats, new LinearLayout.LayoutParams(-1, dp(38)));

        HorizontalScrollView gallery = new HorizontalScrollView(context);
        gallery.setHorizontalScrollBarEnabled(false);
        LinearLayout gRow = row();
        gallery.addView(gRow);
        List<Wallpapers.Entry> entries = Wallpapers.inCategory(wallCategory);
        for (Wallpapers.Entry entry : entries) {
            boolean active = previewedWall != null && previewedWall.relPath.equals(entry.relPath);
            FrameLayout card = new FrameLayout(context);
            card.setBackground(cardBg(pal.surfaceAlt, 14, active));
            card.setPadding(dp(2.5f), dp(2.5f), dp(2.5f), dp(2.5f));
            ImageView iv = new ImageView(context);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setBackground(Miuix.round(context, pal.surface, 11));
            iv.setClipToOutline(true);
            card.addView(iv, new FrameLayout.LayoutParams(-1, -1));
            if (entry.hasMask()) {
                TextView tag = Miuix.statusPill(context, "Depth", Color.WHITE, 0xA6000000);
                tag.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f);
                tag.setPadding(dp(5), dp(2), dp(5), dp(2));
                FrameLayout.LayoutParams tlp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
                tlp.setMargins(dp(5), dp(5), 0, 0);
                card.addView(tag, tlp);
            }
            TextView cap = label(entry.label, 10, Color.WHITE, true);
            cap.setBackground(Miuix.round(context, 0x99000000, 8));
            cap.setPadding(dp(5), dp(2), dp(5), dp(2));
            FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            clp.bottomMargin = dp(5);
            card.addView(cap, clp);
            THUMB_POOL.execute(() -> {
                Bitmap thumb = Wallpapers.thumb(entry, dp(88));
                if (thumb != null) iv.post(() -> {
                    if (iv.isAttachedToWindow()) iv.setImageBitmap(thumb);
                });
            });
            card.setOnClickListener(v -> previewWallpaper(entry));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(78), dp(112));
            lp.rightMargin = dp(8);
            gRow.addView(card, lp);
        }
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(-1, dp(120));
        glp.topMargin = dp(8);
        content.addView(gallery, glp);

        if (previewedWall != null) {
            LinearLayout actions = line();
            button(actions, "Restore current", false, () -> {
                previewedWall = null;
                panel.bg = originalBg;
                panel.dial.live = originalLive;
                panel.dial.mask.editing = null;
                panel.invalidate();
                scheduleRender();
            });
            button(actions, "Set as lock wallpaper", true, () -> confirmApplyWallpaper(previewedWall));
        }
        content.setPadding(0, 0, 0, dp(16));
    }

    private void previewWallpaper(Wallpapers.Entry entry) {
        previewedWall = entry;
        Toast.makeText(context, "Previewing " + entry.label, Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            Bitmap full = Wallpapers.decodePreview(entry.relPath, 1440);
            Bitmap mask = entry.hasMask() ? Wallpapers.loadMaskAlpha(entry) : null;
            panel.post(() -> {
                if (full == null || previewedWall != entry) return;
                panel.dial.live = false;
                panel.bg = full;
                if (mask != null) {
                    panel.b.putBoolean("depth", true);
                    panel.b.putString("mask", DepthMask.pack(mask));
                    panel.b.putInt("maskId", DepthMask.fingerprint(full));
                    mask.recycle();
                } else {
                    panel.b.remove("mask");
                }
                panel.invalidate();
                scheduleRender();
            });
        }, "WallPrev").start();
    }

    private void confirmApplyWallpaper(Wallpapers.Entry entry) {
        Miuix.confirm(context, "Set lock screen wallpaper",
            "Replace the current lock screen wallpaper with " + entry.label + "?",
            "Apply", () -> new Thread(() -> {
                boolean ok = Wallpapers.applyLockWallpaper(context, entry);
                panel.post(() -> Toast.makeText(context,
                    ok ? entry.label + " applied to lock screen" : "Unable to apply wallpaper",
                    Toast.LENGTH_SHORT).show());
                if (ok) panel.post(() -> {
                    originalBg = panel.bg;
                    originalLive = false;
                    previewedWall = null;
                    b.putInt("maskWallpaper", -1);
                    scheduleRender();
                });
            }, "WallApply").start());
    }

    private void effectThumbStrip() {
        if (panel.bg == null || panel.bg.isRecycled() || panel.bg.getConfig() == Bitmap.Config.HARDWARE) return;
        if (smallBgSource != panel.bg || smallBg == null || smallBg.isRecycled()) {
            smallBgSource = panel.bg;
            int w = 96, h = 128;
            smallBg = Bitmap.createScaledBitmap(panel.bg, w, h, true);
        }
        HorizontalScrollView sc = new HorizontalScrollView(context);
        sc.setHorizontalScrollBarEnabled(false);
        LinearLayout row = row();
        sc.addView(row);
        int cur = b.getInt("texture");
        for (int i = 0; i < PhotoStyle.NAMES.length; i++) {
            final int k = i;
            boolean sel = k == cur;
            LinearLayout wrap = col();
            wrap.setGravity(Gravity.CENTER_HORIZONTAL);
            FrameLayout box = new FrameLayout(context);
            box.setBackground(cardBg(pal.surfaceAlt, 14, sel));
            box.setPadding(dp(2.5f), dp(2.5f), dp(2.5f), dp(2.5f));
            View preview = new View(context) {
                final PhotoStyle.Filter fx = new PhotoStyle.Filter();
                final Bundle cfg = new Bundle();
                @Override protected void onDraw(Canvas c) {
                    if (smallBg == null || smallBg.isRecycled()) return;
                    cfg.putInt("texture", k);
                    cfg.putInt("texturePower", k == 0 ? 0 : 75);
                    int save = c.save();
                    Path clip = new Path();
                    clip.addRoundRect(0, 0, getWidth(), getHeight(), dp(11), dp(11), Path.Direction.CW);
                    c.clipPath(clip);
                    if (!fx.draw(c, smallBg, getWidth(), getHeight(), cfg)) {
                        c.drawBitmap(smallBg, null, DepthMask.crop(smallBg, getWidth(), getHeight()), new Paint(3));
                    }
                    c.restoreToCount(save);
                }
            };
            box.addView(preview, new FrameLayout.LayoutParams(-1, -1));
            wrap.addView(box, new LinearLayout.LayoutParams(dp(64), dp(80)));
            TextView lbl = label(PhotoStyle.NAMES[k], 10.5f, sel ? pal.accent : pal.textSecondary, sel);
            lbl.setSingleLine(true);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(-1, dp(18));
            tlp.topMargin = dp(3);
            wrap.addView(lbl, tlp);
            wrap.setOnClickListener(v -> update(() -> b.putInt("texture", k)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(68), dp(104));
            lp.rightMargin = dp(7);
            row.addView(wrap, lp);
        }
        content.addView(sc, new LinearLayout.LayoutParams(-1, dp(108)));
        sc.post(() -> sc.scrollTo(Math.max(0, cur * dp(75) - sc.getWidth() / 2 + dp(35)), 0));
    }

    private void renderWidgets() {
        LinearLayout slots = row();
        for (int i = 0; i < 3; i++) {
            final int k = i;
            boolean sel = panel.widget == k;
            TextView t = label("Slot " + (i + 1), 13.5f, sel ? pal.accentOn : pal.textPrimary, true);
            t.setBackground(Miuix.round(context, sel ? pal.accent : pal.surfaceAlt, 14));
            t.setOnClickListener(v -> { panel.widget = k; scheduleRender(); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(36), 1f);
            lp.setMargins(dp(3), dp(4), dp(3), dp(6));
            slots.addView(t, lp);
        }
        body.addView(slots);

        ScrollView sc = new ScrollView(context);
        LinearLayout choices = col();
        choices.setBackground(Miuix.round(context, pal.surface, 16));
        sc.addView(choices);
        String key = "slot" + panel.widget;
        for (int i = 0; i < GlassDial.CHOICES.length; i++) {
            final int k = i;
            boolean sel = b.getInt(key) == i;
            LinearLayout item = row();
            item.setPadding(dp(16), 0, dp(16), 0);
            TextView tv = label(GlassDial.CHOICES[i], 14.5f, sel ? pal.accent : pal.textPrimary, sel);
            tv.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            item.addView(tv, new LinearLayout.LayoutParams(0, -1, 1f));
            if (sel) item.addView(label("✓", 15, pal.accent, true));
            item.setOnClickListener(v -> update(() -> b.putInt(key, k)));
            choices.addView(item, new LinearLayout.LayoutParams(-1, dp(38)));
        }
        body.addView(sc, new LinearLayout.LayoutParams(-1, dp(104)));

        String prefix = panel.getWidth() > panel.getHeight() ? "column" : "row";
        LinearLayout controls = row();
        controls.addView(label("Size", 13, pal.textPrimary, true), new LinearLayout.LayoutParams(dp(42), -1));
        int curSize = b.getInt(prefix + "Size", DialLayout.widgetDefault(prefix + "Size"));
        TextView val = label(curSize + "%", 12, pal.accent, true);
        val.setFontFeatureSettings("tnum");
        Miuix.MiuixSlider bar = newSlider(55, 120, curSize, (n, done) -> {
            b.putInt(prefix + "Size", n);
            val.setText(n + "%");
            panel.invalidate();
        });
        controls.addView(bar, new LinearLayout.LayoutParams(0, dp(34), 1f));
        controls.addView(val, new LinearLayout.LayoutParams(dp(44), -1));
        TextView reset = label("Reset", 13, pal.accent, true);
        reset.setOnClickListener(v -> update(() -> {
            for (String s : new String[]{"X", "Y", "Size"}) b.remove(prefix + s);
        }));
        controls.addView(reset, new LinearLayout.LayoutParams(dp(50), -1));
        body.addView(controls, new LinearLayout.LayoutParams(-1, dp(46)));

        toggle("Glass widgets", "widgetGlass", null);
        toggleBool("Hide unavailable widgets", b.getBoolean("hideMissing", true), on -> update(() -> b.putBoolean("hideMissing", on)));
        body.addView(leftNote("Drag widgets directly in the preview to reposition."));
    }

    private void renderMore() {
        makeScroll(moreScroll, y -> moreScroll = y);
        caption("Layout");
        toggle("Separate portrait and landscape", "side", null);
        LinearLayout positions = line();
        button(positions, "Signature  ›", false, this::signature);
        button(positions, "Reset all", false, () -> Miuix.confirm(context, "Reset clock style",
            "Restore default clock layout, colours, widgets, and shortcuts for this card?", "Reset",
            () -> update(() -> Studio.reset(b))));

        caption("Living lock screen");
        LinearLayout demo = line();
        button(demo, "Preview wake", false, () -> play(false));
        button(demo, "Preview alert", false, () -> play(true));
        toggle("Cinematic wake and unlock", "wake", null);
        toggle("Make room for music and alerts", "responsive", null);
        toggle("Album colours", "musicTint", null);
        level("Liquid glass", "liquid", 0);
        if (b.getInt("widgetGlass", 1) == 1) {
            level("Widget tint", "widgetTint", 46);
            level("Widget corners", "widgetRadius", 58);
        }

        caption("Lock screen shortcuts");
        LinearLayout shortcuts = line();
        shortcut(shortcuts, "Left", "shortcutL");
        shortcut(shortcuts, "Right", "shortcutR");
        toggle("Monochrome shortcut icons", "shortcutMono", null);
        content.setPadding(0, 0, 0, dp(16));
    }

    void effects(boolean digital) {
        HorizontalScrollView sc = new HorizontalScrollView(context);
        sc.setHorizontalScrollBarEnabled(false);
        LinearLayout line = row();
        sc.addView(line);
        int current = ClockFinish.mode(b);
        if (!digital && current == ClockFinish.OVERLAP) current = ClockFinish.SOLID;
        for (int i = 0; i < ClockFinish.MODES.length; i++) {
            if (!digital && i == ClockFinish.OVERLAP) continue;
            final int k = i;
            boolean sel = i == current;
            TextView v = label(ClockFinish.MODES[i], 13, sel ? pal.accent : pal.textPrimary, sel);
            v.setBackground(cardBg(sel ? pal.surfaceSelected : pal.surfaceAlt, 14, sel));
            v.setPadding(dp(14), 0, dp(14), 0);
            v.setOnClickListener(btn -> update(() -> b.putInt("finish", k)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, dp(38));
            lp.rightMargin = dp(7);
            line.addView(v, lp);
        }
        content.addView(sc, new LinearLayout.LayoutParams(-1, dp(44)));
    }

    void caption(String title) {
        TextView v = Miuix.text(context, title, 12.2f, pal.textSecondary, true);
        v.setPadding(dp(6), dp(10), 0, dp(5));
        content.addView(v);
    }

    private TextView leftNote(String str) {
        TextView t = Miuix.text(context, str, 11.5f, pal.textTertiary, false);
        t.setPadding(dp(6), dp(4), dp(6), dp(4));
        return t;
    }

    private Miuix.MiuixSlider newSlider(int min, int max, int val, Miuix.OnSlide cb) {
        Miuix.MiuixSlider s = new Miuix.MiuixSlider(context, pal, min, max, val);
        boolean[] marked = {false};
        s.setListener((v, done) -> {
            if (!marked[0]) {
                panel.history.mark(b);
                marked[0] = true;
                syncHistoryButtons();
            }
            cb.onValue(v, done);
            if (done) {
                marked[0] = false;
                syncHistoryButtons();
            }
        });
        return s;
    }

    private void levelSlider(int min, int max, int value, String unit, boolean showSign, java.util.function.IntConsumer apply) {
        LinearLayout line = row();
        TextView val = label((showSign && value > 0 ? "+" : "") + value + unit, 12.5f, pal.accent, true);
        val.setFontFeatureSettings("tnum");
        line.addView(label("A", showSign ? 14 : 13, pal.textSecondary, false), new LinearLayout.LayoutParams(dp(26), -1));
        Miuix.MiuixSlider bar = newSlider(min, max, value, (v, done) -> {
            val.setText((showSign && v > 0 ? "+" : "") + v + unit);
            apply.accept(v);
        });
        line.addView(bar, new LinearLayout.LayoutParams(0, dp(36), 1f));
        TextView hi = label("A", showSign ? 18 : 21, pal.textSecondary, true);
        line.addView(hi, new LinearLayout.LayoutParams(dp(26), -1));
        line.addView(val, new LinearLayout.LayoutParams(dp(50), -1));
        content.addView(line, new LinearLayout.LayoutParams(-1, dp(44)));
    }

    // Sample only on selection. The size slider and drag handle remain unrestricted.
    private void suggestSize(int layout) {
        if (layout != Faces.SPIRE && layout != Faces.MARGIN) return;
        int w = panel.getWidth(), h = panel.getHeight();
        if (w <= 0 || h <= 0 || panel.bg == null || panel.bg.isRecycled()) return;
        Bitmap mask = panel.dial.mask.get(b, panel.bg);
        if (mask == null) return;
        RectF crop = DepthMask.crop(panel.bg, w, h);
        float top = h * (w > h ? .105f : .135f) + 35 * Math.min(h / 800f, w / 440f);
        float base = DialLayout.stackHeight(w, h);
        int size = b.getInt("immersiveSize", 100);
        for (int pass = 0; pass < 2; pass++) {
            float extent = DialLayout.scaled(base, h * .74f, size / 100f);
            float x = layout == Faces.MARGIN ? w * .075f + extent * .13f : w * .5f;
            for (int step = 1; step <= 64; step++) {
                float y = extent * step / 64;
                int r = Math.max(0, Math.min(255, (int) ((top + y - crop.top) * 256 / crop.height())));
                int solid = 0;
                for (int j = -4; j <= 4; j++) {
                    int col = Math.max(0, Math.min(255, (int) ((x + j * extent * .03f - crop.left) * 256 / crop.width())));
                    if (Color.alpha(mask.getPixel(col, r)) >= 128) solid++;
                }
                if (solid >= 3) {
                    size = DialLayout.fitStack(size, base, y);
                    break;
                }
            }
        }
        b.putInt("immersiveSize", size);
    }

    void strip(String key, int count, int width, int height) {
        HorizontalScrollView sc = new HorizontalScrollView(context);
        sc.setHorizontalScrollBarEnabled(false);
        LinearLayout group = row();
        sc.addView(group);
        boolean minutes = key.equals("minutes"), swatch = minutes || key.equals("tint");
        int index = minutes ? b.getInt(key, -1) + 1 : b.getInt(key);
        if (key.equals("layout")) {
            for (int j = 0; j < ORDER.length; j++) if (index == ORDER[j]) { index = j; break; }
        }
        final int scrollIndex = index;
        for (int i = 0; i < count; i++) {
            final int k = minutes ? i - 1 : key.equals("layout") ? ORDER[i] : i;
            boolean selected = index == i && !(key.equals("font") && b.getInt("customFont") == 1) && !(key.equals("tint") && b.getInt("adaptive") == 1);
            boolean labeled = key.equals("layout") || key.equals("font");
            LinearLayout cellWrap = col();
            cellWrap.setGravity(Gravity.CENTER_HORIZONTAL);
            int boxH = labeled ? height - 20 : height;
            FrameLayout tile = new FrameLayout(context);
            tile.setSelected(selected);
            tile.setBackground(cardBg(swatch ? 0 : pal.surfaceAlt, swatch ? 99 : 16, selected));
            View inner;
            String captionText = null;
            if (key.equals("layout")) {
                captionText = Faces.LAYOUT_NAMES[k];
                inner = new View(context) {
                    final GlassDial mini = new GlassDial();
                    final Bundle style = new Bundle();
                    @Override protected void onDraw(Canvas c) {
                        style.putBoolean("immersive", true);
                        style.putBoolean("sample", true);
                        style.putInt("layout", k);
                        style.putInt("font", Faces.FONTS[k]);
                        style.putInt("tint", 1);
                        style.putInt("immersiveSize", 100);
                        mini.draw(c, context, getWidth(), getHeight(), style, null, 0, getHeight(), new String[]{"", "80", "", "", "—", "", ""}, false);
                    }
                };
                inner.setBackground(Miuix.round(context, pal.dark ? 0xFF282A30 : 0xFF232732, 12));
                inner.setContentDescription(captionText);
            } else if (key.equals("font")) {
                captionText = Faces.FONT_NAMES[k];
                inner = new View(context) {
                    final Paint paint = new Paint(3);
                    final Path digits = new Path();
                    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
                        digits.reset();
                        paint.setColor(pal.textPrimary);
                        if (k == 0) {
                            ImmersiveDigits.add(digits, "35:00", 278, 0, 556, 520);
                            Path clip = new Path();
                            clip.addRect(-4, -4, 250, 525, Path.Direction.CW);
                            digits.op(clip, Path.Op.INTERSECT);
                        } else {
                            paint.setTextSize(200);
                            paint.setTypeface(Faces.font(k, 0));
                            paint.getTextPath("35", 0, 2, 0, 0, digits);
                        }
                        RectF src = new RectF();
                        digits.computeBounds(src, true);
                        if (!src.isEmpty()) {
                            Matrix m = new Matrix();
                            m.setRectToRect(src, new RectF(w * .14f, h * .18f, w * .86f, h * .82f), Matrix.ScaleToFit.CENTER);
                            digits.transform(m);
                        }
                    }
                    @Override protected void onDraw(Canvas c) { c.drawPath(digits, paint); }
                };
                inner.setBackground(Miuix.round(context, pal.surface, 12));
                inner.setContentDescription(captionText);
            } else if (key.equals("outline")) {
                inner = new View(context) {
                    final Paint p = new Paint(3);
                    @Override protected void onDraw(Canvas canvas) {
                        p.setColor(pal.textPrimary);
                        p.setTextAlign(Paint.Align.CENTER);
                        p.setTextSize(getWidth() * .29f);
                        p.setTypeface(Typeface.DEFAULT_BOLD);
                        p.setStrokeWidth(dp(1));
                        p.setStrokeJoin(Paint.Join.ROUND);
                        float y = (getHeight() - p.ascent() - p.descent()) * .5f;
                        for (int j = 0; j < 2; j++) {
                            p.setStyle((k & (1 << j)) == 0 ? Paint.Style.FILL : Paint.Style.STROKE);
                            canvas.drawText(j == 0 ? "05" : "36", getWidth() * (j == 0 ? .31f : .69f), y, p);
                        }
                    }
                };
                inner.setBackground(Miuix.round(context, pal.surfaceAlt, 12));
                inner.setContentDescription(new String[]{"Filled", "Outline hours", "Outline minutes", "Outline both"}[k]);
            } else {
                String lbl = k < 0 ? "=" : k == 0 ? "A" : "";
                int fg = (k == 1 || k == 6 || k == 11 || k == 16 || k == 3 || k == 9 || k == 10 || k == 15) ? 0xFF1A1B20 : Color.WHITE;
                inner = label(lbl, 15, k > 0 ? fg : pal.textPrimary, true);
                int cBg = k > 0 ? Faces.COLORS[k] : pal.surfaceAlt;
                GradientDrawable dot = Miuix.round(context, cBg, 99);
                dot.setStroke(Math.max(1, dp(0.7f)), pal.divider);
                inner.setBackground(dot);
                inner.setContentDescription(k < 0 ? "Match hours" : Faces.COLOR_NAMES[k]);
            }
            tile.setContentDescription(inner.getContentDescription());
            tile.setPadding(dp(swatch ? 4 : 3), dp(swatch ? 4 : 3), dp(swatch ? 4 : 3), dp(swatch ? 4 : 3));
            tile.addView(inner, new FrameLayout.LayoutParams(-1, -1));
            cellWrap.addView(tile, new LinearLayout.LayoutParams(dp(width), dp(boxH)));
            if (captionText != null) {
                TextView cap = label(captionText, 10.8f, selected ? pal.accent : pal.textSecondary, selected);
                cap.setSingleLine(true);
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(dp(width), dp(18));
                clp.topMargin = dp(3);
                cellWrap.addView(cap, clp);
            }
            cellWrap.setOnClickListener(v -> {
                panel.history.mark(b);
                if (key.equals("tint")) b.putInt("adaptive", 0);
                if (key.equals("font") || key.equals("layout")) b.putInt("customFont", 0);
                if (key.equals("layout") && k != b.getInt("layout")) suggestSize(k);
                if (swatch && b.getInt("finish", -1) < 0) b.putInt("finish", ClockFinish.mode(b));
                b.putInt(key, k);
                if (key.equals("font") || key.equals("layout")) b.putInt("stroke", 0);
                if (key.equals("layout")) {
                    b.putInt("font", Faces.FONTS[k]);
                    b.putInt("offset", 0);
                    b.remove("clockX");
                    b.remove("clockY");
                }
                panel.invalidate();
                scheduleRender();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(width), dp(height));
            lp.rightMargin = dp(swatch ? 6 : 8);
            group.addView(cellWrap, lp);
        }
        content.addView(sc, new LinearLayout.LayoutParams(-1, dp(height + 2)));
        sc.post(() -> sc.scrollTo(Math.max(0, scrollIndex * dp(width + (swatch ? 6 : 8)) - sc.getWidth() / 2 + dp(width) / 2), 0));
    }

    private void update(Runnable change) {
        panel.history.mark(b);
        change.run();
        panel.invalidate();
        scheduleRender();
    }

    private void toggleBool(String title, boolean initial, Miuix.OnToggle cb) {
        View row = Miuix.switchRow(context, pal, title, null, initial, cb);
        row.setPadding(dp(8), dp(6), dp(8), dp(6));
        row.setMinimumHeight(dp(44));
        content.addView(row);
    }

    private void toggle(String title, String key, Runnable on) {
        toggleBool(title, b.getInt(key, Studio.def(key)) != 0, state -> update(() -> {
            if (key.equals("side")) Studio.separate(b, state ? Studio.side(panel.getWidth(), panel.getHeight()) : 0);
            else b.putInt(key, state ? 1 : 0);
            if (state && on != null) on.run();
        }));
    }

    private TextView button(LinearLayout line, String title, boolean selected, Runnable click) {
        TextView v = label(title, 12.8f, selected ? pal.accent : pal.textPrimary, true);
        v.setSingleLine(true);
        v.setBackground(cardBg(selected ? pal.surfaceSelected : pal.surfaceAlt, 14, selected));
        v.setPadding(dp(10), 0, dp(10), 0);
        v.setOnClickListener(x -> click.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(40), 1f);
        lp.setMargins(dp(3), dp(3), dp(3), dp(3));
        line.addView(v, lp);
        return v;
    }

    private LinearLayout line() {
        LinearLayout l = row();
        content.addView(l, new LinearLayout.LayoutParams(-1, dp(46)));
        return l;
    }

    private void level(String title, String key, int initial) {
        LinearLayout l = row();
        l.addView(Miuix.text(context, title, 13, pal.textPrimary, true), new LinearLayout.LayoutParams(dp(104), -1));
        int cur = b.getInt(key, initial);
        TextView value = label(cur + "%", 12, pal.accent, true);
        value.setFontFeatureSettings("tnum");
        Miuix.MiuixSlider slider = newSlider(0, 100, cur, (n, done) -> {
            b.putInt(key, n);
            value.setText(n + "%");
            if (key.equals("liquid")) b.putInt("finish", ClockFinish.GLASS);
            panel.postInvalidateOnAnimation();
        });
        l.addView(slider, new LinearLayout.LayoutParams(0, dp(34), 1f));
        l.addView(value, new LinearLayout.LayoutParams(dp(46), -1));
        content.addView(l, new LinearLayout.LayoutParams(-1, dp(42)));
    }

    private AlertDialog.Builder dialog() {
        int theme = pal.dark ? android.R.style.Theme_DeviceDefault_Dialog_Alert : android.R.style.Theme_DeviceDefault_Light_Dialog_Alert;
        return new AlertDialog.Builder(context, theme);
    }

    private void signature() {
        EditText input = new EditText(dialog().getContext());
        input.setSingleLine();
        input.setHint("A line below the clock");
        input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(48)});
        input.setText(b.getString("signature", ""));
        input.selectAll();
        FrameLayout box = new FrameLayout(context);
        box.setPadding(dp(22), dp(8), dp(22), 0);
        box.addView(input, new FrameLayout.LayoutParams(-1, -2));
        dialog().setTitle("Signature").setView(box)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Done", (d, n) -> update(() -> b.putString("signature", input.getText().toString().trim())))
            .show();
    }

    private void shortcut(LinearLayout l, String title, String key) {
        int idx = Math.max(0, Math.min(QuickActions.names.length - 1, b.getInt(key)));
        button(l, title + "  ·  " + QuickActions.names[idx], false, () ->
            dialog().setTitle(title + " shortcut")
                .setSingleChoiceItems(QuickActions.names, idx, (d, n) -> {
                    d.dismiss();
                    update(() -> b.putInt(key, n));
                }).show());
    }

    private void play(boolean alert) {
        callMethod(modal, "dismiss");
        panel.postDelayed(() -> panel.replay(alert), 380);
    }
}
