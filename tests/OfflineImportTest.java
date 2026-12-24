package tests;

import com.mini.engine.OfflineImport;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;

/** Pruebas de las reglas de importación offline (ZIP y recursos locales). */
public final class OfflineImportTest {
    private OfflineImportTest() {
    }

    public static void run() {
        T.group("OfflineImport");
        T.eq("mi_imagen.png", OfflineImport.sanitizeName("mi imagen.png"), "sanea espacios");
        T.eq("foto.png", OfflineImport.sanitizeName("../foto.png"), "quita carpetas del nombre");
        T.eq("recurso", OfflineImport.sanitizeName("///"), "nombre vacío se reemplaza");
        T.eq(".png", OfflineImport.extension("FOTO.PNG"), "extensión en minúsculas");
        T.eq(".glb", OfflineImport.extension("modelo.glb"), "extensión glb");
        T.ok(OfflineImport.isModel("cubo.OBJ"), "reconoce OBJ en mayúsculas");
        T.ok(OfflineImport.isModel("robot.glb"), "reconoce GLB");
        T.ok(!OfflineImport.isModel("robot.gltf"), "no acepta glTF suelto (Beta sin .gltf externo)");
        T.ok(OfflineImport.isTexture("piel.png"), "textura PNG");
        T.ok(OfflineImport.isAudio("golpe.ogg"), "audio OGG");
        T.ok(OfflineImport.isFont("letra.TTF"), "fuente TTF");

        T.eq("game.json", OfflineImport.normalizeEntry("./game.json"), "quita ./ inicial");
        T.eq("assets/a.png", OfflineImport.normalizeEntry("assets\\a.png"), "normaliza \\ a /");
        T.eq(null, OfflineImport.normalizeEntry("../secreto"), "rechaza ..");
        T.eq(null, OfflineImport.normalizeEntry("assets/../../x"), "rechaza .. intermedio");
        T.eq(null, OfflineImport.normalizeEntry("/etc/passwd"), "rechaza ruta absoluta");
        T.eq(null, OfflineImport.normalizeEntry("META-INF/x"), "rechaza metadatos del ZIP");
        T.eq(null, OfflineImport.normalizeEntry("assets/"), "rechaza carpeta sola");
        T.eq(null, OfflineImport.normalizeEntry("__MACOSX/._x"), "rechaza basura de macOS");

        T.eq("juego/", OfflineImport.commonRoot(Arrays.asList("juego/game.json", "juego/assets/a.png")),
                "detecta carpeta raíz común");
        T.eq("", OfflineImport.commonRoot(Arrays.asList("game.json", "juego/a.png")),
                "sin raíz común cuando game.json está arriba");
        T.eq("assets/a.png", OfflineImport.stripRoot("juego/assets/a.png", "juego/"), "quita la raíz");

        T.ok(OfflineImport.isProjectEntry("game.json"), "game.json permitido");
        T.ok(OfflineImport.isProjectEntry("assets/modelo.glb"), "modelo dentro de assets permitido");
        T.ok(!OfflineImport.isProjectEntry("assets/sub/modelo.glb"), "no permite subcarpetas en assets");
        T.ok(!OfflineImport.isProjectEntry("assets/malo$.png"), "no permite nombres raros");
        T.ok(!OfflineImport.isProjectEntry("../game.json"), "no permite escapar del proyecto");
        T.ok(!OfflineImport.isProjectEntry("otro/game.json"), "no permite rutas extrañas");

        HashSet<String> used = new HashSet<String>();
        T.eq("a.png", OfflineImport.uniqueName(used, "a.png"), "nombre libre");
        used.add("a.png");
        T.eq("1_a.png", OfflineImport.uniqueName(used, "a.png"), "agrega prefijo numérico");
        used.add("1_a.png");
        T.eq("2_a.png", OfflineImport.uniqueName(used, "a.png"), "siguiente prefijo libre");

        T.eq("modelo 3D", OfflineImport.kindLabel("x.glb"), "etiqueta de modelo");
        T.ok(OfflineImport.isSafeFileName("n-1_v2.glb"), "nombre plano válido");
        T.ok(!OfflineImport.isSafeFileName("x y.glb"), "espacios rechazados en nombre plano");
        T.eq(OfflineImport.MAX_FILE, 64L * 1024 * 1024, "límite por archivo de 64 MiB");
        T.eq(OfflineImport.MAX_TOTAL, 256L * 1024 * 1024, "límite total de 256 MiB");
        T.ok(OfflineImport.names(new ArrayList<String>()).isEmpty(), "lista vacía segura");
    }
}
