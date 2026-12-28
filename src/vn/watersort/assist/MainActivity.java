package vn.watersort.assist;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.VpnService;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {
    private static final int REQ_VPN = 4001;

    static final int INK = 0xFF161233;
    static final int ACCENT = 0xFF4CE0B3;
    static final int CORAL = 0xFFFF7A6B;
    static final int BG = 0xFFF4F5FA;
    static final int WHITE = 0xFFFFFFFF;
    static final int MUTED = 0xFF5A5E75;

    private SharedPreferences prefs;
    private TextView txtState;
    private TextView txtAdBlock;
    private TextView txtDiag;
    private TextView txtSpeedDesc;
    private Button btnLaunch;
    private Button btnStop;
    private Button btnAdBlock;
    private final Button[] speedBtns = new Button[3];

    static int dp(android.content.Context ctx, int v) {
        return Math.round(v * ctx.getResources().getDisplayMetrics().density);
    }

    static GradientDrawable shape(int color, int radiusPx) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(radiusPx);
        return d;
    }

    private LinearLayout.LayoutParams lp(int topDp) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        p.topMargin = dp(this, topDp);
        return p;
    }

    private TextView text(LinearLayout parent, String s, int sp, int color, boolean bold, int topDp) {
        TextView tv = new TextView(this);
        tv.setText(s);
        tv.setTextSize(sp);
        tv.setTextColor(color);
        tv.setLineSpacing(dp(this, 2), 1.0f);
        if (bold) tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        parent.addView(tv, lp(topDp));
        return tv;
    }

    private LinearLayout card(LinearLayout parent, int bg, int topDp) {
        LinearLayout ll = new LinearLayout(this);
        ll.setOrientation(LinearLayout.VERTICAL);
        ll.setBackground(shape(bg, dp(this, 18)));
        ll.setPadding(dp(this, 16), dp(this, 15), dp(this, 16), dp(this, 16));
        parent.addView(ll, lp(topDp));
        return ll;
    }

    private Button button(LinearLayout parent, String label, int bg, int fg, Runnable action) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(15f);
        b.setTextColor(fg);
        b.setBackground(shape(bg, dp(this, 12)));
        b.setPadding(dp(this, 8), dp(this, 10), dp(this, 8), dp(this, 10));
        b.setStateListAnimator(null);
        b.setMinHeight(dp(this, 46));
        b.setOnClickListener(v -> action.run());
        parent.addView(b, lp(10));
        return b;
    }

    private void toggle(LinearLayout parent, String key, boolean def, String title, String sub) {
        Switch sw = new Switch(this);
        sw.setChecked(prefs.getBoolean(key, def));
        sw.setText(title);
        sw.setTextColor(INK);
        sw.setTextSize(15.5f);
        sw.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        sw.setMinHeight(dp(this, 44));
        sw.setOnCheckedChangeListener((b, c) -> prefs.edit().putBoolean(key, c).apply());
        parent.addView(sw, lp(4));
        text(parent, sub, 13, MUTED, false, 0);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(INK);
        getWindow().setNavigationBarColor(INK);
        prefs = getSharedPreferences("watersort_prefs", 0);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG);
        scroll.setFillViewport(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(this, 15), dp(this, 14), dp(this, 15), dp(this, 24));
        scroll.addView(root);

        LinearLayout hero = card(root, INK, 0);
        text(hero, "WATERSORT ASSIST   /   6.1  (MAA-ZNCC)", 12, ACCENT, true, 0).setLetterSpacing(0.08f);
        text(hero, "Sand Sorting Auto + AdBlock", 22, WHITE, true, 6);
        txtState = text(hero, "", 14, 0xFFC7CBE6, false, 4);

        btnLaunch = button(hero, "Mở game Sand Sorting", ACCENT, INK, this::launchGame);

        btnStop = button(hero, "Dừng tự chơi", CORAL, INK, () -> {
            if (BotService.live != null) {
                BotService.live.stopBot("Đã dừng từ app");
            }
            refresh();
        });

        button(hero, "Cài đặt trợ năng", 0xFF2B2457, WHITE, this::openAccessibility);

        // Dedicated 100% Ad-Block card (Local DNS-only VPN scoped to game only)
        LinearLayout adCard = card(root, WHITE, 12);
        text(adCard, "Chặn 100% quảng cáo (VPN DNS)", 18, INK, true, 0);
        text(adCard, "Chặn toàn bộ 18 mạng quảng cáo của Sand Sorting Challenge ngay từ tầng DNS trước khi tải. Chỉ áp dụng riêng cho game, không ảnh hưởng app khác, không cần root.", 13, MUTED, false, 4);
        txtAdBlock = text(adCard, "", 13.5f > 0 ? 14 : 14, 0xFF0E7C5B, true, 6);
        btnAdBlock = button(adCard, "Bật chặn quảng cáo", INK, ACCENT, this::toggleAdBlock);

        LinearLayout speedCard = card(root, WHITE, 12);
        text(speedCard, "Chế độ tốc độ rót", 18, INK, true, 0);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        String[] labels = {"Thông minh", "Siêu nhanh", "Chắc chắn"};
        for (int i = 0; i < 3; i++) {
            final int mode = i;
            Button b = new Button(this);
            b.setText(labels[i]);
            b.setAllCaps(false);
            b.setTextSize(13.5f);
            b.setStateListAnimator(null);
            b.setPadding(dp(this, 4), dp(this, 8), dp(this, 4), dp(this, 8));
            b.setMinHeight(dp(this, 40));
            b.setOnClickListener(v -> {
                prefs.edit().putInt("speed", mode).apply();
                updateSpeedUi();
            });
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            blp.setMargins(dp(this, i == 0 ? 0 : 4), 0, dp(this, i == 2 ? 0 : 4), 0);
            row.addView(b, blp);
            speedBtns[i] = b;
        }
        speedCard.addView(row, lp(10));
        txtSpeedDesc = text(speedCard, "", 13, MUTED, false, 6);
        updateSpeedUi();

        LinearLayout opts = card(root, WHITE, 12);
        text(opts, "Tự động hóa full màn", 18, INK, true, 0);
        toggle(opts, "auto_next", true, "Tự bấm Claim / Mở rương / Sang màn",
                "Tự bấm Claim 20 ở Well Done!, nút nhận thưởng ở rương và qua màn liên tục.");
        toggle(opts, "auto_ads", true, "Dự phòng tự đóng quảng cáo đã lưu đệm",
                "Nếu có quảng cáo đã tải sẵn từ trước khi bật VPN, tự bấm Skip/Close hoặc dấu ×.");
        toggle(opts, "auto_bar", true, "Tự hiện thanh nổi khi vào game",
                "Tự bật thanh điều khiển khi mở Sand Sorting Challenge và tự ẩn khi thoát ra.");

        LinearLayout guide = card(root, WHITE, 12);
        text(guide, "Chẩn đoán & Nhật ký", 18, INK, true, 0);
        txtDiag = text(guide, "", 13, MUTED, false, 6);
        button(guide, "Sao chép nhật ký lỗi", BG, INK, () -> {
            String dump = BotService.live != null ? BotService.live.dumpLogs() : "Dịch vụ chưa chạy";
            ((ClipboardManager) getSystemService(ClipboardManager.class))
                    .setPrimaryClip(ClipData.newPlainText("WaterSort Logs", dump));
            Toast.makeText(this, "Đã sao chép nhật ký", Toast.LENGTH_SHORT).show();
        });

        setContentView(scroll);
        refresh();
    }

    private void toggleAdBlock() {
        if (AdBlockVpnService.active) {
            startService(new Intent(this, AdBlockVpnService.class).setAction(AdBlockVpnService.ACTION_STOP));
            Toast.makeText(this, "Đã tắt chặn quảng cáo", Toast.LENGTH_SHORT).show();
            btnAdBlock.postDelayed(this::refresh, 250);
            return;
        }
        Intent prep = VpnService.prepare(this);
        if (prep != null) {
            startActivityForResult(prep, REQ_VPN);
        } else {
            startAdBlockVpn();
        }
    }

    private void startAdBlockVpn() {
        startService(new Intent(this, AdBlockVpnService.class).setAction(AdBlockVpnService.ACTION_START));
        Toast.makeText(this, "Đã bật chặn 100% quảng cáo cho Sand Sorting!", Toast.LENGTH_SHORT).show();
        btnAdBlock.postDelayed(this::refresh, 250);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_VPN && resultCode == RESULT_OK) {
            startAdBlockVpn();
        } else if (requestCode == REQ_VPN) {
            Toast.makeText(this, "Bạn cần cho phép VPN cục bộ để chặn quảng cáo", Toast.LENGTH_LONG).show();
        }
    }

    private void launchGame() {
        if (BotService.live == null) {
            openAccessibility();
            return;
        }
        Intent intent = getPackageManager().getLaunchIntentForPackage(BotService.GAME_PKG);
        if (intent == null) {
            Toast.makeText(this, "Chưa thấy game Sand Sorting Challenge trên máy", Toast.LENGTH_LONG).show();
            return;
        }
        BotService.live.arm();
        try {
            startActivity(intent);
        } catch (Exception e) {
            Toast.makeText(this, "Không mở được game", Toast.LENGTH_SHORT).show();
        }
    }

    private void updateSpeedUi() {
        int mode = prefs.getInt("speed", BotService.SPEED_SMART);
        for (int i = 0; i < 3; i++) {
            boolean active = (i == mode);
            speedBtns[i].setBackground(shape(active ? INK : BG, dp(this, 10)));
            speedBtns[i].setTextColor(active ? ACCENT : MUTED);
        }
        if (mode == BotService.SPEED_TURBO) {
            txtSpeedDesc.setText("Siêu nhanh (~0.52s/lượt): rót tối đa tốc độ, không chờ xác nhận khung hình.");
        } else if (mode == BotService.SPEED_SAFE) {
            txtSpeedDesc.setText("Chắc chắn (~1.1s/lượt): chờ hoạt ảnh dừng hẳn trước mỗi lần rót.");
        } else {
            txtSpeedDesc.setText("Thông minh (~0.7s/lượt, khuyến nghị): rót nhanh, tự chờ 1.75s khi đóng nút bần/bay hộp.");
        }
    }

    private void openAccessibility() {
        try {
            startActivity(new Intent("android.settings.ACCESSIBILITY_SETTINGS"));
        } catch (Exception e) {
            Toast.makeText(this, "Không mở được Cài đặt Trợ năng", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    private void refresh() {
        if (txtState == null) return;
        boolean live = BotService.live != null;
        boolean hasGame;
        try {
            getPackageManager().getApplicationInfo(BotService.GAME_PKG, 0);
            hasGame = true;
        } catch (PackageManager.NameNotFoundException e) {
            hasGame = false;
        }
        boolean running = live && BotService.live.isRunning();
        txtState.setText((live ? "Đã bật trợ năng" : "Chưa bật trợ năng")
                + "  ·  " + (hasGame ? "Đã có game" : "Chưa thấy game"));
        btnLaunch.setText(!live ? "Bật WaterSort Assist 5" : (running ? "Trở lại game" : "Mở game Sand Sorting"));
        btnStop.setVisibility(running ? View.VISIBLE : View.GONE);

        boolean vpnOn = AdBlockVpnService.active;
        int blocked = AdBlockVpnService.blockedCount.get();
        txtAdBlock.setText(vpnOn
                ? ("ĐANG CHẶN QUẢNG CÁO  ·  Đã chặn " + blocked + " yêu cầu")
                : "Chưa bật chặn quảng cáo");
        txtAdBlock.setTextColor(vpnOn ? 0xFF0E7C5B : MUTED);
        btnAdBlock.setText(vpnOn ? "Tắt chặn quảng cáo" : "Bật chặn 100% quảng cáo");
        btnAdBlock.setBackground(shape(vpnOn ? CORAL : INK, dp(this, 12)));
        btnAdBlock.setTextColor(vpnOn ? INK : ACCENT);

        txtDiag.setText("Android " + Build.VERSION.RELEASE + " · Bản 5.0 (Full Auto + AdBlock)\n"
                + prefs.getString("last", "Chưa chạy phiên nào"));
    }
}
