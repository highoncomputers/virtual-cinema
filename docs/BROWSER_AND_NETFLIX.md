# Browser and Netflix feasibility report

This is what was investigated, what was built, and what is genuinely not possible.

## What was built

An in-cinema browser (`BrowserOverlay`) with:

- toolbar: back, forward, reload, home, **N**, address/search field, bookmarks, fullscreen, close;
- loading indicator (thin progress bar) and clear error state;
- a bookmarks bar: Netflix, Netflix browse, Internet Archive movies, YouTube, Wikipedia;
- search fallback to DuckDuckGo when the input is not a host;
- safe navigation: only `http` and `https` are allowed. `file:`, `content:`, `intent:`,
  `javascript:`, `market:` and anything else are blocked with a visible message;
- `setAllowFileAccess(false)`, `setAllowContentAccess(false)`,
  `setAllowFileAccessFromFileURLs(false)`, `setAllowUniversalAccessFromFileURLs(false)`,
  `setMixedContentMode(MIXED_CONTENT_NEVER_ALLOW)`, downloads refused, popups disabled;
- Safe Browsing enabled.

## How it is shown "on the screen"

The renderer projects the four corners of the cinema screen into window pixels. When the guest
taps **INTERACT WITH SCREEN**, the camera parks in front of the screen and the WebView is laid
out to exactly that rectangle, over the 3D render of the room. Closing the browser restores the
character camera.

Honest description: **the web page is an Android view aligned with the screen, not a texture on
the 3D mesh.** It is not captured, not recorded, and not sampled.

## Netflix: what actually happens

| Question | Answer |
|---|---|
| Does a WebView play Netflix? | Usually **no**. Netflix requires Widevine L1/L3 with a browser that implements EME; a stock WebView often reports "your browser is not supported" or shows an error page. It depends on the device's WebView and Widevine build. |
| Can a WebView be drawn onto a Godot/GL texture? | No. WebView renders into its own surface; `SurfaceTexture` is not available for WebView content, and `PixelCopy` cannot legally be used to capture DRM-protected video (protected buffers are unreadable by design). |
| Can protected video be mapped onto a 3D surface? | Only through a dedicated DRM-aware media pipeline with a secure decoder writing into a GL texture, which Android does not expose to third-party apps. |
| Does the app download or intercept streams? | No. No DRM circumvention, no screen recording, no HDCP manipulation, no stream extraction. |
| Does the app handle credentials? | No. Sign-in happens entirely inside the official Netflix web page. No passwords, cookies or tokens are read or stored by the app. |

## What the N button does

1. Loads `https://www.netflix.com/` in the browser.
2. Tells the guest, in one short toast, that sign-in is handled by Netflix itself.
3. Leaves normal navigation, scrolling, tapping and text entry fully working.

The N icon is red because Netflix's brand is red; the *About* dialog states clearly that the app
is not affiliated with, endorsed by, or sponsored by Netflix, and that the button is a shortcut
to the official site.

## What is not claimed

- Playback is **not** "projected onto the 3D cinema screen".
- If Netflix plays at all, it plays inside the aligned browser overlay at the screen's position,
  on the device display.
- If the device's WebView refuses Netflix, the error page from Netflix is shown; the rest of the
  app is unaffected.

## Consequence for the product

The film feature (`FILM`) is the path that genuinely puts video on the 3D screen: `MediaPlayer`
renders into a `SurfaceTexture` that becomes an external GL texture on the screen quad, with
letterboxing for any aspect ratio. Netflix is a shortcut inside the browser, honestly labelled.
