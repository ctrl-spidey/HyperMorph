package dev.spider.hypermorph.fx;

public class FreeGridMathTest {
    public static void main(String[] args) {
        // Sizes & capacities.
        if (FreeGridMath.spanX(FreeGridMath.SIZE_2X1) != 2 || FreeGridMath.spanY(FreeGridMath.SIZE_2X1) != 1)
            throw new AssertionError("2x1 spans wrong");
        if (FreeGridMath.spanX(FreeGridMath.SIZE_1X2) != 1 || FreeGridMath.spanY(FreeGridMath.SIZE_1X2) != 2)
            throw new AssertionError("1x2 spans wrong");
        if (FreeGridMath.spanX(FreeGridMath.SIZE_4X2) != 4 || FreeGridMath.spanY(FreeGridMath.SIZE_4X2) != 2)
            throw new AssertionError("4x2 spans wrong");
        if (FreeGridMath.capacity(FreeGridMath.SIZE_3X3) != 9 || FreeGridMath.capacity(FreeGridMath.SIZE_2X2) != 4)
            throw new AssertionError("capacity wrong");
        if (FreeGridMath.isFreestyle(FreeGridMath.SIZE_1X1) || !FreeGridMath.isFreestyle(FreeGridMath.SIZE_2X1))
            throw new AssertionError("isFreestyle wrong");

        // Collision check & self exclusion.
        boolean[][] occ = new boolean[4][6];
        occ[0][0] = true; // self
        occ[0][2] = true; // blocker at x=2,y=0
        if (!FreeGridMath.fits(0, 0, 2, 2, 6, 4, occ, 0, 0, 1, 1))
            throw new AssertionError("2x2 should fit");
        if (FreeGridMath.fits(0, 0, 3, 1, 6, 4, occ, 0, 0, 1, 1))
            throw new AssertionError("3x1 should collide with (2,0)");
        if (FreeGridMath.fits(5, 0, 2, 1, 6, 4, occ, 5, 0, 1, 1))
            throw new AssertionError("2x1 at edge should overflow");

        // Hysteresis prevents boundary jitter.
        int stay = FreeGridMath.snapSize(1.58f, 1.0f, FreeGridMath.SIZE_1X1, 0, 0, 6, 4, null, 1, 1);
        if (stay != FreeGridMath.SIZE_1X1) throw new AssertionError("expected hysteresis hold at 1.58, got " + stay);
        int move = FreeGridMath.snapSize(1.85f, 1.0f, FreeGridMath.SIZE_1X1, 0, 0, 6, 4, null, 1, 1);
        if (move != FreeGridMath.SIZE_2X1) throw new AssertionError("expected snap to 2x1 at 1.85, got " + move);
        int blocked = FreeGridMath.snapSize(3.1f, 1.9f, FreeGridMath.SIZE_2X2, 0, 0, 6, 4, occ, 1, 1);
        if (blocked != FreeGridMath.SIZE_2X2) throw new AssertionError("expected blocked 3x2 to stay 2x2, got " + blocked);

        // Rubber pull stays strictly bounded inside [-PULL_CELLS, +PULL_CELLS].
        if (Math.abs(FreeGridMath.rubberPull(100f)) > FreeGridMath.PULL_CELLS + 1e-4f)
            throw new AssertionError("rubberPull exceeded cap");
        if (FreeGridMath.rubberPull(-100f) >= 0f || FreeGridMath.rubberPull(0f) != 0f)
            throw new AssertionError("rubberPull sign wrong");

        // Slot & cluster layout bounds.
        float[] r = new float[4];
        FreeGridMath.slotRect(3, FreeGridMath.SIZE_2X2, 300f, 300f, 16f, 12f, r);
        if (r[0] < 16f || r[1] < 16f || r[2] > 284f || r[3] > 284f || r[2] <= r[0] || r[3] <= r[1])
            throw new AssertionError("slotRect out of bounds");
        if (!FreeGridMath.needsCluster(FreeGridMath.SIZE_2X2, 5) || FreeGridMath.needsCluster(FreeGridMath.SIZE_2X2, 4))
            throw new AssertionError("needsCluster wrong");
        FreeGridMath.miniRect(3, r[0], r[1], r[2] - r[0], r);
        if (r[2] <= r[0] || r[3] <= r[1]) throw new AssertionError("miniRect invalid");

        // Spring convergence.
        float[] st = {0f, 0f};
        boolean settled = false;
        for (int i = 0; i < 120; i++) {
            settled = FreeGridMath.springStep(st, 1f, FreeGridMath.FOLDER_RESPONSE, FreeGridMath.FOLDER_DAMPING, 1f / 60f);
            if (settled) break;
        }
        if (!settled || Math.abs(st[0] - 1f) > 0.01f) throw new AssertionError("spring failed to settle: " + st[0]);

        // Widget stack swipe & rubber-band physics.
        float linear = FreeGridMath.rubberDrag(50f, 72f);
        if (Math.abs(linear - 45f) > 0.01f) throw new AssertionError("rubberDrag linear wrong: " + linear);
        float damped = FreeGridMath.rubberDrag(200f, 72f);
        if (damped >= 180f || damped <= 72f) throw new AssertionError("rubberDrag damping wrong: " + damped);
        if (!FreeGridMath.shouldCommit(60f, 0f, 240f, 2f) || FreeGridMath.shouldCommit(30f, 0f, 240f, 2f))
            throw new AssertionError("shouldCommit distance wrong");
        if (!FreeGridMath.shouldCommit(10f, 1500f, 240f, 2f) || FreeGridMath.shouldCommit(10f, -1500f, 240f, 2f))
            throw new AssertionError("shouldCommit fling wrong");

        // Deck pose progression.
        float[] p1 = new float[5], p2 = new float[5];
        FreeGridMath.deckPose(1, 0f, 0f, p1);
        FreeGridMath.deckPose(2, 0f, 0f, p2);
        if (!(p2[0] > p1[0] && p2[1] < p1[1] && p2[2] < p1[2] && p2[3] < p1[3] && p2[4] > p1[4]))
            throw new AssertionError("deckPose depth progression wrong");
        FreeGridMath.deckPose(1, 1f, 0f, p1);
        if (Math.abs(p1[0]) > 1e-4f || Math.abs(p1[1]) > 1e-4f || Math.abs(p1[2] - 1f) > 1e-4f)
            throw new AssertionError("deckPose reveal=1 should sit at origin");

        // Widget span & pixel compatibility.
        if (!FreeGridMath.sameSpan(2, 2, 2, 2) || FreeGridMath.sameSpan(2, 2, 4, 2) || FreeGridMath.sameSpan(0, 2, 0, 2))
            throw new AssertionError("sameSpan wrong");
        if (!FreeGridMath.canStack(2, 2, 2, 2) || FreeGridMath.canStack(1, 1, 1, 1) || FreeGridMath.canStack(2, 1, 2, 2))
            throw new AssertionError("canStack 1x1 guard wrong");
        if (!FreeGridMath.shouldDissolve(1) || !FreeGridMath.shouldDissolve(0) || FreeGridMath.shouldDissolve(2))
            throw new AssertionError("shouldDissolve wrong");
        if (!FreeGridMath.samePixelSize(300, 300, 315, 290) || FreeGridMath.samePixelSize(300, 300, 420, 300))
            throw new AssertionError("samePixelSize wrong");

        // HyperOS 4 neighbor reflow: pushes overlapping icons to nearest free slot, returns null when full.
        int[][] items = {
            {0, 0, 1, 1}, // self folder
            {1, 0, 1, 1}, // neighbor right next to folder
            {0, 1, 1, 1}  // neighbor below folder
        };
        int[][] reflow = FreeGridMath.computeReflow(0, 0, 2, 2, 4, 3, items, 0);
        if (reflow == null) throw new AssertionError("reflow should succeed on 4x3 grid");
        if ((reflow[1][0] < 2 && reflow[1][1] < 2) || (reflow[2][0] < 2 && reflow[2][1] < 2))
            throw new AssertionError("displaced items still overlap 2x2 footprint");
        if (reflow[1][0] == reflow[2][0] && reflow[1][1] == reflow[2][1])
            throw new AssertionError("displaced items collided with each other");
        // Full 2x2 grid cannot reflow 2x2 + 1 extra item.
        int[][] full = {{0, 0, 1, 1}, {1, 0, 1, 1}};
        if (FreeGridMath.computeReflow(0, 0, 2, 2, 2, 2, full, 0) != null)
            throw new AssertionError("full 2x2 grid should reject reflow");
        // snapSizeReflow allows 2x2 when neighbor can slide aside.
        int snapR = FreeGridMath.snapSizeReflow(2.0f, 2.0f, FreeGridMath.SIZE_1X1, 0, 0, 4, 3, items, 0);
        if (snapR != FreeGridMath.SIZE_2X2) throw new AssertionError("expected snapSizeReflow=2x2, got " + snapR);

        System.out.println("FreeGridMathTest passed: sizes, hysteresis, collision, reflow, pull, slots, spring, stack physics, span check");
    }
}
