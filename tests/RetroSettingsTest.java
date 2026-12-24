package tests;

import com.mini.engine.RetroSettings;

/** Pruebas de ajustes retro: valores por defecto, guardado y preajustes. */
public final class RetroSettingsTest {
    private RetroSettingsTest() {
    }

    public static void run() {
        T.group("RetroSettings");
        RetroSettings s = new RetroSettings();
        T.ok(!s.enabled, "desactivado por defecto");
        T.eq(1f, s.contrast, 1e-5f, "contraste neutro por defecto");
        T.ok(RetroSettings.decode(null) != null, "decode(null) seguro");
        T.ok(!RetroSettings.decode("").enabled, "cadena vacía = desactivado");

        s.enabled = true;
        s.pixelSize = 3;
        s.lowRes3D = true;
        s.height3D = 200;
        s.colorBits = 5;
        s.dither = true;
        s.ditherStrength = 60;
        s.bayer8 = true;
        s.scanlines = true;
        s.scanStrength = 20;
        s.vignette = true;
        s.vignetteStrength = 30;
        s.apply2D = true;
        s.brightness = 0.1f;
        s.contrast = 1.2f;
        s.saturation = 0.8f;
        s.temperature = -0.2f;
        s.affine = true;
        s.snapVertices = true;
        s.snapPixels = 2;
        s.fog = true;
        s.fogColor = 0xFF203040;
        s.fogStart = 100;
        s.fogEnd = 900;
        String code = s.encode();
        RetroSettings d = RetroSettings.decode(code);
        T.ok(d.enabled, "ida y vuelta: activado");
        T.eq(3, d.pixelSize, "ida y vuelta: pixelSize");
        T.eq(200, d.height3D, "ida y vuelta: height3D");
        T.eq(5, d.colorBits, "ida y vuelta: bits");
        T.eq(60, d.ditherStrength, "ida y vuelta: ditherStrength");
        T.ok(d.bayer8, "ida y vuelta: Bayer 8x8");
        T.ok(d.apply2D, "ida y vuelta: efectos 2D");
        T.eq(0.1f, d.brightness, 1e-5f, "ida y vuelta: brillo");
        T.eq(1.2f, d.contrast, 1e-5f, "ida y vuelta: contraste");
        T.eq(0.8f, d.saturation, 1e-5f, "ida y vuelta: saturación");
        T.eq(-0.2f, d.temperature, 1e-5f, "ida y vuelta: temperatura");
        T.ok(d.affine, "ida y vuelta: affine");
        T.eq(2, d.snapPixels, "ida y vuelta: rejilla");
        T.eq(0xFF203040, d.fogColor, "ida y vuelta: color de niebla");
        T.eq(100, d.fogStart, "ida y vuelta: inicio de niebla");
        T.eq(900, d.fogEnd, "ida y vuelta: fin de niebla");

        RetroSettings bad = RetroSettings.decode("en=1;px=999;bits=-4;br=99;co=-3;fe=5;fs=800;desconocido=x");
        T.eq(8, bad.pixelSize, "limita pixelSize");
        T.eq(3, bad.colorBits, "limita bits");
        T.eq(0.5f, bad.brightness, 1e-5f, "limita brillo");
        T.eq(0.2f, bad.contrast, 1e-5f, "limita contraste");
        T.eq(810, bad.fogEnd, "corrige fin de niebla menor que el inicio");

        RetroSettings p = new RetroSettings();
        p.ps1Preset();
        T.ok(p.enabled, "PS1 activa los efectos");
        T.ok(p.affine, "PS1 usa texturas afinadas");
        T.ok(p.snapVertices, "PS1 encaja vértices");
        T.eq(5, p.colorBits, "PS1 reduce a 5 bits por canal");
        T.eq(240, p.height3D, "PS1 usa 240p internos");
        T.ok(p.fog, "PS1 activa niebla");

        p.ps2Preset();
        T.ok(!p.affine, "PS2 no usa texturas afinadas");
        T.eq(360, p.height3D, "PS2 usa más resolución interna");
        T.eq(7, p.colorBits, "PS2 usa 7 bits");

        RetroSettings copy = new RetroSettings();
        copy.setFrom(p);
        T.eq(p.encode(), copy.encode(), "copiar ajustes conserva todo");
        T.noThrow(copy::sanitize, "sanitize es seguro");
    }
}
