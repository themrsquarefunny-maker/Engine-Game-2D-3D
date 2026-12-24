package com.mini.engine;

/**
 * Ajustes de estética retro del proyecto (sin Android). Se guardan en
 * {@code game.json} como una cadena compacta y se comparten entre el editor y
 * el juego.
 *
 * <p>Los efectos son opcionales: con {@link #enabled} en falso nada cambia y
 * los proyectos antiguos siguen funcionando igual.</p>
 */
public final class RetroSettings {
    /** Activa o desactiva todos los efectos. */
    public boolean enabled = false;
    /** Tamaño de píxel para la capa 2D (1 = desactivado, 2..8). */
    public int pixelSize = 2;
    /** Reduce la resolución interna del 3D antes de ampliarlo. */
    public boolean lowRes3D = true;
    /** Altura interna del 3D en píxeles (120..1080). */
    public int height3D = 220;
    /** Bits por canal para el dithering (3..8). */
    public int colorBits = 6;
    public boolean dither = false;
    public int ditherStrength = 70;
    public boolean bayer8 = false;
    public boolean scanlines = false;
    public int scanStrength = 30;
    public boolean vignette = false;
    public int vignetteStrength = 25;
    /** Aplica pixelación y color grading también a los nodos 2D. */
    public boolean apply2D = false;
    public float brightness = 0f;
    public float contrast = 1f;
    public float saturation = 1f;
    public float temperature = 0f;

    // --- 3D (Beta) ---
    /** Estilo PS1: texturas afinadas y vértices encajados. */
    public boolean affine = false;
    public boolean snapVertices = false;
    public int snapPixels = 1;
    public boolean fog = false;
    public int fogColor = 0xFF101018;
    public int fogStart = 350;
    public int fogEnd = 1600;

    public RetroSettings() {
    }

    /** Copia todos los valores de otro objeto. */
    public void setFrom(RetroSettings o) {
        if (o == null) return;
        enabled = o.enabled;
        pixelSize = o.pixelSize;
        lowRes3D = o.lowRes3D;
        height3D = o.height3D;
        colorBits = o.colorBits;
        dither = o.dither;
        ditherStrength = o.ditherStrength;
        bayer8 = o.bayer8;
        scanlines = o.scanlines;
        scanStrength = o.scanStrength;
        vignette = o.vignette;
        vignetteStrength = o.vignetteStrength;
        apply2D = o.apply2D;
        brightness = o.brightness;
        contrast = o.contrast;
        saturation = o.saturation;
        temperature = o.temperature;
        affine = o.affine;
        snapVertices = o.snapVertices;
        snapPixels = o.snapPixels;
        fog = o.fog;
        fogColor = o.fogColor;
        fogStart = o.fogStart;
        fogEnd = o.fogEnd;
    }

    /** Lleva todos los valores a rangos seguros. */
    public void sanitize() {
        pixelSize = clamp(pixelSize, 1, 8);
        height3D = clamp(height3D, 120, 1080);
        colorBits = clamp(colorBits, 3, 8);
        ditherStrength = clamp(ditherStrength, 0, 100);
        scanStrength = clamp(scanStrength, 0, 100);
        vignetteStrength = clamp(vignetteStrength, 0, 100);
        snapPixels = clamp(snapPixels, 1, 8);
        brightness = clampF(brightness, -0.5f, 0.5f);
        contrast = clampF(contrast, 0.2f, 2f);
        saturation = clampF(saturation, 0f, 2f);
        temperature = clampF(temperature, -1f, 1f);
        fogStart = clamp(fogStart, 0, 10000);
        fogEnd = clamp(fogEnd, fogStart + 10, 20000);
        fogColor = fogColor | 0xFF000000;
    }

    private static int clamp(int v, int min, int max) {
        return v < min ? min : (v > max ? max : v);
    }

    private static float clampF(float v, float min, float max) {
        return v < min ? min : (v > max ? max : v);
    }

    /** Preajuste PS1: baja resolución, dither, niebla, afinado y encaje. */
    public void ps1Preset() {
        enabled = true;
        lowRes3D = true;
        height3D = 240;
        colorBits = 5;
        dither = true;
        ditherStrength = 80;
        bayer8 = false;
        vignette = true;
        vignetteStrength = 18;
        scanlines = false;
        contrast = 1.05f;
        saturation = 0.92f;
        temperature = 0.05f;
        affine = true;
        snapVertices = true;
        snapPixels = 1;
        fog = true;
        fogColor = 0xFF0C0E14;
        fogStart = 320;
        fogEnd = 1500;
        sanitize();
    }

    /** Preajuste PS2: más resolución, sin afinado y con niebla suave. */
    public void ps2Preset() {
        enabled = true;
        lowRes3D = true;
        height3D = 360;
        colorBits = 7;
        dither = true;
        ditherStrength = 35;
        bayer8 = true;
        vignette = false;
        scanlines = false;
        contrast = 1.08f;
        saturation = 1.05f;
        temperature = 0f;
        affine = false;
        snapVertices = false;
        fog = true;
        fogColor = 0xFF141822;
        fogStart = 600;
        fogEnd = 2400;
        sanitize();
    }

    /** Cadena compacta para guardar en el proyecto. */
    public String encode() {
        sanitize();
        StringBuilder b = new StringBuilder();
        b.append("en=").append(enabled ? 1 : 0);
        b.append(";px=").append(pixelSize);
        b.append(";lr=").append(lowRes3D ? 1 : 0);
        b.append(";h3=").append(height3D);
        b.append(";bits=").append(colorBits);
        b.append(";di=").append(dither ? 1 : 0);
        b.append(";ds=").append(ditherStrength);
        b.append(";b8=").append(bayer8 ? 1 : 0);
        b.append(";sc=").append(scanlines ? 1 : 0);
        b.append(";ss=").append(scanStrength);
        b.append(";vi=").append(vignette ? 1 : 0);
        b.append(";vs=").append(vignetteStrength);
        b.append(";a2=").append(apply2D ? 1 : 0);
        b.append(";br=").append(brightness);
        b.append(";co=").append(contrast);
        b.append(";sa=").append(saturation);
        b.append(";te=").append(temperature);
        b.append(";af=").append(affine ? 1 : 0);
        b.append(";sn=").append(snapVertices ? 1 : 0);
        b.append(";sg=").append(snapPixels);
        b.append(";fo=").append(fog ? 1 : 0);
        b.append(";fc=").append(fogColor);
        b.append(";fs=").append(fogStart);
        b.append(";fe=").append(fogEnd);
        return b.toString();
    }

    /** Lee una cadena guardada; los valores ausentes o inválidos usan el valor por defecto. */
    public static RetroSettings decode(String raw) {
        RetroSettings s = new RetroSettings();
        if (raw == null || raw.isEmpty()) return s;
        String[] parts = raw.split(";");
        for (int i = 0; i < parts.length; i++) {
            String part = parts[i];
            int eq = part.indexOf('=');
            if (eq <= 0) continue;
            String key = part.substring(0, eq).trim();
            String value = part.substring(eq + 1).trim();
            try {
                if (key.equals("en")) s.enabled = value.equals("1");
                else if (key.equals("px")) s.pixelSize = Integer.parseInt(value);
                else if (key.equals("lr")) s.lowRes3D = value.equals("1");
                else if (key.equals("h3")) s.height3D = Integer.parseInt(value);
                else if (key.equals("bits")) s.colorBits = Integer.parseInt(value);
                else if (key.equals("di")) s.dither = value.equals("1");
                else if (key.equals("ds")) s.ditherStrength = Integer.parseInt(value);
                else if (key.equals("b8")) s.bayer8 = value.equals("1");
                else if (key.equals("sc")) s.scanlines = value.equals("1");
                else if (key.equals("ss")) s.scanStrength = Integer.parseInt(value);
                else if (key.equals("vi")) s.vignette = value.equals("1");
                else if (key.equals("vs")) s.vignetteStrength = Integer.parseInt(value);
                else if (key.equals("a2")) s.apply2D = value.equals("1");
                else if (key.equals("br")) s.brightness = Float.parseFloat(value);
                else if (key.equals("co")) s.contrast = Float.parseFloat(value);
                else if (key.equals("sa")) s.saturation = Float.parseFloat(value);
                else if (key.equals("te")) s.temperature = Float.parseFloat(value);
                else if (key.equals("af")) s.affine = value.equals("1");
                else if (key.equals("sn")) s.snapVertices = value.equals("1");
                else if (key.equals("sg")) s.snapPixels = Integer.parseInt(value);
                else if (key.equals("fo")) s.fog = value.equals("1");
                else if (key.equals("fc")) s.fogColor = Integer.parseInt(value);
                else if (key.equals("fs")) s.fogStart = Integer.parseInt(value);
                else if (key.equals("fe")) s.fogEnd = Integer.parseInt(value);
            } catch (NumberFormatException e) {
                // valor inválido: se conserva el predeterminado
            }
        }
        s.sanitize();
        return s;
    }
}
