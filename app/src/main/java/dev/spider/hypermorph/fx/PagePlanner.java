package dev.spider.hypermorph.fx;

import java.util.Arrays;

/** One page in launcher coordinates. Each bounds row is x,y,width,height.
 * Positive sizes pin folders, -1 denotes an ordinary item. No mutation of launcher data. */
final class PagePlanner {
    private final int cols, rows;
    private final int[][] bounds, result;
    private final int[] moving;
    private final boolean[] used;
    private int count, budget;

    private PagePlanner(int cols, int rows, int[][] items) {
        this.cols = cols;
        this.rows = rows;
        bounds = items;
        result = new int[items.length][2];
        moving = new int[items.length];
        used = new boolean[cols * rows];
    }

    static int[][] plan(int cols, int rows, int[][] bounds, int[] sizes) {
        if (cols < 1 || rows < 1 || cols > 128 || rows > 128 || sizes.length != bounds.length) return null;
        return new PagePlanner(cols, rows, bounds).solve(sizes);
    }

    private int[][] solve(int[] sizes) {
        int area = 0;
        for (int i = 0; i < bounds.length; i++) {
            int[] b = bounds[i];
            int w = b[2], h = b[3];
            result[i][0] = b[0];
            result[i][1] = b[1];
            if (sizes[i] >= 0) {
                w = Math.max(w, FreeGridMath.spanX(sizes[i]));
                h = Math.max(h, FreeGridMath.spanY(sizes[i]));
            }
            if (b[2] < 1 || b[3] < 1 || w > cols || h > rows || b[0] < 0 || b[1] < 0
                    || b[0] > cols - b[2] || b[1] > rows - b[3]) return null;
            area += w * h;
            if (area > used.length) return null;
            if (sizes[i] >= 0) {
                // A preset at a screen edge grows inward. Keep the stock anchor
                // inside the projected rectangle for a reversible shrink.
                int x = Math.min(b[0], cols - w), y = Math.min(b[1], rows - h);
                if (!free(x, y, w, h)) return null;
                result[i][0] = x;
                result[i][1] = y;
                mark(x, y, w, h, true);
            }
        }
        boolean[] pinned = used.clone();
        for (int i = 0; i < bounds.length; i++) {
            if (sizes[i] >= 0) continue;
            int[] b = bounds[i];
            if (free(b[0], b[1], b[2], b[3])) mark(b[0], b[1], b[2], b[3], true);
            else queue(i);
        }
        if (count == 0) return result;
        if (count > 256) return null;
        if (translateGroup()) return result;
        budget = 5000;
        if (place(0)) return result;
        // Fragmentation can require shifting a neighbor outside the new footprint.
        // Retry with only folders pinned. Bound search even for pathological layouts.
        System.arraycopy(pinned, 0, used, 0, used.length);
        count = 0;
        for (int i = 0; i < bounds.length; i++) if (sizes[i] < 0) queue(i);
        budget = 12000;
        return count <= 256 && place(0) ? result : null;
    }

    private void queue(int index) {
        int j = count++;
        while (j > 0 && before(index, moving[j - 1])) {
            moving[j] = moving[j - 1];
            j--;
        }
        moving[j] = index;
    }

    private boolean before(int i, int j) {
        int[] a = bounds[i], b = bounds[j];
        int diff = a[2] * a[3] - b[2] * b[3];
        if (diff != 0) return diff > 0;
        return a[1] != b[1] ? a[1] < b[1] : a[0] < b[0];
    }

    private boolean free(int x, int y, int w, int h) {
        if (x < 0 || y < 0 || x + w > cols || y + h > rows) return false;
        for (int r = y; r < y + h; r++)
            for (int c = x; c < x + w; c++) if (used[r * cols + c]) return false;
        return true;
    }

    private void mark(int x, int y, int w, int h, boolean value) {
        for (int r = y; r < y + h; r++)
            Arrays.fill(used, r * cols + x, r * cols + x + w, value);
    }

    private boolean translateGroup() {
        // Preserve the shape of neighboring icons where possible.
        for (int d = 1; d <= Math.max(cols, rows); d++) {
            if (translate(d, 0) || translate(0, d) || translate(-d, 0) || translate(0, -d)) return true;
        }
        return false;
    }

    private boolean translate(int dx, int dy) {
        int n = 0;
        for (; n < count; n++) {
            int i = moving[n];
            int[] b = bounds[i];
            int x = b[0] + dx, y = b[1] + dy;
            if (!free(x, y, b[2], b[3])) break;
            result[i][0] = x;
            result[i][1] = y;
            mark(x, y, b[2], b[3], true);
        }
        if (n == count) return true;
        while (n > 0) {
            int[] b = bounds[moving[--n]];
            mark(b[0] + dx, b[1] + dy, b[2], b[3], false);
        }
        return false;
    }

    private boolean place(int start) {
        if (start == count) return true;
        int i = moving[start];
        int[] b = bounds[i];
        for (int dist = 0; dist < rows + cols; dist++) {
            for (int y = Math.max(0, b[1] - dist); y <= Math.min(rows - b[3], b[1] + dist); y++) {
                int dx = dist - Math.abs(y - b[1]);
                for (int side = 0; side <= (dx == 0 ? 0 : 1); side++) {
                    int x = b[0] + (side == 0 ? dx : -dx);
                    if (--budget < 0) return false;
                    if (!free(x, y, b[2], b[3])) continue;
                    result[i][0] = x;
                    result[i][1] = y;
                    mark(x, y, b[2], b[3], true);
                    if (place(start + 1)) return true;
                    mark(x, y, b[2], b[3], false);
                    // All remaining items are 1x1 and interchangeable.
                    if (b[2] * b[3] == 1 || budget < 0) return false;
                }
            }
        }
        return false;
    }
}
