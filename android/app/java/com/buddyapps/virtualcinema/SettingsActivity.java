package com.buddyapps.virtualcinema;

import android.app.Activity;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.Socket;
import java.util.Collections;

/** Settings, graphics quality, audio, camera permission and network diagnostics. */
public class SettingsActivity extends Activity {

    private final Handler ui = new Handler(Looper.getMainLooper());
    private TextView diagOut;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(build());
    }

    private View build() {
        ScrollView sc = new ScrollView(this);
        sc.setBackgroundColor(U.BG);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(U.dp(this, 20), U.dp(this, 44), U.dp(this, 20), U.dp(this, 40));

        android.widget.Button back = U.button(this, "‹  BACK", false);
        back.setOnClickListener(v -> finish());
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        col.addView(back, bp);

        TextView t = U.title(this, "SETTINGS", 30);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tp.topMargin = U.dp(this, 16);
        col.addView(t, tp);

        // Name
        section(col, "WHO YOU ARE");
        final EditText name = new EditText(this);
        name.setText(Prefs.name(this));
        name.setSingleLine(true);
        name.setTextColor(U.TEXT);
        name.setTextSize(16);
        name.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        name.setBackground(U.roundStroke(this, 0xFF0E0C14, 0x33FFFFFF, 12, 1));
        name.setPadding(U.dp(this, 14), U.dp(this, 12), U.dp(this, 14), U.dp(this, 12));
        name.addTextChangedListener(new SimpleWatcher() {
            @Override public void afterTextChanged(android.text.Editable s) {
                Prefs.setName(SettingsActivity.this, s.toString());
            }
        });
        add(col, name, 10);

        // Graphics
        section(col, "GRAPHICS QUALITY");
        LinearLayout q = new LinearLayout(this);
        q.setOrientation(LinearLayout.HORIZONTAL);
        final String[] levels = {"low", "medium", "high"};
        final String[] labels = {"LOW", "MEDIUM", "HIGH"};
        final String current = Prefs.quality(this);
        for (int i = 0; i < levels.length; i++) {
            final String lvl = levels[i];
            android.widget.Button btn = U.button(this, labels[i], lvl.equals(current));
            btn.setOnClickListener(v -> {
                Prefs.sp(this).edit().putString(Prefs.QUALITY, lvl).apply();
                for (int k = 0; k < q.getChildCount(); k++) {
                    android.widget.Button c = (android.widget.Button) q.getChildAt(k);
                    boolean on = levels[k].equals(lvl);
                    c.setTextColor(on ? 0xFF16110A : U.TEXT);
                    c.setBackground(on ? U.round(this, U.AMBER, 14)
                            : U.roundStroke(this, 0x22FFFFFF, 0x55FFFFFF, 14, 1));
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) lp.leftMargin = U.dp(this, 8);
            q.addView(btn, lp);
        }
        add(col, q, 12);
        hint(col, "Low turns off reflections and soft shadows; High adds the full lighting pass.");

        // Audio
        section(col, "AUDIO");
        seek(col, "Master volume", Prefs.masterVolume(this), 100,
                v -> Prefs.sp(this).edit().putInt(Prefs.MASTER_VOL, v).apply());
        seek(col, "Microphone gain", Prefs.micGain(this), 100,
                v -> Prefs.sp(this).edit().putInt(Prefs.MIC_GAIN, v).apply());

        toggle(col, "Voice chat", Prefs.voiceOn(this),
                (btn, on) -> Prefs.sp(this).edit().putBoolean(Prefs.VOICE_ON, on).apply());
        toggle(col, "Echo cancellation (if supported)", true,
                (btn, on) -> Prefs.sp(this).edit().putBoolean(Prefs.ECHO_CANCEL, on).apply());
        toggle(col, "Noise suppression (if supported)", true,
                (btn, on) -> Prefs.sp(this).edit().putBoolean(Prefs.NOISE_SUPPRESS, on).apply());
        hint(col, "Microphone only starts when you turn voice chat on inside a theatre. "
                + "Nothing is ever recorded or stored.");

        // Camera
        section(col, "CAMERA (OPTIONAL)");
        toggle(col, "Camera on by default", Prefs.sp(this).getBoolean(Prefs.CAMERA_ON, false),
                (btn, on) -> {
                    if (on && checkSelfPermission(android.Manifest.permission.CAMERA)
                            != PackageManager.PERMISSION_GRANTED) {
                        requestPermissions(new String[]{android.Manifest.permission.CAMERA}, 71);
                        btn.setChecked(false);
                        return;
                    }
                    Prefs.sp(this).edit().putBoolean(Prefs.CAMERA_ON, on).apply();
                });
        hint(col, "Face tracking paints your face onto your character's head. Off by default, "
                + "processed on the device only, never recorded or uploaded.");

        // Relay
        section(col, "THEATRE SERVER");
        final EditText relay = new EditText(this);
        relay.setText(Prefs.relay(this));
        relay.setHint("tls://relay.example.com:47556");
        relay.setSingleLine(true);
        relay.setTextColor(U.TEXT);
        relay.setHintTextColor(0xFF6B6580);
        relay.setTextSize(15);
        relay.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        relay.setBackground(U.roundStroke(this, 0xFF0E0C14, 0x33FFFFFF, 12, 1));
        relay.setPadding(U.dp(this, 14), U.dp(this, 12), U.dp(this, 14), U.dp(this, 12));
        relay.addTextChangedListener(new SimpleWatcher() {
            @Override public void afterTextChanged(android.text.Editable s) {
                Prefs.sp(SettingsActivity.this).edit()
                        .putString(Prefs.RELAY_URL, s.toString().trim()).apply();
            }
        });
        add(col, relay, 10);
        hint(col, "Leave empty to play on the same Wi-Fi network. Set a relay server to join "
                + "from anywhere — see docs/HOSTING.md.");

        // Diagnostics
        section(col, "NETWORK DIAGNOSTICS");
        diagOut = U.label(this, "", 12, U.MUTED);
        diagOut.setTypeface(Typeface.MONOSPACE);
        diagOut.setLineSpacing(U.dp(this, 3), 1f);
        add(col, diagOut, 10);
        android.widget.Button test = U.button(this, "RUN DIAGNOSTICS", false);
        test.setOnClickListener(v -> runDiagnostics());
        add(col, test, 12);

        sc.addView(col);
        return sc;
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (diagOut != null) runDiagnostics();
    }

    private void runDiagnostics() {
        final StringBuilder sb = new StringBuilder();
        sb.append("local ip : ").append(localIp()).append('\n');
        sb.append("relay    : ").append(Prefs.relay(this).isEmpty() ? "(none, LAN only)" : Prefs.relay(this)).append('\n');
        sb.append("net type : ").append(Network.type(this)).append('\n');
        final String relay = Prefs.relay(this);
        if (relay.isEmpty()) {
            sb.append("status   : ready for same-network play\n");
            diagOut.setText(sb);
            return;
        }
        sb.append("status   : testing relay…\n");
        diagOut.setText(sb);
        new Thread(() -> {
            String res;
            int port = 47556;
            String host = relay;
            try {
                String u = relay;
                if (u.contains("://")) u = u.substring(u.indexOf("://") + 3);
                int slash = u.indexOf('/');
                if (slash >= 0) u = u.substring(0, slash);
                int c = u.lastIndexOf(':');
                if (c > 0) {
                    host = u.substring(0, c);
                    port = Integer.parseInt(u.substring(c + 1));
                } else {
                    host = u;
                }
                long t0 = System.currentTimeMillis();
                try (Socket s = new Socket()) {
                    s.connect(new InetSocketAddress(host, port), 5000);
                    res = "reachable in " + (System.currentTimeMillis() - t0) + " ms";
                }
            } catch (Exception e) {
                res = "unreachable: " + e.getClass().getSimpleName();
            }
            final String line = res;
            ui.post(() -> diagOut.setText(sb.toString() + "status   : " + line + "\n"));
        }, "diag").start();
    }

    static String localIp() {
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback()) continue;
                for (InetAddress a : Collections.list(ni.getInetAddresses())) {
                    if (a instanceof Inet4Address && !a.isLoopbackAddress()) return a.getHostAddress();
                }
            }
        } catch (Exception ignored) {
        }
        return "unknown";
    }

    // ---------- small builders ----------

    private interface SeekCb { void on(int v); }
    private interface ToggleCb { void on(android.widget.CompoundButton s, boolean on); }

    private void section(LinearLayout col, String title) {
        TextView t = U.label(this, title, 11, U.AMBER);
        t.setLetterSpacing(0.18f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = U.dp(this, 26);
        lp.bottomMargin = U.dp(this, 8);
        col.addView(t, lp);
    }

    private void hint(LinearLayout col, String text) {
        TextView t = U.label(this, text, 12, 0xFF6E6880);
        t.setLineSpacing(U.dp(this, 3), 1f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = U.dp(this, 8);
        col.addView(t, lp);
    }

    private void add(LinearLayout col, View v, int topDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = U.dp(this, topDp);
        col.addView(v, lp);
    }

    private void seek(LinearLayout col, String label, int value, int max, SeekCb cb) {
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        TextView l = U.label(this, label, 14, U.TEXT);
        final TextView v = U.label(this, String.valueOf(value), 14, U.MUTED);
        v.setGravity(Gravity.END);
        head.addView(l, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(v, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        add(col, head, 14);

        SeekBar sb = new SeekBar(this);
        sb.setMax(max);
        sb.setProgress(value);
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                v.setText(String.valueOf(p));
                if (fromUser) cb.on(p);
            }
            public void onStartTrackingTouch(SeekBar s) {}
            public void onStopTrackingTouch(SeekBar s) {}
        });
        add(col, sb, 0);
    }

    private void toggle(LinearLayout col, String label, boolean on, ToggleCb cb) {
        Switch s = new Switch(this);
        s.setText(label);
        s.setTextColor(U.TEXT);
        s.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        s.setChecked(on);
        s.setPadding(0, U.dp(this, 8), 0, U.dp(this, 8));
        s.setOnCheckedChangeListener((btn, val) -> cb.on(btn, val));
        add(col, s, 6);
    }

    abstract static class SimpleWatcher implements android.text.TextWatcher {
        public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
        public void onTextChanged(CharSequence s, int a, int b, int c) {}
    }
}
