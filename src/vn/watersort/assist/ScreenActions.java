package vn.watersort.assist;

import android.graphics.Rect;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.Locale;

/**
 * ScreenActions v2.0:
 * - Detects "Well Done!" purple-gold "Claim 20" button and green/blue Next buttons
 * - Detects and closes interstitial ads / reward popups (Skip, Close, and visual corner 'X')
 * - Strictly avoids ad-install / unlock / watch-video buttons
 */
final class ScreenActions {
    static final int KIND_NEXT = 1;
    static final int KIND_AD_CLOSE = 2;

    static final class Target {
        final int x;
        final int y;
        final int kind;
        final String label;

        Target(int x, int y, int kind, String label) {
            this.x = x;
            this.y = y;
            this.kind = kind;
            this.label = label;
        }
    }

    static String norm(CharSequence cs) {
        return cs == null ? "" : cs.toString().trim().toLowerCase(Locale.ROOT).replace((char) 160, ' ').replaceAll("\\s+", " ");
    }

    static boolean isAdWindow(String pkgOrCls) {
        String s = norm(pkgOrCls);
        return s.endsWith(".adactivity")
                || s.endsWith("videoaddisplayactivity")
                || s.endsWith("fullscreenadactivity")
                || s.contains("interstitial")
                || s.contains("rewarded")
                || s.startsWith("com.amazon.aps.")
                || s.startsWith("com.amazon.device.ads.")
                || s.startsWith("com.unity3d.ads.")
                || s.startsWith("com.google.android.gms.ads.")
                || s.startsWith("com.applovin.")
                || s.startsWith("com.ironsource.")
                || s.startsWith("com.bytedance.sdk.openadsdk.")
                || s.startsWith("com.fyber.inneractive.")
                || s.startsWith("com.mbridge.")
                || s.startsWith("com.mobilefuse.")
                || s.startsWith("com.moloco.")
                || s.startsWith("com.ogury.")
                || s.startsWith("com.pubmatic.")
                || s.startsWith("com.vungle.")
                || s.startsWith("com.inmobi.")
                || s.startsWith("com.yandex.mobile.ads.")
                || s.startsWith("io.bidmachine.")
                || s.startsWith("net.pubnative.")
                || s.startsWith("sg.bigo.ads.")
                || s.startsWith("com.pangle.")
                || s.startsWith("com.facebook.ads.")
                || s.startsWith("com.chartboost.");
    }

    static boolean isForbidden(String s) {
        return s.matches(".*(install|download|cài đặt|tải xuống|watch|quảng cáo|unlock|mở khóa|shop|store|buy|mua|learn more|google play|x2|x3|x4|x5).*");
    }

    static boolean isNextLabel(String s) {
        return s.matches("(next|next level|continue|play|tiếp|tiếp tục|màn tiếp|màn tiếp theo|chơi tiếp|xong|done|ok|claim|collect|nhận)( [0-9]+)?[! ›»→>]*");
    }

    static boolean isAdCloseLabel(String s) {
        return s.equals("skip") || s.equals("skip ad") || s.equals("skip video")
                || s.equals("close") || s.equals("close ad") || s.equals("close button")
                || s.equals("bỏ qua") || s.equals("bỏ qua quảng cáo") || s.equals("đóng") || s.equals("đóng quảng cáo")
                || s.equals("x") || s.equals("×") || s.equals("✕") || s.equals("✖")
                || s.equals("dismiss") || s.equals("no thanks") || s.equals("không cảm ơn");
    }

    static Target findNodeTarget(AccessibilityNodeInfo root, String expectedPkg, int w, int h, boolean allowAds, boolean allowNext) {
        if (root == null) return null;
        int[] visited = {0};
        if (allowAds) {
            Target adClose = search(root, null, w, h, 0, visited, true);
            if (adClose != null) return adClose;
        }
        if (allowNext) {
            visited[0] = 0;
            return search(root, expectedPkg, w, h, 0, visited, false);
        }
        return null;
    }

    private static Target search(AccessibilityNodeInfo node, String expectedPkg, int w, int h,
                                 int depth, int[] visited, boolean forAdClose) {
        if (node == null || depth > 16 || visited[0] > 180) return null;
        visited[0]++;
        if (expectedPkg != null && !expectedPkg.equals(norm(node.getPackageName()))) {
            return null;
        }
        if (node.isVisibleToUser() && node.isEnabled()) {
            String text = norm(node.getText());
            String desc = norm(node.getContentDescription());
            if (!isForbidden(text) && !isForbidden(desc)) {
                Rect r = new Rect();
                node.getBoundsInScreen(r);
                if (forAdClose) {
                    boolean inCorner = r.centerY() < h * 0.24f && (r.centerX() < w * 0.25f || r.centerX() > w * 0.75f);
                    if ((isAdCloseLabel(text) || isAdCloseLabel(desc)) && !r.isEmpty()
                            && r.width() < w * 0.50f && r.height() < h * 0.14f
                            && (inCorner || text.contains("skip") || text.contains("bỏ qua") || text.contains("close ad"))) {
                        return new Target(r.centerX(), r.centerY(), KIND_AD_CLOSE, text.isEmpty() ? desc : text);
                    }
                } else {
                    if ((isNextLabel(text) || isNextLabel(desc)) && !r.isEmpty()
                            && r.centerY() > h * 0.48f && r.centerY() < h * 0.90f
                            && r.width() < w * 0.85f && r.height() < h * 0.18f) {
                        return new Target(r.centerX(), r.centerY(), KIND_NEXT, text.isEmpty() ? desc : text);
                    }
                }
            }
        }
        int count = Math.min(node.getChildCount(), 60);
        for (int i = 0; i < count && visited[0] <= 180; i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child != null) {
                try {
                    Target t = search(child, expectedPkg, w, h, depth + 1, visited, forAdClose);
                    if (t != null) return t;
                } finally {
                    child.recycle();
                }
            }
        }
        return null;
    }

    /**
     * Visual detector for non-board screens:
     * 1. OpenChestPopup: white "Claim" text centered below purple "Claim x2" button
     * 2. "Get / Unlock new empty bottle" popup: green "Free" button on right of cream card (never taps $0.99 Starter!)
     * 3. "Well Done!" Purple + Gold-border "Claim 20" button (y = 70%..86%)
     * 4. Bright Green or Blue centered Next/Continue button (y = 60%..84%)
     * 5. Corner 'X' close button for ads/popups (when allowAds is true)
     */
    static Target findVisualTarget(BottleReader.Pixels px, boolean allowAds, boolean allowNext) {
        if (allowNext) {
            Target chestClaim = findChestWhiteClaim(px);
            if (chestClaim != null) return chestClaim;

            Target freeBottle = findGetFreeBottleButton(px);
            if (freeBottle != null) return freeBottle;

            Target claim = findPurpleClaimButton(px);
            if (claim != null) return claim;

            Target green = findColorButton(px, true);
            if (green != null) return green;

            Target blue = findColorButton(px, false);
            if (blue != null) return blue;
        }
        if (allowAds) {
            Target cross = findCornerCloseX(px);
            if (cross != null) return cross;
        }
        return null;
    }

    /**
     * Detects OpenChestPopup (+100 treasure chest):
     * Purple-gold "Claim x2" button at y = 56%..72% WITH crisp white "Claim" text centered right below it.
     * Targets the white "Claim" text below instead of the "Claim x2" ad button!
     */
    private static Target findChestWhiteClaim(BottleReader.Pixels px) {
        int w = px.w, h = px.h;
        int y0 = (int) (h * 0.56f);
        int y1 = (int) (h * 0.72f);
        int x0 = (int) (w * 0.20f);
        int x1 = (int) (w * 0.80f);

        int minX = w, maxX = -1, minY = h, maxY = -1, cnt = 0;
        for (int y = y0; y < y1; y += 2) {
            int row = y * w;
            for (int x = x0; x < x1; x += 2) {
                int rgb = px.data[row + x];
                int r = (rgb >> 16) & 255;
                int g = (rgb >> 8) & 255;
                int b = rgb & 255;
                if (r > 65 && r < 165 && g < 85 && b > 165) {
                    cnt++;
                    if (x < minX) minX = x;
                    if (x > maxX) maxX = x;
                    if (y < minY) minY = y;
                    if (y > maxY) maxY = y;
                }
            }
        }
        if (cnt < 800) return null;
        int bw = maxX - minX + 1;
        int bh = maxY - minY + 1;
        float area = (bw * bh) / 4.0f;
        int cx = (minX + maxX) / 2;
        if (bw < w * 0.24f || bw > w * 0.62f || bh < h * 0.04f || bh > h * 0.11f) return null;
        if (area <= 0 || cnt / area < 0.45f || Math.abs(cx - w / 2) > w * 0.12f) return null;

        // Scan directly below the purple button for the centered white "Claim" text
        int wy0 = Math.min(h - 1, maxY + Math.max(12, (int) (h * 0.01f)));
        int wy1 = Math.min(h, maxY + (int) (h * 0.075f));
        int wx0 = (int) (w * 0.35f);
        int wx1 = (int) (w * 0.65f);
        int wMinX = w, wMaxX = -1, wMinY = h, wMaxY = -1, wCnt = 0;
        for (int y = wy0; y < wy1; y += 2) {
            int row = y * w;
            for (int x = wx0; x < wx1; x += 2) {
                int rgb = px.data[row + x];
                int r = (rgb >> 16) & 255;
                int g = (rgb >> 8) & 255;
                int b = rgb & 255;
                if (r > 220 && g > 220 && b > 220) {
                    wCnt++;
                    if (x < wMinX) wMinX = x;
                    if (x > wMaxX) wMaxX = x;
                    if (y < wMinY) wMinY = y;
                    if (y > wMaxY) wMaxY = y;
                }
            }
        }
        if (wCnt >= 60 && wCnt <= 1400) {
            int wCx = (wMinX + wMaxX) / 2;
            int wCy = (wMinY + wMaxY) / 2;
            if (Math.abs(wCx - w / 2) <= w * 0.10f) {
                return new Target(wCx, wCy, KIND_NEXT, "Claim");
            }
        }
        return null;
    }

    /**
     * Detects "Get / Unlock new empty bottle" popup:
     * Large cream card (y = 30%..58%) with Blue "600" button on left and Green "Free" (ad) button on right.
     * Targets the Green "Free" button at y = 47%..58% (strictly above the $0.99 Starter Pack banner!).
     */
    private static Target findGetFreeBottleButton(BottleReader.Pixels px) {
        int w = px.w, h = px.h;
        // 1. Verify large cream card interior (y = 30%..58%, x = 12%..88%)
        int cream = 0, tot = 0;
        for (int y = (int) (h * 0.30f); y < (int) (h * 0.58f); y += 4) {
            int row = y * w;
            for (int x = (int) (w * 0.12f); x < (int) (w * 0.88f); x += 4) {
                int rgb = px.data[row + x];
                int r = (rgb >> 16) & 255;
                int g = (rgb >> 8) & 255;
                int b = rgb & 255;
                if (r > 225 && g > 215 && b > 185) cream++;
                tot++;
            }
        }
        if (tot == 0 || (float) cream / tot < 0.45f) return null;

        // 2. Verify Blue "600" button on left (y = 47%..58%, x = 12%..49%)
        int by0 = (int) (h * 0.47f), by1 = (int) (h * 0.58f);
        int blueCnt = 0;
        for (int y = by0; y < by1; y += 2) {
            int row = y * w;
            for (int x = (int) (w * 0.12f); x < (int) (w * 0.49f); x += 2) {
                int rgb = px.data[row + x];
                int r = (rgb >> 16) & 255;
                int g = (rgb >> 8) & 255;
                int b = rgb & 255;
                if (r < 90 && g > 120 && g < 220 && b > 200) blueCnt++;
            }
        }
        if (blueCnt < 800) return null;

        // 3. Locate Green "Free" button on right (y = 47%..58%, x = 50%..88%)
        int gMinX = w, gMaxX = -1, gMinY = h, gMaxY = -1, gCnt = 0;
        for (int y = by0; y < by1; y += 2) {
            int row = y * w;
            for (int x = (int) (w * 0.50f); x < (int) (w * 0.88f); x += 2) {
                int rgb = px.data[row + x];
                int r = (rgb >> 16) & 255;
                int g = (rgb >> 8) & 255;
                int b = rgb & 255;
                if (r < 110 && g > 160 && b < 80) {
                    gCnt++;
                    if (x < gMinX) gMinX = x;
                    if (x > gMaxX) gMaxX = x;
                    if (y < gMinY) gMinY = y;
                    if (y > gMaxY) gMaxY = y;
                }
            }
        }
        if (gCnt < 900) return null;
        int gw = gMaxX - gMinX + 1;
        int gh = gMaxY - gMinY + 1;
        if (gw < w * 0.20f || gw > w * 0.42f || gh < h * 0.035f || gh > h * 0.095f) return null;
        return new Target((gMinX + gMaxX) / 2, (gMinY + gMaxY) / 2, KIND_NEXT, "Free");
    }

    /** Detects the purple button with gold/yellow border ("Claim 20") on Well Done! screen. */
    private static Target findPurpleClaimButton(BottleReader.Pixels px) {
        int w = px.w, h = px.h;
        int y0 = (int) (h * 0.70f);
        int y1 = (int) (h * 0.86f);
        int x0 = (int) (w * 0.20f);
        int x1 = (int) (w * 0.80f);

        int minX = w, maxX = -1, minY = h, maxY = -1, cnt = 0;
        for (int y = y0; y < y1; y += 2) {
            int row = y * w;
            for (int x = x0; x < x1; x += 2) {
                int rgb = px.data[row + x];
                int r = (rgb >> 16) & 255;
                int g = (rgb >> 8) & 255;
                int b = rgb & 255;
                if (r > 65 && r < 165 && g < 85 && b > 165) {
                    cnt++;
                    if (x < minX) minX = x;
                    if (x > maxX) maxX = x;
                    if (y < minY) minY = y;
                    if (y > maxY) maxY = y;
                }
            }
        }
        if (cnt < 800) return null;
        int bw = maxX - minX + 1;
        int bh = maxY - minY + 1;
        float area = (bw * bh) / 4.0f;
        if (bw < w * 0.24f || bw > w * 0.62f || bh < h * 0.04f || bh > h * 0.11f) return null;
        if (area <= 0 || cnt / area < 0.45f) return null;
        // Must be roughly centered horizontally
        int cx = (minX + maxX) / 2;
        if (Math.abs(cx - w / 2) > w * 0.12f) return null;

        // Verify white text ("Claim") and gold/yellow border or coin inside
        int whitePx = 0, goldPx = 0, innerPx = 0;
        for (int y = Math.max(0, minY - 8); y < Math.min(h, maxY + 8); y += 2) {
            int row = y * w;
            for (int x = Math.max(0, minX - 8); x < Math.min(w, maxX + 8); x += 2) {
                int rgb = px.data[row + x];
                int r = (rgb >> 16) & 255;
                int g = (rgb >> 8) & 255;
                int b = rgb & 255;
                if (r > 210 && g > 210 && b > 210) whitePx++;
                if (r > 205 && g > 150 && b < 85) goldPx++;
                innerPx++;
            }
        }
        if (innerPx <= 0) return null;
        float wRatio = (float) whitePx / innerPx;
        float gRatio = (float) goldPx / innerPx;
        if (wRatio >= 0.015f && wRatio <= 0.35f && gRatio >= 0.03f) {
            return new Target(cx, (minY + maxY) / 2, KIND_NEXT, "Claim");
        }
        return null;
    }

    private static Target findColorButton(BottleReader.Pixels px, boolean green) {
        int w = px.w, h = px.h;
        int y0 = (int) (h * 0.60f);
        int y1 = (int) (h * 0.84f);
        int x0 = (int) (w * 0.18f);
        int x1 = (int) (w * 0.82f);
        int minX = w, maxX = -1, minY = h, maxY = -1, cnt = 0;
        for (int y = y0; y < y1; y += 2) {
            int row = y * w;
            for (int x = x0; x < x1; x += 2) {
                int rgb = px.data[row + x];
                int r = (rgb >> 16) & 255;
                int g = (rgb >> 8) & 255;
                int b = rgb & 255;
                boolean match = green
                        ? (g > 155 && r < 110 && b < 140 && (g - r) > 60)
                        : (b > 185 && r < 90 && g > 100 && g < 210 && (b - r) > 100);
                if (match) {
                    cnt++;
                    if (x < minX) minX = x;
                    if (x > maxX) maxX = x;
                    if (y < minY) minY = y;
                    if (y > maxY) maxY = y;
                }
            }
        }
        if (cnt < 250) return null;
        int bw = maxX - minX + 1;
        int bh = maxY - minY + 1;
        float area = (bw * bh) / 4.0f;
        if (bw < w * 0.25f || bw > w * 0.65f || bh < h * 0.035f || bh > h * 0.105f) return null;
        if (area <= 0 || cnt / area < 0.45f) return null;

        int whitePx = 0, innerPx = 0;
        for (int y = minY + bh / 5; y < maxY - bh / 5; y += 2) {
            int row = y * w;
            for (int x = minX + bw / 6; x < maxX - bw / 6; x += 2) {
                int rgb = px.data[row + x];
                int r = (rgb >> 16) & 255;
                int g = (rgb >> 8) & 255;
                int b = rgb & 255;
                if (r > 210 && g > 210 && b > 210) whitePx++;
                innerPx++;
            }
        }
        float whiteRatio = innerPx > 0 ? (float) whitePx / innerPx : 0f;
        if (whiteRatio < 0.02f || whiteRatio > 0.40f) return null;

        return new Target((minX + maxX) / 2, (minY + maxY) / 2, KIND_NEXT, "Next");
    }

    /** Detects a crisp white or dark 'X' close icon in the top-left or top-right corner of ads/popups. */
    private static Target findCornerCloseX(BottleReader.Pixels px) {
        int w = px.w, h = px.h;
        int yStart = (int) (h * 0.025f);
        int yEnd = (int) (h * 0.18f);
        int leftEnd = (int) (w * 0.18f);
        int rightStart = (int) (w * 0.82f);

        int[][] zones = {{(int) (w * 0.01f), leftEnd}, {rightStart, (int) (w * 0.99f)}};
        for (int[] z : zones) {
            Target t = scanZoneForX(px, z[0], yStart, z[1], yEnd, true);
            if (t != null) return t;
            t = scanZoneForX(px, z[0], yStart, z[1], yEnd, false);
            if (t != null) return t;
        }
        return null;
    }

    private static Target scanZoneForX(BottleReader.Pixels px, int x0, int y0, int x1, int y1, boolean bright) {
        int w = px.w;
        int zw = x1 - x0;
        int zh = y1 - y0;
        if (zw < 20 || zh < 20) return null;
        boolean[] mask = new boolean[zw * zh];
        for (int y = 0; y < zh; y++) {
            int row = (y0 + y) * w;
            int mRow = y * zw;
            for (int x = 0; x < zw; x++) {
                int rgb = px.data[row + x0 + x];
                int r = (rgb >> 16) & 255;
                int g = (rgb >> 8) & 255;
                int b = rgb & 255;
                int lum = r * 3 + g * 6 + b;
                if (bright) {
                    mask[mRow + x] = lum > 2150 && Math.min(r, Math.min(g, b)) > 180;
                } else {
                    mask[mRow + x] = lum < 750;
                }
            }
        }
        boolean[] vis = new boolean[zw * zh];
        int[] q = new int[zw * zh];
        int minSz = Math.max(12, Math.min(px.w, px.h) / 55);
        int maxSz = Math.min(px.w, px.h) / 11;

        for (int i = 0; i < mask.length; i++) {
            if (!mask[i] || vis[i]) continue;
            int head = 0, tail = 0;
            q[tail++] = i;
            vis[i] = true;
            int minX = i % zw, maxX = minX, minY = i / zw, maxY = minY;
            while (head < tail) {
                int p = q[head++];
                int x = p % zw, y = p / zw;
                if (x < minX) minX = x;
                if (x > maxX) maxX = x;
                if (y < minY) minY = y;
                if (y > maxY) maxY = y;
                for (int dy = -1; dy <= 1; dy++) {
                    int ny = y + dy;
                    if (ny < 0 || ny >= zh) continue;
                    for (int dx = -1; dx <= 1; dx++) {
                        int nx = x + dx;
                        if (nx < 0 || nx >= zw) continue;
                        int np = ny * zw + nx;
                        if (mask[np] && !vis[np]) {
                            vis[np] = true;
                            q[tail++] = np;
                        }
                    }
                }
            }
            int bw = maxX - minX + 1;
            int bh = maxY - minY + 1;
            if (bw < minSz || bh < minSz || bw > maxSz || bh > maxSz) continue;
            if (bw < bh * 0.8f || bw > bh * 1.25f) continue;
            float area = bw * bh;
            if (tail < area * 0.14f || tail > area * 0.58f) continue;

            int onDiag = 0, d1Mask = 0, d2Mask = 0, center = 0;
            for (int k = 0; k < tail; k++) {
                float fx = ((q[k] % zw) - minX + 0.5f) / bw;
                float fy = ((q[k] / zw) - minY + 0.5f) / bh;
                float d1 = Math.abs(fx - fy);
                float d2 = Math.abs(fx + fy - 1.0f);
                if (Math.min(d1, d2) < 0.20f) onDiag++;
                int bin = Math.min(9, (int) (fx * 10f));
                if (d1 < 0.115f) d1Mask |= (1 << bin);
                if (d2 < 0.115f) d2Mask |= (1 << bin);
                if (Math.abs(fx - 0.5f) < 0.13f && Math.abs(fy - 0.5f) < 0.13f) center++;
            }
            if (onDiag >= tail * 0.92f && Integer.bitCount(d1Mask) >= 9 && Integer.bitCount(d2Mask) >= 9 && center >= 1) {
                return new Target(x0 + (minX + maxX) / 2, y0 + (minY + maxY) / 2, KIND_AD_CLOSE, "×");
            }
        }
        return null;
    }
}
