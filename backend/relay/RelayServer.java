import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;

/**
 * Virtual Cinema relay: pairs exactly two clients per room code and forwards their frames.
 *
 * Protocol
 *   client -> relay  : "HELLO 1 <CODE> <name>\n"
 *   relay  -> client : "OK <seat>\n" | "ERR full\n" | "ERR code\n" | "ERR busy\n"
 *   then both sides exchange opaque frames: [type:1][length:4][payload]
 *
 * The relay never decodes media or voice payloads; it only forwards bytes.
 * Rooms vanish when both clients leave (or after ROOM_TTL_MS of inactivity).
 *
 * Build/run:
 *   javac -d out RelayServer.java && java -cp out RelayServer 47555
 */
public final class RelayServer {

    static final long ROOM_TTL_MS = 6 * 60 * 60 * 1000L;   // hard room lifetime
    static final long IDLE_TTL_MS = 15 * 60 * 1000L;        // empty room cleanup
    static final long READ_TIMEOUT_MS = 45_000L;
    static final int MAX_FRAME = 512 * 1024;
    static final Pattern CODE = Pattern.compile("^[A-Z0-9]{4,8}$");

    private final ServerSocket server;
    private final Map<String, Room> rooms = new ConcurrentHashMap<>();
    private volatile boolean running = true;
    private final AtomicInteger connections = new AtomicInteger();

    static final class Room {
        final String code;
        final Client[] seats = new Client[2];
        final long created = System.currentTimeMillis();
        Room(String code) {
            this.code = code;
        }
    }

    static final class Client {
        final Socket socket;
        final DataInputStream in;
        final DataOutputStream out;
        final int seat;
        final String name;
        volatile long lastSeen = System.currentTimeMillis();
        Room room;

        Client(Socket s, DataInputStream in, DataOutputStream out, int seat, String name) {
            this.socket = s;
            this.in = in;
            this.out = out;
            this.seat = seat;
            this.name = name;
        }
    }

    private RelayServer(ServerSocket s) {
        this.server = s;
    }

    public static void main(String[] args) throws Exception {
        int port = 47555;
        if (args.length > 0) {
            try {
                port = Integer.parseInt(args[0]);
            } catch (NumberFormatException ignored) {
            }
        }
        RelayServer r = start(port);
        System.out.println("virtual-cinema relay listening on " + r.port());
        r.await();
    }

    public static RelayServer start(int port) throws IOException {
        ServerSocket ss = new ServerSocket();
        ss.setReuseAddress(true);
        ss.bind(new InetSocketAddress(port), 64);
        RelayServer r = new RelayServer(ss);
        Thread accept = new Thread(r::acceptLoop, "relay-accept");
        accept.setDaemon(true);
        accept.start();
        Thread janitor = new Thread(r::janitor, "relay-janitor");
        janitor.setDaemon(true);
        janitor.start();
        return r;
    }

    public int port() {
        return server.getLocalPort();
    }

    public void await() throws InterruptedException {
        while (running) {
            Thread.sleep(1000);
        }
    }

    public void stop() {
        running = false;
        try {
            server.close();
        } catch (IOException ignored) {
        }
    }

    public int roomCount() {
        return rooms.size();
    }

    private void acceptLoop() {
        while (running) {
            try {
                Socket s = server.accept();
                s.setTcpNoDelay(true);
                s.setSoTimeout((int) READ_TIMEOUT_MS);
                connections.incrementAndGet();
                Thread t = new Thread(() -> handle(s), "relay-client");
                t.setDaemon(true);
                t.start();
            } catch (IOException e) {
                if (!running) return;
            }
        }
    }

    private void handle(Socket s) {
        Client c = null;
        try {
            DataInputStream in = new DataInputStream(new BufferedInputStream(s.getInputStream()));
            DataOutputStream out = new DataOutputStream(s.getOutputStream());
            String hello = readLine(in, 200);
            if (hello == null || !hello.startsWith("HELLO ")) {
                out.write("ERR code\n".getBytes(StandardCharsets.UTF_8));
                out.flush();
                s.close();
                return;
            }
            String[] parts = hello.split(" ");
            if (parts.length < 3) {
                out.write("ERR code\n".getBytes(StandardCharsets.UTF_8));
                out.flush();
                s.close();
                return;
            }
            String code = parts[2].trim().toUpperCase();
            String name = parts.length >= 4 ? parts[3].trim() : "Guest";
            if (name.length() > 24) name = name.substring(0, 24);
            if (!CODE.matcher(code).matches()) {
                out.write("ERR code\n".getBytes(StandardCharsets.UTF_8));
                out.flush();
                s.close();
                return;
            }
            Room room = rooms.computeIfAbsent(code, Room::new);
            int seat;
            synchronized (room) {
                if (room.seats[0] == null) {
                    seat = 0;
                } else if (room.seats[1] == null) {
                    seat = 1;
                } else {
                    out.write("ERR full\n".getBytes(StandardCharsets.UTF_8));
                    out.flush();
                    s.close();
                    return;
                }
                c = new Client(s, in, out, seat, name);
                room.seats[seat] = c;
                c.room = room;
            }
            out.write(("OK " + (seat + 1) + "\n").getBytes(StandardCharsets.UTF_8));
            out.flush();
            Client peer;
            synchronized (room) {
                peer = room.seats[1 - seat];
            }
            if (peer != null) {
                sendJson(peer, "{\"t\":\"peer_joined\"}");
            }
            forwardLoop(c);
        } catch (Exception e) {
            // fall through to cleanup
        } finally {
            if (c != null) unregister(c);
            try {
                s.close();
            } catch (IOException ignored) {
            }
        }
    }

    private void forwardLoop(Client c) throws IOException {
        while (running) {
            int type;
            try {
                type = c.in.readUnsignedByte();
            } catch (IOException eof) {
                return;
            }
            int len = c.in.readInt();
            if (len < 0 || len > MAX_FRAME) return;
            byte[] buf = new byte[len];
            c.in.readFully(buf);
            c.lastSeen = System.currentTimeMillis();
            Client peer;
            synchronized (c.room) {
                peer = c.room.seats[1 - c.seat];
            }
            if (peer != null) {
                try {
                    writeFrame(peer, type, buf);
                } catch (IOException e) {
                    unregister(peer);
                }
            }
        }
    }

    private void unregister(Client c) {
        Room room = c.room;
        if (room == null) return;
        Client peer;
        synchronized (room) {
            if (room.seats[c.seat] == c) room.seats[c.seat] = null;
            peer = room.seats[1 - c.seat];
        }
        try {
            c.socket.close();
        } catch (IOException ignored) {
        }
        if (peer != null) sendJson(peer, "{\"t\":\"peer_left\"}");
        synchronized (room) {
            if (room.seats[0] == null && room.seats[1] == null) {
                rooms.remove(room.code);
            }
        }
    }

    private static void sendJson(Client c, String json) {
        try {
            writeFrame(c, 1, json.getBytes(StandardCharsets.UTF_8));
        } catch (IOException ignored) {
        }
    }

    private static void writeFrame(Client c, int type, byte[] payload) throws IOException {
        synchronized (c.out) {
            c.out.writeByte(type);
            c.out.writeInt(payload.length);
            c.out.write(payload);
            c.out.flush();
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

    private void janitor() {
        while (running) {
            try {
                Thread.sleep(60_000);
            } catch (InterruptedException e) {
                return;
            }
            long now = System.currentTimeMillis();
            Iterator<Map.Entry<String, Room>> it = rooms.entrySet().iterator();
            while (it.hasNext()) {
                Room r = it.next().getValue();
                boolean empty;
                long last = r.created;
                synchronized (r) {
                    empty = r.seats[0] == null && r.seats[1] == null;
                    for (Client c : r.seats) {
                        if (c != null && c.lastSeen > last) last = c.lastSeen;
                    }
                }
                if (now - r.created > ROOM_TTL_MS) {
                    closeRoom(r);
                    it.remove();
                } else if (empty && now - last > IDLE_TTL_MS) {
                    it.remove();
                } else if (!empty && now - last > READ_TIMEOUT_MS * 2) {
                    closeRoom(r);
                    it.remove();
                }
            }
        }
    }

    private static void closeRoom(Room r) {
        for (Client c : r.seats) {
            if (c != null) {
                try {
                    c.socket.close();
                } catch (IOException ignored) {
                }
            }
        }
    }

    /** Used by the local integration test. */
    public int activeConnections() {
        return connections.get();
    }

    static void log(String m) {
        System.out.println(m);
    }
}
