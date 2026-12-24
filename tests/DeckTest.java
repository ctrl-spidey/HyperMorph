package dev.spider.hypermorph;

public final class DeckTest {
    public static void main(String[] args) {
        // 1. Standard 1..60 task geometry, bounds, 3D fan clearance & dynamic tuck
        for (int count = 1; count <= 60; count++) for (int focus = 0; focus < count; focus++) {
            DeckMath.Order order = new DeckMath.Order();
            order.reset(count);
            int mask = 0;
            for (int i = 0; i < count; i++) {
                int slot = order.slot(i, focus);
                assert (slot == 0) == (i == focus);
                if (slot < 0) continue;
                assert slot <= 4 && (mask & (1 << slot)) == 0;
                mask |= 1 << slot;
                assert DeckMath.delay(i) <= 110;
                for (boolean wide : new boolean[]{false, true}) for (boolean top : new boolean[]{false, true}) {
                    float x = DeckMath.x(slot, count, top, wide);
                    float y = DeckMath.y(slot, count, top, wide);
                    float w = slot == 0 ? DeckMath.fraction(top, wide) : DeckMath.smallWidth(top, wide);
                    float h = slot == 0 ? DeckMath.maxHeroHeight(top, wide) : DeckMath.smallHeight(top, wide);
                    assert x + w / 2 < 1f : "right clipped " + slot + " " + wide + " " + top;
                    assert y - h / 2 > 0f && y + h / 2 < .875f : "y bounds failed " + slot + " " + wide + " " + top;
                    if (slot > 0) {
                        assert slot < Math.min(count, 5);
                        if (top) {
                            float mainTop = DeckMath.y(0, count, true, wide) - DeckMath.maxHeroHeight(true, wide) / 2;
                            assert y + h / 2 < mainTop : "top card overlaps hero";
                            if (slot > 1) {
                                assert x - DeckMath.x(slot - 1, count, true, wide) > w : "top cards overlap";
                            }
                        } else {
                            float mainLeft = DeckMath.x(0, count, false, wide) - DeckMath.fraction(false, wide) / 2;
                            float angle = DeckMath.tiltY(slot, count, false, wide);
                            float leftEdge = DeckMath.projectedLeftEdge(x, w, angle);
                            assert leftEdge > 0.01f : "side left clipped: " + leftEdge;
                            assert x < mainLeft : "side card center hidden behind hero";
                            for (float hw : new float[]{w * 3f, .70f, .74f, DeckMath.fraction(false, wide)}) {
                                float sx = DeckMath.sideCenterX(slot, count, wide, hw);
                                float sLeft = DeckMath.projectedLeftEdge(sx, w, angle);
                                float sRight = DeckMath.projectedRightEdge(sx, w, angle);
                                float hLeft = DeckMath.x(0, count, false, wide) - hw * .5f;
                                assert sLeft > 0.01f : "dynamic left clipped: " + sLeft;
                                assert sRight > hLeft : "dynamic gap for hw=" + hw + ": " + (hLeft - sRight);
                            }
                            if (slot > 1) {
                                assert y - DeckMath.y(slot - 1, count, false, wide) > h : "side cards overlap";
                            }
                        }
                    } else {
                        assert DeckMath.tiltX(slot, count, top, wide) == 0f;
                        assert DeckMath.tiltY(slot, count, top, wide) == 0f;
                    }
                }
            }
            assert Integer.bitCount(mask) == Math.min(5, count);
        }

        // 2. Scrollable strip + trailing/leading peek when > 5 tasks
        for (int n = 6; n <= 25; n++) {
            DeckMath.Order order = new DeckMath.Order();
            order.reset(n);
            assert order.maxStripScroll() == n - 5f;
            // At rest (stripScroll = 0): cards 1..4 are full (alpha 1), card 5 peeks (alpha = PEEK_ALPHA), no leading peek
            assert Math.abs(DeckMath.stripAlpha(order.relSlot(5, 0)) - DeckMath.PEEK_ALPHA) < .0001f : "trailing peek missing";
            assert Math.abs(DeckMath.stripScale(order.relSlot(5, 0)) - DeckMath.PEEK_SCALE) < .0001f : "trailing peek scale wrong";
            assert Float.isNaN(order.relSlot(Math.min(n - 1, 7), 0)) || n <= 7 : "far offscreen task should be hidden";

            // Scroll to end: leading peek is at index == maxS (stripIndex == maxS - 1 -> relSlot 0.0)
            float maxS = order.maxStripScroll();
            order.setStripScroll(maxS);
            assert Math.abs(DeckMath.stripAlpha(order.relSlot((int) maxS, 0)) - DeckMath.PEEK_ALPHA) < .0001f : "leading peek missing at end";
            assert DeckMath.stripAlpha(order.relSlot(n - 1, 0)) == 1f : "last task should be fully visible at end";

            // Tapping a scrolled visible card swaps cleanly with hero without disturbing neighbours
            int picked = n - 2;
            float beforePicked = order.relSlot(picked, 0);
            assert beforePicked >= 1f && beforePicked <= 4f;
            assert order.begin(0, picked);
            assert order.exchangeRelSlot(picked, true) == 0f;
            assert Math.abs(order.exchangeRelSlot(0, true) - beforePicked) < .001f;
            // All other cards stay frozen
            for (int j = 1; j < n; j++) {
                if (j == picked) continue;
                float r0 = order.exchangeRelSlot(j, false);
                float r1 = order.exchangeRelSlot(j, true);
                assert (Float.isNaN(r0) && Float.isNaN(r1)) || Math.abs(r0 - r1) < .0001f;
            }
            order.finish();
            assert order.relSlot(picked, picked) == 0f;
            assert Math.abs(order.relSlot(0, picked) - beforePicked) < .001f;
        }

        // 3. Direct exchange permutation invariants for 2..40 tasks
        for (int n = 2; n <= 40; n++) {
            DeckMath.Order order = new DeckMath.Order();
            order.reset(n);
            for (int a = 0; a < Math.min(n, 10); a++) for (int b = 0; b < n; b++) {
                if (a == b) continue;
                float rb = order.relSlot(b, a);
                if (Float.isNaN(rb) || rb < 1f || rb > 4f) continue;
                assert order.begin(a, b);
                for (int frame = 0; frame <= 10; frame++) {
                    float pos = DeckMath.mix(a, b, frame / 10f);
                    assert order.exchanging(pos);
                    assert Math.abs(order.progress(pos) - frame / 10f) < .0001f;
                }
                order.finish();
                assert !order.exchanging(b);
            }
        }

        // 4. Rubber-band and snap bounds
        DeckMath.Order rb = new DeckMath.Order();
        rb.reset(10);
        assert rb.rubberBand(-1f) < 0f && rb.rubberBand(-1f) > -1f;
        assert rb.rubberBand(10f) > 5f && rb.rubberBand(10f) < 10f;
        assert rb.clampStripScroll(-5f) == 0f;
        assert rb.clampStripScroll(99f) == 5f;

        for (int n = 1; n <= 40; n++) {
            float step = 1.12f;
            for (int i = 0; i < n; i++) {
                float s = -i * step;
                assert DeckMath.snap(s + .3f, step, n) == s;
                assert DeckMath.snap(s - .3f, step, n) == s;
            }
            assert DeckMath.snap(-500, step, n) == -(n - 1) * step;
        }

        assert DeckMath.exchangeEase(0f) == 0f;
        assert Math.abs(DeckMath.exchangeEase(1f) - 1f) < .0001f;
        assert Math.abs(DeckMath.exchangeEase(.5f) - .5f) < .0001f;
        assert DeckMath.exchangeEase(.1f) < DeckMath.ease(.1f);
        assert DeckMath.exchangeEase(.9f) > DeckMath.ease(.9f);
        for (int i = 1; i <= 20; i++) {
            assert DeckMath.exchangeEase(i / 20f) > DeckMath.exchangeEase((i - 1) / 20f);
        }
        assert DeckMath.morphProgress(200f, 1000f, 200f) == 0f;
        assert Math.abs(DeckMath.morphProgress(200f, 1000f, 600f) - .5f) < .0001f;
        assert DeckMath.morphProgress(200f, 1000f, 1050f) == 1f;
        assert DeckMath.morphProgress(1000f, 200f, 600f) == .5f;
        assert DeckMath.morphProgress(500f, 500f, 500f) == 1f;

        // 5. Scroll position preserved/clamped on single task dismiss
        DeckMath.Order dismissOrder = new DeckMath.Order();
        dismissOrder.reset(8);
        dismissOrder.setStripScroll(dismissOrder.maxStripScroll()); // 3.0
        dismissOrder.check(7);
        assert dismissOrder.stripScroll() == 2f : "scroll should clamp cleanly on dismiss";
        dismissOrder.check(5);
        assert dismissOrder.stripScroll() == 0f : "scroll should return to 0 at <= 5 tasks";

        // 6. Hero width/height morph helper consistency
        for (boolean wide : new boolean[]{false, true}) for (boolean top : new boolean[]{false, true}) {
            int bw = wide ? 2560 : 1600, bh = wide ? 1600 : 2560;
            float hw = DeckMath.heroWidth(bw, bh, (float) bh / bw, top, wide);
            float hh = DeckMath.heroHeight(bw, bh, (float) bh / bw, top, wide);
            assert hw > 0 && hw <= bw * DeckMath.fraction(top, wide) + .1f;
            assert hh > 0 && hh <= bh * DeckMath.maxHeroHeight(top, wide) + .1f;
        }

        System.out.println("OriginOS 7 Workbench scrollable strip, peek deck, spine fan, tuck overlap, dismiss clamp and morph passed");
    }
}
