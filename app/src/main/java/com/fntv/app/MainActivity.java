package com.fntv.app;

import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.util.Log;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;

import com.fntv.app.api.FnApiManager;
import com.fntv.app.api.model.ApiResponse;
import com.fntv.app.api.model.LoginRequest;
import com.fntv.app.api.model.LoginResponseData;

import java.util.List;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class MainActivity extends AppCompatActivity {
    private static final String TAG = "MainActivity";

    static {
        AppCompatDelegate.setCompatVectorFromResourcesEnabled(true);
    }

    private EditText etHost, etUser, etPass;
    private EditText etFnidHost, etFnidUser, etFnidPass;
    private CheckBox cbRemember;
    private View httpBlock, fnidBlock;
    private LinearLayout loginWrapper, loginColumn, qrPanel;
    private ImageView ivQr;
    private TextView tvQrUrl, tvQrTip, tvLoginHint;
    private TextView btnHttpMode, btnFnIdMode, btnScanLan, btnQrInput;
    private Button btnLogin;
    private SharedPreferences prefs;
    private boolean isLoggingIn = false;
    private boolean isFnIdMode = false;
    private long loginStartTime;
    private float density;

    private LanScanner lanScanner;
    private RemoteInputServer remoteInput;
    private AlertDialog scanDialog;
    private AlertDialog qrDialog;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        ThemeManager.applySaved(this);
        AppLog.init(this);
        FnApiManager.getInstance().enableDiskCache(this);
        final Thread.UncaughtExceptionHandler prevHandler = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((th, ex) -> {
            AppLog.e("CRASH", "未捕获异常 in " + th.getName(), ex);
            if (prevHandler != null) prevHandler.uncaughtException(th, ex);
        });
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        applyEdgeToEdge();

        // 登录页也铺一层海报背景：用上次在首页缓存下来的那张（模糊+压暗已烘好）
        View loginRoot = findViewById(R.id.loginRoot);
        if (loginRoot != null) PosterBackdrop.applyCachedTo(loginRoot);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            getWindow().setStatusBarColor(Color.TRANSPARENT);
            getWindow().setNavigationBarColor(Color.TRANSPARENT);
        }

        prefs = getSharedPreferences("fntv_prefs", MODE_PRIVATE);
        density = getResources().getDisplayMetrics().density;

        bindViews();
        setupModeSwitch();
        setupActions();

        isFnIdMode = "fnid".equals(prefs.getString("login_mode", ""));
        applyModeUi();
        loadInputs();
        applyOrientationLayout();

        btnLogin.setOnClickListener(v -> doLogin());

        // 自动登录（仅冷启动时触发，手动退出登录不触发）
        boolean skipAuto = getIntent().getBooleanExtra("skip_auto_login", false);
        if (!skipAuto) {
            btnLogin.postDelayed(this::autoLoginIfPossible, 320);
        }
    }

    private void bindViews() {
        etHost = findViewById(R.id.etHost);
        etUser = findViewById(R.id.etUser);
        etPass = findViewById(R.id.etPass);
        etFnidHost = findViewById(R.id.etFnidHost);
        etFnidUser = findViewById(R.id.etFnidUser);
        etFnidPass = findViewById(R.id.etFnidPass);
        cbRemember = findViewById(R.id.cbRemember);
        httpBlock = findViewById(R.id.httpBlock);
        fnidBlock = findViewById(R.id.fnidBlock);
        btnHttpMode = findViewById(R.id.btnHttpMode);
        btnFnIdMode = findViewById(R.id.btnFnIdMode);
        btnScanLan = findViewById(R.id.btnScanLan);
        btnQrInput = findViewById(R.id.btnQrInput);
        btnLogin = findViewById(R.id.btnLogin);
        loginWrapper = findViewById(R.id.loginWrapper);
        loginColumn = findViewById(R.id.loginColumn);
        qrPanel = findViewById(R.id.qrPanel);
        ivQr = findViewById(R.id.ivQr);
        tvQrUrl = findViewById(R.id.tvQrUrl);
        tvQrTip = findViewById(R.id.tvQrTip);
        tvLoginHint = findViewById(R.id.tvLoginHint);

        // 密码框默认隐藏明文，进页面时不弹软键盘
        etPass.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        etFnidPass.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
    }

    // ==================== 横竖屏布局 ====================

    /**
     * 竖屏：单栏，扫码走弹窗。
     * 横屏：左表单 + 右常驻二维码面板，电视上不用再点按钮弹窗。
     */
    private void applyOrientationLayout() {
        boolean landscape = getResources().getConfiguration().orientation
                == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
        int screenW = getResources().getDisplayMetrics().widthPixels;
        int inner = screenW - dp(40);          // wrapper 左右 padding

        if (landscape) {
            loginWrapper.setOrientation(LinearLayout.HORIZONTAL);
            loginWrapper.setGravity(Gravity.CENTER);

            int gap = dp(26);
            int qrW = (int) Math.min(inner * 0.40f, dp(320));
            int colW = Math.min(inner - qrW - gap, dp(460));
            if (colW < dp(300)) {              // 极窄横屏（手机）退回单栏
                landscape = false;
            } else {
                ViewGroup.LayoutParams colLp = loginColumn.getLayoutParams();
                colLp.width = colW;
                loginColumn.setLayoutParams(colLp);

                LinearLayout.LayoutParams qrLp = (LinearLayout.LayoutParams) qrPanel.getLayoutParams();
                qrLp.width = qrW;
                qrLp.leftMargin = gap;
                qrPanel.setLayoutParams(qrLp);

                int qrSide = qrW - dp(36) - dp(16);
                ViewGroup.LayoutParams ilp = ivQr.getLayoutParams();
                ilp.width = qrSide;
                ilp.height = qrSide;
                ivQr.setLayoutParams(ilp);

                qrPanel.setVisibility(View.VISIBLE);
                btnQrInput.setVisibility(View.GONE);
                tvLoginHint.setVisibility(View.GONE);
                startQrPanel(qrSide);
            }
        }

        if (!landscape) {
            loginWrapper.setOrientation(LinearLayout.VERTICAL);
            loginWrapper.setGravity(Gravity.CENTER_HORIZONTAL);
            ViewGroup.LayoutParams colLp = loginColumn.getLayoutParams();
            colLp.width = ViewGroup.LayoutParams.MATCH_PARENT;
            loginColumn.setLayoutParams(colLp);
            qrPanel.setVisibility(View.GONE);
            btnQrInput.setVisibility(View.VISIBLE);
            tvLoginHint.setVisibility(View.VISIBLE);
            stopRemoteInput();
        }

        // 登录卡跟随列宽
        View card = findViewById(R.id.loginCard);
        if (card != null) {
            ViewGroup.LayoutParams lp = card.getLayoutParams();
            lp.width = ViewGroup.LayoutParams.MATCH_PARENT;
            card.setLayoutParams(lp);
        }
    }

    @Override
    public void onConfigurationChanged(android.content.res.Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        applyOrientationLayout();
    }

    // ==================== 手机扫码服务 ====================

    /** 确保手机输入服务在跑，返回手机可访问的地址；失败返回 null */
    private String ensureRemoteInput() {
        if (remoteInput != null) {
            String u = remoteInput.buildUrl();
            if (u != null) return u;
        }
        remoteInput = new RemoteInputServer();
        int port = remoteInput.start(this, etHost.getText().toString().trim(),
                (host, user, pass) -> runOnUiThread(() ->
                        applyCredentialsFromPhone(host, user, pass)));
        if (port < 0) {
            remoteInput = null;
            return null;
        }
        return remoteInput.buildUrl();
    }

    private void stopRemoteInput() {
        if (remoteInput != null) {
            remoteInput.stop();
            remoteInput = null;
        }
    }

    /** 把二维码画进横屏右侧面板 */
    private void startQrPanel(int qrSide) {
        String url = ensureRemoteInput();
        if (url == null) {
            ivQr.setImageDrawable(null);
            tvQrUrl.setText("没检测到局域网地址，请确认电视已联网");
            return;
        }
        AppLog.d(TAG, "常驻二维码: " + url);
        ivQr.setImageBitmap(QrCodeUtil.encode(url, qrSide, 0xFF000000, 0xFFFFFFFF));
        tvQrUrl.setText(url);
    }

    // ==================== 登录方式切换 ====================

    private void setupModeSwitch() {
        View.OnClickListener l = v -> {
            boolean newMode = (v == btnFnIdMode);
            if (newMode == isFnIdMode) return;
            saveInputs();
            isFnIdMode = newMode;
            applyModeUi();
            loadInputs();
        };
        btnHttpMode.setOnClickListener(l);
        btnFnIdMode.setOnClickListener(l);
    }

    private void applyModeUi() {
        httpBlock.setVisibility(isFnIdMode ? View.GONE : View.VISIBLE);
        fnidBlock.setVisibility(isFnIdMode ? View.VISIBLE : View.GONE);
        btnHttpMode.setSelected(!isFnIdMode);
        btnFnIdMode.setSelected(isFnIdMode);
        btnHttpMode.setTextColor(getResources().getColor(
                isFnIdMode ? R.color.text_hint : R.color.colorAccent));
        btnFnIdMode.setTextColor(getResources().getColor(
                isFnIdMode ? R.color.colorAccent : R.color.text_hint));
        // 扫码/扫描只在服务器登录下有用
        btnScanLan.setVisibility(isFnIdMode ? View.GONE : View.VISIBLE);
        ((TextView) findViewById(R.id.tvLoginHint)).setText(isFnIdMode
                ? "FN ID 登录需要先在飞牛账号中心绑定设备"
                : "电视上打字麻烦？点「手机扫码输入」，用手机填完自动登录");
    }

    private void setupActions() {
        btnScanLan.setOnClickListener(v -> showScanDialog());
        btnQrInput.setOnClickListener(v -> showQrDialog());
        // 只是焦点落上去时边框高亮，勾选交给 CheckBox 自己处理（重复 toggle 会互相抵消）
    }

    // ==================== 扫描局域网 ====================

    private void showScanDialog() {
        final float d = density;
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding((int) (20 * d), (int) (18 * d), (int) (20 * d), (int) (14 * d));

        TextView title = new TextView(this);
        title.setText("扫描局域网");
        title.setTextColor(getResources().getColor(R.color.text_primary));
        title.setTextSize(17);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        root.addView(title);

        final TextView status = new TextView(this);
        status.setText("正在查找同一网络下的飞牛设备…");
        status.setTextColor(getResources().getColor(R.color.text_secondary));
        status.setTextSize(13);
        status.setPadding(0, (int) (8 * d), 0, (int) (10 * d));
        root.addView(status);

        final LinearLayout listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        ScrollView sv = new ScrollView(this);
        LinearLayout.LayoutParams svLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, (int) (300 * d));
        sv.setLayoutParams(svLp);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(listBox);
        root.addView(sv);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setPadding(0, (int) (12 * d), 0, 0);

        TextView rescan = new TextView(this);
        rescan.setText("重新扫描");
        styleChip(rescan);
        actions.addView(rescan);

        TextView manual = new TextView(this);
        manual.setText("手动输入地址");
        styleChip(manual);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, (int) (44 * d));
        mlp.leftMargin = (int) (10 * d);
        manual.setLayoutParams(mlp);
        actions.addView(manual);
        root.addView(actions);

        scanDialog = new AlertDialog.Builder(this)
                .setView(root)
                .setCancelable(true)
                .create();
        scanDialog.setOnDismissListener(dd -> {
            if (lanScanner != null) {
                lanScanner.cancel();
                lanScanner = null;
            }
        });

        rescan.setOnClickListener(v -> startScan(listBox, status));
        manual.setOnClickListener(v -> {
            scanDialog.dismiss();
            etHost.requestFocus();
            Toast.makeText(this, "手动输入服务器地址，例如 192.168.1.10:5666", Toast.LENGTH_LONG).show();
        });

        scanDialog.show();
        startScan(listBox, status);
    }

    private void startScan(final LinearLayout listBox, final TextView status) {
        listBox.removeAllViews();
        status.setText("正在查找同一网络下的飞牛设备…");
        if (lanScanner != null) lanScanner.cancel();
        lanScanner = new LanScanner();
        final long t0 = System.currentTimeMillis();
        lanScanner.scan(this, guessScanPort(), new LanScanner.Listener() {
            @Override
            public void onScanStarted(int totalHosts) {
                if (totalHosts > 0) status.setText("正在扫描 " + totalHosts + " 个地址…");
            }

            @Override
            public void onDeviceFound(LanScanner.Device device) {
                status.setText("已发现 " + (listBox.getChildCount() + 1) + " 台设备，选择后自动填入");
                listBox.addView(makeDeviceRow(device));
            }

            @Override
            public void onProgress(int done, int total) {
                if (listBox.getChildCount() == 0) {
                    status.setText("正在扫描… " + (done * 100 / Math.max(1, total)) + "%");
                }
            }

            @Override
            public void onScanFinished(List<LanScanner.Device> devices) {
                long cost = (System.currentTimeMillis() - t0) / 1000;
                if (devices.isEmpty()) {
                    status.setText("没找到设备（" + cost + "s）。确认电视和 NAS 在同一个路由器下，"
                            + "或 NAS 端口不是 5666 时手动输入地址。");
                } else {
                    status.setText("找到 " + devices.size() + " 台设备（" + cost + "s），选择一台继续");
                }
            }
        });
    }

    private View makeDeviceRow(final LanScanner.Device device) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackgroundResource(R.drawable.bg_row_focus);
        row.setFocusable(true);
        row.setPadding((int) (14 * density), (int) (12 * density),
                (int) (14 * density), (int) (12 * density));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = (int) (8 * density);
        row.setLayoutParams(lp);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setLayoutParams(new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        TextView name = new TextView(this);
        name.setText(device.getDisplayName());
        name.setTextColor(getResources().getColor(R.color.text_primary));
        name.setTextSize(15);
        name.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        texts.addView(name);

        TextView sub = new TextView(this);
        sub.setText(device.getDisplaySub());
        sub.setTextColor(getResources().getColor(R.color.text_hint));
        sub.setTextSize(12);
        sub.setPadding(0, (int) (3 * density), 0, 0);
        texts.addView(sub);
        row.addView(texts);

        TextView go = new TextView(this);
        go.setText("使用 ›");
        go.setTextColor(getResources().getColor(R.color.colorAccent));
        go.setTextSize(13);
        row.addView(go);

        row.setOnClickListener(v -> {
            String url = device.getBaseUrl();
            etHost.setText(url);
            if (scanDialog != null) scanDialog.dismiss();
            Toast.makeText(this, "已选择 " + device.getDisplayName(), Toast.LENGTH_SHORT).show();
            // 该地址以前登录过就直接自动登录
            String lastHost = prefs.getString("host", "");
            if (normalize(lastHost).equalsIgnoreCase(normalize(url))
                    && prefs.getBoolean("remember", false)
                    && !prefs.getString("pass", "").isEmpty()) {
                etUser.setText(prefs.getString("user", etUser.getText().toString()));
                etPass.setText(prefs.getString("pass", ""));
                doLoginHttp(url, etUser.getText().toString(), etPass.getText().toString());
            } else {
                etUser.requestFocus();
            }
        });
        return row;
    }

    /** 扫描端口：用户手输的地址里带端口就用它，否则用飞牛默认 5666 */
    private int guessScanPort() {
        String h = etHost.getText().toString().trim();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(":(\\d{2,5})").matcher(h);
        if (m.find()) {
            try {
                int p = Integer.parseInt(m.group(1));
                if (p > 0 && p < 65536) return p;
            } catch (Throwable ignored) {
            }
        }
        return LanScanner.DEFAULT_PORT;
    }

    // ==================== 手机扫码输入 ====================

    private void showQrDialog() {
        stopRemoteInput();
        String url = ensureRemoteInput();
        if (url == null) {
            Toast.makeText(this, "手机输入服务启动失败，请检查网络后重试", Toast.LENGTH_LONG).show();
            return;
        }
        AppLog.d(TAG, "扫码地址: " + url);

        final float d = density;
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding((int) (26 * d), (int) (22 * d), (int) (26 * d), (int) (18 * d));
        root.setBackgroundResource(R.drawable.bg_card);
        root.setLayoutParams(new LinearLayout.LayoutParams((int) (420 * d),
                ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView title = new TextView(this);
        title.setText("用手机扫码登录");
        title.setTextColor(getResources().getColor(R.color.text_primary));
        title.setTextSize(17);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        root.addView(title);

        TextView sub = new TextView(this);
        sub.setText("手机和电视连同一个 WiFi，扫码后填写账号密码，电视端会自动登录");
        sub.setTextColor(getResources().getColor(R.color.text_secondary));
        sub.setTextSize(12);
        sub.setGravity(Gravity.CENTER);
        sub.setPadding(0, (int) (8 * d), 0, (int) (14 * d));
        root.addView(sub);

        int qrSize = (int) (280 * d);
        Bitmap qr = QrCodeUtil.encode(url, qrSize, 0xFF000000, 0xFFFFFFFF);
        ImageView iv = new ImageView(this);
        iv.setImageBitmap(qr);
        iv.setBackgroundColor(0xFFFFFFFF);
        iv.setPadding((int) (8 * d), (int) (8 * d), (int) (8 * d), (int) (8 * d));
        LinearLayout.LayoutParams ivLp = new LinearLayout.LayoutParams(qrSize, qrSize);
        iv.setLayoutParams(ivLp);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        root.addView(iv);

        TextView addr = new TextView(this);
        addr.setText(url);
        addr.setTextColor(getResources().getColor(R.color.text_hint));
        addr.setTextSize(11);
        addr.setGravity(Gravity.CENTER);
        addr.setPadding(0, (int) (12 * d), 0, (int) (6 * d));
        root.addView(addr);

        TextView tip = new TextView(this);
        tip.setText("扫不出码？在手机浏览器里手动打开上面的地址");
        tip.setTextColor(getResources().getColor(R.color.text_hint));
        tip.setTextSize(11);
        tip.setGravity(Gravity.CENTER);
        root.addView(tip);

        TextView close = new TextView(this);
        close.setText("关 闭");
        close.setGravity(Gravity.CENTER);
        close.setTextColor(getResources().getColor(R.color.text_primary));
        close.setTextSize(14);
        close.setBackgroundResource(R.drawable.bg_row_focus);
        close.setFocusable(true);
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                (int) (140 * d), (int) (44 * d));
        cLp.topMargin = (int) (16 * d);
        close.setLayoutParams(cLp);
        close.setOnClickListener(v -> qrDialog.dismiss());
        root.addView(close);

        qrDialog = new AlertDialog.Builder(this).setView(root).setCancelable(true).create();
        qrDialog.setOnDismissListener(dd -> {
            if (remoteInput != null) {
                remoteInput.stop();
                remoteInput = null;
            }
        });
        qrDialog.show();
        close.requestFocus();
    }

    /** 手机提交上来的账号信息：回填 + 自动登录 */
    private void applyCredentialsFromPhone(String host, String user, String pass) {
        isFnIdMode = false;
        applyModeUi();
        etHost.setText(host);
        etUser.setText(user);
        etPass.setText(pass);
        cbRemember.setChecked(true);
        if (qrDialog != null && qrDialog.isShowing()) qrDialog.dismiss();
        Toast.makeText(this, "已收到手机填写的信息，正在登录…", Toast.LENGTH_SHORT).show();
        btnLogin.postDelayed(() -> doLoginHttp(host, user, pass), 260);
    }

    // ==================== 数据保存 / 恢复 ====================

    private void saveInputs() {
        SharedPreferences.Editor e = prefs.edit();
        e.putString("host", etHost.getText().toString().trim());
        e.putString("user", etUser.getText().toString().trim());
        e.putString("fnid_host", etFnidHost.getText().toString().trim());
        e.putString("fnid_user", etFnidUser.getText().toString().trim());
        boolean rem = cbRemember.isChecked();
        e.putBoolean("remember", rem);
        e.putBoolean("fnid_remember", rem);
        if (rem) {
            e.putString("pass", etPass.getText().toString().trim());
            e.putString("fnid_pass", etFnidPass.getText().toString().trim());
        } else {
            e.remove("pass");
            e.remove("fnid_pass");
        }
        e.apply();
    }

    private void loadInputs() {
        etHost.setText(prefs.getString("host", ""));
        etUser.setText(prefs.getString("user", ""));
        etFnidHost.setText(prefs.getString("fnid_host", ""));
        etFnidUser.setText(prefs.getString("fnid_user", ""));
        boolean rem = prefs.getBoolean("remember", false);
        cbRemember.setChecked(rem);
        etPass.setText(rem ? prefs.getString("pass", "") : "");
        etFnidPass.setText(prefs.getBoolean("fnid_remember", false)
                ? prefs.getString("fnid_pass", "") : "");
    }

    private void autoLoginIfPossible() {
        if (isFnIdMode) {
            String id = etFnidHost.getText().toString().trim();
            String u = etFnidUser.getText().toString().trim();
            String p = etFnidPass.getText().toString().trim();
            if (!id.isEmpty() && !u.isEmpty() && !p.isEmpty() && prefs.getBoolean("fnid_remember", false)) {
                btnLogin.setText("自动登录中...");
                doLogin();
            }
        } else {
            String h = etHost.getText().toString().trim();
            String u = etUser.getText().toString().trim();
            String p = etPass.getText().toString().trim();
            if (!h.isEmpty() && !u.isEmpty() && !p.isEmpty() && prefs.getBoolean("remember", false)) {
                btnLogin.setText("自动登录中...");
                doLoginHttp(h, u, p);
            }
        }
    }

    private String normalize(String url) {
        if (url == null) return "";
        String s = url.trim().toLowerCase();
        s = s.replace("http://", "").replace("https://", "");
        while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
        return s;
    }

    // ==================== 登录逻辑 ====================

    private void doLogin() {
        if (isLoggingIn) return;

        if (isFnIdMode) {
            final String id = etFnidHost.getText().toString().trim();
            final String u = etFnidUser.getText().toString().trim();
            final String p = etFnidPass.getText().toString().trim();
            if (id.isEmpty() || u.isEmpty() || p.isEmpty()) {
                Toast.makeText(this, "所有字段都不能为空", Toast.LENGTH_SHORT).show();
                return;
            }
            isLoggingIn = true;
            btnLogin.setEnabled(false);
            btnLogin.setText("登录中...");
            if (!FnIdLoginHelper.isFnId(id)) {
                Toast.makeText(this, "FN ID 格式不正确（6-30 位字符，不含点号和斜杠）", Toast.LENGTH_LONG).show();
                resetLoginState();
                return;
            }
            saveInputs();
            new FnIdLoginHelper(this, id, u, p, new FnIdLoginHelper.FnIdCallback() {
                @Override
                public void onSuccess(String token, String domain) {
                    onFnIdLoginSuccess(token, domain, u, p);
                }

                @Override
                public void onError(String message) {
                    runOnUiThread(() -> {
                        Toast.makeText(MainActivity.this, "FN ID 登录失败: " + message, Toast.LENGTH_LONG).show();
                        resetLoginState();
                    });
                }
            }).start();
            return;
        }

        final String host = etHost.getText().toString().trim();
        final String user = etUser.getText().toString().trim();
        final String pass = etPass.getText().toString().trim();
        if (host.isEmpty() || user.isEmpty() || pass.isEmpty()) {
            Toast.makeText(this, "服务器地址、用户名、密码都要填", Toast.LENGTH_SHORT).show();
            return;
        }
        isLoggingIn = true;
        btnLogin.setEnabled(false);
        btnLogin.setText("登录中...");
        saveInputs();
        doLoginHttp(host, user, pass);
    }

    private void onFnIdLoginSuccess(String token, String domain, String user, String pass) {
        FnApiManager.getInstance().setToken(token);
        String rawFnId = etFnidHost.getText().toString().trim();
        SharedPreferences.Editor e = prefs.edit();
        e.putString("fnid_host", rawFnId);
        e.putString("fnid_user", user);
        boolean rem = cbRemember.isChecked();
        e.putBoolean("fnid_remember", rem);
        if (rem) e.putString("fnid_pass", pass);
        else e.remove("fnid_pass");
        e.putString("host", domain);
        e.putString("login_mode", "fnid");
        e.putBoolean("_was_fnid", true);
        e.apply();
        Log.i(TAG, "FN ID 登录成功！fnId=" + rawFnId + " domain=" + domain);
        Toast.makeText(this, "FN ID 登录成功！", Toast.LENGTH_SHORT).show();
        startActivity(new Intent(this, HomeActivity.class));
        finish();
    }

    private void doLoginHttp(String host, String user, String pass) {
        loginStartTime = System.currentTimeMillis();
        if (!host.startsWith("http://") && !host.startsWith("https://")) host = "http://" + host;

        SharedPreferences.Editor e = prefs.edit();
        e.putString("host", host);
        e.putString("user", user);
        boolean rem = cbRemember.isChecked();
        e.putBoolean("remember", rem);
        if (rem) e.putString("pass", pass);
        else e.remove("pass");
        e.putString("login_mode", "http");
        e.apply();

        FnApiManager.getInstance().updateBaseUrl(host);
        Log.d(TAG, "尝试登录到: " + host + ", 用户: " + user);

        FnApiManager.getInstance().getApi().login(new LoginRequest(user, pass))
                .enqueue(new Callback<ApiResponse<LoginResponseData>>() {
                    @Override
                    public void onResponse(Call<ApiResponse<LoginResponseData>> call,
                                           Response<ApiResponse<LoginResponseData>> response) {
                        if (response.isSuccessful() && response.body() != null) {
                            if (response.body().code == 0) {
                                FnApiManager.getInstance().setToken(response.body().data.token);
                                Log.i(TAG, "HTTP 登录成功！耗时 "
                                        + (System.currentTimeMillis() - loginStartTime) + "ms");
                                Toast.makeText(MainActivity.this, "登录成功！", Toast.LENGTH_SHORT).show();
                                startActivity(new Intent(MainActivity.this, HomeActivity.class));
                                finish();
                                return;
                            } else {
                                Toast.makeText(MainActivity.this,
                                        "登录失败: " + response.body().msg, Toast.LENGTH_LONG).show();
                            }
                        } else {
                            Toast.makeText(MainActivity.this, "服务器响应异常，请检查地址后重试",
                                    Toast.LENGTH_LONG).show();
                        }
                        resetLoginState();
                    }

                    @Override
                    public void onFailure(Call<ApiResponse<LoginResponseData>> call, Throwable t) {
                        Log.e(TAG, "网络请求失败: " + t.getMessage(), t);
                        Toast.makeText(MainActivity.this,
                                "连不上服务器: " + t.getMessage(), Toast.LENGTH_LONG).show();
                        resetLoginState();
                    }
                });
    }

    private void resetLoginState() {
        isLoggingIn = false;
        btnLogin.setEnabled(true);
        btnLogin.setText("登 录");
    }

    // ==================== 小工具 ====================

    private void styleChip(TextView tv) {
        tv.setBackgroundResource(R.drawable.bg_action_chip);
        tv.setTextColor(getResources().getColor(R.color.text_primary));
        tv.setTextSize(13);
        tv.setGravity(Gravity.CENTER);
        tv.setFocusable(true);
        tv.setPadding((int) (18 * density), 0, (int) (18 * density), 0);
        tv.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, (int) (44 * density)));
    }

    private int dp(int v) {
        return (int) (v * density + 0.5f);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (lanScanner != null) lanScanner.cancel();
        if (remoteInput != null) remoteInput.stop();
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_ESCAPE) {
            finish();
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    /** 沉浸式（小白条/状态栏）：内容延伸到系统栏下方，并给内容加 padding 避让 */
    private void applyEdgeToEdge() {
        if (android.os.Build.VERSION.SDK_INT >= 21) {
            android.view.Window w = getWindow();
            w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
            w.setStatusBarColor(0x00000000);
            w.setNavigationBarColor(0x00000000);
            if (android.os.Build.VERSION.SDK_INT >= 29) {
                w.setStatusBarContrastEnforced(false);
                w.setNavigationBarContrastEnforced(false);
            }
            boolean night = (getResources().getConfiguration().uiMode
                    & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                    == android.content.res.Configuration.UI_MODE_NIGHT_YES;
            int flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
            if (!night && android.os.Build.VERSION.SDK_INT >= 23) {
                flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            }
            if (!night && android.os.Build.VERSION.SDK_INT >= 26) {
                flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            }
            w.getDecorView().setSystemUiVisibility(flags);
        }
    }
}
