package dev.spider.hypermorph.fx;

/**
 * Pure-Java layout and physics math for HyperOS 4-style freestyle folders and widget stacks.
 * Zero Android framework dependencies so every invariant is host-JVM unit-testable.
 */
final class FreeGridMath {
    // Keep saved size ids stable.
    static final int SIZE_COMPACT = 0; // 1x1 visual 0.78x
    static final int SIZE_1X1 = 1;     // 1x1 stock
    static final int SIZE_2X1 = 2;     // 2x1 horizontal strip
    static final int SIZE_1X2 = 3;     // 1x2 vertical strip
    static final int SIZE_2X2 = 4;     // 2x2 large square (native FolderIcon2x2 when available)
    static final int SIZE_3X2 = 5;     // 3x2 wide card
    static final int SIZE_4X2 = 6;     // 4x2 panoramic card
    static final int SIZE_3X3 = 7;     // 3x3 extra large square
    static final int SIZE_2X2_DENSE = 8;
    static final int SIZE_4X2_DENSE = 9;
    static final int SIZE_COUNT = 10;
    static final int STACK_LIMIT = 10;

    static final int[] SPAN_X = {1, 1, 2, 1, 2, 3, 4, 3, 2, 4};
    static final int[] SPAN_Y = {1, 1, 1, 2, 2, 2, 2, 3, 2, 2};
    static final int[] ICON_COLS = {1, 1, 3, 1, 2, 3, 5, 3, 3, 6};
    static final int[] ICON_ROWS = {1, 1, 1, 3, 2, 2, 2, 3, 3, 3};
    static final int[] PRESETS = {SIZE_1X1, SIZE_2X1, SIZE_1X2, SIZE_2X2,
        SIZE_2X2_DENSE, SIZE_4X2, SIZE_4X2_DENSE};

    static boolean dense(int size) {
        return size == SIZE_2X2_DENSE || size == SIZE_4X2_DENSE;
    }

    static int snap(float x, float y, int current, boolean dense) {
        int best = current;
        float distance = hypot(x - spanX(current), y - spanY(current));
        for (int size : PRESETS) {
            if (spanX(size) >= 2 && spanY(size) == 2 && dense(size) != dense) continue;
            float score = hypot(x - spanX(size), y - spanY(size)) + HYSTERESIS_CELLS;
            if (score < distance) {
                best = size;
                distance = score;
            }
        }
        return best;
    }

    static float friction(float delta, float range) {
        if (range <= 0 || !Float.isFinite(range) || !Float.isFinite(delta)) return 0;
        float t = Math.min(1f, Math.abs(delta) / range);
        return Math.copySign(range * t * (1f - t + t*t/3f), delta);
    }

    static boolean overlaps(float x, float y, float w, float h, float left, float top, float tw, float th) {
        if (w <= 0 || h <= 0 || tw <= 0 || th <= 0) return false;
        float dx = Math.min(x + w, left + tw) - Math.max(x, left);
        float dy = Math.min(y + h, top + th) - Math.max(y, top);
        return dx > 0 && dy > 0 && dx * dy > 0.25f * tw * th;
    }

    // HyperOS 4 folder morph constants (matched to CornerDraggableWrapper / FolderMorph).
    static final float FOLDER_RESPONSE = 0.40f;
    static final float FOLDER_DAMPING = 0.75f;
    static final float ICON_RESPONSE = 0.34f;
    static final float ICON_DAMPING = 0.78f;
    static final float PULL_CELLS = 0.18f;
    static final float HYSTERESIS_CELLS = 0.22f;

    // HyperOS 4 widget stack physics constants (matched to StackSwipe).
    static final float FOLLOW = 0.90f;
    static final float RADIUS_DP = 72f;
    static final float DRAG_SCALE = 0.96f;
    static final float COMMIT_FRACTION = 0.22f;
    static final float FLING_DP = 600f;
    static final float SWAP_TRAVEL = 0.50f;
    static final float SWAP_SCALE = 0.92f;
    static final float SWAP_RESPONSE = 0.42f;
    static final float SWAP_DAMPING = 0.92f;
    static final float RETURN_RESPONSE = 0.40f;
    static final float RETURN_DAMPING = 0.86f;
    static final float DECK_DX_DP = 8f;
    static final float DECK_DY_DP = 10f;
    static final float DECK_SCALE_STEP = 0.03f;
    static final float DECK_ALPHA_STEP = 0.18f;
    static final float DECK_BLUR_DP = 7f;
    static final int DECK_VISIBLE = 2;

    static int spanX(int size) {
        return SPAN_X[clampSize(size)];
    }

    static int spanY(int size) {
        return SPAN_Y[clampSize(size)];
    }

    static int iconCols(int size) {
        return ICON_COLS[clampSize(size)];
    }

    static int iconRows(int size) {
        return ICON_ROWS[clampSize(size)];
    }

    static int capacity(int size) {
        return iconCols(size) * iconRows(size);
    }

    static int clampSize(int size) {
        return size < 0 ? 0 : Math.min(SIZE_COUNT - 1, size);
    }

    static boolean isFreestyle(int size) {
        return size >= SIZE_2X1 && size < SIZE_COUNT;
    }

    /** True if a folder occupying (cellX, cellY) with target spans fits without colliding. */
    static boolean fits(int cellX, int cellY, int spanX, int spanY,
                        int cols, int rows, boolean[][] occupied,
                        int selfX, int selfY, int selfSpanX, int selfSpanY) {
        if (cellX < 0 || cellY < 0 || spanX < 1 || spanY < 1) return false;
        if (cellX + spanX > cols || cellY + spanY > rows) return false;
        if (occupied == null) return true;
        for (int y = cellY; y < cellY + spanY; y++) {
            for (int x = cellX; x < cellX + spanX; x++) {
                boolean isSelf = x >= selfX && x < selfX + selfSpanX
                    && y >= selfY && y < selfY + selfSpanY;
                if (!isSelf && y < occupied.length && x < occupied[y].length && occupied[y][x]) {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * Pick the nearest valid folder size for dragged span (rawSpanX, rawSpanY) with hysteresis
     * so dragging along a boundary never oscillates.
     */
    static int snapSize(float rawSpanX, float rawSpanY, int currentSize,
                        int cellX, int cellY, int cols, int rows, boolean[][] occupied,
                        int selfSpanX, int selfSpanY) {
        int cur = clampSize(currentSize);
        int best = cur;
        float curSx = spanX(cur), curSy = spanY(cur);
        boolean curFits = cur <= SIZE_1X1 || fits(cellX, cellY, (int) curSx, (int) curSy,
            cols, rows, occupied, cellX, cellY, selfSpanX, selfSpanY);
        float curDist = curFits ? hypot(rawSpanX - curSx, rawSpanY - curSy) : Float.MAX_VALUE;
        float bestDist = curDist;

        for (int s = SIZE_1X1; s < SIZE_COUNT; s++) {
            int sx = spanX(s), sy = spanY(s);
            if (s > SIZE_1X1 && !fits(cellX, cellY, sx, sy, cols, rows, occupied, cellX, cellY, selfSpanX, selfSpanY)) {
                continue;
            }
            float d = hypot(rawSpanX - sx, rawSpanY - sy);
            float bias = (s == cur) ? 0f : HYSTERESIS_CELLS;
            if (d + bias < bestDist) {
                bestDist = d;
                best = s;
            }
        }
        return best;
    }

    /** Soft elastic stretch past the snapped target edge, capped to +/- PULL_CELLS. */
    static float rubberPull(float deltaCells) {
        if (!Float.isFinite(deltaCells)) return 0f;
        return friction(deltaCells, 3f * PULL_CELLS);
    }

    /**
     * Compute direct-tap icon bounds [left, top, right, bottom] inside a card of (w x h).
     * When totalApps > capacity, the very last cell is reserved as a 2x2 mini-cluster trigger.
     */
    static void slotRect(int index, int size, float w, float h, float pad, float gap, float[] out) {
        int cols = iconCols(size);
        int rows = iconRows(size);
        float innerW = Math.max(1f, w - pad * 2f - gap * (cols - 1));
        float innerH = Math.max(1f, h - pad * 2f - gap * (rows - 1));
        float cellW = innerW / cols;
        float cellH = innerH / rows;
        float iconSize = Math.max(1f, Math.min(cellW, cellH) * 0.78f);
        int col = index % cols;
        int row = index / cols;
        float cx = pad + col * (cellW + gap) + cellW * 0.5f;
        float cy = pad + row * (cellH + gap) + cellH * 0.5f;
        out[0] = cx - iconSize * 0.5f;
        out[1] = cy - iconSize * 0.5f;
        out[2] = cx + iconSize * 0.5f;
        out[3] = cy + iconSize * 0.5f;
    }

    /** Sub-cell bounds [left, top, right, bottom] for the 2x2 mini-cluster preview icon. */
    static void miniRect(int subIndex, float clusterLeft, float clusterTop, float clusterSize, float[] out) {
        float gap = clusterSize * 0.08f;
        float cell = (clusterSize - gap) * 0.5f;
        int col = subIndex % 2;
        int row = subIndex / 2;
        float x = clusterLeft + col * (cell + gap);
        float y = clusterTop + row * (cell + gap);
        out[0] = x;
        out[1] = y;
        out[2] = x + cell;
        out[3] = y + cell;
    }

    /** True when the last slot should render a 2x2 mini-cluster instead of a single app icon. */
    static boolean needsCluster(int size, int appCount) {
        return appCount > capacity(size) && capacity(size) >= 2;
    }

    /** Pixel width/height of a folder spanning (spanX, spanY) cells. */
    static float spanPixels(int span, float cellSize, float gap) {
        return span * cellSize + Math.max(0, span - 1) * gap;
    }

    /** Critically/under-damped spring integration (state = [value, velocity]). Returns true if settled. */
    static boolean springStep(float[] state, float target, float response, float damping, float dt) {
        if (response <= 0f || dt <= 0f) {
            state[0] = target;
            state[1] = 0f;
            return true;
        }
        float clampedDt = Math.min(dt, 1f / 20f);
        float omega = (float) (2.0 * Math.PI / response);
        float k = omega * omega;
        float c = 2f * damping * omega;
        int sub = 4;
        float h = clampedDt / sub;
        float x = state[0], v = state[1];
        for (int i = 0; i < sub; i++) {
            float a = k * (target - x) - c * v;
            v += a * h;
            x += v * h;
        }
        if (Math.abs(target - x) < 0.002f && Math.abs(v) < 0.01f) {
            state[0] = target;
            state[1] = 0f;
            return true;
        }
        state[0] = x;
        state[1] = v;
        return false;
    }

    static float rubberDrag(float dy, float radiusPx) {
        float scaled = dy * FOLLOW;
        if (radiusPx <= 0f || Math.abs(scaled) <= radiusPx) return scaled;
        return Math.copySign(radiusPx + friction(Math.abs(scaled) - radiusPx, 2f * radiusPx), scaled);
    }

    static boolean flip(float dx, float dy, float velocity, float width, float height, float density) {
        float distance = hypot(friction(dx, width), friction(dy, height));
        float threshold = Math.min(72f * density, height * 0.17f);
        float speed = FLING_DP * density * (dy > 0 ? 1.15f : 1f);
        return height > 0 && dy != 0 && (distance >= threshold ||
            (Math.abs(velocity) >= speed && Math.signum(velocity) == Math.signum(dy)));
    }

    /** True when releasing a vertical stack drag should advance to next/previous widget. */
    static boolean shouldCommit(float dy, float vyPxPerSec, float heightPx, float density) {
        if (heightPx <= 0f) return false;
        if (Math.abs(dy) >= heightPx * COMMIT_FRACTION) return true;
        float flingPx = FLING_DP * Math.max(1f, density);
        return Math.abs(vyPxPerSec) >= flingPx && (dy == 0f || (dy > 0f) == (vyPxPerSec > 0f));
    }

    /**
     * Compute diagonal deck pose for background card depth (1 = immediate next card, 2 = third card).
     * out = [dxDp, dyDp (negative = upward), scale, alpha, blurDp].
     */
    static void deckPose(int depth, float reveal, float spread, float[] out) {
        float eff = Math.max(0f, depth - reveal);
        float spreadBoost = 1f + spread * 0.5f;
        out[0] = eff * DECK_DX_DP * spreadBoost;
        out[1] = -eff * DECK_DY_DP * spreadBoost;
        out[2] = Math.max(0.7f, 1f - eff * DECK_SCALE_STEP);
        out[3] = Math.max(0f, Math.min(1f, 1f - eff * DECK_ALPHA_STEP));
        out[4] = Math.max(0f, eff * DECK_BLUR_DP);
    }

    /** Same grid span check for drag-to-stack widget merging. */
    static boolean sameSpan(int sx1, int sy1, int sx2, int sy2) {
        return sx1 > 0 && sy1 > 0 && sx1 == sx2 && sy1 == sy2;
    }

    /** HyperOS 4 pre-stack guard: same span and strictly larger than 1x1 so shortcuts don't merge. */
    static boolean canStack(int sx1, int sy1, int sx2, int sy2) {
        return sameSpan(sx1, sy1, sx2, sy2) && sx1 * sy1 > 1;
    }

    /** True when a stack has dropped to 1 (or 0) cards and should dissolve back to standalone. */
    static boolean shouldDissolve(int cardCount) {
        return cardCount <= 1;
    }

    /**
     * HyperOS 4 neighbor reflow (makeEmptyCellsWithSpanForFolderResize):
     * Computes displaced (newCellX, newCellY) for every item overlapping a resized folder's
     * target footprint [fx, fy, fSpanX, fSpanY]. Returns null if the page has no room to relocate.
     *
     * itemBounds: each row is [cellX, cellY, spanX, spanY].
     * selfIndex: index of the resizing folder itself (skipped from displacement).
     * Returns: int[itemBounds.length][2] of target (x, y) for every item (unchanged if non-overlapping).
     */
    static int[][] computeReflow(int fx, int fy, int fSpanX, int fSpanY,
                                 int cols, int rows, int[][] itemBounds, int selfIndex) {
        if (selfIndex < 0 || selfIndex >= itemBounds.length) return null;
        int[] sizes = new int[itemBounds.length];
        java.util.Arrays.fill(sizes, -1);
        sizes[selfIndex] = SIZE_1X1;
        int[][] bounds = itemBounds.clone();
        bounds[selfIndex] = new int[]{fx, fy, fSpanX, fSpanY};
        return PagePlanner.plan(cols, rows, bounds, sizes);
    }

    /** Pick nearest valid size allowing neighbor reflow whenever total page space suffices. */
    static int snapSizeReflow(float rawSpanX, float rawSpanY, int currentSize,
                              int cellX, int cellY, int cols, int rows,
                              int[][] itemBounds, int selfIndex) {
        int cur = clampSize(currentSize);
        int best = cur;
        float curSx = spanX(cur), curSy = spanY(cur);
        boolean curOk = cur <= SIZE_1X1 || computeReflow(cellX, cellY, (int) curSx, (int) curSy, cols, rows, itemBounds, selfIndex) != null;
        float bestDist = curOk ? hypot(rawSpanX - curSx, rawSpanY - curSy) : Float.MAX_VALUE;

        for (int s = SIZE_1X1; s < SIZE_COUNT; s++) {
            int sx = spanX(s), sy = spanY(s);
            if (s > SIZE_1X1 && computeReflow(cellX, cellY, sx, sy, cols, rows, itemBounds, selfIndex) == null) {
                continue;
            }
            float d = hypot(rawSpanX - sx, rawSpanY - sy);
            float bias = (s == cur) ? 0f : HYSTERESIS_CELLS;
            if (d + bias < bestDist) {
                bestDist = d;
                best = s;
            }
        }
        return best;
    }

    /** Fallback pixel size compatibility when span fields are unavailable (<= 12% delta). */
    static boolean samePixelSize(int w1, int h1, int w2, int h2) {
        if (w1 <= 0 || h1 <= 0 || w2 <= 0 || h2 <= 0) return false;
        return Math.abs(w1 - w2) <= Math.max(w1, w2) * 0.12f
            && Math.abs(h1 - h2) <= Math.max(h1, h2) * 0.12f;
    }

    private static float hypot(float a, float b) {
        return (float) Math.hypot(a, b);
    }

    private FreeGridMath() {}
}
