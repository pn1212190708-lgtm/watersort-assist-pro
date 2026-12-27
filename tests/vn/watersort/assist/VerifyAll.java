package vn.watersort.assist;

import java.awt.image.BufferedImage;
import java.io.File;
import java.util.HashSet;
import java.util.Set;
import javax.imageio.ImageIO;

public class VerifyAll {
    static BottleReader.Pixels load(String p) throws Exception {
        BufferedImage img = ImageIO.read(new File(p));
        int w = img.getWidth(), h = img.getHeight();
        return new BottleReader.Pixels(img.getRGB(0, 0, w, h, null, 0, w), w, h);
    }

    static void check(String name, String path, int expectMinBottles, boolean expectHidden) throws Exception {
        BottleReader.State st = BottleReader.read(load(path));
        if (st == null) throw new AssertionError(name + ": NULL!");
        WaterSolver.Solution sol = WaterSolver.solve(st, 50000);
        System.out.printf("[PASS] %-26s bottles=%2d colors=%d hidden=%-5b solved=%-5b moves=%2d%n",
            name, st.bottles.length, st.colorCount, st.hasHidden, sol.solved, sol.moves.size());
        if (st.bottles.length < expectMinBottles || st.hasHidden != expectHidden || !sol.solved || sol.moves.isEmpty()) {
            throw new AssertionError(name + " failed!");
        }
    }

    public static void main(String[] args) throws Exception {
        String fx = "tests/fixtures/";
        check("Level 02", fx + "level02.png", 10, false);
        check("Level 03 (sack)", fx + "level03_sack.png", 11, true);
        check("Level 04 (selected)", fx + "level04_selected.png", 19, false);
        check("Level 04 (clean)", fx + "level04_clean.png", 19, false);
        check("Level 04 (corked)", fx + "level04_corked.png", 10, false);
        check("Level 05 (? + 2 sacks)", fx + "level05_mystery_2sacks.png", 16, true);
        check("Level 05 (? + 1 sack)", fx + "level05_mystery_1sack.png", 16, true);
        check("Level 06 (2 greens)", fx + "level06_dark_green.png", 13, false);

        BottleReader.Pixels p6 = load(fx + "well_done_claim.png");
        ScreenActions.Target t6 = ScreenActions.findVisualTarget(p6, true, true);
        if (BottleReader.read(p6) != null || t6 == null || !t6.label.equals("Claim")) {
            throw new AssertionError("Well Done Claim 20 failed");
        }
        System.out.printf("[PASS] %-26s target=%s@(%d,%d)%n", "Well Done (Claim 20)", t6.label, t6.x, t6.y);

        // Synthetic BottleLong (6-slot) + blockedMoves anti-stuck verification
        BottleReader.Bottle[] mix = {
            new BottleReader.Bottle(0, 0, 70, 300, 6, new int[]{1, 1, 2, 2, 1, 0}, 5, false),
            new BottleReader.Bottle(80, 0, 150, 200, 4, new int[]{2, 2, 1, 0}, 3, false),
            new BottleReader.Bottle(160, 0, 230, 200, 4, new int[]{1, 1, 0, 0}, 2, false),
            new BottleReader.Bottle(240, 0, 310, 300, 6, new int[]{0, 0, 0, 0, 0, 0}, 0, false)
        };
        BottleReader.State mixSt = new BottleReader.State(mix, 2, 0, new int[3][3], false, -1);
        WaterSolver.Solution solMix = WaterSolver.solve(mixSt, 10000);
        if (!solMix.solved || solMix.moves.isEmpty()) throw new AssertionError("BottleLong solve failed");
        Set<Integer> blocked = new HashSet<>();
        blocked.add(solMix.moves.get(0).key());
        WaterSolver.Solution solAlt = WaterSolver.solve(mixSt, 10000, blocked);
        if (solAlt.moves.isEmpty() || solAlt.moves.get(0).key() == solMix.moves.get(0).key()) {
            throw new AssertionError("Anti-stuck blockedMoves failed");
        }
        System.out.println("[PASS] BottleLong (6-slot) & anti-stuck blockedMoves verified!");
    }
}
