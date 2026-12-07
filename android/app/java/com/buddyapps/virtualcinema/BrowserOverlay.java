package com.buddyapps.virtualcinema;

import android.annotation.SuppressLint;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.webkit.CookieManager;
import android.webkit.DownloadListener;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The in-cinema browser. The WebView is an Android view aligned exactly over the projected
 * cinema screen while the camera is parked in front of it (an honest, legal approach: the
 * page is not a DRM-protected video texture).
 */
class BrowserOverlay extends FrameLayout {

    interface Host {
        void onBrowserClosed();
        void onFullscreenChanged(boolean fullscreen);
    }

    static final String HOME_URL = "https://www.netflix.com/";
    private static final String SEARCH = "https://duckduckgo.com/?q=";

    private final Host host;
    private WebView web;
    private EditText address;
    private ProgressBar loading;
    private LinearLayout toolbar;
    private LinearLayout bookmarksBar;
    private TextView status;

    private boolean fullscreen;
    private boolean bookmarksOpen;
    private final List<String[]> marks = new ArrayList<>();

    BrowserOverlay(Context c, Host h) {
        super(c);
        this.host = h;
        setClickable(true);
        setBackgroundColor(0xFF05040A);

        marks.add(new String[]{"Netflix", "https://www.netflix.com/"});
        marks.add(new String[]{"Cinema lobby", "https://www.netflix.com/browse"});
        marks.add(new String[]{"Internet Archive", "https://archive.org/details/movies"});
        marks.add(new String[]{"YouTube", "https://m.youtube.com/"});
        marks.add(new String[]{"Wikipedia", "https://en.m.wikipedia.org/"});

        build();
    }

    private void build() {
        LinearLayout col = new LinearLayout(getContext());
        col.setOrientation(LinearLayout.VERTICAL);
        col.setBackgroundColor(0xFF08070C);
        addView(col, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        toolbar = new LinearLayout(getContext());
        toolbar.setOrientation(LinearLayout.HORIZONTAL);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        toolbar.setBackgroundColor(0xF2100E16);
        toolbar.setPadding(U.dp(getContext(), 4), U.dp(getContext(), 3),
                U.dp(getContext(), 4), U.dp(getContext(), 3));

        toolbar.addView(nav("‹", v -> goBack()));
        toolbar.addView(nav("›", v -> goForward()));
        toolbar.addView(nav("⟳", v -> web.reload()));
        toolbar.addView(nav("⌂", v -> web.loadUrl(HOME_URL)));
        toolbar.addView(netflixButton());

        address = new EditText(getContext());
        address.setSingleLine(true);
        address.setHint("address or search");
        address.setTextColor(U.TEXT);
        address.setHintTextColor(0xFF7A7388);
        address.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        address.setBackground(U.round(getContext(), 0xFF1A1722, 10));
        address.setPadding(U.dp(getContext(), 10), U.dp(getContext(), 7),
                U.dp(getContext(), 10), U.dp(getContext(), 7));
        address.setImeOptions(EditorInfo.IME_ACTION_GO);
        address.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        address.setOnEditorActionListener((v, actionId, ev) -> {
            if (actionId == EditorInfo.IME_ACTION_GO
                    || (ev != null && ev.getKeyCode() == KeyEvent.KEYCODE_ENTER)) {
                navigateTo(address.getText().toString());
                hideKeyboard();
                return true;
            }
            return false;
        });
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(0,
                LayoutParams.WRAP_CONTENT, 1f);
        alp.leftMargin = U.dp(getContext(), 4);
        alp.rightMargin = U.dp(getContext(), 4);
        toolbar.addView(address, alp);

        toolbar.addView(nav("☆", v -> toggleBookmarks()));
        toolbar.addView(nav("⛶", v -> setFullscreen(!fullscreen)));
        toolbar.addView(nav("✕", v -> close()));

        col.addView(toolbar, new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        // bookmarks
        bookmarksBar = new LinearLayout(getContext());
        bookmarksBar.setOrientation(LinearLayout.HORIZONTAL);
        bookmarksBar.setBackgroundColor(0xFF0E0B14);
        bookmarksBar.setPadding(U.dp(getContext(), 6), U.dp(getContext(), 4),
                U.dp(getContext(), 6), U.dp(getContext(), 4));
        for (String[] m : marks) {
            android.widget.Button b = U.button(getContext(), m[0], false);
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            b.setMinHeight(0);
            b.setMinimumHeight(0);
            b.setPadding(U.dp(getContext(), 12), U.dp(getContext(), 6),
                    U.dp(getContext(), 12), U.dp(getContext(), 6));
            b.setOnClickListener(v -> {
                setBookmarks(false);
                web.loadUrl(m[1]);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
            lp.rightMargin = U.dp(getContext(), 6);
            bookmarksBar.addView(b, lp);
        }
        bookmarksBar.setVisibility(GONE);
        col.addView(bookmarksBar, new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        loading = new ProgressBar(getContext(), null, android.R.attr.progressBarStyleHorizontal);
        loading.setMax(100);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, U.dp(getContext(), 2));
        col.addView(loading, plp);

        FrameLayout webWrap = new FrameLayout(getContext());
        web = new WebView(getContext());
        configure(web);
        webWrap.addView(web, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        status = U.label(getContext(), "", 12, U.MUTED);
        status.setGravity(Gravity.CENTER);
        status.setBackgroundColor(0xF20C0A12);
        status.setVisibility(GONE);
        webWrap.addView(status, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        col.addView(webWrap, new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, 0, 1f));

        web.loadUrl(HOME_URL);
    }

    private View netflixButton() {
        TextView n = new TextView(getContext());
        n.setText("N");
        n.setTextColor(0xFF0A0A0A);
        n.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        n.setTypeface(Typeface.create("sans-serif-black", Typeface.BOLD));
        n.setGravity(Gravity.CENTER);
        n.setBackground(U.round(getContext(), 0xFFE50914, 7));
        n.setContentDescription("Netflix");
        int s = U.dp(getContext(), 34);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(s, s);
        lp.rightMargin = U.dp(getContext(), 4);
        n.setLayoutParams(lp);
        n.setOnClickListener(v -> {
            web.loadUrl(HOME_URL);
            Toast.makeText(getContext(),
                    "Opening the official netflix.com site. Sign-in is handled by Netflix.",
                    Toast.LENGTH_SHORT).show();
        });
        return n;
    }

    private View nav(String glyph, View.OnClickListener l) {
        TextView t = new TextView(getContext());
        t.setText(glyph);
        t.setTextColor(U.TEXT);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        t.setGravity(Gravity.CENTER);
        int s = U.dp(getContext(), 34);
        t.setLayoutParams(new LinearLayout.LayoutParams(s, s));
        t.setBackground(U.roundStroke(getContext(), 0x00000000, 0x22FFFFFF, 8, 1));
        t.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(s, s);
        lp.rightMargin = U.dp(getContext(), 3);
        t.setLayoutParams(lp);
        return t;
    }

    @SuppressLint("SetJavaScriptEnabled")
    private void configure(WebView w) {
        WebSettings s = w.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(false);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setAllowFileAccessFromFileURLs(false);
        s.setAllowUniversalAccessFromFileURLs(false);
        s.setMediaPlaybackRequiresUserGesture(true);
        s.setSupportMultipleWindows(false);
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setUserAgentString(s.getUserAgentString() + " VirtualCinema/1.0");
        s.setSafeBrowsingEnabled(true);
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            s.setSafeBrowsingEnabled(true);
        }
        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(true);
        // Do not persist third-party cookies beyond the session browse.
        cm.setAcceptThirdPartyCookies(w, false);

        w.setBackgroundColor(0xFF000000);
        w.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
                return handleUrl(req.getUrl());
            }

            @Override
            @SuppressWarnings("deprecation")
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return handleUrl(Uri.parse(url));
            }

            @Override
            public void onPageStarted(WebView view, String url, Bitmap favicon) {
                address.setText(url);
                loading.setVisibility(VISIBLE);
                status.setVisibility(GONE);
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                loading.setVisibility(GONE);
            }

            @Override
            public void onReceivedError(WebView view, int errorCode, String description,
                                        String failingUrl) {
                showError("Could not load this page.\n" + description + "\n\n" + failingUrl);
            }
        });
        w.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int newProgress) {
                loading.setProgress(newProgress);
                loading.setVisibility(newProgress < 100 ? VISIBLE : GONE);
            }
        });
        w.setDownloadListener(new DownloadListener() {
            @Override
            public void onDownloadStart(String url, String userAgent, String contentDisposition,
                                        String mimeType, long contentLength) {
                Toast.makeText(getContext(),
                        "Downloads are disabled inside the cinema browser.",
                        Toast.LENGTH_SHORT).show();
            }
        });
    }

    private boolean handleUrl(Uri u) {
        if (u == null) return true;
        String scheme = u.getScheme() == null ? "" : u.getScheme().toLowerCase(Locale.US);
        if (scheme.equals("http") || scheme.equals("https")) return false;
        Toast.makeText(getContext(),
                "Blocked a " + (scheme.isEmpty() ? "local" : scheme) + " link for safety.",
                Toast.LENGTH_SHORT).show();
        return true;
    }

    void showError(String msg) {
        status.setText(msg);
        status.setVisibility(VISIBLE);
        loading.setVisibility(GONE);
    }

    // ------------------------------------------------------------------ public

    void open() {
        setVisibility(VISIBLE);
        requestFocus();
    }

    void close() {
        setVisibility(GONE);
        hideKeyboard();
        host.onBrowserClosed();
    }

    private void goBack() {
        if (web.canGoBack()) web.goBack();
        else close();
    }

    private void goForward() {
        if (web.canGoForward()) web.goForward();
    }

    private void toggleBookmarks() {
        setBookmarks(!bookmarksOpen);
    }

    private void setBookmarks(boolean open) {
        bookmarksOpen = open;
        bookmarksBar.setVisibility(open ? VISIBLE : GONE);
    }

    void setFullscreen(boolean fs) {
        fullscreen = fs;
        toolbar.setVisibility(fs ? GONE : VISIBLE);
        bookmarksBar.setVisibility(GONE);
        host.onFullscreenChanged(fs);
    }

    void navigateTo(String raw) {
        String q = raw == null ? "" : raw.trim();
        if (q.isEmpty()) return;
        if (!q.contains("://")) {
            boolean looksLikeHost = q.contains(".") && !q.contains(" ");
            q = (looksLikeHost ? "https://" : SEARCH + Uri.encode(q)) + (looksLikeHost ? q : "");
        }
        web.loadUrl(q);
    }

    void loadUrl(String url) {
        web.loadUrl(url);
    }

    WebView webView() {
        return web;
    }

    void destroy() {
        if (web != null) {
            web.stopLoading();
            web.loadUrl("about:blank");
            web.destroy();
        }
    }

    private void hideKeyboard() {
        address.clearFocus();
        android.view.inputmethod.InputMethodManager im =
                (android.view.inputmethod.InputMethodManager)
                        getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (im != null) im.hideSoftInputFromWindow(getWindowToken(), 0);
    }
}
