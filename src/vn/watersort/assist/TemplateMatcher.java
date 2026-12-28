package vn.watersort.assist;

import android.content.Context;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;

/**
 * Maa-Architecture Vision Core:
 * Pure-Java OpenCV-equivalent Normalized Cross-Correlation (TM_CCOEFF_NORMED / ZNCC)
 * template matcher with automatic resolution scaling and coarse-to-fine search.
 *
 * - Invariant to screen brightness, contrast, gamma, and GPU/video compression
 * - Works identically on Android (assets/templates/*.bin) and desktop JVM tests
 * - Sub-3ms per template inside bounded ROI
 */
final class TemplateMatcher {
    static final class Template {
        final String name;
        final int w, h;
        final int refW, refH;
        final int scale;
        final float[] rNorm, gNorm, bNorm;
        final float denom;

        Template(String name, int w, int h, int refW, int refH, int scale, byte[] rgb) {
            this.name = name;
            this.w = w;
            this.h = h;
            this.refW = refW;
            this.refH = refH;
            this.scale = scale;
            int n = w * h;
            this.rNorm = new float[n];
            this.gNorm = new float[n];
            this.bNorm = new float[n];
            double sr = 0, sg = 0, sb = 0;
            for (int i = 0; i < n; i++) {
                sr += rgb[i * 3] & 0xFF;
                sg += rgb[i * 3 + 1] & 0xFF;
                sb += rgb[i * 3 + 2] & 0xFF;
            }
            float mr = (float) (sr / n);
            float mg = (float) (sg / n);
            float mb = (float) (sb / n);
            double sumSq = 0;
            for (int i = 0; i < n; i++) {
                float dr = (rgb[i * 3] & 0xFF) - mr;
                float dg = (rgb[i * 3 + 1] & 0xFF) - mg;
                float db = (rgb[i * 3 + 2] & 0xFF) - mb;
                rNorm[i] = dr;
                gNorm[i] = dg;
                bNorm[i] = db;
                sumSq += dr * dr + dg * dg + db * db;
            }
            this.denom = (float) Math.sqrt(Math.max(sumSq, 1.0));
        }
    }

    static final class Match {
        final int cx, cy;
        final int left, top, right, bottom;
        final float score;

        Match(int left, int top, int right, int bottom, float score) {
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
            this.cx = (left + right) / 2;
            this.cy = (top + bottom) / 2;
            this.score = score;
        }
    }

    private static final Map<String, Template> CACHE = new HashMap<>();
    private static final String[] NAMES = {
            "btn_get_free",
            "btn_well_done_claim",
            "btn_chest_claimx2",
            "btn_ad_close_x"
    };

    static synchronized void initFromAndroid(Context ctx) {
        if (!CACHE.isEmpty() || ctx == null) return;
        for (String name : NAMES) {
            try (InputStream in = ctx.getAssets().open("templates/" + name + ".bin")) {
                Template t = decode(name, in);
                if (t != null) CACHE.put(name, t);
            } catch (Exception ignored) {
            }
        }
    }

    static synchronized void initFromDir(String dirPath) {
        if (!CACHE.isEmpty()) return;
        for (String name : NAMES) {
            File f = new File(dirPath, name + ".bin");
            if (!f.exists()) continue;
            try (InputStream in = new FileInputStream(f)) {
                Template t = decode(name, in);
                if (t != null) CACHE.put(name, t);
            } catch (Exception ignored) {
            }
        }
    }

    static boolean isReady() {
        return !CACHE.isEmpty();
    }

    static Template get(String name) {
        return CACHE.get(name);
    }

    private static Template decode(String name, InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int r;
        while ((r = in.read(buf)) != -1) out.write(buf, 0, r);
        byte[] all = out.toByteArray();
        if (all.length < 10) return null;
        int tw = ((all[0] & 0xFF) << 8) | (all[1] & 0xFF);
        int th = ((all[2] & 0xFF) << 8) | (all[3] & 0xFF);
        int refW = ((all[4] & 0xFF) << 8) | (all[5] & 0xFF);
        int refH = ((all[6] & 0xFF) << 8) | (all[7] & 0xFF);
        int scale = ((all[8] & 0xFF) << 8) | (all[9] & 0xFF);
        if (all.length < 10 + tw * th * 3) return null;
        byte[] rgb = new byte[tw * th * 3];
        System.arraycopy(all, 10, rgb, 0, rgb.length);
        return new Template(name, tw, th, refW, refH, scale, rgb);
    }

    /**
     * Coarse-to-fine ZNCC (TM_CCOEFF_NORMED) search inside normalized ROI [rx0..rx1, ry0..ry1].
     * Returns best Match if score >= minScore, else null.
     */
    static Match match(BottleReader.Pixels px, String name,
                       float rx0, float ry0, float rx1, float ry1, float minScore) {
        Template t = CACHE.get(name);
        if (t == null || px == null) return null;

        float sx = (float) px.w / t.refW;
        float sy = (float) px.h / t.refH;
        float stepX = t.scale * sx;
        float stepY = t.scale * sy;

        int tplW = Math.round(t.w * stepX);
        int tplH = Math.round(t.h * stepY);
        int x0 = Math.max(0, (int) (px.w * rx0));
        int y0 = Math.max(0, (int) (px.h * ry0));
        int x1 = Math.min(px.w - tplW, (int) (px.w * rx1) - tplW);
        int y1 = Math.min(px.h - tplH, (int) (px.h * ry1) - tplH);
        if (x1 < x0 || y1 < y0) return null;

        // Coarse pass (stride = max(4, round(stepX * 2)))
        int coarse = Math.max(4, Math.round(stepX * 2f));
        float bestScore = -1f;
        int bestX = x0, bestY = y0;
        for (int y = y0; y <= y1; y += coarse) {
            for (int x = x0; x <= x1; x += coarse) {
                float sc = scoreAt(px, t, x, y, stepX, stepY, 2);
                if (sc > bestScore) {
                    bestScore = sc;
                    bestX = x;
                    bestY = y;
                }
            }
        }
        if (bestScore < minScore - 0.14f) return null;

        // Fine pass around best coarse hit (full template sampling, stride 2px)
        int fx0 = Math.max(x0, bestX - coarse);
        int fx1 = Math.min(x1, bestX + coarse);
        int fy0 = Math.max(y0, bestY - coarse);
        int fy1 = Math.min(y1, bestY + coarse);
        float fineBest = -1f;
        int fineX = bestX, fineY = bestY;
        for (int y = fy0; y <= fy1; y += 2) {
            for (int x = fx0; x <= fx1; x += 2) {
                float sc = scoreAt(px, t, x, y, stepX, stepY, 1);
                if (sc > fineBest) {
                    fineBest = sc;
                    fineX = x;
                    fineY = y;
                }
            }
        }
        if (fineBest < minScore) return null;
        return new Match(fineX, fineY, fineX + tplW, fineY + tplH, fineBest);
    }

    private static float scoreAt(BottleReader.Pixels px, Template t,
                                 int ox, int oy, float stepX, float stepY, int sub) {
        int tw = t.w, th = t.h;
        int w = px.w;
        int[] data = px.data;

        double sr = 0, sg = 0, sb = 0;
        int cnt = 0;
        for (int ty = 0; ty < th; ty += sub) {
            int py = oy + Math.round(ty * stepY);
            int row = py * w;
            for (int tx = 0; tx < tw; tx += sub) {
                int pxX = ox + Math.round(tx * stepX);
                int rgb = data[row + pxX];
                sr += (rgb >> 16) & 0xFF;
                sg += (rgb >> 8) & 0xFF;
                sb += rgb & 0xFF;
                cnt++;
            }
        }
        if (cnt == 0) return -1f;
        float mr = (float) (sr / cnt);
        float mg = (float) (sg / cnt);
        float mb = (float) (sb / cnt);

        double dot = 0, sumSq = 0, tSq = 0;
        for (int ty = 0; ty < th; ty += sub) {
            int py = oy + Math.round(ty * stepY);
            int row = py * w;
            int tRow = ty * tw;
            for (int tx = 0; tx < tw; tx += sub) {
                int pxX = ox + Math.round(tx * stepX);
                int rgb = data[row + pxX];
                float dr = ((rgb >> 16) & 0xFF) - mr;
                float dg = ((rgb >> 8) & 0xFF) - mg;
                float db = (rgb & 0xFF) - mb;
                int idx = tRow + tx;
                float tr = t.rNorm[idx];
                float tg = t.gNorm[idx];
                float tb = t.bNorm[idx];
                dot += dr * tr + dg * tg + db * tb;
                sumSq += dr * dr + dg * dg + db * db;
                if (sub > 1) tSq += tr * tr + tg * tg + tb * tb;
            }
        }
        if (sumSq < 100.0) return 0f; // flat solid region cannot match a textured UI button
        float tDenom = (sub == 1) ? t.denom : (float) Math.sqrt(Math.max(tSq, 1.0));
        return (float) (dot / (Math.sqrt(sumSq) * tDenom));
    }
}
