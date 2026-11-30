package com.lunariumcoin.gameslabs;

import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import org.json.JSONObject;

import java.util.LinkedHashMap;
import java.util.Map;

/** Settings screen: sound, vibration, language and controls, for every game at once. */
class SettingsDialog extends Dialog {
    interface Host {
        /** A setting kept by the app changed: apply it now. */
        void changed();

        /** A setting kept by the games (page storage) changed. */
        void store(String key, String value);

        void language(String code);

        void resetAll();

        void checkUpdate();

        void openProject();

        boolean canMute();
    }

    private static final int GOLD = Color.parseColor("#FFD24A"), TXT = Color.parseColor("#E8EBF5"), MUTED = Color.parseColor("#9AA2BD");

    private final SharedPreferences prefs;
    private final Host host;
    private final JSONObject page;      // what the games have stored: q, joy, lang
    private String lang;
    private LinearLayout col;
    private ScrollView scroll;

    SettingsDialog(Context c, SharedPreferences prefs, String lang, JSONObject page, Host host) {
        super(c, android.R.style.Theme_Material_NoActionBar);
        this.prefs = prefs;
        this.lang = lang;
        this.page = page;
        this.host = host;
        scroll = new ScrollView(c);
        scroll.setBackgroundColor(Color.parseColor("#090B14"));
        scroll.setFillViewport(true);
        setContentView(scroll, new ViewGroup.LayoutParams(-1, -1));
        ViewCompat.setOnApplyWindowInsetsListener(scroll, (v, in) -> {
            Insets i = in.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            v.setPadding(i.left, i.top, i.right, i.bottom);
            return WindowInsetsCompat.CONSUMED;
        });
        build();
    }

    private void build() {
        int at = scroll.getScrollY();
        scroll.removeAllViews();
        FrameLayout center = new FrameLayout(getContext());
        col = new LinearLayout(getContext());
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(18), dp(10), dp(18), dp(24));
        int w = Math.min(dp(560), getContext().getResources().getDisplayMetrics().widthPixels);
        center.addView(col, new FrameLayout.LayoutParams(w, -2, Gravity.CENTER_HORIZONTAL));
        scroll.addView(center);

        LinearLayout head = row();
        TextView title = text(tr("settings"), 22, TXT);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        head.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        TextView ok = pill(tr("done"), true);
        ok.setOnClickListener(v -> dismiss());
        head.addView(ok);
        col.addView(head);

        section(tr("s_general"));
        choice(tr("language"), new String[]{"PT", "EN", "RU", "UK", "中文"}, new String[]{"pt", "en", "ru", "uk", "zh"}, lang, v -> {
            lang = v;
            host.language(v);
            build();
        });
        if (host.canMute()) toggle(tr("sound"), null, "sound", true);
        toggle(tr("hitvib"), null, "hitvib", true);
        toggle(tr("vibration"), null, "haptic", true);
        toggle(tr("awake"), null, "awake", true);

        section(tr("s_controls"));
        slider(tr("size"), "size", 80, 130, 100);
        slider(tr("opacity"), "opacity", 30, 100, 100);
        toggle(tr("left"), tr("left_d"), "left", false);

        section("XLN Miner");
        choice(tr("miner_mode"), new String[]{tr("joystick"), tr("drag")}, new String[]{"1", "0"}, page.optString("joy", "1"), v -> {
            put("joy", v);
            host.store("xln_joy", v);
        });
        note(tr("next"));

        section("XLN Flight");
        choice(tr("quality"), new String[]{tr("q_auto"), tr("q_low"), tr("q_high"), tr("q_ultra")}, new String[]{"auto", "low", "high", "ultra"}, page.optString("q", "auto"), v -> {
            put("q", v);
            host.store("xlnflight_q", v);
        });
        note(tr("quality_d") + " " + tr("next"));
        toggle(tr("invert"), tr("invert_d"), "invert", false);

        section(tr("s_about"));
        note("Games Labs " + BuildConfig.VERSION_NAME);
        action(tr("check"), () -> host.checkUpdate());
        action(tr("project"), () -> host.openProject());
        action(tr("reset"), () -> {
            host.resetAll();
            put("q", "auto");
            put("joy", "1");
            build();
        });
        scroll.post(() -> scroll.scrollTo(0, at));
    }

    private void put(String k, String v) {
        try {
            page.put(k, v);
        } catch (Exception ignored) { }
    }

    /* ---------------- rows ---------------- */

    private interface Pick {
        void on(String v);
    }

    private LinearLayout row() {
        LinearLayout r = new LinearLayout(getContext());
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(dp(52));
        return r;
    }

    private TextView text(String s, int size, int color) {
        TextView t = new TextView(getContext());
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        return t;
    }

    private void section(String s) {
        TextView t = text(s.toUpperCase(java.util.Locale.ROOT), 12, GOLD);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setLetterSpacing(0.12f);
        t.setPadding(0, dp(22), 0, dp(4));
        col.addView(t);
    }

    private void note(String s) {
        TextView t = text(s, 13, MUTED);
        t.setPadding(0, 0, 0, dp(6));
        col.addView(t);
    }

    private void toggle(String label, String detail, String key, boolean def) {
        LinearLayout r = row();
        LinearLayout tx = new LinearLayout(getContext());
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.addView(text(label, 16, TXT));
        if (detail != null) tx.addView(text(detail, 13, MUTED));
        r.addView(tx, new LinearLayout.LayoutParams(0, -2, 1));
        Switch s = new Switch(getContext());
        s.setChecked(prefs.getBoolean(key, def));
        s.setContentDescription(label);
        s.setThumbTintList(new ColorStateList(new int[][]{{android.R.attr.state_checked}, {}}, new int[]{GOLD, MUTED}));
        s.setOnCheckedChangeListener((b, on) -> {
            prefs.edit().putBoolean(key, on).apply();
            host.changed();
        });
        r.setOnClickListener(v -> s.toggle());
        r.addView(s);
        col.addView(r);
    }

    private void slider(String label, String key, int min, int max, int def) {
        LinearLayout r = row();
        r.addView(text(label, 16, TXT), new LinearLayout.LayoutParams(0, -2, 1));
        int now = prefs.getInt(key, def);
        TextView val = text(now + "%", 15, GOLD);
        r.addView(val);
        col.addView(r);
        SeekBar b = new SeekBar(getContext());
        b.setMin(min);
        b.setMax(max);
        b.setProgress(now);
        b.setContentDescription(label);
        b.setProgressTintList(ColorStateList.valueOf(GOLD));
        b.setThumbTintList(ColorStateList.valueOf(GOLD));
        b.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int p, boolean user) {
                val.setText(s.getProgress() + "%");
                if (!user) return;
                prefs.edit().putInt(key, p).apply();
                host.changed();
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) { }

            @Override
            public void onStopTrackingTouch(SeekBar s) { }
        });
        col.addView(b, new LinearLayout.LayoutParams(-1, dp(36)));
    }

    private void choice(String label, String[] names, String[] values, String now, Pick pick) {
        TextView t = text(label, 16, TXT);
        t.setPadding(0, dp(10), 0, dp(8));
        col.addView(t);
        LinearLayout r = new LinearLayout(getContext());
        TextView[] all = new TextView[names.length];
        for (int i = 0; i < names.length; i++) {
            TextView p = all[i] = pill(names[i], values[i].equals(now));
            final int n = i;
            p.setOnClickListener(v -> {
                for (int k = 0; k < all.length; k++) paint(all[k], k == n);
                pick.on(values[n]);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(44), 1);
            lp.setMarginEnd(i < names.length - 1 ? dp(6) : 0);
            r.addView(p, lp);
        }
        col.addView(r);
        View gap = new View(getContext());
        col.addView(gap, new LinearLayout.LayoutParams(-1, dp(8)));
    }

    private TextView pill(String s, boolean on) {
        TextView p = text(s, 14, TXT);
        p.setGravity(Gravity.CENTER);
        p.setMaxLines(1);
        p.setMinHeight(dp(44));
        p.setPadding(dp(10), 0, dp(10), 0);
        paint(p, on);
        return p;
    }

    private void paint(TextView p, boolean on) {
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(12));
        g.setColor(on ? GOLD : Color.parseColor("#121A30"));
        g.setStroke(dp(1), on ? GOLD : Color.parseColor("#2A3050"));
        p.setBackground(g);
        p.setTextColor(on ? Color.parseColor("#2B1C00") : TXT);
        p.setSelected(on);
    }

    private void action(String label, Runnable run) {
        TextView p = pill(label, false);
        p.setOnClickListener(v -> run.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(46));
        lp.topMargin = dp(8);
        col.addView(p, lp);
    }

    private int dp(float v) {
        return Math.round(v * getContext().getResources().getDisplayMetrics().density);
    }

    /* ---------------- texts: pt, en, ru, uk, zh ---------------- */

    private static final Map<String, String[]> TX = new LinkedHashMap<>();

    static {
        TX.put("settings", new String[]{"Configurações", "Settings", "Настройки", "Налаштування", "设置"});
        TX.put("done", new String[]{"Pronto", "Done", "Готово", "Готово", "完成"});
        TX.put("s_general", new String[]{"Geral", "General", "Общие", "Загальні", "通用"});
        TX.put("language", new String[]{"Idioma", "Language", "Язык", "Мова", "语言"});
        TX.put("sound", new String[]{"Som dos jogos", "Game sound", "Звук игр", "Звук ігор", "游戏声音"});
        TX.put("hitvib", new String[]{"Vibrar ao bater ou morrer", "Vibrate when hit or dead", "Вибрация при ударе или гибели", "Вібрація при ударі або загибелі", "受击或死亡时振动"});
        TX.put("vibration", new String[]{"Vibrar ao tocar nos controles", "Vibrate when touching the controls", "Вибрация при касании кнопок", "Вібрація під час дотику до кнопок", "触摸控件时振动"});
        TX.put("awake", new String[]{"Manter a tela acesa no jogo", "Keep the screen on while playing", "Не выключать экран в игре", "Не вимикати екран у грі", "游戏时保持屏幕常亮"});
        TX.put("s_controls", new String[]{"Controles na tela", "On-screen controls", "Управление на экране", "Керування на екрані", "屏幕控件"});
        TX.put("size", new String[]{"Tamanho", "Size", "Размер", "Розмір", "大小"});
        TX.put("opacity", new String[]{"Visibilidade", "Visibility", "Видимость", "Видимість", "可见度"});
        TX.put("left", new String[]{"Modo canhoto", "Left-handed mode", "Режим для левшей", "Режим для шульг", "左手模式"});
        TX.put("left_d", new String[]{"Troca os lados do direcional e dos botões", "Swaps the stick and the buttons", "Меняет местами джойстик и кнопки", "Міняє місцями джойстик і кнопки", "交换摇杆与按钮的位置"});
        TX.put("miner_mode", new String[]{"Como mover a nave", "How to move the ship", "Управление кораблём", "Керування кораблем", "飞船控制方式"});
        TX.put("joystick", new String[]{"Direcional", "Joystick", "Джойстик", "Джойстик", "摇杆"});
        TX.put("drag", new String[]{"Arrastar o dedo", "Drag", "Пальцем", "Пальцем", "拖动"});
        TX.put("next", new String[]{"Vale a partir da próxima vez que o jogo abrir.", "Applies the next time the game opens.", "Применится при следующем запуске игры.", "Застосується під час наступного запуску гри.", "下次打开游戏时生效。"});
        TX.put("quality", new String[]{"Qualidade gráfica", "Graphics quality", "Качество графики", "Якість графіки", "画面质量"});
        TX.put("q_auto", new String[]{"Auto", "Auto", "Авто", "Авто", "自动"});
        TX.put("q_low", new String[]{"Baixa", "Low", "Низкое", "Низька", "低"});
        TX.put("q_high", new String[]{"Alta", "High", "Высокое", "Висока", "高"});
        TX.put("q_ultra", new String[]{"Ultra", "Ultra", "Ультра", "Ультра", "超高"});
        TX.put("quality_d", new String[]{"Use Baixa se o jogo travar ou esquentar o celular.", "Use Low if the game stutters or heats the phone.", "Выберите «Низкое», если игра тормозит или телефон греется.", "Виберіть «Низька», якщо гра гальмує або телефон гріється.", "若卡顿或手机发热，请选择“低”。"});
        TX.put("invert", new String[]{"Inverter subir e descer", "Invert up and down", "Инвертировать вверх/вниз", "Інвертувати вгору/вниз", "反转上下"});
        TX.put("invert_d", new String[]{"Puxar o direcional para baixo faz o avião subir", "Pulling the stick down makes the plane climb", "Джойстик вниз — самолёт набирает высоту", "Джойстик униз — літак набирає висоту", "向下拉摇杆时飞机爬升"});
        TX.put("s_about", new String[]{"Sobre", "About", "О приложении", "Про застосунок", "关于"});
        TX.put("check", new String[]{"Procurar atualização", "Check for updates", "Проверить обновления", "Перевірити оновлення", "检查更新"});
        TX.put("project", new String[]{"Código no GitHub", "Source code on GitHub", "Исходный код на GitHub", "Вихідний код на GitHub", "GitHub 源代码"});
        TX.put("reset", new String[]{"Restaurar o padrão", "Restore defaults", "Сбросить настройки", "Скинути налаштування", "恢复默认设置"});
    }

    private String tr(String k) {
        String[] t = TX.get(k);
        if (t == null) return k;
        switch (lang) {
            case "pt": return t[0];
            case "ru": return t[2];
            case "uk": return t[3];
            case "zh": return t[4];
            default: return t[1];
        }
    }
}
