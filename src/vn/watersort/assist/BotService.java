package vn.watersort.assist;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.app.KeyguardManager;
import android.content.ContentValues;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Path;
import android.hardware.HardwareBuffer;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.MediaStore;
import java.io.OutputStream;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

public class BotService extends AccessibilityService {
    static final String GAME_PKG = "puzzle.sand.sort.challenge";
    static BotService live;

    static final int SPEED_SMART = 0;
    static final int SPEED_TURBO = 1;
    static final int SPEED_SAFE = 2;

    private WindowManager wm;
    private SharedPreferences prefs;
    private LinearLayout overlay;
    private WindowManager.LayoutParams overlayLp;
    private Button btnPlay;
    private TextView txtStatus;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();

    private volatile int[] pixelBuf;
    private boolean running;
    private boolean scanOnly;
    private boolean userHidden;
    private int epoch;
    private BottleReader.State lastStable;
    private BottleReader.State lastActedBoard;
    private int lastMoveKey = -1;
    private int sameMoveRetries;
    private final Set<Integer> blockedMoves = new HashSet<>();
    private int movesDone;
    private int missingFrames;
    private int awayCount;
    private int adRedirectRetries;
    private long lastInGameMs;
    private long absentSinceMs;
    private long lastActionTapMs;
    private long nextShotMs;
    private String statusMsg = "Sẵn sàng";
    private final String[] logRing = new String[40];
    private int logHead;

    void logEvent(String msg) {
        long sec = (SystemClock.uptimeMillis() / 1000L) % 10000L;
        logRing[logHead % logRing.length] = "[" + sec + "s] " + msg;
        logHead++;
    }

    String dumpLogs() {
        StringBuilder sb = new StringBuilder();
        int count = Math.min(logHead, logRing.length);
        int start = logHead - count;
        for (int i = start; i < logHead; i++) {
            sb.append(logRing[i % logRing.length]).append('\n');
        }
        return sb.length() == 0 ? "Chưa có nhật ký" : sb.toString();
    }

    private final Runnable tick = this::captureFrame;
    private final Runnable refreshTask = this::refreshOverlayVisibility;

    private final Runnable watchdog = () -> {
        if (running && !scanOnly) {
            epoch++;
            status("Kết nối lại màn hình…");
            schedule(900);
        } else if (running) {
            stopBot("Quá thời gian quét");
        }
    };

    private final Runnable poll = new Runnable() {
        @Override
        public void run() {
            if (BotService.live != BotService.this) return;
            refreshOverlayVisibility();
            main.postDelayed(this, running ? 750L : 950L);
        }
    };

    boolean isRunning() {
        return running;
    }

    boolean isOverlayVisible() {
        return overlay != null;
    }

    void arm() {
        userHidden = false;
        main.postDelayed(refreshTask, 200L);
    }

    @Override
    public void onServiceConnected() {
        super.onServiceConnected();
        live = this;
        wm = getSystemService(WindowManager.class);
        prefs = getSharedPreferences("watersort_prefs", 0);
        TemplateMatcher.initFromAndroid(this);
        main.removeCallbacks(poll);
        main.post(poll);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null) return;
        if (event.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            main.removeCallbacks(refreshTask);
            main.postDelayed(refreshTask, 80L);
        }
    }

    private boolean isIgnoredSystemPkg(String pkg) {
        return pkg.isEmpty()
                || pkg.equals(getPackageName())
                || pkg.equals("com.android.systemui")
                || pkg.contains("inputmethod")
                || pkg.contains("keyboard")
                || pkg.contains("gboard");
    }

    String currentForegroundPkg() {
        KeyguardManager km = getSystemService(KeyguardManager.class);
        if (km != null && km.isKeyguardLocked()) return "__LOCKED__";
        try {
            AccessibilityNodeInfo root = getRootInActiveWindow();
            if (root != null) {
                String p = ScreenActions.norm(root.getPackageName());
                root.recycle();
                if (!isIgnoredSystemPkg(p)) return p;
            }
            List<AccessibilityWindowInfo> wins = getWindows();
            try {
                for (AccessibilityWindowInfo w : wins) {
                    if (w.getType() == AccessibilityWindowInfo.TYPE_APPLICATION && w.isFocused()) {
                        AccessibilityNodeInfo r = w.getRoot();
                        if (r != null) {
                            String p = ScreenActions.norm(r.getPackageName());
                            r.recycle();
                            if (!isIgnoredSystemPkg(p)) return p;
                        }
                    }
                }
            } finally {
                for (AccessibilityWindowInfo w : wins) w.recycle();
            }
        } catch (Exception ignored) {
        }
        return "";
    }

    private boolean isRecoverableAdRedirect(String pkg) {
        if (!running || scanOnly) return false;
        boolean autoAds = prefs == null || prefs.getBoolean("auto_ads", true);
        if (!autoAds || !ScreenActions.isAdRedirectPkg(pkg)) return false;
        return lastInGameMs > 0L && (SystemClock.uptimeMillis() - lastInGameMs) < 25000L;
    }

    private boolean isGameOrAdForeground(String pkg) {
        if (GAME_PKG.equals(pkg)) return true;
        boolean autoAds = prefs == null || prefs.getBoolean("auto_ads", true);
        if (autoAds && ScreenActions.isAdWindow(pkg)) return true;
        return isRecoverableAdRedirect(pkg);
    }

    private void refreshOverlayVisibility() {
        if (wm == null || live != this) return;
        boolean autoBar = prefs == null || prefs.getBoolean("auto_bar", true);
        String pkg = currentForegroundPkg();
        if (isGameOrAdForeground(pkg)) {
            if (!ScreenActions.isAdRedirectPkg(pkg)) {
                lastInGameMs = SystemClock.uptimeMillis();
            }
            absentSinceMs = 0L;
            if (autoBar && !userHidden && overlay == null) {
                showOverlay();
            }
            return;
        }
        if ("__LOCKED__".equals(pkg) || (!pkg.isEmpty() && !isGameOrAdForeground(pkg))) {
            long now = SystemClock.uptimeMillis();
            if (absentSinceMs == 0L) absentSinceMs = now;
            if (now - absentSinceMs >= 2600L) {
                if (running) {
                    stopBot("Đã rời game · " + movesDone + " bước");
                }
                if (autoBar) {
                    hideOverlay();
                    userHidden = false;
                }
            }
        }
    }

    AccessibilityNodeInfo foregroundRoot() {
        try {
            AccessibilityNodeInfo root = getRootInActiveWindow();
            if (root != null && !getPackageName().equals(ScreenActions.norm(root.getPackageName()))) {
                return root;
            }
            if (root != null) root.recycle();
        } catch (Exception ignored) {
        }
        return null;
    }

    void showOverlay() {
        if (wm == null || overlay != null) return;

        overlay = new LinearLayout(this);
        overlay.setOrientation(LinearLayout.VERTICAL);
        int pad = MainActivity.dp(this, 5);
        overlay.setPadding(pad, pad, pad, pad);
        overlay.setBackground(MainActivity.shape(0xE8161233, MainActivity.dp(this, 14)));

        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER);

        btnPlay = makeBtn("CHƠI", 0xFF4CE0B3, 0xFF102A28, 70, v -> {
            if (!running) startBot(false);
            else stopBot("Đã dừng · " + movesDone + " bước");
        });
        if (running) {
            btnPlay.setText("DỪNG");
            btnPlay.setBackground(MainActivity.shape(0xFFFF7A6B, MainActivity.dp(this, 9)));
        }
        row.addView(btnPlay);

        row.addView(makeBtn("QUÉT", 0xFFE2E8F0, 0xFF102A28, 56, v -> {
            if (running) stopBot("Dừng để quét");
            startBot(true);
        }));

        row.addView(makeBtn("LƯU", 0xFF334155, 0xFFE2E8F0, 44, v -> captureDebugSnapshot()));

        Button close = makeBtn("×", 0xFF2B2457, 0xFFFFFFFF, 34, v -> {
            stopBot("Đã ẩn thanh nổi");
            userHidden = true;
            hideOverlay();
        });
        close.setTextSize(19f);
        row.addView(close);

        overlay.addView(row);

        txtStatus = new TextView(this);
        txtStatus.setTextSize(11f);
        txtStatus.setTextColor(0xFFFFFFFF);
        txtStatus.setGravity(Gravity.CENTER);
        txtStatus.setMaxLines(2);
        txtStatus.setPadding(0, MainActivity.dp(this, 3), 0, 0);
        txtStatus.setText(statusMsg);
        overlay.addView(txtStatus, new LinearLayout.LayoutParams(MainActivity.dp(this, 214), -2));

        overlayLp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                -3);
        overlayLp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        overlayLp.y = MainActivity.dp(this, 8);

        txtStatus.setOnTouchListener(new View.OnTouchListener() {
            private int startX, startY;
            private float touchX, touchY;
            @Override
            public boolean onTouch(View v, MotionEvent e) {
                if (overlayLp == null || overlay == null) return false;
                switch (e.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        startX = overlayLp.x;
                        startY = overlayLp.y;
                        touchX = e.getRawX();
                        touchY = e.getRawY();
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        overlayLp.x = startX + Math.round(e.getRawX() - touchX);
                        overlayLp.y = startY + Math.round(e.getRawY() - touchY);
                        try { wm.updateViewLayout(overlay, overlayLp); } catch (RuntimeException ignored) {}
                        return true;
                }
                return false;
            }
        });

        try {
            wm.addView(overlay, overlayLp);
        } catch (RuntimeException e) {
            overlay = null;
            btnPlay = null;
            txtStatus = null;
        }
    }

    void hideOverlay() {
        if (overlay != null && wm != null) {
            try { wm.removeView(overlay); } catch (RuntimeException ignored) {}
        }
        overlay = null;
        btnPlay = null;
        txtStatus = null;
    }

    private Button makeBtn(String text, int bg, int fg, int widthDp, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextColor(fg);
        b.setTextSize(12f);
        b.setAllCaps(false);
        b.setMinWidth(0);
        b.setMinHeight(0);
        b.setMinimumWidth(0);
        b.setMinimumHeight(0);
        b.setPadding(0, 0, 0, 0);
        b.setStateListAnimator(null);
        b.setBackground(MainActivity.shape(bg, MainActivity.dp(this, 9)));
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MainActivity.dp(this, widthDp), MainActivity.dp(this, 34));
        lp.setMargins(MainActivity.dp(this, 2), 0, MainActivity.dp(this, 2), 0);
        b.setLayoutParams(lp);
        return b;
    }

    void status(String msg) {
        if (!msg.equals(statusMsg)) {
            logEvent(msg);
        }
        statusMsg = msg;
        if (txtStatus != null) {
            txtStatus.setText(msg);
        }
    }

    void startBot(boolean scan) {
        String pkg = currentForegroundPkg();
        if ("__LOCKED__".equals(pkg)) {
            status("Hãy mở khóa màn hình");
            return;
        }
        epoch++;
        running = true;
        scanOnly = scan;
        lastStable = null;
        lastActedBoard = null;
        lastMoveKey = -1;
        sameMoveRetries = 0;
        blockedMoves.clear();
        movesDone = 0;
        missingFrames = 0;
        awayCount = 0;
        adRedirectRetries = 0;
        lastInGameMs = SystemClock.uptimeMillis();
        if (btnPlay != null) {
            btnPlay.setText("DỪNG");
            btnPlay.setBackground(MainActivity.shape(0xFFFF7A6B, MainActivity.dp(this, 9)));
        }
        status(scan ? "Đang quét chai…" : "Đang phân tích A*…");
        schedule(45);
    }

    void stopBot(String msg) {
        epoch++;
        running = false;
        scanOnly = false;
        lastStable = null;
        lastActedBoard = null;
        blockedMoves.clear();
        awayCount = 0;
        adRedirectRetries = 0;
        main.removeCallbacks(tick);
        main.removeCallbacks(watchdog);
        pixelBuf = null;
        if (btnPlay != null) {
            btnPlay.setText("CHƠI");
            btnPlay.setBackground(MainActivity.shape(0xFF4CE0B3, MainActivity.dp(this, 9)));
        }
        status(msg);
        if (prefs != null) {
            prefs.edit().putString("last", msg).apply();
        }
    }

    private void schedule(int delayMs) {
        if (!running) return;
        main.removeCallbacks(watchdog);
        main.removeCallbacks(tick);
        long wait = Math.max(delayMs, nextShotMs - SystemClock.uptimeMillis());
        main.postDelayed(tick, wait);
    }

    private boolean isActive(int token) {
        return running && token == epoch && live == this;
    }

    private void captureFrame() {
        if (!running) return;
        final int token = epoch;
        String curPkg = currentForegroundPkg();
        if ("__LOCKED__".equals(curPkg)) {
            stopBot("Màn hình khóa · " + movesDone + " bước");
            return;
        }
        if (isRecoverableAdRedirect(curPkg)) {
            adRedirectRetries++;
            if (adRedirectRetries == 1) {
                status("Quay lại game từ quảng cáo…");
                performGlobalAction(GLOBAL_ACTION_BACK);
                schedule(850);
                return;
            } else if (adRedirectRetries <= 6) {
                status("Mở lại game…");
                try {
                    Intent launch = getPackageManager().getLaunchIntentForPackage(GAME_PKG);
                    if (launch != null) {
                        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
                        startActivity(launch);
                    }
                } catch (Exception ignored) {
                }
                schedule(1000);
                return;
            }
            stopBot("Đã rời game · " + movesDone + " bước");
            return;
        }
        if (!curPkg.isEmpty() && !isGameOrAdForeground(curPkg)) {
            awayCount++;
            if (awayCount >= 4) {
                stopBot("Đã rời game · " + movesDone + " bước");
                return;
            }
            schedule(600);
            return;
        }
        awayCount = 0;
        adRedirectRetries = 0;
        if (!curPkg.isEmpty()) {
            lastInGameMs = SystemClock.uptimeMillis();
        }

        main.removeCallbacks(watchdog);
        main.postDelayed(watchdog, 8000L);
        nextShotMs = SystemClock.uptimeMillis() + 340L;
        final Set<Integer> blockedSnapshot = new HashSet<>(blockedMoves);
        try {
            takeScreenshot(0, getMainExecutor(), new AccessibilityService.TakeScreenshotCallback() {
                @Override
                public void onSuccess(AccessibilityService.ScreenshotResult result) {
                    if (!isActive(token)) {
                        result.getHardwareBuffer().close();
                        return;
                    }
                    try {
                        worker.execute(() -> processScreenshot(result, token, blockedSnapshot));
                    } catch (RejectedExecutionException e) {
                        result.getHardwareBuffer().close();
                    }
                }

                @Override
                public void onFailure(int errorCode) {
                    if (!isActive(token)) return;
                    if (errorCode == 3) {
                        schedule(480);
                    } else if (scanOnly) {
                        stopBot("Không chụp được màn hình");
                    } else {
                        schedule(650);
                    }
                }
            });
        } catch (RuntimeException e) {
            stopBot("Thiếu quyền chụp màn hình");
        }
    }

    private void processScreenshot(AccessibilityService.ScreenshotResult result, int token, Set<Integer> blockedSnapshot) {
        Bitmap hw = null;
        Bitmap copy = null;
        try (HardwareBuffer hb = result.getHardwareBuffer()) {
            hw = Bitmap.wrapHardwareBuffer(hb, result.getColorSpace());
            if (hw == null) throw new IllegalStateException();
            copy = hw.copy(Bitmap.Config.ARGB_8888, false);
            if (copy == null) throw new IllegalStateException();

            int w = copy.getWidth();
            int h = copy.getHeight();
            int[] buf = pixelBuf;
            if (buf == null || buf.length != w * h) {
                buf = new int[w * h];
                pixelBuf = buf;
            }
            copy.getPixels(buf, 0, w, 0, 0, w, h);
            long t0 = SystemClock.elapsedRealtimeNanos();
            BottleReader.Pixels px = new BottleReader.Pixels(buf, w, h);
            BottleReader.State state = BottleReader.read(px);
            long t1 = SystemClock.elapsedRealtimeNanos();
            WaterSolver.Solution sol = (state != null) ? WaterSolver.solve(state, 50000, blockedSnapshot) : null;
            long t2 = SystemClock.elapsedRealtimeNanos();

            boolean autoAds = prefs == null || prefs.getBoolean("auto_ads", true);
            boolean autoNext = prefs == null || prefs.getBoolean("auto_next", true);
            ScreenActions.Target visualAction = (state == null && !scanOnly)
                    ? ScreenActions.findVisualTarget(px, autoAds, autoNext) : null;
            long t3 = SystemClock.elapsedRealtimeNanos();
            long readMs = (t1 - t0) / 1_000_000L;
            long solveMs = (t2 - t1) / 1_000_000L;
            long matchMs = (t3 - t2) / 1_000_000L;
            if (readMs + solveMs + matchMs > 120L) {
                logEvent("PERF slow: read=" + readMs + "ms solve=" + solveMs + "ms match=" + matchMs + "ms");
            }
            Arrays.fill(buf, 0);

            main.post(() -> {
                if (isActive(token)) {
                    onAnalysisResult(state, sol, visualAction, w, h, token);
                }
            });
        } catch (Exception | OutOfMemoryError e) {
            pixelBuf = null;
            main.post(() -> {
                if (isActive(token)) {
                    if (scanOnly) stopBot("Lỗi đọc màn hình");
                    else schedule(650);
                }
            });
        } finally {
            if (copy != null) copy.recycle();
            if (hw != null) hw.recycle();
        }
    }

    private void captureDebugSnapshot() {
        status("Đang lưu ảnh Debug…");
        try {
            takeScreenshot(0, getMainExecutor(), new AccessibilityService.TakeScreenshotCallback() {
                @Override
                public void onSuccess(AccessibilityService.ScreenshotResult result) {
                    try {
                        worker.execute(() -> {
                            Bitmap hw = null;
                            Bitmap copy = null;
                            try (HardwareBuffer hb = result.getHardwareBuffer()) {
                                hw = Bitmap.wrapHardwareBuffer(hb, result.getColorSpace());
                                if (hw == null) throw new IllegalStateException();
                                copy = hw.copy(Bitmap.Config.ARGB_8888, false);
                                if (copy == null) throw new IllegalStateException();
                                String fname = "ws_debug_" + (System.currentTimeMillis() / 1000L) + ".png";
                                ContentValues cv = new ContentValues();
                                cv.put(MediaStore.Images.Media.DISPLAY_NAME, fname);
                                cv.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
                                cv.put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/WaterSortDebug");
                                Uri uri = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv);
                                if (uri != null) {
                                    try (OutputStream os = getContentResolver().openOutputStream(uri)) {
                                        if (os != null) copy.compress(Bitmap.CompressFormat.PNG, 100, os);
                                    }
                                    main.post(() -> status("Đã lưu: Pictures/WaterSortDebug"));
                                } else {
                                    main.post(() -> status("Không lưu được ảnh Debug"));
                                }
                            } catch (Exception e) {
                                main.post(() -> status("Lỗi lưu ảnh Debug"));
                            } finally {
                                if (copy != null) copy.recycle();
                                if (hw != null) hw.recycle();
                            }
                        });
                    } catch (RejectedExecutionException e) {
                        result.getHardwareBuffer().close();
                    }
                }

                @Override
                public void onFailure(int errorCode) {
                    status("Chụp ảnh Debug thất bại");
                }
            });
        } catch (RuntimeException e) {
            status("Thiếu quyền chụp màn hình");
        }
    }

    private void onAnalysisResult(BottleReader.State state, WaterSolver.Solution sol,
                                  ScreenActions.Target visualAction, int w, int h, int token) {
        if (state == null) {
            lastStable = null;
            lastActedBoard = null;
            blockedMoves.clear();
            if (scanOnly) {
                stopBot("Chưa thấy chai nước");
                return;
            }
            missingFrames++;
            boolean autoAds = prefs == null || prefs.getBoolean("auto_ads", true);
            boolean autoNext = prefs == null || prefs.getBoolean("auto_next", true);
            boolean ready = missingFrames >= 2
                    || (visualAction != null && visualAction.kind == ScreenActions.KIND_AD_CLOSE);
            if ((autoAds || autoNext) && ready && SystemClock.uptimeMillis() - lastActionTapMs > 1400L) {
                ScreenActions.Target target = null;
                boolean adScreen = false;
                AccessibilityNodeInfo root = foregroundRoot();
                if (root != null) {
                    try {
                        adScreen = ScreenActions.hasFullscreenAdMarkers(root, h);
                        target = ScreenActions.findNodeTarget(root, GAME_PKG, w, h, autoAds, autoNext && !adScreen);
                    } finally {
                        root.recycle();
                    }
                }
                if (target == null && visualAction != null) {
                    if (visualAction.kind == ScreenActions.KIND_AD_CLOSE || !adScreen) {
                        target = visualAction;
                    }
                }
                if (target != null && !overlayContains(target.x, target.y)) {
                    lastActionTapMs = SystemClock.uptimeMillis();
                    String conf = target.score < 0.999f ? (" " + Math.round(target.score * 100f) + "%") : "";
                    if (target.kind == ScreenActions.KIND_AD_CLOSE) {
                        status("Đóng quảng cáo (" + target.label + conf + ")");
                    } else {
                        status("Bấm " + target.label + conf + " sang màn");
                    }
                    dispatchTap(target.x, target.y, token, 900);
                    return;
                }
            }
            status("Chờ màn chơi…");
            schedule(420);
            return;
        }

        missingFrames = 0;

        // If board changed from last acted board, clear anti-stuck blocked moves!
        if (lastActedBoard != null && !state.sameBoard(lastActedBoard)) {
            blockedMoves.clear();
            lastActedBoard = null;
            lastMoveKey = -1;
            sameMoveRetries = 0;
        }

        if (scanOnly) {
            if (sol == null || sol.moves.isEmpty()) {
                stopBot(state.bottles.length + " chai · " + state.colorCount + " màu · Đã xong");
            } else {
                WaterSolver.Move m = sol.moves.get(0);
                stopBot(state.bottles.length + " chai · " + state.colorCount + " màu · "
                        + sol.moves.size() + " bước (" + (m.from + 1) + "→" + (m.to + 1) + ")");
            }
            return;
        }

        if (sol == null || sol.moves.isEmpty()) {
            if (!blockedMoves.isEmpty()) {
                blockedMoves.clear();
                schedule(500);
                return;
            }
            status("Chờ thu chai / sang màn…");
            schedule(650);
            return;
        }

        int speed = prefs == null ? SPEED_SMART : prefs.getInt("speed", SPEED_SMART);
        if (speed != SPEED_TURBO && !state.sameBoard(lastStable)) {
            lastStable = state;
            status("Đọc " + state.bottles.length + " chai · " + sol.moves.size() + " bước");
            schedule(speed == SPEED_SMART ? 170 : 270);
            return;
        }

        WaterSolver.Move move = sol.moves.get(0);
        int mKey = move.key();

        // Anti-stuck: if same board + same move failed twice (e.g. BottleStatic or rock-locked), skip it!
        if (lastActedBoard != null && state.sameBoard(lastActedBoard) && mKey == lastMoveKey) {
            sameMoveRetries++;
            if (sameMoveRetries >= 2) {
                blockedMoves.add(mKey);
                lastMoveKey = -1;
                sameMoveRetries = 0;
                status("Bỏ qua nước bị khóa, tìm hướng khác…");
                schedule(200);
                return;
            }
        } else {
            lastActedBoard = state;
            lastMoveKey = mKey;
            sameMoveRetries = 0;
        }

        BottleReader.Bottle src = state.bottles[move.from];
        BottleReader.Bottle dst = state.bottles[move.to];
        lastStable = null;

        if (state.selectedIdx >= 0 && state.selectedIdx != move.from) {
            BottleReader.Bottle sel = state.bottles[state.selectedIdx];
            status("Bỏ chọn chai " + (state.selectedIdx + 1));
            dispatchTap(sel.cx, sel.cy, token, 220);
            return;
        }

        movesDone++;
        status("Rót " + (move.from + 1) + " → " + (move.to + 1) + "  ·  Còn " + sol.moves.size());

        int settleMs;
        if (speed == SPEED_TURBO) {
            settleMs = move.completesBottle ? 1500 : 620;
        } else if (speed == SPEED_SAFE) {
            settleMs = move.completesBottle ? 2500 : 1250;
        } else {
            // SPEED_SMART: tuned for Sand Sorting Challenge Unity pour & fly-to-box animations
            settleMs = move.completesBottle ? 2200 : 900;
        }

        if (state.selectedIdx == move.from) {
            dispatchTap(dst.cx, dst.cy, token, settleMs);
        } else {
            dispatchPour(src.cx, src.cy, dst.cx, dst.cy, token, settleMs);
        }
    }

    private void dispatchPour(int x1, int y1, int x2, int y2, int token, int afterDelayMs) {
        if (overlayContains(x1, y1) || overlayContains(x2, y2)) {
            status("Hãy kéo thanh nổi ra chỗ khác");
            schedule(600);
            return;
        }
        GestureDescription.Builder b = new GestureDescription.Builder();
        Path p1 = new Path();
        p1.moveTo(x1, y1);
        b.addStroke(new GestureDescription.StrokeDescription(p1, 0L, 55L));
        Path p2 = new Path();
        p2.moveTo(x2, y2);
        b.addStroke(new GestureDescription.StrokeDescription(p2, 240L, 55L));

        dispatchGesture(b.build(), new AccessibilityService.GestureResultCallback() {
            @Override
            public void onCompleted(GestureDescription gestureDescription) {
                if (isActive(token)) schedule(afterDelayMs);
            }

            @Override
            public void onCancelled(GestureDescription gestureDescription) {
                if (isActive(token)) schedule(450);
            }
        }, main);
    }

    private void dispatchTap(int x, int y, int token, int afterDelayMs) {
        GestureDescription.Builder b = new GestureDescription.Builder();
        Path p = new Path();
        p.moveTo(x, y);
        b.addStroke(new GestureDescription.StrokeDescription(p, 0L, 45L));
        dispatchGesture(b.build(), new AccessibilityService.GestureResultCallback() {
            @Override
            public void onCompleted(GestureDescription gestureDescription) {
                if (isActive(token)) schedule(afterDelayMs);
            }

            @Override
            public void onCancelled(GestureDescription gestureDescription) {
                if (isActive(token)) schedule(550);
            }
        }, main);
    }

    private boolean overlayContains(int x, int y) {
        if (overlay == null) return false;
        int[] loc = new int[2];
        overlay.getLocationOnScreen(loc);
        return x >= loc[0] && x < loc[0] + overlay.getWidth()
                && y >= loc[1] && y < loc[1] + overlay.getHeight();
    }

    @Override
    public void onInterrupt() {
        stopBot("Trợ năng bị ngắt");
    }

    @Override
    public void onDestroy() {
        stopBot("Đã tắt trợ năng");
        hideOverlay();
        main.removeCallbacksAndMessages(null);
        worker.shutdown();
        if (live == this) live = null;
        super.onDestroy();
    }
}
