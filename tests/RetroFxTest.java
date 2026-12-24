package tests;

import com.mini.engine.RetroFx;
import com.mini.engine.RetroSettings;
import java.util.HashSet;

/** Pruebas de los efectos retro sobre píxeles. */
public final class RetroFxTest {
    private RetroFxTest() {
    }

    private static int[] fill(int w, int h, int color) {
        int[] px = new int[w * h];
        java.util.Arrays.fill(px, color);
        return px;
    }

    public static void run() {
        T.group("RetroFx");

        int[] px = new int[64];
        for (int i = 0; i < 64; i++) px[i] = 0xFF000000 | (i * 4);
        int before0 = px[0], before5 = px[5];
        RetroFx.pixelate(px, 8, 8, 2);
        T.eq(px[0], px[1], "pixelación: bloque 2x2 igualado (fila)");
        T.eq(px[0], px[8], "pixelación: bloque 2x2 igualado (columna)");
        T.ok(px[0] != before0 || px[5] != before5, "pixelación modifica la imagen");
        T.ok(px[0] != px[4], "pixelación conserva bloques distintos");

        int[] gray = fill(16, 16, 0xFF808080);
        int[] gray2 = gray.clone();
        RetroFx.dither(gray, 16, 16, 3, 100, false);
        RetroFx.dither(gray2, 16, 16, 3, 100, false);
        T.ok(java.util.Arrays.equals(gray, gray2), "dithering determinista");
        HashSet<Integer> values = new HashSet<Integer>();
        for (int c : gray) values.add(c & 0xFF);
        T.ok(values.size() > 1, "dithering genera un patrón con varios niveles");
        int levels = RetroFx.levels(3);
        boolean allQuantized = true;
        for (int c : gray) {
            int v = c & 0xFF;
            int nearest = Math.round(Math.round(v * levels / 255f) * 255f / levels);
            if (Math.abs(v - nearest) > 2) allQuantized = false;
        }
        T.ok(allQuantized, "todos los valores quedan en la paleta cuantizada");
        T.eq(255, (gray[0] >>> 24) & 0xFF, "dithering conserva el alfa");

        int[] b8 = fill(16, 16, 0xFF7F7F7F);
        RetroFx.dither(b8, 16, 16, 3, 100, true);
        T.ok(!java.util.Arrays.equals(b8, gray), "Bayer 8x8 produce otro patrón");

        int[] untouched = fill(4, 4, 0xFF808080);
        RetroFx.dither(untouched, 4, 4, 8, 100, false);
        T.eq(0xFF808080, untouched[0], "bits 8 no cambia nada");

        int[] grad = fill(8, 8, 0xFF404080);
        RetroFx.grade(grad, 8, 8, 0f, 1f, 1f, 0f);
        T.eq(0xFF404080, grad[0], "color grading neutro no cambia");

        int[] bright = fill(8, 8, 0xFF204060);
        RetroFx.grade(bright, 8, 8, 0.5f, 1f, 1f, 0f);
        T.eq(0xFFA0C0E0, bright[0], "el brillo aclara los tres canales");
        int[] clamp = fill(1, 1, 0xFFFFFFFF);
        RetroFx.grade(clamp, 1, 1, 0.5f, 2f, 1f, 0f);
        T.eq(0xFFFFFFFF, clamp[0], "el resultado se limita a 255");

        int[] sat = fill(8, 8, 0xFFFF0000);
        RetroFx.grade(sat, 8, 8, 0f, 1f, 0f, 0f);
        int grayValue = sat[0] & 0xFF;
        T.eq(grayValue, (sat[0] >>> 16) & 0xFF, "saturación 0 deja gris (R=G)");
        T.eq(grayValue, (sat[0] >>> 8) & 0xFF, "saturación 0 deja gris (G=B)");

        int[] transparent = new int[]{0x00000000, 0x00FFFFFF};
        RetroFx.grade(transparent, 2, 1, 0.5f, 2f, 0f, 0.5f);
        T.eq(0x00000000, transparent[0], "no toca píxeles transparentes");
        T.eq(0x00FFFFFF, transparent[1], "conserva el alfa cero aunque cambie el color");

        int[] lines = fill(2, 4, 0xFF808080);
        RetroFx.scanlines(lines, 2, 4, 100);
        T.eq(0xFF808080, lines[0], "scanlines no toca la fila par");
        T.ok((lines[2] & 0xFF) < 0x80, "scanlines oscurece la fila impar");
        T.eq(255, (lines[2] >>> 24) & 0xFF, "scanlines conserva el alfa");

        int[] vig = fill(16, 16, 0xFFFFFFFF);
        RetroFx.vignette(vig, 16, 16, 80);
        int center = vig[8 * 16 + 8] & 0xFF;
        int corner = vig[0] & 0xFF;
        T.ok(center > corner, "viñeta oscurece las esquinas");
        T.eq(255, (vig[0] >>> 24) & 0xFF, "viñeta conserva el alfa");

        RetroSettings s = new RetroSettings();
        int[] off = fill(8, 8, 0xFF123456);
        RetroFx.apply(off, 8, 8, s);
        T.eq(0xFF123456, off[0], "sin activar, apply no cambia nada");

        s.enabled = true;
        s.pixelSize = 2;
        s.dither = true;
        s.colorBits = 3;
        int[] on = fill(8, 8, 0xFF808080);
        RetroFx.apply(on, 8, 8, s);
        T.ok(on[0] != on[1] || on[0] != 0xFF808080, "apply combina los efectos");
        T.eq(255, (on[0] >>> 24) & 0xFF, "apply conserva el alfa");

        int[] tiny = new int[1];
        T.noThrow(() -> RetroFx.pixelate(tiny, 1, 1, 4), "pixelación en imagen diminuta");
    }
}
