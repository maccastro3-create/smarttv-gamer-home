package com.custom.tclhome;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.media.tv.TvContract;
import android.media.tv.TvInputInfo;
import android.media.tv.TvInputManager;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.text.TextUtils;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class MainActivity extends Activity {

    private static final String TAG = "SmartTVGamerHome";
    private static final String PREFS_NAME = "smarttv_gamer_home_prefs";
    private static final String KEY_PINNED = "pinned_pkgs";
    private static final String KEY_WEATHER_JSON = "weather_json";
    private static final String KEY_CITY_NAME = "city_name";
    private static final String KEY_CITY_LAT = "city_lat";
    private static final String KEY_CITY_LON = "city_lon";
    private static final String KEY_CITY_MANUAL = "city_manual";
    private static final String KEY_CONSOLE_BRAND_OVERRIDE = "console_brand_override"; // auto|xbox|ps5|switch|generic
    private static final String KEY_CONSOLE_INPUT_OVERRIDE = "console_input_override"; // auto or inputId

    private static final List<String> DEFAULT_PRIORITY = Arrays.asList(
            "com.google.android.youtube.tv",
            "com.netflix.ninja",
            "com.disney.disneyplus",
            "com.globo.globotv",
            "br.telecine.androidtv",
            "org.xbmc.kodi",
            "com.gamepass",
            "tv.pluto.android",
            "com.mercadolibre.android.mplay_tv",
            "br.com.encripta.looke",
            "com.explusalpha.Snes9xPlus",
            "com.esaba.downloader",
            "com.android.vending"
    );

    private TextView tvClock;
    private TextView tvDate;
    private TextView tvRam;
    private TextView tvNet;
    private TextView tvAppCount;
    private GridLayout appsGrid;

    // Dynamic Console Hero Card views
    private LinearLayout consoleCard;
    private ImageView ivConsoleLogo;
    private TextView tvConsoleBadge;
    private TextView tvConsoleTitle;
    private TextView tvConsoleSub;
    private String activeConsoleInputId;
    private String activeConsoleLabel = "Console";

    // Dynamic Weather views
    private TextView tvCityHeader;
    private TextView tvCurTemp;
    private TextView tvCurDesc;
    private LinearLayout hourlyStrip;
    private LinearLayout weeklyStrip;
    private String lastWeatherJson;
    private long lastWeatherFetchMs = 0L;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable statusTicker = new Runnable() {
        @Override
        public void run() {
            updateStatusBar();
            if (System.currentTimeMillis() - lastWeatherFetchMs > 30 * 60 * 1000L) {
                refreshLocationAndWeather(false);
            }
            handler.postDelayed(this, 15000);
        }
    };

    private final BroadcastReceiver pkgReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            populateAppsGrid();
        }
    };

    private static class AppEntry {
        String packageName;
        String label;
        Drawable banner;
        Drawable icon;
        Intent launchIntent;
        boolean pinned;
    }

    private static class TvChannelEntry {
        long id;
        String number;
        String name;
        String inputId;
        Uri customUri;
    }

    private static class HdmiPortInfo {
        String inputId;
        String portLabel;
        String customLabel;
        String cecName;
        boolean connected;
        int type;
    }

    private static class CityResult {
        String displayName;
        double lat;
        double lon;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundResource(R.drawable.bg_root);
        scroll.setVerticalScrollBarEnabled(false);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(34), dp(20), dp(34), dp(30));
        root.setClipToPadding(false);
        root.setClipChildren(false);
        scroll.addView(root, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        root.addView(buildTopBar());
        root.addView(spacer(dp(14)));
        root.addView(buildHeroRow());
        root.addView(spacer(dp(14)));
        root.addView(buildWeatherStrip());
        root.addView(spacer(dp(16)));
        root.addView(buildAppsHeader());
        root.addView(spacer(dp(10)));

        appsGrid = new GridLayout(this);
        appsGrid.setColumnCount(5);
        appsGrid.setClipChildren(false);
        appsGrid.setClipToPadding(false);
        root.addView(appsGrid, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        setContentView(scroll);

        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_PACKAGE_ADDED);
        filter.addAction(Intent.ACTION_PACKAGE_REMOVED);
        filter.addAction(Intent.ACTION_PACKAGE_CHANGED);
        filter.addDataScheme("package");
        registerReceiver(pkgReceiver, filter);

        updateConsoleHero();
        populateAppsGrid();
        updateStatusBar();

        SharedPreferences sp = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        lastWeatherJson = sp.getString(KEY_WEATHER_JSON, null);
        String savedCity = sp.getString(KEY_CITY_NAME, null);
        if (savedCity != null && tvCityHeader != null) {
            tvCityHeader.setText(savedCity.toUpperCase(Locale.ROOT));
        }
        if (lastWeatherJson != null) {
            renderWeatherFromJson(lastWeatherJson);
        }
        refreshLocationAndWeather(false);

        if (consoleCard != null) {
            consoleCard.requestFocus();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateStatusBar();
        updateConsoleHero();
        populateAppsGrid();
        if (System.currentTimeMillis() - lastWeatherFetchMs > 15 * 60 * 1000L) {
            refreshLocationAndWeather(false);
        }
        handler.removeCallbacks(statusTicker);
        handler.postDelayed(statusTicker, 15000);
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(statusTicker);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        try {
            unregisterReceiver(pkgReceiver);
        } catch (Exception ignored) {
        }
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            if (consoleCard != null) consoleCard.requestFocus();
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    // ==================== TOP BAR ====================

    private View buildTopBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setClipChildren(false);

        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.HORIZONTAL);
        left.setGravity(Gravity.CENTER_VERTICAL);

        tvClock = new TextView(this);
        tvClock.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
        tvClock.setTypeface(Typeface.DEFAULT_BOLD);
        tvClock.setTextColor(Color.parseColor("#F8FAFC"));
        left.addView(tvClock);

        LinearLayout dateWrap = new LinearLayout(this);
        dateWrap.setOrientation(LinearLayout.VERTICAL);
        dateWrap.setPadding(dp(12), 0, 0, 0);

        TextView brand = new TextView(this);
        brand.setText("SMARTTV GAMER HOME");
        brand.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        brand.setTypeface(Typeface.DEFAULT_BOLD);
        brand.setTextColor(Color.parseColor("#4ADE80"));
        brand.setLetterSpacing(0.12f);
        dateWrap.addView(brand);

        tvDate = new TextView(this);
        tvDate.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tvDate.setTextColor(Color.parseColor("#94A3B8"));
        dateWrap.addView(tvDate);

        left.addView(dateWrap);

        bar.addView(left, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.HORIZONTAL);
        right.setGravity(Gravity.CENTER_VERTICAL);
        right.setClipChildren(false);

        tvNet = makeStatusTag("● Rede", "#86EFAC");
        right.addView(tvNet);
        right.addView(hSpacer(dp(8)));

        tvRam = makeStatusTag("RAM: --", "#7DD3FC");
        right.addView(tvRam);
        right.addView(hSpacer(dp(10)));

        TextView btnOptimize = makePillButton("⚡ Limpar RAM");
        btnOptimize.setOnClickListener(v -> optimizeRam());
        right.addView(btnOptimize);
        right.addView(hSpacer(dp(8)));

        TextView btnSettings = makePillButton("⚙ Config");
        btnSettings.setOnClickListener(v -> openSettings());
        right.addView(btnSettings);

        bar.addView(right);
        return bar;
    }

    // ==================== HERO ROW (DYNAMIC CONSOLE + TV CHANNELS + PLAY STORE) ====================

    private View buildHeroRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setClipChildren(false);
        row.setClipToPadding(false);

        // 1. DYNAMIC CONSOLE HERO CARD (auto-detects Xbox / PS5 / Switch / HDMI)
        consoleCard = new LinearLayout(this);
        consoleCard.setOrientation(LinearLayout.HORIZONTAL);
        consoleCard.setGravity(Gravity.CENTER_VERTICAL);
        consoleCard.setBackgroundResource(R.drawable.bg_card_xbox);
        consoleCard.setPadding(dp(22), dp(14), dp(22), dp(14));
        consoleCard.setFocusable(true);
        consoleCard.setClickable(true);
        attachFocusScale(consoleCard, 1.04f);

        ivConsoleLogo = new ImageView(this);
        ivConsoleLogo.setImageResource(R.drawable.ic_xbox_logo);
        ivConsoleLogo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams logoLp = new LinearLayout.LayoutParams(dp(64), dp(64));
        logoLp.rightMargin = dp(18);
        consoleCard.addView(ivConsoleLogo, logoLp);

        LinearLayout consoleText = new LinearLayout(this);
        consoleText.setOrientation(LinearLayout.VERTICAL);

        tvConsoleBadge = new TextView(this);
        tvConsoleBadge.setText("HDMI · AUTO");
        tvConsoleBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        tvConsoleBadge.setTypeface(Typeface.DEFAULT_BOLD);
        tvConsoleBadge.setTextColor(Color.parseColor("#86EFAC"));
        tvConsoleBadge.setLetterSpacing(0.08f);
        consoleText.addView(tvConsoleBadge);

        tvConsoleTitle = new TextView(this);
        tvConsoleTitle.setText("CONSOLE");
        tvConsoleTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        tvConsoleTitle.setTypeface(Typeface.DEFAULT_BOLD);
        tvConsoleTitle.setTextColor(Color.WHITE);
        consoleText.addView(tvConsoleTitle);

        tvConsoleSub = new TextView(this);
        tvConsoleSub.setText("OK para jogar · Segure OK p/ configurar");
        tvConsoleSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        tvConsoleSub.setTextColor(Color.parseColor("#DCFCE7"));
        consoleText.addView(tvConsoleSub);

        consoleCard.addView(consoleText);
        consoleCard.setOnClickListener(v -> {
            if (activeConsoleInputId != null) {
                openHdmiInput(activeConsoleInputId, activeConsoleLabel);
            } else {
                showConsoleConfigDialog();
            }
        });
        consoleCard.setOnLongClickListener(v -> {
            showConsoleConfigDialog();
            return true;
        });

        LinearLayout.LayoutParams consoleLp = new LinearLayout.LayoutParams(0, dp(104), 1.55f);
        consoleLp.rightMargin = dp(12);
        row.addView(consoleCard, consoleLp);

        // 2. CANAIS ABERTOS & HDMI CARD
        LinearLayout tvCard = buildActionHeroCard(
                R.drawable.bg_card_tv,
                R.drawable.ic_tv_hdmi,
                "Canais de TV & HDMI",
                "Canais Abertos · Entradas HDMI",
                "#7DD3FC"
        );
        tvCard.setOnClickListener(v -> showTvAndInputsDialog());
        LinearLayout.LayoutParams tvLp = new LinearLayout.LayoutParams(0, dp(104), 1.1f);
        tvLp.rightMargin = dp(12);
        row.addView(tvCard, tvLp);

        // 3. INSTALAR APPS (PLAY STORE) CARD
        LinearLayout storeCard = buildActionHeroCard(
                R.drawable.bg_card_store,
                R.drawable.ic_store,
                "Instalar Apps",
                "Abrir Google Play Store",
                "#D8B4FE"
        );
        storeCard.setOnClickListener(v -> openPlayStore());
        LinearLayout.LayoutParams storeLp = new LinearLayout.LayoutParams(0, dp(104), 0.95f);
        row.addView(storeCard, storeLp);

        return row;
    }

    // ==================== DYNAMIC CONSOLE & HDMI DISCOVERY ====================

    private List<HdmiPortInfo> discoverHdmiPorts() {
        List<HdmiPortInfo> list = new ArrayList<>();
        try {
            TvInputManager tim = (TvInputManager) getSystemService(Context.TV_INPUT_SERVICE);
            if (tim == null) return list;
            for (TvInputInfo info : tim.getTvInputList()) {
                int type = info.getType();
                boolean isHdmiOrAv = (type == TvInputInfo.TYPE_HDMI
                        || type == TvInputInfo.TYPE_COMPOSITE
                        || type == TvInputInfo.TYPE_COMPONENT);
                if (!isHdmiOrAv) continue;

                HdmiPortInfo hp = new HdmiPortInfo();
                hp.inputId = info.getId();
                hp.type = type;
                CharSequence lbl = info.loadLabel(this);
                hp.portLabel = lbl != null ? lbl.toString() : "HDMI";
                CharSequence clbl = info.loadCustomLabel(this);
                hp.customLabel = clbl != null ? clbl.toString() : "";
                try {
                    Object hdi = info.getClass().getMethod("getHdmiDeviceInfo").invoke(info);
                    if (hdi != null) {
                        Object dn = hdi.getClass().getMethod("getDisplayName").invoke(hdi);
                        hp.cecName = dn != null ? dn.toString() : "";
                    } else {
                        hp.cecName = "";
                    }
                } catch (Exception ignored) {
                    hp.cecName = "";
                }
                hp.connected = (tim.getInputState(info.getId()) == TvInputManager.INPUT_STATE_CONNECTED);
                list.add(hp);
            }
        } catch (Exception e) {
            Log.w(TAG, "discoverHdmiPorts error: " + e.getMessage());
        }

        Collections.sort(list, (a, b) -> {
            if (a.type != b.type) {
                if (a.type == TvInputInfo.TYPE_HDMI) return -1;
                if (b.type == TvInputInfo.TYPE_HDMI) return 1;
            }
            return a.portLabel.compareToIgnoreCase(b.portLabel);
        });
        return list;
    }

    private String detectBrandFromText(String text) {
        if (text == null) return null;
        String lower = text.toLowerCase(Locale.ROOT);
        if (lower.contains("xbox")) return "xbox";
        if (lower.contains("ps5") || lower.contains("playstation 5")) return "ps5";
        if (lower.contains("ps4") || lower.contains("playstation") || lower.contains("ps3")) return "ps";
        if (lower.contains("switch") || lower.contains("nintendo")) return "switch";
        return null;
    }

    private void updateConsoleHero() {
        List<HdmiPortInfo> ports = discoverHdmiPorts();
        SharedPreferences sp = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        String brandOverride = sp.getString(KEY_CONSOLE_BRAND_OVERRIDE, "auto");
        String inputOverride = sp.getString(KEY_CONSOLE_INPUT_OVERRIDE, "auto");

        HdmiPortInfo chosen = null;
        String detectedBrand = null;

        // 1. Honor manual HDMI port if selected
        if (!"auto".equals(inputOverride)) {
            for (HdmiPortInfo p : ports) {
                if (p.inputId.equals(inputOverride)) {
                    chosen = p;
                    detectedBrand = detectBrandFromText(p.customLabel + " " + p.cecName + " " + p.portLabel);
                    break;
                }
            }
        }

        // 2. Auto-detect console port by CEC name or custom label (Xbox / PS5 / PlayStation / Switch)
        if (chosen == null) {
            for (HdmiPortInfo p : ports) {
                if (p.type != TvInputInfo.TYPE_HDMI) continue;
                String b = detectBrandFromText(p.customLabel + " " + p.cecName + " " + p.portLabel);
                if (b != null) {
                    chosen = p;
                    detectedBrand = b;
                    if (p.connected) break;
                }
            }
        }

        // 3. Fallback: first connected HDMI port, or first HDMI port
        if (chosen == null) {
            for (HdmiPortInfo p : ports) {
                if (p.type == TvInputInfo.TYPE_HDMI && p.connected) {
                    chosen = p;
                    break;
                }
            }
        }
        if (chosen == null && !ports.isEmpty()) {
            chosen = ports.get(0);
        }

        String finalBrand = !"auto".equals(brandOverride) ? brandOverride
                : (detectedBrand != null ? detectedBrand : "generic");

        String portTag = chosen != null ? chosen.portLabel.toUpperCase(Locale.ROOT) : "HDMI";
        String connSuffix = (chosen != null && chosen.connected) ? " · CONECTADO" : "";
        activeConsoleInputId = chosen != null ? chosen.inputId : null;

        if ("xbox".equals(finalBrand)) {
            consoleCard.setBackgroundResource(R.drawable.bg_card_xbox);
            ivConsoleLogo.setImageResource(R.drawable.ic_xbox_logo);
            tvConsoleBadge.setText(portTag + connSuffix);
            tvConsoleBadge.setTextColor(Color.parseColor("#86EFAC"));
            tvConsoleTitle.setText("XBOX");
            tvConsoleSub.setText("OK para jogar · Segure OK p/ configurar");
            tvConsoleSub.setTextColor(Color.parseColor("#DCFCE7"));
            activeConsoleLabel = "Xbox (" + portTag + ")";
        } else if ("ps5".equals(finalBrand) || "ps".equals(finalBrand)) {
            consoleCard.setBackgroundResource(R.drawable.bg_card_ps);
            ivConsoleLogo.setImageResource(R.drawable.ic_ps_logo);
            tvConsoleBadge.setText(portTag + connSuffix);
            tvConsoleBadge.setTextColor(Color.parseColor("#93C5FD"));
            tvConsoleTitle.setText("ps5".equals(finalBrand) ? "PS5" : "PLAYSTATION");
            tvConsoleSub.setText("OK para jogar · Segure OK p/ configurar");
            tvConsoleSub.setTextColor(Color.parseColor("#DBEAFE"));
            activeConsoleLabel = tvConsoleTitle.getText() + " (" + portTag + ")";
        } else if ("switch".equals(finalBrand)) {
            consoleCard.setBackgroundResource(R.drawable.bg_card_switch);
            ivConsoleLogo.setImageResource(R.drawable.ic_switch_logo);
            tvConsoleBadge.setText(portTag + connSuffix);
            tvConsoleBadge.setTextColor(Color.parseColor("#FCA5A5"));
            tvConsoleTitle.setText("NINTENDO");
            tvConsoleSub.setText("OK para jogar · Segure OK p/ configurar");
            tvConsoleSub.setTextColor(Color.parseColor("#FEE2E2"));
            activeConsoleLabel = "Nintendo Switch (" + portTag + ")";
        } else {
            consoleCard.setBackgroundResource(R.drawable.bg_card_gamepad);
            ivConsoleLogo.setImageResource(R.drawable.ic_gamepad);
            tvConsoleBadge.setText(portTag + connSuffix);
            tvConsoleBadge.setTextColor(Color.parseColor("#C7D2FE"));
            String custom = (chosen != null && !chosen.customLabel.isEmpty()) ? chosen.customLabel.toUpperCase(Locale.ROOT) : "VIDEOGAME";
            tvConsoleTitle.setText(custom);
            tvConsoleSub.setText("OK p/ abrir · Segure OK p/ Xbox ou PS5");
            tvConsoleSub.setTextColor(Color.parseColor("#E0E7FF"));
            activeConsoleLabel = custom;
        }

        Log.i(TAG, "ConsoleHero detected brand=" + finalBrand + " port=" + portTag + " inputId=" + activeConsoleInputId);
    }

    private void showConsoleConfigDialog() {
        final List<HdmiPortInfo> ports = discoverHdmiPorts();
        final List<String> items = new ArrayList<>();
        final List<Runnable> actions = new ArrayList<>();
        final SharedPreferences sp = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);

        items.add("✨  Detectar console automaticamente (CEC / Rótulo)");
        actions.add(() -> {
            sp.edit().putString(KEY_CONSOLE_BRAND_OVERRIDE, "auto")
                    .putString(KEY_CONSOLE_INPUT_OVERRIDE, "auto").apply();
            updateConsoleHero();
            Toast.makeText(this, "Detecção automática de console ativada", Toast.LENGTH_SHORT).show();
        });

        items.add("🟢  Usar logo oficial do XBOX");
        actions.add(() -> {
            sp.edit().putString(KEY_CONSOLE_BRAND_OVERRIDE, "xbox").apply();
            updateConsoleHero();
        });

        items.add("🔵  Usar logo oficial do PlayStation (PS5)");
        actions.add(() -> {
            sp.edit().putString(KEY_CONSOLE_BRAND_OVERRIDE, "ps5").apply();
            updateConsoleHero();
        });

        items.add("🔴  Usar logo oficial do Nintendo Switch");
        actions.add(() -> {
            sp.edit().putString(KEY_CONSOLE_BRAND_OVERRIDE, "switch").apply();
            updateConsoleHero();
        });

        for (final HdmiPortInfo p : ports) {
            if (p.type != TvInputInfo.TYPE_HDMI) continue;
            String extra = !p.customLabel.isEmpty() ? " (" + p.customLabel + ")" : "";
            String st = p.connected ? " • Conectado" : "";
            items.add("🔌  Fixar porta: " + p.portLabel + extra + st);
            actions.add(() -> {
                sp.edit().putString(KEY_CONSOLE_INPUT_OVERRIDE, p.inputId).apply();
                updateConsoleHero();
                Toast.makeText(this, "Porta fixada: " + p.portLabel, Toast.LENGTH_SHORT).show();
            });
        }

        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Configurar Console & Porta HDMI")
                .setItems(items.toArray(new String[0]), (d, which) -> {
                    if (which >= 0 && which < actions.size()) actions.get(which).run();
                })
                .show();
    }

    // ==================== WEATHER STRIP (AUTO CITY + MANUAL CITY PICKER) ====================

    private View buildWeatherStrip() {
        LinearLayout strip = new LinearLayout(this);
        strip.setOrientation(LinearLayout.HORIZONTAL);
        strip.setGravity(Gravity.CENTER_VERTICAL);
        strip.setBackgroundResource(R.drawable.bg_card_weather);
        strip.setPadding(dp(18), dp(12), dp(18), dp(12));
        strip.setFocusable(true);
        strip.setClickable(true);
        attachFocusScale(strip, 1.02f);
        strip.setOnClickListener(v -> showFullWeatherDialog());

        // Current city & temp
        LinearLayout curBox = new LinearLayout(this);
        curBox.setOrientation(LinearLayout.VERTICAL);
        curBox.setPadding(0, 0, dp(16), 0);

        tvCityHeader = new TextView(this);
        tvCityHeader.setText("DETECTANDO CIDADE...");
        tvCityHeader.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        tvCityHeader.setTypeface(Typeface.DEFAULT_BOLD);
        tvCityHeader.setTextColor(Color.parseColor("#38BDF8"));
        tvCityHeader.setLetterSpacing(0.06f);
        tvCityHeader.setSingleLine(true);
        tvCityHeader.setEllipsize(TextUtils.TruncateAt.END);
        curBox.addView(tvCityHeader);

        tvCurTemp = new TextView(this);
        tvCurTemp.setText("--°C");
        tvCurTemp.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        tvCurTemp.setTypeface(Typeface.DEFAULT_BOLD);
        tvCurTemp.setTextColor(Color.WHITE);
        curBox.addView(tvCurTemp);

        tvCurDesc = new TextView(this);
        tvCurDesc.setText("Atualizando clima...");
        tvCurDesc.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        tvCurDesc.setTextColor(Color.parseColor("#CBD5E1"));
        tvCurDesc.setSingleLine(true);
        curBox.addView(tvCurDesc);

        strip.addView(curBox, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.18f));
        strip.addView(vDivider());

        // Hourly forecast
        LinearLayout hourlyWrap = new LinearLayout(this);
        hourlyWrap.setOrientation(LinearLayout.VERTICAL);
        hourlyWrap.setPadding(dp(14), 0, dp(14), 0);

        TextView hTitle = new TextView(this);
        hTitle.setText("HORA A HORA");
        hTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        hTitle.setTypeface(Typeface.DEFAULT_BOLD);
        hTitle.setTextColor(Color.parseColor("#94A3B8"));
        hTitle.setLetterSpacing(0.06f);
        hourlyWrap.addView(hTitle);

        hourlyStrip = new LinearLayout(this);
        hourlyStrip.setOrientation(LinearLayout.HORIZONTAL);
        hourlyStrip.setPadding(0, dp(4), 0, 0);
        hourlyWrap.addView(hourlyStrip);

        strip.addView(hourlyWrap, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.52f));
        strip.addView(vDivider());

        // 7-day weekly forecast
        LinearLayout weeklyWrap = new LinearLayout(this);
        weeklyWrap.setOrientation(LinearLayout.VERTICAL);
        weeklyWrap.setPadding(dp(14), 0, 0, 0);

        TextView wTitle = new TextView(this);
        wTitle.setText("SEMANA (7 DIAS)  •  OK p/ cidade e detalhes");
        wTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        wTitle.setTypeface(Typeface.DEFAULT_BOLD);
        wTitle.setTextColor(Color.parseColor("#94A3B8"));
        wTitle.setLetterSpacing(0.04f);
        weeklyWrap.addView(wTitle);

        weeklyStrip = new LinearLayout(this);
        weeklyStrip.setOrientation(LinearLayout.HORIZONTAL);
        weeklyStrip.setPadding(0, dp(4), 0, 0);
        weeklyWrap.addView(weeklyStrip);

        strip.addView(weeklyWrap, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 2.0f));

        return strip;
    }

    private View vDivider() {
        View d = new View(this);
        d.setBackgroundColor(Color.parseColor("#2A94A3B8"));
        d.setLayoutParams(new LinearLayout.LayoutParams(dp(1), dp(54)));
        return d;
    }

    private String httpGet(String urlStr) throws Exception {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(urlStr);
            conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(8000);
            conn.setRequestMethod("GET");
            conn.setRequestProperty("User-Agent", "SmartTVGamerHome/2.0");
            if (conn.getResponseCode() != 200) return null;
            BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream()));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) sb.append(line);
            br.close();
            return sb.toString();
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private void refreshLocationAndWeather(final boolean showToast) {
        new Thread(() -> {
            try {
                SharedPreferences sp = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
                boolean isManual = sp.getBoolean(KEY_CITY_MANUAL, false);
                String cityName = sp.getString(KEY_CITY_NAME, null);
                String latStr = sp.getString(KEY_CITY_LAT, null);
                String lonStr = sp.getString(KEY_CITY_LON, null);

                // Auto-detect city via IP if not manually overridden (or missing coords)
                if (!isManual || latStr == null || lonStr == null) {
                    CityResult detected = detectCityByIp();
                    if (detected != null) {
                        cityName = detected.displayName;
                        latStr = String.format(Locale.US, "%.4f", detected.lat);
                        lonStr = String.format(Locale.US, "%.4f", detected.lon);
                        sp.edit()
                                .putString(KEY_CITY_NAME, cityName)
                                .putString(KEY_CITY_LAT, latStr)
                                .putString(KEY_CITY_LON, lonStr)
                                .apply();
                        Log.i(TAG, "Auto-detected city=" + cityName + " (" + latStr + "," + lonStr + ")");
                    }
                }

                if (latStr == null || lonStr == null) {
                    handler.post(() -> {
                        if (tvCurDesc != null && lastWeatherJson == null) {
                            tvCurDesc.setText("Pressione OK p/ definir cidade");
                        }
                    });
                    return;
                }

                final String finalCity = cityName != null ? cityName : "Minha Cidade";
                String weatherUrl = "https://api.open-meteo.com/v1/forecast?latitude=" + latStr
                        + "&longitude=" + lonStr
                        + "&current=temperature_2m,relative_humidity_2m,weather_code,wind_speed_10m"
                        + "&hourly=temperature_2m,weather_code,precipitation_probability"
                        + "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max"
                        + "&timezone=auto&forecast_days=7";

                final String json = httpGet(weatherUrl);
                if (json != null) {
                    lastWeatherJson = json;
                    lastWeatherFetchMs = System.currentTimeMillis();
                    sp.edit().putString(KEY_WEATHER_JSON, json).apply();
                    handler.post(() -> {
                        if (tvCityHeader != null) tvCityHeader.setText(finalCity.toUpperCase(Locale.ROOT));
                        renderWeatherFromJson(json);
                        if (showToast) {
                            Toast.makeText(MainActivity.this, "Clima de " + finalCity + " atualizado!", Toast.LENGTH_SHORT).show();
                        }
                    });
                }
            } catch (Exception e) {
                Log.w(TAG, "Weather refresh failed: " + e.getMessage());
            }
        }).start();
    }

    private CityResult detectCityByIp() {
        // Provider 1: geojs.io (HTTPS, fast, no key)
        try {
            String resp = httpGet("https://get.geojs.io/v1/ip/geo.json");
            if (resp != null) {
                JSONObject o = new JSONObject(resp);
                String city = o.optString("city", "");
                String region = o.optString("region", "");
                String lat = o.optString("latitude", "");
                String lon = o.optString("longitude", "");
                if (!city.isEmpty() && !lat.isEmpty() && !lon.isEmpty()) {
                    CityResult r = new CityResult();
                    r.displayName = !region.isEmpty() ? (city + " · " + shortenRegion(region)) : city;
                    r.lat = Double.parseDouble(lat);
                    r.lon = Double.parseDouble(lon);
                    return r;
                }
            }
        } catch (Exception ignored) {
        }
        // Provider 2: ipwho.is (HTTPS, fallback)
        try {
            String resp = httpGet("https://ipwho.is/");
            if (resp != null) {
                JSONObject o = new JSONObject(resp);
                if (o.optBoolean("success", false)) {
                    String city = o.optString("city", "");
                    String region = o.optString("region_code", o.optString("region", ""));
                    if (!city.isEmpty()) {
                        CityResult r = new CityResult();
                        r.displayName = !region.isEmpty() ? (city + " · " + region) : city;
                        r.lat = o.getDouble("latitude");
                        r.lon = o.getDouble("longitude");
                        return r;
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private String shortenRegion(String r) {
        if (r == null) return "";
        String lower = r.toLowerCase(Locale.ROOT);
        if (lower.contains("paran")) return "PR";
        if (lower.contains("são paulo") || lower.contains("sao paulo")) return "SP";
        if (lower.contains("rio de janeiro")) return "RJ";
        if (lower.contains("santa catarina")) return "SC";
        if (lower.contains("rio grande do sul")) return "RS";
        if (lower.contains("minas gerais")) return "MG";
        if (lower.contains("bahia")) return "BA";
        if (lower.contains("distrito federal")) return "DF";
        return r.length() <= 14 ? r : r.substring(0, 14);
    }

    private void renderWeatherFromJson(String jsonStr) {
        try {
            JSONObject root = new JSONObject(jsonStr);
            JSONObject cur = root.getJSONObject("current");
            int curTemp = (int) Math.round(cur.getDouble("temperature_2m"));
            int curCode = cur.getInt("weather_code");
            int hum = cur.optInt("relative_humidity_2m", 0);

            JSONObject daily = root.getJSONObject("daily");
            JSONArray dTimes = daily.getJSONArray("time");
            JSONArray dCodes = daily.getJSONArray("weather_code");
            JSONArray dMax = daily.getJSONArray("temperature_2m_max");
            JSONArray dMin = daily.getJSONArray("temperature_2m_min");

            int todayMin = (int) Math.round(dMin.getDouble(0));
            int todayMax = (int) Math.round(dMax.getDouble(0));

            tvCurTemp.setText(weatherEmoji(curCode) + " " + curTemp + "°C");
            tvCurDesc.setText(weatherLabel(curCode) + " · " + todayMin + "°/" + todayMax + "° · " + hum + "%");

            JSONObject hourly = root.getJSONObject("hourly");
            JSONArray hTimes = hourly.getJSONArray("time");
            JSONArray hTemps = hourly.getJSONArray("temperature_2m");
            JSONArray hCodes = hourly.getJSONArray("weather_code");
            JSONArray hProb = hourly.getJSONArray("precipitation_probability");

            String nowPrefix = new SimpleDateFormat("yyyy-MM-dd'T'HH", Locale.US).format(new Date());
            int startIdx = 0;
            for (int i = 0; i < hTimes.length(); i++) {
                if (hTimes.getString(i).startsWith(nowPrefix)) {
                    startIdx = Math.min(i + 1, hTimes.length() - 1);
                    break;
                }
            }

            hourlyStrip.removeAllViews();
            for (int i = 0; i < 5 && (startIdx + i) < hTimes.length(); i++) {
                int idx = startIdx + i;
                String tStr = hTimes.getString(idx);
                String hh = tStr.length() >= 13 ? tStr.substring(11, 13) + "h" : "--";
                int tVal = (int) Math.round(hTemps.getDouble(idx));
                int cVal = hCodes.getInt(idx);
                int pVal = hProb.optInt(idx, 0);
                hourlyStrip.addView(makeMiniForecastCell(hh, weatherEmoji(cVal), tVal + "°",
                        pVal >= 20 ? pVal + "%" : ""));
            }

            weeklyStrip.removeAllViews();
            for (int i = 0; i < Math.min(7, dTimes.length()); i++) {
                String dayName = i == 0 ? "Hoje" : weekdayShort(dTimes.getString(i));
                int mx = (int) Math.round(dMax.getDouble(i));
                int mn = (int) Math.round(dMin.getDouble(i));
                int dc = dCodes.getInt(i);
                weeklyStrip.addView(makeMiniForecastCell(dayName, weatherEmoji(dc), mx + "°", mn + "°"));
            }
        } catch (Exception ignored) {
        }
    }

    private LinearLayout makeMiniForecastCell(String top, String emoji, String mainVal, String subVal) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);

        TextView t1 = new TextView(this);
        t1.setText(top);
        t1.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        t1.setTextColor(Color.parseColor("#94A3B8"));
        col.addView(t1);

        TextView t2 = new TextView(this);
        t2.setText(emoji);
        t2.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        col.addView(t2);

        TextView t3 = new TextView(this);
        t3.setText(mainVal);
        t3.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        t3.setTypeface(Typeface.DEFAULT_BOLD);
        t3.setTextColor(Color.WHITE);
        col.addView(t3);

        if (!TextUtils.isEmpty(subVal)) {
            TextView t4 = new TextView(this);
            t4.setText(subVal);
            t4.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f);
            t4.setTextColor(Color.parseColor("#7DD3FC"));
            col.addView(t4);
        }

        col.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return col;
    }

    private void showFullWeatherDialog() {
        SharedPreferences sp = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        String cityTitle = sp.getString(KEY_CITY_NAME, "Clima");
        boolean isManual = sp.getBoolean(KEY_CITY_MANUAL, false);

        if (lastWeatherJson == null) {
            showCityPickerDialog();
            return;
        }
        try {
            JSONObject root = new JSONObject(lastWeatherJson);
            JSONObject cur = root.getJSONObject("current");
            int curTemp = (int) Math.round(cur.getDouble("temperature_2m"));
            int curCode = cur.getInt("weather_code");
            int hum = cur.optInt("relative_humidity_2m", 0);
            int wind = (int) Math.round(cur.optDouble("wind_speed_10m", 0));

            JSONObject hourly = root.getJSONObject("hourly");
            JSONArray hTimes = hourly.getJSONArray("time");
            JSONArray hTemps = hourly.getJSONArray("temperature_2m");
            JSONArray hCodes = hourly.getJSONArray("weather_code");
            JSONArray hProb = hourly.getJSONArray("precipitation_probability");

            String nowPrefix = new SimpleDateFormat("yyyy-MM-dd'T'HH", Locale.US).format(new Date());
            int startIdx = 0;
            for (int i = 0; i < hTimes.length(); i++) {
                if (hTimes.getString(i).startsWith(nowPrefix)) {
                    startIdx = i;
                    break;
                }
            }

            StringBuilder sb = new StringBuilder();
            sb.append(weatherEmoji(curCode)).append(" Agora: ").append(curTemp).append("°C — ")
                    .append(weatherLabel(curCode)).append("  (").append(isManual ? "Cidade escolhida" : "Auto-detectada").append(")\n");
            sb.append("💧 Umidade: ").append(hum).append("%   •   💨 Vento: ").append(wind).append(" km/h\n\n");

            sb.append("━━ PRÓXIMAS 12 HORAS ━━\n");
            for (int i = 0; i < 12 && (startIdx + i) < hTimes.length(); i++) {
                int idx = startIdx + i;
                String hh = hTimes.getString(idx).substring(11, 16);
                int t = (int) Math.round(hTemps.getDouble(idx));
                int c = hCodes.getInt(idx);
                int p = hProb.optInt(idx, 0);
                sb.append(hh).append("  ").append(weatherEmoji(c)).append(" ").append(t).append("°C  (")
                        .append(p).append("%)");
                sb.append((i % 2 == 0) ? "     " : "\n");
            }

            sb.append("\n━━ PREVISÃO DOS 7 DIAS ━━\n");
            JSONObject daily = root.getJSONObject("daily");
            JSONArray dTimes = daily.getJSONArray("time");
            JSONArray dCodes = daily.getJSONArray("weather_code");
            JSONArray dMax = daily.getJSONArray("temperature_2m_max");
            JSONArray dMin = daily.getJSONArray("temperature_2m_min");
            JSONArray dProb = daily.getJSONArray("precipitation_probability_max");

            for (int i = 0; i < Math.min(7, dTimes.length()); i++) {
                String dLabel = i == 0 ? "Hoje" : weekdayShort(dTimes.getString(i)) + " " + dTimes.getString(i).substring(8, 10) + "/" + dTimes.getString(i).substring(5, 7);
                int mn = (int) Math.round(dMin.getDouble(i));
                int mx = (int) Math.round(dMax.getDouble(i));
                int dc = dCodes.getInt(i);
                int dpProb = dProb.optInt(i, 0);
                sb.append(dLabel).append(":  ").append(weatherEmoji(dc)).append(" ")
                        .append(mn).append("° / ").append(mx).append("°  (")
                        .append(weatherLabel(dc)).append(", chuva ").append(dpProb).append("%)\n");
            }

            new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                    .setTitle("Clima em " + cityTitle)
                    .setMessage(sb.toString().trim())
                    .setPositiveButton("📍 Trocar Cidade", (d, w) -> showCityPickerDialog())
                    .setNeutralButton("↻ Atualizar", (d, w) -> refreshLocationAndWeather(true))
                    .setNegativeButton("Fechar", null)
                    .show();
        } catch (Exception e) {
            refreshLocationAndWeather(true);
        }
    }

    private void showCityPickerDialog() {
        final EditText input = new EditText(this);
        input.setHint("Digite o nome da cidade (ex: Curitiba, São Paulo)");
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        input.setTextColor(Color.WHITE);
        input.setHintTextColor(Color.parseColor("#94A3B8"));
        input.setPadding(dp(20), dp(14), dp(20), dp(14));

        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Escolher Cidade do Clima")
                .setView(input)
                .setPositiveButton("Buscar", (d, w) -> {
                    String q = input.getText().toString().trim();
                    if (!q.isEmpty()) searchCityAndSelect(q);
                })
                .setNeutralButton("🌐 Detectar automático", (d, w) -> {
                    getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit()
                            .putBoolean(KEY_CITY_MANUAL, false)
                            .remove(KEY_CITY_LAT)
                            .remove(KEY_CITY_LON)
                            .apply();
                    tvCityHeader.setText("DETECTANDO CIDADE...");
                    refreshLocationAndWeather(true);
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void searchCityAndSelect(final String query) {
        Toast.makeText(this, "Buscando \"" + query + "\"...", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            try {
                String url = "https://geocoding-api.open-meteo.com/v1/search?name="
                        + URLEncoder.encode(query, "UTF-8") + "&count=6&language=pt&format=json";
                String resp = httpGet(url);
                final List<CityResult> found = new ArrayList<>();
                if (resp != null) {
                    JSONObject o = new JSONObject(resp);
                    JSONArray arr = o.optJSONArray("results");
                    if (arr != null) {
                        for (int i = 0; i < arr.length(); i++) {
                            JSONObject item = arr.getJSONObject(i);
                            String name = item.optString("name", "");
                            String admin1 = item.optString("admin1", "");
                            String cc = item.optString("country_code", "");
                            CityResult cr = new CityResult();
                            String suffix = !admin1.isEmpty() ? shortenRegion(admin1) : cc;
                            cr.displayName = !suffix.isEmpty() ? (name + " · " + suffix) : name;
                            cr.lat = item.getDouble("latitude");
                            cr.lon = item.getDouble("longitude");
                            found.add(cr);
                        }
                    }
                }
                handler.post(() -> {
                    if (found.isEmpty()) {
                        Toast.makeText(MainActivity.this, "Nenhuma cidade encontrada para \"" + query + "\"", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    String[] names = new String[found.size()];
                    for (int i = 0; i < found.size(); i++) names[i] = "📍  " + found.get(i).displayName;
                    new AlertDialog.Builder(MainActivity.this, android.R.style.Theme_Material_Dialog_Alert)
                            .setTitle("Selecione a cidade")
                            .setItems(names, (dialog, which) -> {
                                CityResult sel = found.get(which);
                                getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit()
                                        .putBoolean(KEY_CITY_MANUAL, true)
                                        .putString(KEY_CITY_NAME, sel.displayName)
                                        .putString(KEY_CITY_LAT, String.format(Locale.US, "%.4f", sel.lat))
                                        .putString(KEY_CITY_LON, String.format(Locale.US, "%.4f", sel.lon))
                                        .apply();
                                tvCityHeader.setText(sel.displayName.toUpperCase(Locale.ROOT));
                                refreshLocationAndWeather(true);
                            })
                            .show();
                });
            } catch (Exception e) {
                handler.post(() -> Toast.makeText(MainActivity.this, "Erro ao buscar cidade", Toast.LENGTH_SHORT).show());
            }
        }).start();
    }

    private String weekdayShort(String isoDate) {
        try {
            Date dt = new SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(isoDate);
            Calendar cal = Calendar.getInstance();
            cal.setTime(dt);
            switch (cal.get(Calendar.DAY_OF_WEEK)) {
                case Calendar.SUNDAY: return "Dom";
                case Calendar.MONDAY: return "Seg";
                case Calendar.TUESDAY: return "Ter";
                case Calendar.WEDNESDAY: return "Qua";
                case Calendar.THURSDAY: return "Qui";
                case Calendar.FRIDAY: return "Sex";
                case Calendar.SATURDAY: return "Sáb";
            }
        } catch (Exception ignored) {
        }
        return isoDate;
    }

    private String weatherEmoji(int code) {
        if (code == 0) return "☀️";
        if (code <= 2) return "⛅";
        if (code == 3) return "☁️";
        if (code == 45 || code == 48) return "🌫";
        if ((code >= 51 && code <= 67) || (code >= 80 && code <= 82)) return "🌧";
        if (code >= 71 && code <= 77) return "❄️";
        if (code >= 95) return "⛈";
        return "⛅";
    }

    private String weatherLabel(int code) {
        if (code == 0) return "Céu limpo";
        if (code <= 2) return "Parc. nublado";
        if (code == 3) return "Nublado";
        if (code == 45 || code == 48) return "Neblina";
        if (code >= 51 && code <= 57) return "Garoa";
        if (code >= 61 && code <= 67) return "Chuva";
        if (code >= 80 && code <= 82) return "Pancadas";
        if (code >= 95) return "Tempestade";
        return "Variável";
    }

    // ==================== UNIVERSAL OPEN-TV CHANNELS & HDMI DROPDOWN ====================

    private Set<String> discoverTunerInputIds() {
        Set<String> tuners = new HashSet<>();
        try {
            TvInputManager tim = (TvInputManager) getSystemService(Context.TV_INPUT_SERVICE);
            if (tim != null) {
                for (TvInputInfo info : tim.getTvInputList()) {
                    if (info.getType() == TvInputInfo.TYPE_TUNER) {
                        tuners.add(info.getId());
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return tuners;
    }

    private List<TvChannelEntry> loadTunedTvChannels() {
        List<TvChannelEntry> channels = new ArrayList<>();
        Set<String> tunerIds = discoverTunerInputIds();
        Cursor c = null;
        try {
            String[] proj = new String[] {
                    TvContract.Channels._ID,
                    TvContract.Channels.COLUMN_DISPLAY_NUMBER,
                    TvContract.Channels.COLUMN_DISPLAY_NAME,
                    TvContract.Channels.COLUMN_INPUT_ID
            };
            // TvProvider forbids SQL selection clauses; filter strictly to TYPE_TUNER (open antenna/cable) in Java
            c = getContentResolver().query(TvContract.Channels.CONTENT_URI, proj, null, null, null);
            if (c != null) {
                while (c.moveToNext()) {
                    String inId = c.getString(3);
                    if (inId == null) continue;
                    boolean isTuner = tunerIds.contains(inId);
                    if (!isTuner && tunerIds.isEmpty()) {
                        String l = inId.toLowerCase(Locale.ROOT);
                        isTuner = (l.contains("tvinput") || l.contains("tuner") || l.contains("dtv"))
                                && !l.contains("pluto") && !l.contains("globo") && !l.contains("videos");
                    }
                    if (!isTuner) continue;

                    TvChannelEntry ch = new TvChannelEntry();
                    ch.id = c.getLong(0);
                    ch.number = c.getString(1) != null ? c.getString(1) : "";
                    ch.name = c.getString(2) != null ? c.getString(2) : "";
                    ch.inputId = inId;
                    channels.add(ch);
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "TvContract channels query failed: " + e.getMessage());
        } finally {
            if (c != null) c.close();
        }

        Collections.sort(channels, (a, b) -> {
            double na = parseChannelNum(a.number);
            double nb = parseChannelNum(b.number);
            if (na != nb) return Double.compare(na, nb);
            return a.name.compareToIgnoreCase(b.name);
        });

        Log.i(TAG, "Loaded universal open-TV tuner channels count=" + channels.size() + " tuners=" + tunerIds.size());
        return channels;
    }

    private double parseChannelNum(String num) {
        if (num == null) return 99999.0;
        try {
            String clean = num.replaceAll("[^0-9.]", "");
            return clean.isEmpty() ? 99999.0 : Double.parseDouble(clean);
        } catch (Exception e) {
            return 99999.0;
        }
    }

    private void openTvChannel(TvChannelEntry ch) {
        try {
            Uri uri = ch.customUri != null ? ch.customUri : TvContract.buildChannelUri(ch.id);
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(uri, "vnd.android.cursor.item/channel");
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
        } catch (Exception e) {
            openLiveTv();
        }
    }

    private void showTvAndInputsDialog() {
        final List<TvChannelEntry> tunedChannels = loadTunedTvChannels();
        final List<HdmiPortInfo> hdmiPorts = discoverHdmiPorts();
        final List<String> labels = new ArrayList<>();
        final List<Runnable> actions = new ArrayList<>();

        // 1. Dynamically discovered open-TV (antenna) channels right at the top!
        if (!tunedChannels.isEmpty()) {
            for (final TvChannelEntry ch : tunedChannels) {
                String prefix = !ch.number.isEmpty() ? ch.number + "  " : "";
                String title = !ch.name.isEmpty() ? ch.name : ("Canal " + ch.number);
                labels.add("📺  " + prefix + title);
                actions.add(() -> openTvChannel(ch));
            }
        } else {
            labels.add("📺  Abrir TV Ao Vivo (Antena / Canais Abertos)");
            actions.add(this::openLiveTv);
        }

        // 2. Dynamically discovered HDMI & AV inputs on ANY Android TV
        for (final HdmiPortInfo p : hdmiPorts) {
            String name = !p.customLabel.isEmpty() ? p.customLabel + " (" + p.portLabel + ")" : p.portLabel;
            String icon = detectBrandFromText(name + " " + p.cecName) != null ? "🎮  " : "🔌  ";
            String conn = p.connected ? "  • Conectado" : "";
            labels.add(icon + name + conn);
            actions.add(() -> openHdmiInput(p.inputId, name));
        }

        // 3. Optional Live TV apps only if installed on this TV
        if (isPackageInstalled("com.tcl.livetv")) {
            labels.add("📡  TCL Channel (Canais Online)");
            actions.add(() -> openPackage("com.tcl.livetv", "TCL Channel"));
        }
        if (isPackageInstalled("tv.pluto.android")) {
            labels.add("🎬  Pluto TV (Canais ao Vivo)");
            actions.add(() -> openPackage("tv.pluto.android", "Pluto TV"));
        }

        String dialogTitle = tunedChannels.isEmpty()
                ? "Canais Abertos & Entradas HDMI"
                : "Canais Abertos (" + tunedChannels.size() + ") & Entradas HDMI";

        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(dialogTitle)
                .setItems(labels.toArray(new String[0]), (dialog, which) -> {
                    if (which >= 0 && which < actions.size()) actions.get(which).run();
                })
                .show();
    }

    private boolean isPackageInstalled(String pkg) {
        try {
            getPackageManager().getPackageInfo(pkg, 0);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    // ==================== APPS GRID ====================

    private LinearLayout buildActionHeroCard(int bgRes, int iconRes, String title, String subtitle, String subColor) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackgroundResource(bgRes);
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        card.setFocusable(true);
        card.setClickable(true);
        attachFocusScale(card, 1.05f);

        ImageView icon = new ImageView(this);
        icon.setImageResource(iconRes);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams icLp = new LinearLayout.LayoutParams(dp(42), dp(42));
        icLp.rightMargin = dp(12);
        card.addView(icon, icLp);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);

        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setTextColor(Color.WHITE);
        texts.addView(t);

        TextView s = new TextView(this);
        s.setText(subtitle);
        s.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        s.setTextColor(Color.parseColor(subColor));
        s.setSingleLine(true);
        s.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(s);

        card.addView(texts);
        return card;
    }

    private View buildAppsHeader() {
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = new TextView(this);
        title.setText("Meus Aplicativos");
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(Color.parseColor("#E2E8F0"));
        header.addView(title);

        tvAppCount = new TextView(this);
        tvAppCount.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tvAppCount.setTextColor(Color.parseColor("#64748B"));
        tvAppCount.setPadding(dp(10), 0, 0, 0);
        header.addView(tvAppCount);

        View flex = new View(this);
        header.addView(flex, new LinearLayout.LayoutParams(0, 1, 1f));

        TextView hint = new TextView(this);
        hint.setText("Segure OK em um app para fixar ★ no topo");
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        hint.setTextColor(Color.parseColor("#94A3B8"));
        header.addView(hint);

        return header;
    }

    private void populateAppsGrid() {
        appsGrid.removeAllViews();
        List<AppEntry> apps = loadInstalledApps();
        if (tvAppCount != null) {
            tvAppCount.setText("(" + apps.size() + " instalados)");
        }

        int screenWidth = getResources().getDisplayMetrics().widthPixels;
        int totalPadding = dp(68);
        int gap = dp(11);
        int cols = 5;
        int cardW = (screenWidth - totalPadding - (gap * (cols - 1))) / cols;
        int cardH = dp(98);

        for (int i = 0; i < apps.size(); i++) {
            AppEntry app = apps.get(i);
            View tile = buildAppTile(app, cardW, cardH);

            GridLayout.LayoutParams glp = new GridLayout.LayoutParams();
            glp.width = cardW;
            glp.height = cardH;
            int col = i % cols;
            glp.setMargins(0, 0, col == cols - 1 ? 0 : gap, gap);
            appsGrid.addView(tile, glp);
        }
    }

    private View buildAppTile(final AppEntry app, int width, int height) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER);
        card.setBackgroundResource(R.drawable.bg_app_card);
        card.setPadding(dp(10), dp(8), dp(10), dp(7));
        card.setFocusable(true);
        card.setClickable(true);
        attachFocusScale(card, 1.07f);

        if (app.banner != null) {
            ImageView banner = new ImageView(this);
            banner.setImageDrawable(app.banner);
            banner.setScaleType(ImageView.ScaleType.FIT_CENTER);
            card.addView(banner, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(54)));
        } else {
            ImageView icon = new ImageView(this);
            icon.setImageDrawable(app.icon);
            icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            card.addView(icon, new LinearLayout.LayoutParams(dp(44), dp(44)));
        }

        TextView lbl = new TextView(this);
        lbl.setText((app.pinned ? "★ " : "") + app.label);
        lbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        lbl.setTextColor(app.pinned ? Color.parseColor("#FDE047") : Color.parseColor("#E2E8F0"));
        lbl.setSingleLine(true);
        lbl.setEllipsize(TextUtils.TruncateAt.END);
        lbl.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = dp(5);
        card.addView(lbl, tlp);

        card.setOnClickListener(v -> {
            try {
                app.launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(app.launchIntent);
            } catch (Exception e) {
                Toast.makeText(this, "Não foi possível abrir " + app.label, Toast.LENGTH_SHORT).show();
            }
        });

        card.setOnLongClickListener(v -> {
            togglePin(app.packageName, app.label);
            return true;
        });

        return card;
    }

    private List<AppEntry> loadInstalledApps() {
        PackageManager pm = getPackageManager();
        Map<String, AppEntry> map = new LinkedHashMap<>();
        Set<String> pinned = getPinnedPackages();
        String selfPkg = getPackageName();

        Intent leanbackIntent = new Intent(Intent.ACTION_MAIN);
        leanbackIntent.addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER);
        addResolvedApps(pm, pm.queryIntentActivities(leanbackIntent, 0), map, pinned, selfPkg, true);

        Intent normalIntent = new Intent(Intent.ACTION_MAIN);
        normalIntent.addCategory(Intent.CATEGORY_LAUNCHER);
        addResolvedApps(pm, pm.queryIntentActivities(normalIntent, 0), map, pinned, selfPkg, false);

        List<AppEntry> list = new ArrayList<>(map.values());
        Collections.sort(list, new Comparator<AppEntry>() {
            @Override
            public int compare(AppEntry a, AppEntry b) {
                if (a.pinned != b.pinned) return a.pinned ? -1 : 1;
                int pa = DEFAULT_PRIORITY.indexOf(a.packageName);
                int pb = DEFAULT_PRIORITY.indexOf(b.packageName);
                if (pa >= 0 && pb >= 0) return Integer.compare(pa, pb);
                if (pa >= 0) return -1;
                if (pb >= 0) return 1;
                return a.label.compareToIgnoreCase(b.label);
            }
        });
        return list;
    }

    private void addResolvedApps(PackageManager pm, List<ResolveInfo> infos, Map<String, AppEntry> map,
                                 Set<String> pinned, String selfPkg, boolean isLeanback) {
        if (infos == null) return;
        for (ResolveInfo ri : infos) {
            String pkg = ri.activityInfo.packageName;
            if (pkg.equals(selfPkg) || pkg.equals("com.spocky.projengmenu") || map.containsKey(pkg)) continue;

            Intent launch = isLeanback
                    ? pm.getLeanbackLaunchIntentForPackage(pkg)
                    : pm.getLaunchIntentForPackage(pkg);
            if (launch == null) launch = pm.getLaunchIntentForPackage(pkg);
            if (launch == null) continue;

            AppEntry e = new AppEntry();
            e.packageName = pkg;
            CharSequence cs = ri.loadLabel(pm);
            e.label = cs != null ? cs.toString() : pkg;
            try {
                e.banner = ri.activityInfo.loadBanner(pm);
                if (e.banner == null) e.banner = pm.getApplicationBanner(pkg);
            } catch (Exception ignored) {
            }
            try {
                e.icon = ri.loadIcon(pm);
            } catch (Exception ignored) {
            }
            e.launchIntent = launch;
            e.pinned = pinned.contains(pkg);
            map.put(pkg, e);
        }
    }

    private Set<String> getPinnedPackages() {
        SharedPreferences sp = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        return new HashSet<>(sp.getStringSet(KEY_PINNED, new HashSet<String>()));
    }

    private void togglePin(String pkg, String label) {
        SharedPreferences sp = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        Set<String> set = new HashSet<>(sp.getStringSet(KEY_PINNED, new HashSet<String>()));
        boolean nowPinned;
        if (set.contains(pkg)) {
            set.remove(pkg);
            nowPinned = false;
        } else {
            set.add(pkg);
            nowPinned = true;
        }
        sp.edit().putStringSet(KEY_PINNED, set).apply();
        Toast.makeText(this, nowPinned ? "★ " + label + " fixado no topo" : label + " desafixado", Toast.LENGTH_SHORT).show();
        populateAppsGrid();
    }

    // ==================== LAUNCH HELPERS ====================

    private void openHdmiInput(String inputId, String friendlyName) {
        try {
            Uri uri = TvContract.buildChannelUriForPassthroughInput(inputId);
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(uri, "vnd.android.cursor.item/channel");
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
        } catch (Exception e) {
            Toast.makeText(this, "Abrindo " + friendlyName, Toast.LENGTH_SHORT).show();
            openLiveTv();
        }
    }

    private void openLiveTv() {
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setType("vnd.android.cursor.dir/channel");
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
        } catch (Exception e) {
            try {
                Intent fallback = new Intent();
                fallback.setClassName("com.tcl.tv", "com.tcl.tv.TVActivity");
                fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(fallback);
            } catch (Exception ex) {
                Toast.makeText(this, "App de TV Ao Vivo não encontrado", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void openPackage(String pkg, String name) {
        try {
            PackageManager pm = getPackageManager();
            Intent intent = pm.getLeanbackLaunchIntentForPackage(pkg);
            if (intent == null) intent = pm.getLaunchIntentForPackage(pkg);
            if (intent != null) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(intent);
                return;
            }
        } catch (Exception ignored) {
        }
        Toast.makeText(this, name + " não encontrado", Toast.LENGTH_SHORT).show();
    }

    private void openPlayStore() {
        openPackage("com.android.vending", "Google Play Store");
    }

    private void openSettings() {
        try {
            Intent intent = new Intent(Settings.ACTION_SETTINGS);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
        } catch (Exception e) {
            Toast.makeText(this, "Não foi possível abrir Configurações", Toast.LENGTH_SHORT).show();
        }
    }

    private void optimizeRam() {
        try {
            ActivityManager am = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
            if (am != null) {
                ActivityManager.MemoryInfo before = new ActivityManager.MemoryInfo();
                am.getMemoryInfo(before);
                List<ActivityManager.RunningAppProcessInfo> procs = am.getRunningAppProcesses();
                if (procs != null) {
                    String self = getPackageName();
                    for (ActivityManager.RunningAppProcessInfo p : procs) {
                        if (p.importance >= ActivityManager.RunningAppProcessInfo.IMPORTANCE_BACKGROUND) {
                            for (String pkg : p.pkgList) {
                                if (!pkg.equals(self) && !pkg.startsWith("com.android.systemui")) {
                                    am.killBackgroundProcesses(pkg);
                                }
                            }
                        }
                    }
                }
                ActivityManager.MemoryInfo after = new ActivityManager.MemoryInfo();
                am.getMemoryInfo(after);
                long freedMb = Math.max(0, (after.availMem - before.availMem) / (1024 * 1024));
                updateStatusBar();
                Toast.makeText(this, "⚡ RAM otimizada! (" + (after.availMem / (1024 * 1024)) + " MB livres"
                        + (freedMb > 0 ? ", +" + freedMb + " MB" : "") + ")", Toast.LENGTH_SHORT).show();
            }
        } catch (Exception e) {
            Toast.makeText(this, "Memória verificada", Toast.LENGTH_SHORT).show();
        }
    }

    private void updateStatusBar() {
        Locale ptBr = new Locale("pt", "BR");
        Date now = new Date();
        if (tvClock != null) tvClock.setText(new SimpleDateFormat("HH:mm", ptBr).format(now));
        if (tvDate != null) tvDate.setText(new SimpleDateFormat("EEE, dd MMM", ptBr).format(now));
        try {
            ActivityManager am = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
            if (am != null && tvRam != null) {
                ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
                am.getMemoryInfo(mi);
                tvRam.setText("RAM: " + (mi.availMem / (1024 * 1024)) + " MB livres");
            }
        } catch (Exception ignored) {
        }
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm != null && tvNet != null) {
                NetworkCapabilities nc = cm.getNetworkCapabilities(cm.getActiveNetwork());
                if (nc != null && nc.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) {
                    tvNet.setText("● Cabo Ethernet");
                    tvNet.setTextColor(Color.parseColor("#86EFAC"));
                } else if (nc != null && nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                    tvNet.setText("● Wi-Fi OK");
                    tvNet.setTextColor(Color.parseColor("#86EFAC"));
                } else {
                    tvNet.setText("● Sem Rede");
                    tvNet.setTextColor(Color.parseColor("#FCA5A5"));
                }
            }
        } catch (Exception ignored) {
        }
    }

    private TextView makeStatusTag(String text, String colorHex) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tv.setTextColor(Color.parseColor(colorHex));
        tv.setPadding(dp(12), dp(6), dp(12), dp(6));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#131D2E"));
        bg.setCornerRadius(dp(99));
        bg.setStroke(dp(1), Color.parseColor("#2694A3B8"));
        tv.setBackground(bg);
        return tv;
    }

    private TextView makePillButton(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setTextColor(Color.parseColor("#F1F5F9"));
        tv.setBackgroundResource(R.drawable.bg_pill);
        tv.setPadding(dp(13), dp(6), dp(13), dp(6));
        tv.setFocusable(true);
        tv.setClickable(true);
        attachFocusScale(tv, 1.07f);
        return tv;
    }

    private void attachFocusScale(final View view, final float scale) {
        view.setOnFocusChangeListener((v, hasFocus) -> {
            v.animate()
                    .scaleX(hasFocus ? scale : 1.0f)
                    .scaleY(hasFocus ? scale : 1.0f)
                    .setDuration(130)
                    .start();
            v.setElevation(hasFocus ? dp(10) : 0f);
        });
    }

    private View spacer(int heightPx) {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(1, heightPx));
        return v;
    }

    private View hSpacer(int widthPx) {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(widthPx, 1));
        return v;
    }

    private int dp(int val) {
        return Math.round(val * getResources().getDisplayMetrics().density);
    }
}
