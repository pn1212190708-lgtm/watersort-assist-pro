package vn.watersort.assist;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.PriorityQueue;
import java.util.Set;

/**
 * Weighted A* Water Sort Solver v3.0:
 * - Native variable-capacity bottles (4..8 slots packed into 64-bit long) for Bottle + BottleLong
 * - Supports '?' mystery layers (MYSTERY = 15) and burlap sack / crate sub-goals
 * - Supports root-level blockedMoves set for anti-stuck recovery (e.g. BottleStatic or rock-locked bottles)
 */
final class WaterSolver {
    static final int MYSTERY = BottleReader.MYSTERY_COLOR;

    static final class Move {
        final int from;
        final int to;
        final boolean completesBottle;

        Move(int from, int to, boolean completesBottle) {
            this.from = from;
            this.to = to;
            this.completesBottle = completesBottle;
        }

        int key() {
            return (from << 8) | to;
        }
    }

    static final class Solution {
        final List<Move> moves;
        final boolean solved;

        Solution(List<Move> moves, boolean solved) {
            this.moves = moves;
            this.solved = solved;
        }
    }

    private static final class Node implements Comparable<Node> {
        final long[] bottles;
        final Node parent;
        final int from;
        final int to;
        final boolean completes;
        final int g;
        final int h;
        final int f;

        Node(long[] bottles, Node parent, int from, int to, boolean completes, int g, int h) {
            this.bottles = bottles;
            this.parent = parent;
            this.from = from;
            this.to = to;
            this.completes = completes;
            this.g = g;
            this.h = h;
            this.f = g + h * 2;
        }

        @Override
        public int compareTo(Node o) {
            int cmp = Integer.compare(this.f, o.f);
            return cmp != 0 ? cmp : Integer.compare(this.g, o.g);
        }
    }

    static int count(long b, int cap) {
        int c = 0;
        while (c < cap && ((b >> (c * 4)) & 0xFL) != 0L) {
            c++;
        }
        return c;
    }

    static int slot(long b, int idx) {
        return (int) ((b >> (idx * 4)) & 0xFL);
    }

    static int topColor(long b, int cnt) {
        return cnt == 0 ? 0 : (int) ((b >> ((cnt - 1) * 4)) & 0xFL);
    }

    static int topRun(long b, int cnt) {
        if (cnt == 0) return 0;
        int col = topColor(b, cnt);
        int run = 1;
        for (int i = cnt - 2; i >= 0; i--) {
            if (slot(b, i) == col) run++;
            else break;
        }
        return run;
    }

    static boolean isComplete(long b, int cap) {
        int c0 = (int) (b & 0xFL);
        if (c0 == 0 || c0 == MYSTERY) return false;
        for (int i = 1; i < cap; i++) {
            if (((b >> (i * 4)) & 0xFL) != c0) return false;
        }
        return true;
    }

    static boolean isSolved(long[] bottles, int[] caps) {
        for (int i = 0; i < bottles.length; i++) {
            if (bottles[i] != 0L && !isComplete(bottles[i], caps[i])) {
                return false;
            }
        }
        return true;
    }

    private static int completedCount(long[] bottles, int[] caps) {
        int c = 0;
        for (int i = 0; i < bottles.length; i++) {
            if (isComplete(bottles[i], caps[i])) c++;
        }
        return c;
    }

    private static int exposedMysteryCount(long[] bottles, int[] caps) {
        int c = 0;
        for (int i = 0; i < bottles.length; i++) {
            int cnt = count(bottles[i], caps[i]);
            if (cnt > 0 && topColor(bottles[i], cnt) == MYSTERY) c++;
        }
        return c;
    }

    private static long canonicalHash(long[] bottles, int[] caps) {
        long[] keyed = new long[bottles.length];
        for (int i = 0; i < bottles.length; i++) {
            // Include capacity in high bits so 4-slot and 6-slot bottles stay distinct
            keyed[i] = bottles[i] | (((long) caps[i]) << 56);
        }
        Arrays.sort(keyed);
        long h = 0xcbf29ce484222325L;
        for (long v : keyed) {
            h ^= v;
            h *= 0x100000001b3L;
        }
        return h;
    }

    private static int heuristic(long[] bottles, int[] caps, int targetMask) {
        int transitions = 0;
        int incomplete = 0;
        int colorSpread = 0;
        int targetPenalty = 0;
        int coveredMystery = 0;
        int[] colorBottleCount = new int[16];

        for (int idx = 0; idx < bottles.length; idx++) {
            long b = bottles[idx];
            int cap = caps[idx];
            if (b == 0L || isComplete(b, cap)) continue;
            incomplete++;
            int cnt = count(b, cap);
            int prev = slot(b, 0);
            int seenMask = (prev != MYSTERY) ? (1 << prev) : 0;
            if (prev != MYSTERY) colorBottleCount[prev]++;
            for (int i = 1; i < cnt; i++) {
                int c = slot(b, i);
                if (prev == MYSTERY && c != MYSTERY) {
                    coveredMystery += (cnt - i);
                }
                if (c != prev) {
                    transitions++;
                    prev = c;
                }
                if (c != MYSTERY && (seenMask & (1 << c)) == 0) {
                    seenMask |= (1 << c);
                    colorBottleCount[c]++;
                }
            }
        }

        for (int c = 1; c < MYSTERY; c++) {
            if (colorBottleCount[c] > 1) {
                int spread = colorBottleCount[c] - 1;
                colorSpread += spread;
                if ((targetMask & (1 << c)) != 0) {
                    targetPenalty += spread * 2;
                }
            }
        }
        return transitions * 3 + colorSpread * 2 + targetPenalty + coveredMystery * 4 + incomplete;
    }

    static Solution solve(BottleReader.State state, int maxNodes) {
        return solve(state, maxNodes, null);
    }

    static Solution solve(BottleReader.State state, int maxNodes, Set<Integer> blockedRootMoves) {
        long[] start = state.packed();
        int[] caps = state.capacities();
        if (isSolved(start, caps)) {
            return new Solution(Collections.emptyList(), true);
        }

        int targetMask = state.targetMask;
        boolean subGoalMode = state.hasHidden;
        int startCompleted = completedCount(start, caps);
        int startExposedMystery = exposedMysteryCount(start, caps);

        PriorityQueue<Node> open = new PriorityQueue<>();
        HashSet<Long> visited = new HashSet<>();

        int startH = heuristic(start, caps, targetMask);
        Node root = new Node(start, null, -1, -1, false, 0, startH);
        open.add(root);
        visited.add(canonicalHash(start, caps));

        Node bestFallback = root;
        int bestFallbackH = startH;

        int expanded = 0;
        int n = start.length;

        while (!open.isEmpty() && expanded < maxNodes) {
            Node cur = open.poll();
            expanded++;

            long[] b = cur.bottles;
            if (isSolved(b, caps)) {
                return new Solution(reconstruct(cur), true);
            }
            if (subGoalMode && (completedCount(b, caps) > startCompleted || exposedMysteryCount(b, caps) > startExposedMystery)) {
                return new Solution(reconstruct(cur), true);
            }

            if (cur.h < bestFallbackH && cur.g > 0) {
                bestFallbackH = cur.h;
                bestFallback = cur;
            }

            int[] cnt = new int[n];
            int[] top = new int[n];
            int[] run = new int[n];
            boolean[] mono = new boolean[n];
            for (int i = 0; i < n; i++) {
                cnt[i] = count(b[i], caps[i]);
                top[i] = topColor(b[i], cnt[i]);
                run[i] = topRun(b[i], cnt[i]);
                mono[i] = cnt[i] > 0 && top[i] != MYSTERY && run[i] == cnt[i];
            }

            boolean isRoot = (cur.parent == null);

            for (int i = 0; i < n; i++) {
                if (cnt[i] == 0 || isComplete(b[i], caps[i]) || top[i] == MYSTERY) {
                    continue;
                }
                int usedEmptyCapMask = 0;
                for (int j = 0; j < n; j++) {
                    if (i == j || cnt[j] == caps[j] || isComplete(b[j], caps[j])) {
                        continue;
                    }
                    if (isRoot && blockedRootMoves != null && blockedRootMoves.contains((i << 8) | j)) {
                        continue;
                    }
                    if (cnt[j] == 0) {
                        if (mono[i] && caps[i] == caps[j]) {
                            continue;
                        }
                        int capBit = 1 << caps[j];
                        if ((usedEmptyCapMask & capBit) != 0) {
                            continue;
                        }
                        usedEmptyCapMask |= capBit;
                    } else if (top[j] != top[i]) {
                        continue;
                    }

                    int free = caps[j] - cnt[j];
                    int pour = Math.min(run[i], free);
                    if (pour <= 0) continue;

                    if (mono[i] && mono[j] && cnt[i] > cnt[j] && pour < run[i]) {
                        continue;
                    }

                    long[] next = b.clone();
                    long srcVal = next[i];
                    long dstVal = next[j];
                    int sc = cnt[i];
                    int dc = cnt[j];
                    long col = top[i];
                    for (int k = 0; k < pour; k++) {
                        sc--;
                        srcVal &= ~(0xFL << (sc * 4));
                        dstVal |= (col << (dc * 4));
                        dc++;
                    }
                    next[i] = srcVal;
                    next[j] = dstVal;

                    boolean completedNow = isComplete(dstVal, caps[j]);
                    long hash = canonicalHash(next, caps);
                    if (visited.add(hash)) {
                        int h = heuristic(next, caps, targetMask);
                        int bonus = (completedNow && (targetMask & (1 << (int) col)) != 0) ? -3 : (completedNow ? -1 : 0);
                        open.add(new Node(next, cur, i, j, completedNow, cur.g + 1, Math.max(0, h + bonus)));
                    }
                }
            }
        }

        return new Solution(reconstruct(bestFallback), false);
    }

    private static List<Move> reconstruct(Node node) {
        List<Move> moves = new ArrayList<>();
        Node cur = node;
        while (cur != null && cur.parent != null) {
            moves.add(new Move(cur.from, cur.to, cur.completes));
            cur = cur.parent;
        }
        Collections.reverse(moves);
        return moves;
    }
}
