package vn.watersort.assist;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Vision engine v3.0 tailored for Sand Sorting Challenge (puzzle.sand.sort.challenge):
 * - Supports standard 4-slot Bottle AND taller BottleLong (5..8 slots)
 * - Splits horizontally merged bottles (locked '+' tag touching neighbor)
 * - Excludes EmptyAdBottle ('+'), CoveredBottle (burlap sack), LockCrate / Rock blockers
 * - Supports dark '?' Secret mystery layers (MYSTERY_COLOR = 15)
 * - Detects yellow-selected bottles and open top target-box colors
 */
final class BottleReader {
    static final int DEFAULT_CAPACITY = 4;
    static final int MAX_CAPACITY = 8;
    static final int MYSTERY_COLOR = 15;

    static final class Pixels {
        final int[] data;
        final int w;
        final int h;

        Pixels(int[] data, int w, int h) {
            this.data = data;
            this.w = w;
            this.h = h;
        }

        int at(int x, int y) {
            return data[y * w + x];
        }
    }

    static final class Bottle {
        final int left, top, right, bottom;
        final int cx, cy;
        final int capacity; // 4 for normal Bottle, 5..8 for BottleLong
        final int[] slots;  // length == capacity; 0 = empty, 1..14 = color, 15 = '?' mystery
        final int count;    // 0..capacity
        final boolean selected;

        Bottle(int left, int top, int right, int bottom, int capacity, int[] slots, int count, boolean selected) {
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
            this.cx = (left + right) / 2;
            this.cy = (top + bottom) / 2;
            this.capacity = capacity;
            this.slots = slots;
            this.count = count;
            this.selected = selected;
        }

        long pack() {
            long v = 0L;
            for (int i = 0; i < capacity; i++) {
                v |= ((long) (slots[i] & 0xF)) << (i * 4);
            }
            return v;
        }
    }

    static final class State {
        final Bottle[] bottles;
        final int colorCount;
        final int targetMask;
        final int[][] colorRgb;
        final boolean hasHidden;
        final int selectedIdx;

        State(Bottle[] bottles, int colorCount, int targetMask, int[][] colorRgb, boolean hasHidden, int selectedIdx) {
            this.bottles = bottles;
            this.colorCount = colorCount;
            this.targetMask = targetMask;
            this.colorRgb = colorRgb;
            this.hasHidden = hasHidden;
            this.selectedIdx = selectedIdx;
        }

        long[] packed() {
            long[] p = new long[bottles.length];
            for (int i = 0; i < bottles.length; i++) {
                p[i] = bottles[i].pack();
            }
            return p;
        }

        int[] capacities() {
            int[] caps = new int[bottles.length];
            for (int i = 0; i < bottles.length; i++) {
                caps[i] = bottles[i].capacity;
            }
            return caps;
        }

        boolean sameBoard(State other) {
            if (other == null || other.bottles.length != bottles.length) {
                return false;
            }
            for (int i = 0; i < bottles.length; i++) {
                Bottle a = bottles[i];
                Bottle b = other.bottles[i];
                if (a.capacity != b.capacity || a.count != b.count) {
                    return false;
                }
                if (Math.abs(a.cx - b.cx) > 14 || Math.abs(a.cy - b.cy) > 14) {
                    return false;
                }
                for (int s = 0; s < a.capacity; s++) {
                    if (a.slots[s] != b.slots[s]) {
                        return false;
                    }
                }
            }
            return true;
        }
    }

    private static final class RawBottle {
        int left, top, right, bottom;
        int capacity = DEFAULT_CAPACITY;
        int[][] slotRgb = new int[MAX_CAPACITY][3];
        boolean[] slotFilled = new boolean[MAX_CAPACITY];
        boolean[] slotMystery = new boolean[MAX_CAPACITY];
        int filledCount;
        boolean selected;
    }

    static State read(Pixels px) {
        int w = px.w;
        int h = px.h;
        if (w < 300 || h < w || h > w * 4) {
            return null;
        }

        int[] bg = estimateBackground(px);
        if (bg == null) {
            return null;
        }
        int bgR = bg[0], bgG = bg[1], bgB = bg[2];

        int y0 = (int) (h * 0.235f);
        int y1 = (int) (h * 0.82f);
        int step = Math.max(2, w / 360);
        int gw = w / step;
        int gh = (y1 - y0) / step;
        boolean[] fg = new boolean[gw * gh];
        for (int gy = 0; gy < gh; gy++) {
            int y = y0 + gy * step;
            int rowOff = y * w;
            int gRow = gy * gw;
            for (int gx = 0; gx < gw; gx++) {
                int rgb = px.data[rowOff + gx * step];
                int r = (rgb >> 16) & 255;
                int g = (rgb >> 8) & 255;
                int b = rgb & 255;
                if (Math.abs(r - bgR) + Math.abs(g - bgG) + Math.abs(b - bgB) > 38) {
                    fg[gRow + gx] = true;
                }
            }
        }

        int[] compId = new int[gw * gh];
        int nextCid = 1;
        int[] queue = new int[gw * gh];
        List<RawBottle> candidates = new ArrayList<>();
        int minBw = (int) (w * 0.058f);
        int maxSingleBw = (int) (w * 0.145f);
        int maxMergedBw = (int) (w * 0.48f);
        int minBh = (int) (h * 0.080f);
        int maxBh = (int) (h * 0.44f); // allow BottleLong (up to 2x normal bottle height)

        for (int idx = 0; idx < fg.length; idx++) {
            if (!fg[idx] || compId[idx] != 0) {
                continue;
            }
            int cid = nextCid++;
            int head = 0, tail = 0;
            queue[tail++] = idx;
            compId[idx] = cid;
            int minX = idx % gw, maxX = minX;
            int minY = idx / gw, maxY = minY;
            while (head < tail) {
                int p = queue[head++];
                int x = p % gw;
                int y = p / gw;
                if (x < minX) minX = x;
                if (x > maxX) maxX = x;
                if (y < minY) minY = y;
                if (y > maxY) maxY = y;
                if (x > 0 && fg[p - 1] && compId[p - 1] == 0) { compId[p - 1] = cid; queue[tail++] = p - 1; }
                if (x + 1 < gw && fg[p + 1] && compId[p + 1] == 0) { compId[p + 1] = cid; queue[tail++] = p + 1; }
                if (y > 0 && fg[p - gw] && compId[p - gw] == 0) { compId[p - gw] = cid; queue[tail++] = p - gw; }
                if (y + 1 < gh && fg[p + gw] && compId[p + gw] == 0) { compId[p + gw] = cid; queue[tail++] = p + gw; }
            }
            int xL = minX * step;
            int xR = Math.min(w - 1, (maxX + 1) * step);
            int yT = y0 + minY * step;
            int yB = Math.min(h - 1, y0 + (maxY + 1) * step);
            int bw = xR - xL;
            int bh = yB - yT;

            if (bh < minBh || bh > maxBh || bw < minBw || bw > maxMergedBw) {
                continue;
            }

            if (bw > maxSingleBw) {
                splitMergedComponent(compId, cid, gw, minX, maxX, minY, maxY, y0, step, w, h, minBw, maxSingleBw, minBh, candidates);
            } else if (bh >= bw * 1.50f) {
                RawBottle rb = new RawBottle();
                rb.left = xL;
                rb.top = yT;
                rb.right = xR;
                rb.bottom = yB;
                candidates.add(rb);
            }
        }

        if (candidates.size() < 3) {
            return null;
        }

        int[] heights = new int[candidates.size()];
        for (int i = 0; i < candidates.size(); i++) {
            heights[i] = candidates.get(i).bottom - candidates.get(i).top;
        }
        Arrays.sort(heights);
        // Use lower-median height as standard 4-slot bottle reference
        int medH = heights[heights.length / 2];

        // Split vertically merged bottles (e.g. rounded bottom of upper bottle touching cork/neck of lower bottle)
        List<RawBottle> splitCandidates = new ArrayList<>(candidates.size() + 4);
        for (RawBottle rb : candidates) {
            RawBottle cur = rb;
            while (cur.bottom - cur.top >= medH * 1.65f) {
                int sy0 = cur.top + (int) (medH * 0.90f);
                int sy1 = Math.min(cur.bottom - (int) (medH * 0.70f), cur.top + (int) (medH * 1.08f));
                if (sy1 <= sy0) break;
                int bestY = -1;
                float bestRatio = 1.0f;
                int rowSamples = Math.max(1, (cur.right - cur.left) / 2 + 1);
                for (int y = sy0; y <= sy1; y += 2) {
                    int fgCnt = 0;
                    for (int x = cur.left; x <= cur.right; x += 2) {
                        int rgb = px.at(x, y);
                        int r = (rgb >> 16) & 255;
                        int g = (rgb >> 8) & 255;
                        int b = rgb & 255;
                        if (Math.abs(r - bgR) + Math.abs(g - bgG) + Math.abs(b - bgB) > 38) {
                            fgCnt++;
                        }
                    }
                    float ratio = (float) fgCnt / rowSamples;
                    if (ratio < bestRatio) {
                        bestRatio = ratio;
                        bestY = y;
                    }
                }
                if (bestY > 0 && bestRatio <= 0.65f) {
                    RawBottle topHalf = new RawBottle();
                    topHalf.left = cur.left;
                    topHalf.top = cur.top;
                    topHalf.right = cur.right;
                    topHalf.bottom = bestY;
                    splitCandidates.add(topHalf);
                    RawBottle botHalf = new RawBottle();
                    botHalf.left = cur.left;
                    botHalf.top = bestY + 1;
                    botHalf.right = cur.right;
                    botHalf.bottom = cur.bottom;
                    cur = botHalf;
                } else {
                    break; // genuine single BottleLong with full-width walls
                }
            }
            splitCandidates.add(cur);
        }

        List<RawBottle> valid = new ArrayList<>();
        for (RawBottle rb : splitCandidates) {
            int bh = rb.bottom - rb.top;
            if (bh >= medH * 0.76f && bh <= medH * 2.15f) {
                if (bh > medH * 1.24f) {
                    // Check if a white tutorial hand below the bottle artificially extended rb.bottom
                    int whiteHandPx = 0;
                    int hy0 = Math.min(h - 1, rb.top + medH - 12);
                    int hy1 = Math.min(h - 1, rb.bottom);
                    int hx0 = Math.max(0, rb.left - 10);
                    int hx1 = Math.min(w - 1, rb.right + 10);
                    for (int y = hy0; y <= hy1; y += 2) {
                        for (int x = hx0; x <= hx1; x += 2) {
                            int rgb = px.at(x, y);
                            int r = (rgb >> 16) & 255;
                            int g = (rgb >> 8) & 255;
                            int b = rgb & 255;
                            int mx = Math.max(r, Math.max(g, b));
                            int mn = Math.min(r, Math.min(g, b));
                            if (mn > 195 && (mx - mn) < 35) whiteHandPx++;
                        }
                    }
                    if (whiteHandPx >= 35) {
                        rb.bottom = Math.min(h - 1, rb.top + medH);
                        bh = rb.bottom - rb.top;
                    }
                }
                if (Math.abs(bh - medH) <= medH * 0.24f) {
                    rb.capacity = DEFAULT_CAPACITY;
                } else {
                    rb.capacity = Math.max(DEFAULT_CAPACITY, Math.min(MAX_CAPACITY, Math.round((bh / (float) medH) * 4.0f)));
                }
                valid.add(rb);
            }
        }
        if (valid.size() < 3) {
            return null;
        }

        List<RawBottle> active = new ArrayList<>();
        List<int[]> allLiquidRgb = new ArrayList<>();
        boolean hasHidden = false;

        int[] widths = new int[valid.size()];
        for (int i = 0; i < valid.size(); i++) {
            widths[i] = valid.get(i).right - valid.get(i).left;
        }
        Arrays.sort(widths);
        int medW = widths[widths.length / 2];

        for (RawBottle rb : valid) {
            int bw = rb.right - rb.left;
            int bh = rb.bottom - rb.top;
            if (bw > medW * 1.25f) {
                // If white tutorial hand is overlapping the left edge, trim left to normal bottle width
                int leftWhite = 0;
                for (int y = rb.top; y < rb.bottom; y += 3) {
                    for (int x = rb.left; x < rb.right - medW; x += 2) {
                        int rgb = px.at(x, y);
                        int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
                        int mx = Math.max(r, Math.max(g, b)), mn = Math.min(r, Math.min(g, b));
                        if (mn > 195 && (mx - mn) < 35) leftWhite++;
                    }
                }
                if (leftWhite >= 15) {
                    rb.left = rb.right - medW;
                    bw = medW;
                }
            }
            int cx = (rb.left + rb.right) / 2;

            // 1. Exclude EmptyAdBottle (locked '+' bottle): requires BOTH green '+' badge (upper 58%)
            //    AND tan wooden tag/rope in the top 24% NECK zone, strictly inside rb.left..rb.right.
            int greenPlus = 0;
            int woodenTag = 0;
            int yLim = rb.top + (int) (bh * 0.58f);
            int yNeckLim = rb.top + (int) (bh * 0.24f);
            int gx0 = Math.min(w - 1, rb.left + 2);
            int gx1 = Math.min(w - 1, rb.right);
            for (int y = rb.top; y < yLim; y += 2) {
                for (int x = gx0; x <= gx1; x += 2) {
                    int rgb = px.at(x, y);
                    int r = (rgb >> 16) & 255;
                    int g = (rgb >> 8) & 255;
                    int b = rgb & 255;
                    if (g > 165 && r < 110 && b < 85) {
                        greenPlus++;
                    } else if (y < yNeckLim && r > 135 && r < 245 && g > 85 && g < 195 && b > 35 && b < 135 && (r - b) > 50) {
                        woodenTag++;
                    }
                }
            }
            if (greenPlus >= 6 && woodenTag >= 6) {
                continue;
            }

            // 2. Exclude CoveredBottle (burlap sack) / wooden Crate covering the bottle neck
            int burlapPx = 0, neckPx = 0;
            int ny1 = rb.top + (int) (bh * 0.25f);
            int nx0 = rb.left + bw / 6;
            int nx1 = rb.right - bw / 6;
            for (int y = rb.top; y < ny1; y += 2) {
                for (int x = nx0; x < nx1; x += 2) {
                    int rgb = px.at(x, y);
                    int r = (rgb >> 16) & 255;
                    int g = (rgb >> 8) & 255;
                    int b = rgb & 255;
                    if (r > 135 && g > 95 && b > 55 && (r - b) > 35 && (r - g) < 70) {
                        burlapPx++;
                    }
                    neckPx++;
                }
            }
            if (neckPx > 0 && (float) burlapPx / neckPx > 0.30f) {
                hasHidden = true;
                continue;
            }

            // 3. Detect yellow selection highlight around bottle outline
            int yellowOutline = 0;
            int syLim = rb.top + (int) (bh * 0.45f);
            for (int y = rb.top + 8; y < syLim; y += 3) {
                int lx = Math.max(0, rb.left + 2);
                int rx = Math.min(w - 1, rb.right - 2);
                if (isYellowGlow(px.at(lx, y))) yellowOutline++;
                if (isYellowGlow(px.at(rx, y))) yellowOutline++;
            }
            rb.selected = yellowOutline >= 10;

            // 4. Sample slots (bottom=0 .. capacity-1)
            // Anchor 4-slot sampling to medH from rb.bottom so a cork on top never shifts slot Y!
            int cap = rb.capacity;
            float refH = (cap == 4) ? medH : bh;
            float layerStep = (cap == 4) ? (refH * 0.188f) : ((bh * 0.75f) / cap);
            float baseOffset = (cap == 4) ? (refH * 0.105f) : (layerStep * 0.55f);

            int highestFilled = -1;
            int[] slotWhite = new int[cap];
            int[] slotDark = new int[cap];

            for (int s = 0; s < cap; s++) {
                int sy = rb.bottom - Math.round(baseOffset + s * layerStep);
                int sr = 0, sg = 0, sb = 0, sc = 0;
                int halfW = Math.max(4, bw / 8);
                for (int dy = -2; dy <= 2; dy++) {
                    int yy = Math.max(0, Math.min(h - 1, sy + dy));
                    for (int dx = -halfW; dx <= halfW; dx += 2) {
                        int xx = Math.max(0, Math.min(w - 1, cx + dx));
                        int rgb = px.at(xx, yy);
                        sr += (rgb >> 16) & 255;
                        sg += (rgb >> 8) & 255;
                        sb += rgb & 255;
                        sc++;
                    }
                }
                int ar = sr / sc, ag = sg / sc, ab = sb / sc;
                int distBg = Math.abs(ar - bgR) + Math.abs(ag - bgG) + Math.abs(ab - bgB);
                int maxC = Math.max(ar, Math.max(ag, ab));
                int minC = Math.min(ar, Math.min(ag, ab));
                float sat = maxC > 0 ? (float) (maxC - minC) / maxC : 0f;

                int wPx = 0, dPx = 0;
                int qHalfW = Math.max(8, bw / 4);
                int qHalfH = Math.max(8, Math.round(layerStep * 0.30f));
                for (int dy = -qHalfH; dy <= qHalfH; dy += 2) {
                    int yy = Math.max(0, Math.min(h - 1, sy + dy));
                    for (int dx = -qHalfW; dx <= qHalfW; dx += 2) {
                        int xx = Math.max(0, Math.min(w - 1, cx + dx));
                        int rgb = px.at(xx, yy);
                        int r = (rgb >> 16) & 255;
                        int g = (rgb >> 8) & 255;
                        int b = rgb & 255;
                        if (r > 185 && g > 185 && b > 185) wPx++;
                        else if (r < 55 && g < 55 && b < 70) dPx++;
                    }
                }
                slotWhite[s] = wPx;
                slotDark[s] = dPx;

                boolean isMystery = (wPx >= 3 && dPx >= 20 && sat < 0.35f);
                boolean isLiquid = !isMystery && distBg > 95 && maxC > 95 && sat > 0.28f;
                if (isMystery) {
                    rb.slotFilled[s] = true;
                    rb.slotMystery[s] = true;
                    hasHidden = true;
                    highestFilled = s;
                } else if (isLiquid) {
                    rb.slotFilled[s] = true;
                    rb.slotRgb[s][0] = ar;
                    rb.slotRgb[s][1] = ag;
                    rb.slotRgb[s][2] = ab;
                    highestFilled = s;
                }
            }

            for (int s = 0; s < highestFilled; s++) {
                if (!rb.slotFilled[s]) {
                    if (slotDark[s] >= 15 || slotWhite[s] >= 2) {
                        rb.slotFilled[s] = true;
                        rb.slotMystery[s] = true;
                        hasHidden = true;
                    } else {
                        return null; // genuine mid-pour frame
                    }
                }
            }

            int count = 0;
            for (int s = 0; s < cap; s++) {
                if (rb.slotFilled[s]) count++;
            }
            rb.filledCount = count;

            active.add(rb);
            for (int s = 0; s < cap; s++) {
                if (rb.slotFilled[s] && !rb.slotMystery[s]) {
                    allLiquidRgb.add(rb.slotRgb[s]);
                }
            }
        }

        if (active.size() < 2 || allLiquidRgb.isEmpty()) {
            return null;
        }

        int rowTol = Math.max(20, medH / 3);
        active.sort((a, b) -> {
            if (Math.abs(a.top - b.top) > rowTol) {
                return Integer.compare(a.top, b.top);
            }
            return Integer.compare(a.left, b.left);
        });

        List<int[]> centroids = new ArrayList<>();
        List<Integer> counts = new ArrayList<>();
        for (int[] rgb : allLiquidRgb) {
            int bestIdx = -1;
            double bestDist = 66.0;
            for (int c = 0; c < centroids.size(); c++) {
                double d = colorDist(rgb, centroids.get(c));
                if (d < bestDist) {
                    bestDist = d;
                    bestIdx = c;
                }
            }
            if (bestIdx < 0) {
                centroids.add(new int[]{rgb[0], rgb[1], rgb[2]});
                counts.add(1);
            } else {
                int n = counts.get(bestIdx);
                int[] cur = centroids.get(bestIdx);
                cur[0] = (cur[0] * n + rgb[0]) / (n + 1);
                cur[1] = (cur[1] * n + rgb[1]) / (n + 1);
                cur[2] = (cur[2] * n + rgb[2]) / (n + 1);
                counts.set(bestIdx, n + 1);
            }
        }

        int colorCount = centroids.size();
        if (colorCount == 0 || colorCount > 14) {
            return null;
        }

        int[][] colorRgb = new int[colorCount + 1][3];
        for (int c = 0; c < colorCount; c++) {
            colorRgb[c + 1] = centroids.get(c);
        }

        Bottle[] bottles = new Bottle[active.size()];
        int selectedIdx = -1;
        for (int i = 0; i < active.size(); i++) {
            RawBottle rb = active.get(i);
            int[] slots = new int[rb.capacity];
            for (int s = 0; s < rb.capacity; s++) {
                if (rb.slotMystery[s]) {
                    slots[s] = MYSTERY_COLOR;
                } else if (rb.slotFilled[s]) {
                    int bestC = 1;
                    double bestD = Double.MAX_VALUE;
                    for (int c = 1; c <= colorCount; c++) {
                        double d = colorDist(rb.slotRgb[s], colorRgb[c]);
                        if (d < bestD) {
                            bestD = d;
                            bestC = c;
                        }
                    }
                    slots[s] = bestC;
                }
            }
            if (rb.selected && selectedIdx < 0) {
                selectedIdx = i;
            }
            bottles[i] = new Bottle(rb.left, rb.top, rb.right, rb.bottom, rb.capacity, slots, rb.filledCount, rb.selected);
        }

        int targetMask = detectTopBoxColors(px, colorRgb, colorCount);
        return new State(bottles, colorCount, targetMask, colorRgb, hasHidden, selectedIdx);
    }

    private static void splitMergedComponent(int[] compId, int cid, int gw, int minX, int maxX, int minY, int maxY,
                                             int y0, int step, int w, int h,
                                             int minBw, int maxSingleBw, int minBh, List<RawBottle> out) {
        int spanX = maxX - minX + 1;
        int searchL = minX + (int) (spanX * 0.25f);
        int searchR = maxX - (int) (spanX * 0.25f);
        int bestSplit = -1;
        int bestColCnt = Integer.MAX_VALUE;
        for (int x = searchL; x <= searchR; x++) {
            int cnt = 0;
            for (int y = minY; y <= maxY; y++) {
                if (compId[y * gw + x] == cid) cnt++;
            }
            if (cnt < bestColCnt) {
                bestColCnt = cnt;
                bestSplit = x;
            }
        }
        if (bestSplit < 0) return;

        int[][] ranges = {{minX, bestSplit - 1}, {bestSplit + 1, maxX}};
        for (int[] range : ranges) {
            int rx0 = range[0], rx1 = range[1];
            int sMinX = rx1, sMaxX = rx0, sMinY = maxY, sMaxY = minY;
            int pxCnt = 0;
            for (int y = minY; y <= maxY; y++) {
                int row = y * gw;
                for (int x = rx0; x <= rx1; x++) {
                    if (compId[row + x] == cid) {
                        pxCnt++;
                        if (x < sMinX) sMinX = x;
                        if (x > sMaxX) sMaxX = x;
                        if (y < sMinY) sMinY = y;
                        if (y > sMaxY) sMaxY = y;
                    }
                }
            }
            if (pxCnt < 100) continue;
            int xL = sMinX * step;
            int xR = Math.min(w - 1, (sMaxX + 1) * step);
            int yT = y0 + sMinY * step;
            int yB = Math.min(h - 1, y0 + (sMaxY + 1) * step);
            int bw = xR - xL;
            int bh = yB - yT;
            if (bw > maxSingleBw) {
                splitMergedComponent(compId, cid, gw, sMinX, sMaxX, sMinY, sMaxY, y0, step, w, h, minBw, maxSingleBw, minBh, out);
            } else if (bw >= minBw && bh >= minBh && bh >= bw * 1.50f) {
                RawBottle rb = new RawBottle();
                rb.left = xL;
                rb.top = yT;
                rb.right = xR;
                rb.bottom = yB;
                out.add(rb);
            }
        }
    }

    private static boolean isYellowGlow(int rgb) {
        int r = (rgb >> 16) & 255;
        int g = (rgb >> 8) & 255;
        int b = rgb & 255;
        return r > 195 && g > 180 && b < 95 && Math.abs(r - g) < 55;
    }

    private static int[] estimateBackground(Pixels px) {
        int w = px.w;
        int h = px.h;
        int[] xs = {10, 20, w - 11, w - 21};
        int[] ys = {(int) (h * 0.30f), (int) (h * 0.45f), (int) (h * 0.65f), (int) (h * 0.76f)};
        int[] rs = new int[xs.length * ys.length];
        int[] gs = new int[rs.length];
        int[] bs = new int[rs.length];
        int k = 0;
        for (int x : xs) {
            for (int y : ys) {
                int rgb = px.at(x, y);
                rs[k] = (rgb >> 16) & 255;
                gs[k] = (rgb >> 8) & 255;
                bs[k] = rgb & 255;
                k++;
            }
        }
        Arrays.sort(rs);
        Arrays.sort(gs);
        Arrays.sort(bs);
        return new int[]{rs[k / 2], gs[k / 2], bs[k / 2]};
    }

    private static int detectTopBoxColors(Pixels px, int[][] colorRgb, int colorCount) {
        int w = px.w;
        int h = px.h;
        int mask = 0;
        float[] slotX = {0.210f, 0.403f, 0.596f, 0.789f};
        int yStart = (int) (h * 0.130f);
        int yEnd = (int) (h * 0.175f);
        int halfW = (int) (w * 0.055f);

        for (float fx : slotX) {
            int cx = Math.round(w * fx);
            int sr = 0, sg = 0, sb = 0, sc = 0;
            for (int y = yStart; y < yEnd; y += 2) {
                for (int x = cx - halfW; x <= cx + halfW; x += 2) {
                    if (x < 0 || x >= w) continue;
                    int rgb = px.at(x, y);
                    int r = (rgb >> 16) & 255;
                    int g = (rgb >> 8) & 255;
                    int b = rgb & 255;
                    int maxC = Math.max(r, Math.max(g, b));
                    int minC = Math.min(r, Math.min(g, b));
                    float sat = maxC > 0 ? (float) (maxC - minC) / maxC : 0f;
                    if (sat > 0.35f && maxC > 95) {
                        sr += r;
                        sg += g;
                        sb += b;
                        sc++;
                    }
                }
            }
            if (sc >= 25) {
                int[] avg = {sr / sc, sg / sc, sb / sc};
                int bestC = -1;
                double bestD = 155.0;
                for (int c = 1; c <= colorCount; c++) {
                    double d = colorDist(avg, colorRgb[c]);
                    if (d < bestD) {
                        bestD = d;
                        bestC = c;
                    }
                }
                if (bestC > 0) {
                    mask |= (1 << bestC);
                }
            }
        }
        return mask;
    }

    static double colorDist(int[] a, int[] b) {
        double dr = a[0] - b[0];
        double dg = a[1] - b[1];
        double db = a[2] - b[2];
        double rMean = (a[0] + b[0]) * 0.5;
        return Math.sqrt((2.0 + rMean / 256.0) * dr * dr + 4.0 * dg * dg + (2.0 + (255.0 - rMean) / 256.0) * db * db) * 0.55;
    }
}
