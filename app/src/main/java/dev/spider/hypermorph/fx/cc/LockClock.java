// Adapted for HyperMorph from HyperSpring. Copyright 2026 HyperSpring contributors. Apache-2.0.
// Modified namespace, settings and integration. See assets/hyperspring for license, revision and notices.
package dev.spider.hypermorph.fx.cc; import android.graphics.Bitmap; final class LockClock {
    static boolean dark(Bitmap b) {
        long sum = 0;
        int n = 0;
        for (int y = 0; y < b.getHeight(); y += 4) {
            for (int x = 0; x < b.getWidth(); x += 4) {
                int c = b.getPixel(x, y);
                sum += ((c >> 16) & 255) + ((c >> 8) & 255) + (c & 255);
                n++;
            }
        }
        return n == 0 || sum / (3 * n) < 3;
    }
}
