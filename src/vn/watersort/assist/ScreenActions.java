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
        final float score;

        Target(int x, int y, int kind, String label) {
            this(x, y, kind, label, 1.0f);
        }

        Target(int x, int y, int kind, String label, float score) {
            this.x = x;
            this.y = y;
            this.kind = kind;
            this.label = label;
            this.score = score;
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

    static boolean isAdRedirectPkg(String pkg) {
        String s = norm(pkg);
        return s.equals("com.android.vending")
                || s.equals("com.android.chrome")
                || s.equals("com.sec.android.app.sbrowser")
                || s.equals("com.android.browser")
                || s.equals("org.mozilla.firefox")
                || s.equals("com.microsoft.emmx")
                || s.equals("com.opera.browser")
                || s.equals("com.mi.globalbrowser")
                || s.equals("com.heytap.browser")
                || s.equals("com.vivo.browser");
    }

    static boolean isForbidden(String s) {
        return s.matches(".*(install|download|cài đặt|tải xuống|watch|quảng cáo|unlock|mở khóa|shop|store|buy|mua|learn more|tìm hiểu thêm|google play|x2|x3|x4|x5).*");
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

    /**
     * Returns true if the Accessibility hierarchy contains fullscreen ad markers
     * (Install / Google Play / Interested) OUTSIDE the bottom banner ad strip (y >= 85%).
     * This prevents permanent in-game bottom banners (e.g. Shopee "Cài đặt" at y=93%)
     * from falsely blocking game popups like "Get / Free", "Well Done!", and "OpenChest".
     */
    static boolean hasFullscreenAdMarkers(AccessibilityNodeInfo root, int h) {
        if (root == null) return false;
        int[] visited = {0};
        return scanAdMarkers(root, h, 0, visited);
    }

    private static boolean scanAdMarkers(AccessibilityNodeInfo node, int h, int depth, int[] visited) {
        if (node == null || depth > 12 || visited[0] > 120) return false;
        visited[0]++;
        if (node.isVisibleToUser()) {
            Rect r = new Rect();
            node.getBoundsInScreen(r);
            boolean inBottomBanner = h > 0 && r.top >= h * 0.85f;
            if (!inBottomBanner) {
                String t = norm(node.getText());
                String d = norm(node.getContentDescription());
                if (isAdMarkerText(t) || isAdMarkerText(d)) return true;
            }
        }
        int count = Math.min(node.getChildCount(), 40);
        for (int i = 0; i < count && visited[0] <= 120; i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child != null) {
                try {
                    if (scanAdMarkers(child, h, depth + 1, visited)) return true;
                } finally {
                    child.recycle();
                }
            }
        }
        return false;
    }

    private static boolean isAdMarkerText(String s) {
        if (s.isEmpty()) return false;
        return s.equals("cài đặt") || s.equals("install") || s.equals("download") || s.equals("tải xuống")
                || s.equals("google play") || s.equals("interested") || s.equals("not interested")
                || s.contains("google play") || s.contains("ad choices") || s.contains("sponsored");
    }

    static Target findNodeTarget(AccessibilityNodeInfo root, String expectedPkg, int w, int h, boolean allowAds, boolean allowNext) {
        if (root == null) return null;
        int[] visited = {0};
        if (allowAds) {
            Target adClose = search(root, null, w, h, 0, visited, true);
            if (adClose != null) return adClose;
        }
        if (allowNext && !hasFullscreenAdMarkers(root, h)) {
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
     * Maa-Architecture Visual Pipeline (ordered from highest precision to fallback):
     * 1. ZNCC Template Matching (OpenCV TM_CCOEFF_NORMED equivalent) inside bounded ROI:
     *    - Corner 'X' close button (top-right / top-left)
     *    - OpenChestPopup "Claim x2" -> taps white "Claim" text centered directly below
     *    - "Get / Unlock new empty bottle" green "Free" button (never taps grey countdown or $0.99 Starter!)
     *    - "Well Done!" purple-gold "Claim 20" button
     * 2. Geometric Fallbacks (for unseen ad X styles or theme variations)
     */
    static Target findVisualTarget(BottleReader.Pixels px, boolean allowAds, boolean allowNext) {
        if (allowAds) {
            if (TemplateMatcher.isReady()) {
                TemplateMatcher.Match xmR = TemplateMatcher.match(px, "btn_ad_close_x", 0.80f, 0.01f, 1.00f, 0.18f, 0.78f);
                if (xmR != null) return new Target(xmR.cx, xmR.cy, KIND_AD_CLOSE, "×", xmR.score);
                TemplateMatcher.Match xmL = TemplateMatcher.match(px, "btn_ad_close_x", 0.00f, 0.01f, 0.20f, 0.18f, 0.78f);
                if (xmL != null) return new Target(xmL.cx, xmL.cy, KIND_AD_CLOSE, "×", xmL.score);
            }
            Target cross = findCornerCloseX(px);
            if (cross != null) return cross;
        }
        if (allowNext) {
            if (TemplateMatcher.isReady()) {
                TemplateMatcher.Match chestM = TemplateMatcher.match(px, "btn_chest_claimx2", 0.20f, 0.54f, 0.80f, 0.74f, 0.75f);
                if (chestM != null) {
                    Target whiteBelow = findWhiteTextBelow(px, chestM.bottom, chestM.score);
                    if (whiteBelow != null) return whiteBelow;
                }
                TemplateMatcher.Match freeM = TemplateMatcher.match(px, "btn_get_free", 0.46f, 0.45f, 0.90f, 0.60f, 0.78f);
                if (freeM != null) {
                    return new Target(freeM.cx, freeM.cy, KIND_NEXT, "Free", freeM.score);
                }
                TemplateMatcher.Match claimM = TemplateMatcher.match(px, "btn_well_done_claim", 0.18f, 0.69f, 0.82f, 0.88f, 0.75f);
                if (claimM != null) {
                    return new Target(claimM.cx, claimM.cy, KIND_NEXT, "Claim", claimM.score);
                }
            }

            Target chestClaim = findChestWhiteClaim(px);
            if (chestClaim != null) return chestClaim;

            Target freeBottle = findGetFreeBottleButton(px);
            if (freeBottle != null) return freeBottle;

            Target claim = findPurpleClaimButton(px);
            if (claim != null) return claim;
        }
        return null;
    }

    private static Target findWhiteTextBelow(BottleReader.Pixels px, int topY, float parentScore) {
        int w = px.w, h = px.h;
        int wy0 = Math.min(h - 1, topY + Math.max(10, (int) (h * 0.008f)));
        int wy1 = Math.min(h, topY + (int) (h * 0.075f));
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
                return new Target(wCx, wCy, KIND_NEXT, "Claim", parentScore);
            }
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

    /** Detects a crisp white or dark 'X' close icon in the top-left or top-right corner of ads/popups. */
    private static Target findCornerCloseX(BottleReader.Pixels px) {
        int w = px.w, h = px.h;
        int yStart = (int) (h * 0.015f);
        int yEnd = (int) (h * 0.20f);
        int leftEnd = (int) (w * 0.19f);
        int rightStart = (int) (w * 0.81f);

        int[][] zones = {{rightStart, (int) (w * 0.99f)}, {(int) (w * 0.01f), leftEnd}};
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
                    mask[mRow + x] = lum > 1750 && Math.min(r, Math.min(g, b)) > 150;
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
            if (bw < bh * 0.78f || bw > bh * 1.28f) continue;
            float area = bw * bh;
            if (tail < area * 0.14f || tail > area * 0.62f) continue;

            int onDiag = 0, d1Mask = 0, d2Mask = 0, center = 0;
            for (int k = 0; k < tail; k++) {
                float fx = ((q[k] % zw) - minX + 0.5f) / bw;
                float fy = ((q[k] / zw) - minY + 0.5f) / bh;
                float d1 = Math.abs(fx - fy);
                float d2 = Math.abs(fx + fy - 1.0f);
                if (Math.min(d1, d2) < 0.22f) onDiag++;
                int bin = Math.min(9, (int) (fx * 10f));
                if (d1 < 0.13f) d1Mask |= (1 << bin);
                if (d2 < 0.13f) d2Mask |= (1 << bin);
                if (Math.abs(fx - 0.5f) < 0.15f && Math.abs(fy - 0.5f) < 0.15f) center++;
            }
            if (onDiag >= tail * 0.88f && Integer.bitCount(d1Mask) >= 8 && Integer.bitCount(d2Mask) >= 8 && center >= 1) {
                return new Target(x0 + (minX + maxX) / 2, y0 + (minY + maxY) / 2, KIND_AD_CLOSE, "×");
            }
        }
        return null;
    }
}
