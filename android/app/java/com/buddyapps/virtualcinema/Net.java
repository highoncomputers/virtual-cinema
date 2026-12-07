package com.buddyapps.virtualcinema;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.Locale;

import javax.net.ssl.SSLSocketFactory;

/**
 * Two-person transport. Two modes share one frame format:
 *  - direct: host opens a TCP port, guest connects (same Wi-Fi, or a port-forwarded host)
 *  - relay : both connect to the small relay server in backend/relay (works across networks)
 *
 * Frame: [type:1][length:4][payload]. type 1 = JSON, 2 = voice PCM, 3 = keep-alive.
 */
class Net {
    private static final String TAG = "VCNet";
    static final int T_JSON = 1;
    static final int T_VOICE = 2;
    static final int T_PING = 3;

    static final int DEFAULT_PORT = 47555;

    interface Listener {
        void onStatus(String status, String detail);
        void onPeerState(JSONObject s);
        void onPeerJoined(String name);
        void onPeerLeft();
        void onChat(String text);
        void onMedia(JSONObject m);
        void onVoice(byte[] pcm, int len);
        void onInvite(String code, String address);
    }

    private final Listener listener;
    private final Handler ui = new Handler(Looper.getMainLooper());

    private volatile Socket socket;
    private volatile DataInputStream in;
    private volatile DataOutputStream out;
    private volatile boolean running;
    private volatile boolean isHost;
    private ServerSocket server;
    private Thread acceptThread;
    private Thread readThread;
    private Thread heartbeat;
    private String name = "Guest";
    private String code = "";
    private int listenPort = DEFAULT_PORT;
    private String lastStatus = "solo";

    Net(Listener l) {
        this.listener = l;
    }

    void setName(String n) {
        this.name = n == null ? "Guest" : n;
    }

    String code() {
        return code;
    }

    int port() {
        return listenPort;
    }

    // ------------------------------------------------------------------- host

    void host(String roomCode) {
        this.isHost = true;
        this.code = roomCode;
        running = true;
        acceptThread = new Thread(this::hostLoop, "vc-host");
        acceptThread.start();
    }

    private void hostLoop() {
        try {
            server = null;
            for (int p = DEFAULT_PORT; p < DEFAULT_PORT + 12; p++) {
                try {
                    server = new ServerSocket();
                    server.setReuseAddress(true);
                    server.bind(new InetSocketAddress(p));
                    listenPort = p;
                    break;
                } catch (IOException e) {
                    server = null;
                }
            }
            if (server == null) {
                status("error", "No free port for hosting");
                return;
            }
            String addr = SettingsActivity.localIp() + ":" + listenPort;
            ui.post(() -> listener.onInvite(code, addr));
            while (running) {
                Socket s = server.accept();
                if (socket != null && socket.isConnected() && !socket.isClosed()) {
                    // a third participant: refuse clearly
                    try {
                        DataOutputStream d = new DataOutputStream(s.getOutputStream());
                        byte[] body = "{\"t\":\"error\",\"code\":\"full\"}".getBytes("UTF-8");
                        d.writeByte(T_JSON);
                        d.writeInt(body.length);
                        d.write(body);
                        d.flush();
                        s.close();
                    } catch (Exception ignored) {
                    }
                    continue;
                }
                attach(s);
            }
        } catch (IOException e) {
            if (running) status("error", "Host stopped: " + e.getMessage());
        }
    }

    // ------------------------------------------------------------------- join

    void joinDirect(String host, int port) {
        this.isHost = false;
        running = true;
        new Thread(() -> {
            try {
                Socket s = new Socket();
                s.connect(new InetSocketAddress(host, port), 8000);
                attach(s);
            } catch (IOException e) {
                status("error", "Could not reach " + host + ":" + port);
            }
        }, "vc-join").start();
    }

    void joinRelay(String relayUrl, String roomCode) {
        this.isHost = false;
        this.code = roomCode;
        running = true;
        new Thread(() -> connectRelay(relayUrl, roomCode, true), "vc-relay").start();
    }

    private void connectRelay(String relayUrl, String roomCode, boolean retry) {
        boolean tls = relayUrl.startsWith("tls://") || relayUrl.startsWith("wss://");
        String u = relayUrl;
        if (u.contains("://")) u = u.substring(u.indexOf("://") + 3);
        int slash = u.indexOf('/');
        if (slash >= 0) u = u.substring(0, slash);
        String host = u;
        int port = tls ? 47556 : 47555;
        int c = u.lastIndexOf(':');
        if (c > 0) {
            host = u.substring(0, c);
            try {
                port = Integer.parseInt(u.substring(c + 1));
            } catch (NumberFormatException ignored) {
            }
        }
        try {
            Socket s = tls ? SSLSocketFactory.getDefault().createSocket() : new Socket();
            s.connect(new InetSocketAddress(host, port), 10000);
            OutputStream os = s.getOutputStream();
            String hello = String.format(Locale.US, "HELLO 1 %s %s\n", roomCode, sanitize(name));
            os.write(hello.getBytes("UTF-8"));
            os.flush();
            DataInputStream din = new DataInputStream(new BufferedInputStream(s.getInputStream()));
            String reply = readLine(din, 200);
            if (reply == null || !reply.startsWith("OK")) {
                s.close();
                if (reply != null && reply.contains("full")) {
                    status("full", "This theatre already has two people in it");
                } else {
                    status("error", "Theatre code not accepted");
                }
                return;
            }
            status("relay", "Joined through the relay server");
            attach(s, din);
            return;
        } catch (Exception e) {
            status("error", "Relay unreachable (" + e.getClass().getSimpleName() + ")");
            if (retry) {
                ui.postDelayed(() -> {
                    if (running) {
                        status("reconnecting", "Trying the relay again");
                        new Thread(() -> connectRelay(relayUrl, roomCode, true)).start();
                    }
                }, 3000);
            }
        }
    }

    private static String readLine(DataInputStream in, int max) throws IOException {
        StringBuilder sb = new StringBuilder();
        while (sb.length() < max) {
            int b = in.read();
            if (b < 0) return sb.length() == 0 ? null : sb.toString();
            if (b == '\n') break;
            sb.append((char) b);
        }
        return sb.toString().trim();
    }

    private static String sanitize(String s) {
        return s == null ? "Guest" : s.replaceAll("[\\s\\n\\r]", "_");
    }

    // ------------------------------------------------------------------ common

    private void attach(Socket s) throws IOException {
        attach(s, new DataInputStream(new BufferedInputStream(s.getInputStream())));
    }

    private void attach(Socket s, DataInputStream din) throws IOException {
        this.socket = s;
        this.in = din;
        this.out = new DataOutputStream(s.getOutputStream());
        s.setTcpNoDelay(true);
        s.setKeepAlive(true);
        JSONObject hello = new JSONObject();
        try {
            hello.put("t", "hello");
            hello.put("v", 1);
            hello.put("name", name);
        } catch (Exception ignored) {
        }
        sendJson(hello.toString());
        status("connected", isHost ? "Guest connected" : "Joined the theatre");
        ui.post(() -> listener.onPeerJoined(name));

        readThread = new Thread(this::readLoop, "vc-read");
        readThread.start();
        startHeartbeat();
    }

    private void startHeartbeat() {
        if (heartbeat != null) return;
        heartbeat = new Thread(() -> {
            long last = System.currentTimeMillis();
            while (running) {
                try {
                    Thread.sleep(4000);
                } catch (InterruptedException e) {
                    return;
                }
                Socket s = socket;
                if (s == null || s.isClosed()) continue;
                try {
                    sendFrame(T_PING, new byte[]{(byte) 1});
                } catch (IOException e) {
                    onDisconnected();
                    return;
                }
            }
        }, "vc-heart");
        heartbeat.start();
    }

    private void readLoop() {
        while (running) {
            try {
                DataInputStream din = in;
                if (din == null) return;
                int type = din.readUnsignedByte();
                int len = din.readInt();
                if (len < 0 || len > 512 * 1024) throw new IOException("bad frame " + len);
                final byte[] buf = new byte[len];
                din.readFully(buf);
                if (type == T_JSON) {
                    dispatchJson(new String(buf, "UTF-8"));
                } else if (type == T_VOICE) {
                    ui.post(() -> listener.onVoice(buf, buf.length));
                }
            } catch (Exception e) {
                if (running) onDisconnected();
                return;
            }
        }
    }

    private void dispatchJson(String text) throws IOException {
        JSONObject o;
        try {
            o = new JSONObject(text);
        } catch (Exception e) {
            return;
        }
        String t = o.optString("t", "");
        switch (t) {
            case "hello":
                if (isHost) {
                    JSONObject ack = new JSONObject();
                    try {
                        ack.put("t", "welcome");
                        ack.put("name", name);
                        ack.put("code", code);
                    } catch (Exception ignored) {
                    }
                    sendJson(ack.toString());
                }
                ui.post(() -> listener.onPeerJoined(o.optString("name", "Guest")));
                break;
            case "state":
                ui.post(() -> listener.onPeerState(o));
                break;
            case "chat":
                ui.post(() -> listener.onChat(o.optString("text", "")));
                break;
            case "media":
                ui.post(() -> listener.onMedia(o));
                break;
            case "bye":
                onDisconnected();
                break;
            case "error":
                if ("full".equals(o.optString("code"))) {
                    status("full", "This theatre already has two people in it");
                }
                break;
            case "peer_left":
                ui.post(listener::onPeerLeft);
                break;
            default:
                break;
        }
    }

    private void onDisconnected() {
        if (isHost) {
            // keep the room open so the guest can come back
            closeSocket();
            status("waiting", "Guest disconnected — waiting for them to return");
            ui.post(listener::onPeerLeft);
        } else {
            status("reconnecting", "Connection lost, trying to reconnect…");
            ui.post(listener::onPeerLeft);
        }
    }

    private void closeSocket() {
        try {
            if (socket != null) socket.close();
        } catch (IOException ignored) {
        }
        socket = null;
        in = null;
        out = null;
    }

    void sendState(Avatar a) {
        try {
            JSONObject o = new JSONObject();
            o.put("t", "state");
            o.put("x", Math.round(a.x * 100) / 100.0);
            o.put("z", Math.round(a.z * 100) / 100.0);
            o.put("yaw", Math.round(a.yaw));
            o.put("pose", a.pose);
            o.put("seat", a.seat);
            String e = a.activeEmote();
            if (!e.isEmpty()) o.put("emote", e);
            sendJson(o.toString());
        } catch (Exception ignored) {
        }
    }

    void sendChat(String text) {
        try {
            JSONObject o = new JSONObject();
            o.put("t", "chat");
            o.put("text", text);
            sendJson(o.toString());
        } catch (Exception ignored) {
        }
    }

    void sendMedia(String cmd, long posMs, float aspect, String url, String title) {
        try {
            JSONObject o = new JSONObject();
            o.put("t", "media");
            o.put("cmd", cmd);
            o.put("pos", posMs);
            o.put("aspect", aspect);
            if (url != null) o.put("url", url);
            if (title != null) o.put("title", title);
            sendJson(o.toString());
        } catch (Exception ignored) {
        }
    }

    void sendVoice(byte[] pcm, int len) {
        if (socket == null) return;
        try {
            sendFrame(T_VOICE, len == pcm.length ? pcm : java.util.Arrays.copyOf(pcm, len));
        } catch (IOException ignored) {
        }
    }

    void sendJson(String json) {
        if (socket == null) return;
        try {
            sendFrame(T_JSON, json.getBytes("UTF-8"));
        } catch (IOException e) {
            onDisconnected();
        }
    }

    private void sendFrame(int type, byte[] payload) throws IOException {
        DataOutputStream d = out;
        if (d == null) throw new IOException("closed");
        synchronized (this) {
            d.writeByte(type);
            d.writeInt(payload.length);
            d.write(payload);
            d.flush();
        }
    }

    void bye() {
        running = false;
        try {
            JSONObject o = new JSONObject();
            o.put("t", "bye");
            sendJson(o.toString());
        } catch (Exception ignored) {
        }
        closeSocket();
        try {
            if (server != null) server.close();
        } catch (IOException ignored) {
        }
    }

    void status(String s, String detail) {
        lastStatus = s;
        ui.post(() -> listener.onStatus(s, detail));
    }

    String lastStatus() {
        return lastStatus;
    }

    static void log(String m) {
        Log.d(TAG, m);
    }
}
