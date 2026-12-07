import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

/**
 * End-to-end relay test: two clients pair up, exchange frames, a third is refused,
 * and a disconnect notifies the peer. Run: bash tests/run-tests.sh
 */
public final class RelayTest {
    private static int failures = 0;

    public static void main(String[] args) throws Exception {
        RelayServer server = RelayServer.start(0);
        int port = server.port();
        System.out.println("relay on port " + port);

        // --- invalid code
        try (Socket s = new Socket("127.0.0.1", port)) {
            s.getOutputStream().write("HELLO 1 xx! bad\n".getBytes(StandardCharsets.UTF_8));
            s.getOutputStream().flush();
            String r = line(s);
            check("invalid code refused", r.startsWith("ERR code"), r);
        }

        // --- two clients pair
        Socket a = new Socket("127.0.0.1", port);
        a.getOutputStream().write("HELLO 1 TEST01 host\n".getBytes(StandardCharsets.UTF_8));
        a.getOutputStream().flush();
        String ra = line(a);
        check("first client joins", ra.equals("OK 1"), ra);

        Socket b = new Socket("127.0.0.1", port);
        b.getOutputStream().write("HELLO 1 TEST01 guest\n".getBytes(StandardCharsets.UTF_8));
        b.getOutputStream().flush();
        String rb = line(b);
        check("second client joins", rb.equals("OK 2"), rb);

        // --- forwarding
        DataOutputStream outA = new DataOutputStream(a.getOutputStream());
        DataInputStream inB = new DataInputStream(b.getInputStream());
        byte[] payload = "{\"t\":\"chat\",\"text\":\"hi\"}".getBytes(StandardCharsets.UTF_8);
        outA.writeByte(1);
        outA.writeInt(payload.length);
        outA.write(payload);
        outA.flush();

        // skip a possible peer_joined control frame
        String got = readJsonFrame(inB);
        if (got != null && got.contains("peer_joined")) got = readJsonFrame(inB);
        check("frame relayed", got != null && got.contains("\"chat\""), String.valueOf(got));

        // --- third participant refused
        Socket c = new Socket("127.0.0.1", port);
        c.getOutputStream().write("HELLO 1 TEST01 extra\n".getBytes(StandardCharsets.UTF_8));
        c.getOutputStream().flush();
        String rc = line(c);
        check("third participant refused", rc.equals("ERR full"), rc);
        c.close();

        // --- disconnect notifies peer
        b.close();
        DataInputStream inA = new DataInputStream(a.getInputStream());
        String left = readJsonFrame(inA);
        for (int i = 0; i < 3 && left != null && !left.contains("peer_left"); i++) {
            left = readJsonFrame(inA);
        }
        check("peer_left delivered", left != null && left.contains("peer_left"),
                String.valueOf(left));
        a.close();

        Thread.sleep(300);
        check("room cleaned up", server.roomCount() == 0, "rooms=" + server.roomCount());
        server.stop();

        System.out.println(failures == 0 ? "ALL RELAY TESTS PASSED" : failures + " FAILED");
        System.exit(failures == 0 ? 0 : 1);
    }

    private static String readJsonFrame(DataInputStream in) throws Exception {
        int type = in.readUnsignedByte();
        int len = in.readInt();
        byte[] buf = new byte[len];
        in.readFully(buf);
        if (type != 1) return null;
        return new String(buf, StandardCharsets.UTF_8);
    }

    private static String line(Socket s) throws Exception {
        StringBuilder sb = new StringBuilder();
        int b;
        while ((b = s.getInputStream().read()) >= 0) {
            if (b == '\n') break;
            sb.append((char) b);
        }
        return sb.toString().trim();
    }

    private static void check(String name, boolean ok, String detail) {
        if (ok) {
            System.out.println("  PASS  " + name);
        } else {
            failures++;
            System.out.println("  FAIL  " + name + "  -> " + detail);
        }
    }
}
