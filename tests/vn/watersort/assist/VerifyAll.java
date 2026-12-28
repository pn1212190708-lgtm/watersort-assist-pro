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
        BottleReader.Pixels px = load(path);
        long t0 = System.nanoTime();
        BottleReader.State st = BottleReader.read(px);
        long t1 = System.nanoTime();
        if (st == null) throw new AssertionError(name + ": NULL!");
        WaterSolver.Solution sol = WaterSolver.solve(st, 50000);
        long t2 = System.nanoTime();
        long readMs = (t1 - t0) / 1_000_000L;
        long solveMs = (t2 - t1) / 1_000_000L;
        System.out.printf("[PASS] %-26s bottles=%2d colors=%d hidden=%-5b solved=%-5b moves=%2d (%2dms+%2dms)%n",
            name, st.bottles.length, st.colorCount, st.hasHidden, sol.solved, sol.moves.size(), readMs, solveMs);
        if (st.bottles.length < expectMinBottles || st.hasHidden != expectHidden || !sol.solved || sol.moves.isEmpty()) {
            throw new AssertionError(name + " failed!");
        }
    }

    public static void main(String[] args) throws Exception {
        TemplateMatcher.initFromDir("assets/templates");
        if (!TemplateMatcher.isReady()) throw new AssertionError("TemplateMatcher failed to load assets/templates!");

        String fx = "tests/fixtures/";
        check("Level 02", fx + "level02.png", 10, false);
        check("Level 03 (sack)", fx + "level03_sack.png", 11, true);
        check("Level 04 (selected)", fx + "level04_selected.png", 19, false);
        check("Level 04 (clean)", fx + "level04_clean.png", 19, false);
        check("Level 04 (corked)", fx + "level04_corked.png", 10, false);
        check("Level 05 (? + 2 sacks)", fx + "level05_mystery_2sacks.png", 16, true);
        check("Level 05 (? + 1 sack)", fx + "level05_mystery_1sack.png", 16, true);
        check("Level 06 (2 greens)", fx + "level06_dark_green.png", 13, false);
        check("Level 12 (vertical split)", fx + "level12_vertical_merge.png", 12, true);
        check("Level 13 (sack+plus)", fx + "level13_sack_plus_touch.png", 16, true);

        BottleReader.Pixels p6 = load(fx + "well_done_claim.png");
        ScreenActions.Target t6 = ScreenActions.findVisualTarget(p6, true, true);
        if (BottleReader.read(p6) != null || t6 == null || !t6.label.equals("Claim") || Math.abs(t6.y - 1264) > 25 || t6.score < 0.80f) {
            throw new AssertionError("Well Done Claim 20 failed");
        }
        System.out.printf("[PASS] %-26s target=%s@(%d,%d) zncc=%.2f%n", "Well Done (Claim 20)", t6.label, t6.x, t6.y, t6.score);

        BottleReader.Pixels p7 = load(fx + "chest_white_claim.png");
        ScreenActions.Target t7 = ScreenActions.findVisualTarget(p7, true, true);
        if (BottleReader.read(p7) != null || t7 == null || !t7.label.equals("Claim")
                || Math.abs(t7.x - 359) > 25 || Math.abs(t7.y - 1143) > 25 || t7.score < 0.80f) {
            throw new AssertionError("Chest white Claim failed: " + (t7 == null ? "null" : t7.x + "," + t7.y));
        }
        System.out.printf("[PASS] %-26s target=%s@(%d,%d) zncc=%.2f%n", "Chest (white Claim)", t7.label, t7.x, t7.y, t7.score);

        BottleReader.Pixels p8 = load(fx + "get_unlock_bottle.png");
        ScreenActions.Target t8 = ScreenActions.findVisualTarget(p8, true, true);
        if (BottleReader.read(p8) != null || t8 == null || !t8.label.equals("Free")
                || Math.abs(t8.x - 494) > 25 || Math.abs(t8.y - 839) > 25 || t8.score < 0.80f) {
            throw new AssertionError("Get Free bottle failed: " + (t8 == null ? "null" : t8.x + "," + t8.y));
        }
        System.out.printf("[PASS] %-26s target=%s@(%d,%d) zncc=%.2f%n", "Get Bottle (Free AD)", t8.label, t8.x, t8.y, t8.score);

        BottleReader.Pixels p8b = load(fx + "get_unlock_bottle_banner.png");
        ScreenActions.Target t8b = ScreenActions.findVisualTarget(p8b, true, true);
        if (BottleReader.read(p8b) != null || t8b == null || !t8b.label.equals("Free")
                || Math.abs(t8b.x - 494) > 25 || Math.abs(t8b.y - 839) > 25 || t8b.score < 0.80f) {
            throw new AssertionError("Get Free bottle (with banner) failed: " + (t8b == null ? "null" : t8b.x + "," + t8b.y));
        }
        System.out.printf("[PASS] %-26s target=%s@(%d,%d) zncc=%.2f%n", "Get Bottle (+banner)", t8b.label, t8b.x, t8b.y, t8b.score);

        BottleReader.Pixels p9 = load(fx + "ad_endcard_install_wait.png");
        ScreenActions.Target t9 = ScreenActions.findVisualTarget(p9, true, true);
        if (BottleReader.read(p9) != null || t9 != null) {
            throw new AssertionError("Ad end-card without X MUST NOT tap Install! Got: "
                    + (t9 == null ? "null" : t9.label + "@(" + t9.x + "," + t9.y + ")"));
        }
        System.out.printf("[PASS] %-26s target=null (never taps Install)%n", "Ad End-Card (wait X)");

        BottleReader.Pixels p10 = load(fx + "ad_endcard_close_x.png");
        ScreenActions.Target t10 = ScreenActions.findVisualTarget(p10, true, true);
        if (BottleReader.read(p10) != null || t10 == null || t10.kind != ScreenActions.KIND_AD_CLOSE
                || Math.abs(t10.x - 658) > 25 || Math.abs(t10.y - 52) > 25 || t10.score < 0.80f) {
            throw new AssertionError("Ad end-card X close failed: "
                    + (t10 == null ? "null" : t10.label + "@(" + t10.x + "," + t10.y + ")"));
        }
        System.out.printf("[PASS] %-26s target=%s@(%d,%d) zncc=%.2f%n", "Ad End-Card (close X)", t10.label, t10.x, t10.y, t10.score);

        if (!ScreenActions.isAdRedirectPkg("com.android.vending")
                || !ScreenActions.isAdRedirectPkg("com.android.chrome")
                || ScreenActions.isAdRedirectPkg("puzzle.sand.sort.challenge")) {
            throw new AssertionError("isAdRedirectPkg check failed");
        }
        System.out.println("[PASS] Google Play & browser ad-redirect recovery matcher verified!");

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

        // Verify AdDomains blocklist & DNS NXDOMAIN packet builder
        String[] mustBlock = {
            "googleads.g.doubleclick.net", "d.applovin.com", "configv2.unityads.unity3d.com",
            "api-access.pangolin-sdk-toutiao.com", "configure.rayjump.com", "ads.vungle.com",
            "ads.inmobi.com", "sdk.moloco.com", "ad.bidmachine.io", "hbopenbid.pubmatic.com",
            "aax.amazon-adsystem.com", "api.bigo.sg", "an.facebook.com"
        };
        for (String d : mustBlock) {
            if (!AdDomains.isBlocked(d)) throw new AssertionError("Should block ad domain: " + d);
        }
        if (AdDomains.isBlocked("connectivitycheck.gstatic.com") || AdDomains.isBlocked("play.googleapis.com")) {
            throw new AssertionError("False positive on non-ad domain!");
        }
        // Build synthetic DNS query for "d.applovin.com"
        byte[] q = new byte[]{
            0x12, 0x34, 0x01, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
            1, 'd', 8, 'a','p','p','l','o','v','i','n', 3, 'c','o','m', 0,
            0x00, 0x01, 0x00, 0x01
        };
        String parsed = AdDomains.parseDnsQname(q, 0, q.length);
        if (!"d.applovin.com".equals(parsed)) throw new AssertionError("DNS parse failed: " + parsed);
        byte[] nx = AdDomains.buildNxDomainReply(q, 0, q.length);
        if ((nx[3] & 0x0F) != 3 || nx[0] != 0x12 || nx[1] != 0x34) throw new AssertionError("Invalid NXDOMAIN reply");
        byte[] ip = AdDomains.wrapIpv4Udp(new byte[]{10,88,0,2}, new byte[]{10,88,0,1}, 53, 54321, nx);
        // Verify IPv4 header checksum == 0xFFFF (sum == 0 after folding)
        int sum = 0;
        for (int i = 0; i < 20; i += 2) sum += ((ip[i] & 0xFF) << 8) | (ip[i + 1] & 0xFF);
        while ((sum >> 16) != 0) sum = (sum & 0xFFFF) + (sum >> 16);
        if (sum != 0xFFFF) throw new AssertionError("Bad IPv4 checksum: " + Integer.toHexString(sum));
        System.out.println("[PASS] AdBlock DNS parser, 18-SDK blocklist & NXDOMAIN IPv4/UDP packet verified!");
    }
}
