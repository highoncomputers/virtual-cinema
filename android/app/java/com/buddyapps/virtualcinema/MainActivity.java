package com.buddyapps.virtualcinema;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Locale;
import java.util.Random;

/** Home screen: host or join a two-seat private theatre. */
public class MainActivity extends Activity {

    static final String EXTRA_ROLE = "role";
    static final String EXTRA_CODE = "code";
    static final String EXTRA_NAME = "name";

    private FrameLayout root;
    private TextView statusLine;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (Build.VERSION.SDK_INT >= 28) {
            Window w = getWindow();
            w.getAttributes().layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        root = new FrameLayout(this);
        root.addView(new HomeBackgroundView(this),
                new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(buildContent());
        setContentView(root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (statusLine != null) {
            String name = Prefs.name(this);
            statusLine.setText("Playing as " + name);
        }
    }

    private View buildContent() {
        ScrollView sc = new ScrollView(this);
        sc.setFillViewport(true);
        sc.setVerticalScrollBarEnabled(false);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(U.dp(this, 26), U.dp(this, 58), U.dp(this, 26), U.dp(this, 30));

        TextView kicker = U.label(this, "PRIVATE · TWO SEATS · ONE SCREEN", 11, U.AMBER);
        kicker.setLetterSpacing(0.22f);
        col.addView(kicker);

        TextView title = U.title(this, "VIRTUAL\nCINEMA", 44);
        title.setLineSpacing(U.dp(this, 2), 1f);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tp.topMargin = U.dp(this, 10);
        col.addView(title, tp);

        TextView sub = U.label(this,
                "Step into a small dark theatre with one other person. Walk around, take a seat, talk, and watch the big screen together.",
                14, U.MUTED);
        sub.setLineSpacing(U.dp(this, 4), 1f);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp.topMargin = U.dp(this, 14);
        col.addView(sub, sp);

        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        col.addView(new View(this), gp);

        android.widget.Button host = U.button(this, "HOST A THEATER", true);
        host.setOnClickListener(v -> hostTheater());
        col.addView(host, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        android.widget.Button join = U.button(this, "JOIN A THEATER", false);
        join.setOnClickListener(v -> joinTheater());
        LinearLayout.LayoutParams jp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        jp.topMargin = U.dp(this, 12);
        col.addView(join, jp);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rp.topMargin = U.dp(this, 12);
        android.widget.Button settings = U.button(this, "SETTINGS", false);
        settings.setOnClickListener(v -> startActivity(new Intent(this, SettingsActivity.class)));
        LinearLayout.LayoutParams half = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        row.addView(settings, half);
        android.widget.Button about = U.button(this, "ABOUT", false);
        about.setOnClickListener(v -> showAbout());
        LinearLayout.LayoutParams half2 = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        half2.leftMargin = U.dp(this, 10);
        row.addView(about, half2);
        col.addView(row, rp);

        statusLine = U.label(this, "", 12, 0xFF6E6880);
        statusLine.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams stp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stp.topMargin = U.dp(this, 18);
        col.addView(statusLine, stp);

        TextView build = U.label(this, "build " + BuildConfig.VERSION_NAME + " · alpha", 10, 0xFF4B4658);
        build.setGravity(Gravity.CENTER);
        col.addView(build);

        sc.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        return sc;
    }

    private void hostTheater() {
        String code = Rooms.newCode();
        Intent i = new Intent(this, CinemaActivity.class);
        i.putExtra(EXTRA_ROLE, "host");
        i.putExtra(EXTRA_CODE, code);
        i.putExtra(EXTRA_NAME, Prefs.name(this));
        startActivity(i);
    }

    private void joinTheater() {
        final Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(U.dp(this, 22), U.dp(this, 22), U.dp(this, 22), U.dp(this, 18));
        box.setBackground(U.roundStroke(this, U.PANEL, 0x33FFFFFF, 20, 1));

        TextView t = U.title(this, "JOIN A THEATER", 18);
        box.addView(t);
        TextView h = U.label(this, "Enter the invitation code your host sent you.", 13, U.MUTED);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hp.topMargin = U.dp(this, 8);
        box.addView(h, hp);

        final EditText in = new EditText(this);
        in.setHint("ABC123");
        in.setTextColor(U.TEXT);
        in.setHintTextColor(0xFF6B6580);
        in.setTextSize(22);
        in.setGravity(Gravity.CENTER);
        in.setLetterSpacing(0.2f);
        in.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        in.setFilters(new InputFilter[]{new InputFilter.LengthFilter(40),
                new InputFilter.AllCaps()});
        in.setBackground(U.roundStroke(this, 0xFF0E0C14, 0x33FFFFFF, 14, 1));
        in.setPadding(U.dp(this, 14), U.dp(this, 14), U.dp(this, 14), U.dp(this, 14));
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ip.topMargin = U.dp(this, 16);
        box.addView(in, ip);

        final TextView err = U.label(this, "", 12, U.DANGER);
        LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ep.topMargin = U.dp(this, 8);
        box.addView(err, ep);

        android.widget.Button go = U.button(this, "JOIN", true);
        go.setOnClickListener(v -> {
            String code = Rooms.normalize(in.getText().toString());
            if (!Rooms.isValid(code)) {
                err.setText("That code doesn't look right. Codes are 6 letters/digits, or host:port.");
                return;
            }
            d.dismiss();
            Intent i = new Intent(this, CinemaActivity.class);
            i.putExtra(EXTRA_ROLE, "guest");
            i.putExtra(EXTRA_CODE, code);
            i.putExtra(EXTRA_NAME, Prefs.name(this));
            startActivity(i);
        });
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        gp.topMargin = U.dp(this, 14);
        box.addView(go, gp);

        android.widget.Button cancel = U.button(this, "CANCEL", false);
        cancel.setOnClickListener(v -> d.dismiss());
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cp.topMargin = U.dp(this, 10);
        box.addView(cancel, cp);

        d.setContentView(box);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(U.dp(this, 320), ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        }
        d.show();
        in.requestFocus();
    }

    private void showAbout() {
        Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(U.dp(this, 22), U.dp(this, 22), U.dp(this, 22), U.dp(this, 18));
        box.setBackground(U.roundStroke(this, U.PANEL, 0x33FFFFFF, 20, 1));

        box.addView(U.title(this, "VIRTUAL CINEMA", 18));
        TextView body = U.label(this,
                "A private, two-person 3D cinema.\n\n"
                        + "Version " + BuildConfig.VERSION_NAME + "\n\n"
                        + "The Netflix button in the built-in browser is only a shortcut to the official "
                        + "netflix.com website. This app is not affiliated with, endorsed by, or sponsored "
                        + "by Netflix. No Netflix credentials, cookies or DRM-protected content are stored "
                        + "or handled by this app.\n\n"
                        + "Voice chat is never recorded. The camera is optional, off by default, and never "
                        + "records or uploads video.",
                13, U.MUTED);
        body.setLineSpacing(U.dp(this, 3), 1f);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bp.topMargin = U.dp(this, 12);
        box.addView(body, bp);

        android.widget.Button ok = U.button(this, "CLOSE", false);
        ok.setOnClickListener(v -> d.dismiss());
        LinearLayout.LayoutParams op = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        op.topMargin = U.dp(this, 16);
        box.addView(ok, op);

        d.setContentView(box);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(U.dp(this, 320), ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        d.show();
    }

    static String fmt(String s, Object... a) {
        return String.format(Locale.US, s, a);
    }

    static final Random RND = new Random();
}
