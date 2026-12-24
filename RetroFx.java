package com.mini.engine;

/**
 * Efectos retro sobre píxeles ARGB (sin Android): pixelación, dithering
 * ordenado, reducción de color, color grading, líneas de barrido y viñeta.
 *
 * <p>Se aplican a un búfer pequeño antes de ampliarlo a la pantalla, que es la
 * forma más económica en Android. Todas las operaciones conservan el canal alfa
 * y respetan los píxeles totalmente transparentes.</p>
 */
public final class RetroFx {
    private RetroFx() {
    }

    private static final int[][] BAYER4 = {
            {0, 8, 2, 10},
            {12, 4, 14, 6},
            {3, 11, 1, 9},
            {15, 7, 13, 5}};

    private static int bayer8(int x, int y) {
        // Matriz de Bayer 8x8 generada a partir de la de 4x4
        int q = BAYER4[y & 3][x & 3] * 4 + BAYER4[(y >> 1) & 3][(x >> 1) & 3];
        return q & 63;
    }

    private static int threshold(int x, int y, boolean big) {
        return big ? bayer8(x, y) : BAYER4[y & 3][x & 3] * 4;
    }

    /** Cantidad de niveles por canal para una profundidad dada (3..8 bits). */
    public static int levels(int bits) {
        int b = Math.max(1, Math.min(8, bits));
        return (1 << b) - 1;
    }

    /** Reduce la resolución por bloques (muestreo del centro) conservando el tamaño. */
    public static void pixelate(int[] px, int w, int h, int block) {
        if (px == null || block <= 1) return;
        int step = Math.max(2, block);
        for (int y = 0; y < h; y += step) {
            int cy = Math.min(h - 1, y + step / 2);
            for (int x = 0; x < w; x += step) {
                int cx = Math.min(w - 1, x + step / 2);
                int color = px[cy * w + cx];
                int maxY = Math.min(h, y + step);
                int maxX = Math.min(w, x + step);
                for (int yy = y; yy < maxY; yy++) {
                    int row = yy * w;
                    for (int xx = x; xx < maxX; xx++) px[row + xx] = color;
                }
            }
        }
    }

    /**
     * Dithering ordenado + reducción de color.
     *
     * @param bits      bits por canal (3..8). 8 no cambia nada.
     * @param strength  0..100 de intensidad del patrón.
     * @param big       usa la matriz de Bayer 8x8 en lugar de 4x4.
     */
    public static void dither(int[] px, int w, int h, int bits, int strength, boolean big) {
        if (px == null || bits >= 8 || strength <= 0) return;
        int levels = levels(bits);
        float amount = Math.max(0f, Math.min(1f, strength / 100f)) * (255f / levels) * 0.5f;
        int base = big ? 63 : 15;
        for (int y = 0; y < h; y++) {
            int row = y * w;
            for (int x = 0; x < w; x++) {
                int c = px[row + x];
                if ((c >>> 24) == 0) continue;
                float t = (threshold(x, y, big) / (float) base - 0.5f) * 2f * amount;
                int r = quantize(((c >>> 16) & 0xFF) + t, levels);
                int g = quantize(((c >>> 8) & 0xFF) + t, levels);
                int b = quantize((c & 0xFF) + t, levels);
                px[row + x] = (c & 0xFF000000) | (r << 16) | (g << 8) | b;
            }
        }
    }

    private static int quantize(float value, int levels) {
        if (value <= 0f) return 0;
        if (value >= 255f) return 255;
        int q = Math.round(value * levels / 255f);
        int out = Math.round(q * 255f / levels);
        return out > 255 ? 255 : out;
    }

    /**
     * Color grading retro: brillo, contraste, saturación y temperatura.
     * Los valores neutros son brillo 0, contraste 1, saturación 1 y temperatura 0.
     */
    public static void grade(int[] px, int w, int h, float brightness, float contrast,
                             float saturation, float temperature) {
        if (px == null) return;
        brightness = Math.max(-0.5f, Math.min(0.5f, brightness));
        contrast = Math.max(0f, Math.min(3f, contrast));
        saturation = Math.max(0f, Math.min(3f, saturation));
        temperature = Math.max(-1f, Math.min(1f, temperature));
        if (brightness == 0f && contrast == 1f && saturation == 1f && temperature == 0f) return;
        float warm = 1f + temperature * 0.18f;
        float cool = 1f - temperature * 0.18f;
        for (int i = 0; i < w * h; i++) {
            int c = px[i];
            if ((c >>> 24) == 0) continue;
            float r = ((c >>> 16) & 0xFF) / 255f;
            float g = ((c >>> 8) & 0xFF) / 255f;
            float b = (c & 0xFF) / 255f;
            r = (r - 0.5f) * contrast + 0.5f + brightness;
            g = (g - 0.5f) * contrast + 0.5f + brightness;
            b = (b - 0.5f) * contrast + 0.5f + brightness;
            float lum = 0.299f * r + 0.587f * g + 0.114f * b;
            r = lum + (r - lum) * saturation;
            g = lum + (g - lum) * saturation;
            b = lum + (b - lum) * saturation;
            r *= warm;
            b *= cool;
            int rr = clamp255(r), gg = clamp255(g), bb = clamp255(b);
            px[i] = (c & 0xFF000000) | (rr << 16) | (gg << 8) | bb;
        }
    }

    private static int clamp255(float v) {
        if (v <= 0f) return 0;
        if (v >= 1f) return 255;
        return (int) (v * 255f + 0.5f);
    }

    /** Oscurece una de cada dos líneas (efecto de pantalla CRT). */
    public static void scanlines(int[] px, int w, int h, int strength) {
        if (px == null || strength <= 0) return;
        float k = 1f - Math.max(0f, Math.min(1f, strength / 100f)) * 0.5f;
        for (int y = 1; y < h; y += 2) {
            int row = y * w;
            for (int x = 0; x < w; x++) {
                int c = px[row + x];
                if ((c >>> 24) == 0) continue;
                int r = (int) (((c >>> 16) & 0xFF) * k);
                int g = (int) (((c >>> 8) & 0xFF) * k);
                int b = (int) ((c & 0xFF) * k);
                px[row + x] = (c & 0xFF000000) | (r << 16) | (g << 8) | b;
            }
        }
    }

    /** Viñeta: oscurece las esquinas con un degradado radial. */
    public static void vignette(int[] px, int w, int h, int strength) {
        if (px == null || strength <= 0) return;
        float s = Math.max(0f, Math.min(1f, strength / 100f));
        float cx = w / 2f, cy = h / 2f;
        float maxD = (float) Math.sqrt(cx * cx + cy * cy);
        for (int y = 0; y < h; y++) {
            int row = y * w;
            for (int x = 0; x < w; x++) {
                int c = px[row + x];
                if ((c >>> 24) == 0) continue;
                float dx = x - cx, dy = y - cy;
                float d = (float) Math.sqrt(dx * dx + dy * dy) / maxD;
                float k = 1f - s * d * d;
                int r = (int) (((c >>> 16) & 0xFF) * k);
                int g = (int) (((c >>> 8) & 0xFF) * k);
                int b = (int) ((c & 0xFF) * k);
                px[row + x] = (c & 0xFF000000) | (r << 16) | (g << 8) | b;
            }
        }
    }

    /**
     * Efectos sin cambiar de resolución: dithering, color grading, scanlines y
     * viñeta. Es lo que se aplica a la capa 3D, que ya se dibuja a baja
     * resolución y luego se amplía con vecino más cercano.
     */
    public static void apply3D(int[] px, int w, int h, RetroSettings s) {
        if (px == null || s == null || !s.enabled) return;
        if (s.dither) dither(px, w, h, s.colorBits, s.ditherStrength, s.bayer8);
        grade(px, w, h, s.brightness, s.contrast, s.saturation, s.temperature);
        if (s.scanlines) scanlines(px, w, h, s.scanStrength);
        if (s.vignette) vignette(px, w, h, s.vignetteStrength);
    }

    /** Igual que {@link #apply3D} pero para la capa 2D (ya reducida antes). */
    public static void apply2D(int[] px, int w, int h, RetroSettings s) {
        apply3D(px, w, h, s);
    }

    /**
     * Aplica el conjunto completo de efectos configurados.
     * El orden importa: primero se reduce la resolución, luego el color y al
     * final los efectos de pantalla.
     */
    public static void apply(int[] px, int w, int h, RetroSettings s) {
        if (px == null || s == null || !s.enabled) return;
        if (s.pixelSize > 1) pixelate(px, w, h, s.pixelSize);
        apply3D(px, w, h, s);
    }
}
