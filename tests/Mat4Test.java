package tests;

import com.mini.engine.Mat4;

/** Pruebas de matrices: traslación, rotación, escala e inversa. */
public final class Mat4Test {
    private Mat4Test() {
    }

    public static void run() {
        T.group("Mat4");
        float[] p = new float[3];

        new Mat4().setTranslation(10f, -4f, 3f).transformPoint(1f, 2f, 3f, p);
        T.eq(11f, p[0], 1e-5f, "traslación X");
        T.eq(-2f, p[1], 1e-5f, "traslación Y");
        T.eq(6f, p[2], 1e-5f, "traslación Z");

        new Mat4().setScale(2f, 3f, 4f).transformPoint(1f, 1f, 1f, p);
        T.eq(2f, p[0], 1e-5f, "escala X");
        T.eq(3f, p[1], 1e-5f, "escala Y");
        T.eq(4f, p[2], 1e-5f, "escala Z");

        Mat4.rotationY(90f).transformPoint(1f, 0f, 0f, p);
        T.eq(0f, p[0], 1e-5f, "rotación Y: x→0");
        T.eq(-1f, p[2], 1e-5f, "rotación Y: x→-z");

        Mat4.rotationX(90f).transformPoint(0f, 1f, 0f, p);
        T.eq(0f, p[1], 1e-5f, "rotación X: y→0");
        T.eq(1f, p[2], 1e-5f, "rotación X: y→+z");

        Mat4.rotationZ(90f).transformPoint(1f, 0f, 0f, p);
        T.eq(0f, p[0], 1e-5f, "rotación Z: x→0");
        T.eq(1f, p[1], 1e-5f, "rotación Z: x→+y");

        Mat4 trs = Mat4.trs(5f, 6f, 7f, 0f, 0f, 0f, 2f, 2f, 2f);
        trs.transformPoint(1f, 1f, 1f, p);
        T.eq(7f, p[0], 1e-5f, "TRS aplica escala y traslación (X)");
        T.eq(8f, p[1], 1e-5f, "TRS aplica escala y traslación (Y)");
        T.eq(9f, p[2], 1e-5f, "TRS aplica escala y traslación (Z)");

        Mat4 direct = new Mat4().setTrs(5f, 6f, 7f, 20f, 35f, 50f, 2f, 3f, 4f);
        Mat4 viaTrs = Mat4.trs(5f, 6f, 7f, 20f, 35f, 50f, 2f, 3f, 4f);
        boolean same = true;
        for (int i = 0; i < 16; i++) if (Math.abs(direct.m[i] - viaTrs.m[i]) > 1e-4f) same = false;
        T.ok(same, "setTrs coincide con trs");

        Mat4 inv = new Mat4();
        boolean ok = trs.invert(inv);
        T.ok(ok, "TRS se puede invertir");
        Mat4 prod = new Mat4();
        Mat4.multiply(trs, inv, prod);
        boolean identity = true;
        for (int i = 0; i < 16; i++) {
            float expected = (i % 5 == 0) ? 1f : 0f;
            if (Math.abs(prod.m[i] - expected) > 1e-4f) identity = false;
        }
        T.ok(identity, "M * M⁻¹ = I");

        inv.transformPoint(7f, 8f, 9f, p);
        T.eq(1f, p[0], 1e-4f, "inversa recupera X");
        T.eq(1f, p[1], 1e-4f, "inversa recupera Y");
        T.eq(1f, p[2], 1e-4f, "inversa recupera Z");

        Mat4 singular = new Mat4().setScale(0f, 1f, 1f);
        T.ok(!singular.invert(new Mat4()), "matriz singular detectada");

        float[] n9 = new float[9];
        new Mat4().setScale(2f, 2f, 2f).normalMatrix(n9);
        T.eq(0.5f, n9[0], 1e-4f, "matriz de normales con escala uniforme");
        T.eq(0f, n9[1], 1e-4f, "matriz de normales sin cizalladura");

        Mat4 rotationOnly = Mat4.rotationY(45f);
        rotationOnly.normalMatrix(n9);
        float ny = n9[3] * 0f + n9[4] * 1f + n9[5] * 0f;
        T.eq(1f, ny, 1e-4f, "normales conservan la dirección Y");
        T.eq(0f, n9[3], 1e-4f, "normales no giran por error en X");
    }
}
