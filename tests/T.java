package tests;

import java.util.ArrayList;

/** Arnés de pruebas mínimo, sin dependencias externas (se ejecuta en la JVM). */
public final class T {
    private static int passed, failed;
    private static final ArrayList<String> failures = new ArrayList<String>();
    private static String group = "";

    private T() {
    }

    public static void group(String name) {
        group = name;
        System.out.println("\n== " + name + " ==");
    }

    public static void ok(boolean cond, String what) {
        if (cond) {
            passed++;
            System.out.println("  ✔ " + what);
        } else {
            failed++;
            String msg = group + " → " + what;
            failures.add(msg);
            System.out.println("  ✘ " + msg);
        }
    }

    public static void eq(Object expected, Object actual, String what) {
        ok(expected == null ? actual == null : expected.equals(actual),
                what + " (esperado: " + expected + ", obtenido: " + actual + ")");
    }

    public static void eq(float expected, float actual, float eps, String what) {
        ok(Math.abs(expected - actual) <= eps,
                what + " (esperado: " + expected + ", obtenido: " + actual + ")");
    }

    public static void noThrow(Runnable r, String what) {
        try {
            r.run();
            ok(true, what);
        } catch (Throwable t) {
            ok(false, what + " lanzó " + t);
        }
    }

    public static void fail(String what) {
        ok(false, what);
    }

    public static int summary() {
        System.out.println("\n---------------------------------------------");
        System.out.println("Pruebas: " + (passed + failed) + "   ✔ " + passed + "   ✘ " + failed);
        if (failed > 0) {
            for (String f : failures) System.out.println("  FALLÓ: " + f);
        }
        return failed == 0 ? 0 : 1;
    }
}
