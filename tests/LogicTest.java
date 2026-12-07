package com.buddyapps.virtualcinema;

/** Pure-Java checks for invitation-code rules (no Android needed). */
public final class LogicTest {
    private static int failures = 0;

    public static void main(String[] args) {
        // code generation
        for (int i = 0; i < 2000; i++) {
            String c = Rooms.newCode();
            check("code length", c.length() == Rooms.CODE_LEN, c);
            check("code valid", Rooms.isValid(c), c);
            check("no ambiguous chars", !c.matches(".*[0O1I].*"), c);
        }

        // normalisation
        check("trim + upper", Rooms.normalize("  ab12cd ").equals("AB12CD"), Rooms.normalize("  ab12cd "));
        check("strip dashes", Rooms.normalize("ab-12-cd").equals("AB12CD"), Rooms.normalize("ab-12-cd"));

        // validation
        check("short refused", !Rooms.isValid("ABC"), "ABC");
        check("symbols refused", !Rooms.isValid("ABC!23"), "ABC!23");
        check("direct address ok", Rooms.isValid("192.168.1.5:47555"), "192.168.1.5:47555");
        check("direct detected", Rooms.isDirectAddress("192.168.1.5:47555"), "direct");
        check("code is not direct", !Rooms.isDirectAddress("ABC123"), "ABC123");
        check("host parse", Rooms.hostOf("10.0.0.7:47600").equals("10.0.0.7"), Rooms.hostOf("10.0.0.7:47600"));
        check("port parse", Rooms.portOf("10.0.0.7:47600") == 47600, "" + Rooms.portOf("10.0.0.7:47600"));
        check("bad port", Rooms.portOf("host") == 0, "" + Rooms.portOf("host"));

        System.out.println(failures == 0 ? "ALL LOGIC TESTS PASSED" : failures + " FAILED");
        System.exit(failures == 0 ? 0 : 1);
    }

    private static void check(String name, boolean ok, String detail) {
        if (!ok) {
            failures++;
            System.out.println("  FAIL  " + name + " -> " + detail);
        }
    }
}
