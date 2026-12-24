package tests;

import com.mini.engine.ChunkManager;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;

/** Pruebas del sistema de chunks: carga, presupuesto y descarga. */
public final class ChunkManagerTest {
    private ChunkManagerTest() {
    }

    private static String k(int cx, int cy) {
        return cx + "," + cy;
    }

    public static void run() {
        T.group("ChunkManager");
        final HashSet<String> disk = new HashSet<String>();
        final HashMap<String, Integer> unloaded = new HashMap<String, Integer>();
        ChunkManager.Loader loader = new ChunkManager.Loader() {
            public boolean load(int cx, int cy) {
                disk.add(k(cx, cy));
                return true;
            }

            public void unload(int cx, int cy) {
                disk.remove(k(cx, cy));
                Integer n = unloaded.get(k(cx, cy));
                unloaded.put(k(cx, cy), n == null ? 1 : n + 1);
            }
        };

        ChunkManager cm = new ChunkManager(new ChunkManager.Config(100f, 1, 2, 16));
        T.eq(100f, cm.config().chunkSize, 1e-4f, "tamaño de chunk configurado");
        T.eq(0, cm.chunkX(0f), "chunk X en el origen");
        T.eq(1, cm.chunkX(100f), "chunk X en el borde");
        T.eq(-1, cm.chunkX(-1f), "chunk X negativo");
        T.eq(-2, cm.chunkY(-101f), "chunk Y negativo");
        T.eq(0, cm.loadedCount(), "empieza vacío");
        cm.setLoader(loader);
        cm.setCenter(50f, 50f);
        T.eq(5, cm.desiredCount(), "radio 1 = 5 chunks en círculo");

        cm.update();
        T.eq(2, cm.loadedCount(), "carga como máximo 2 por fotograma");
        cm.update();
        cm.update();
        T.eq(5, cm.loadedCount(), "termina de cargar el radio");
        T.ok(cm.isActiveAt(50f, 50f), "el centro está activo");
        T.ok(!cm.isLoadedAt(500f, 500f), "lo lejano no está activo");
        T.ok(disk.contains("0,0"), "el loader recibió el chunk central");

        final int[] loadedEvents = new int[1];
        final int[] unloadedEvents = new int[1];
        cm.listener = new ChunkManager.Listener() {
            public void onChunkLoaded(int cx, int cy) {
                loadedEvents[0]++;
            }

            public void onChunkUnloaded(int cx, int cy) {
                unloadedEvents[0]++;
            }
        };

        // Moverse lejos descarga lo anterior y carga lo nuevo sin pasarse del presupuesto
        cm.setCenter(550f, 50f);
        cm.update();
        T.ok(unloadedEvents[0] >= 5, "descarga los chunks que quedan muy lejos");
        T.ok(cm.loadedCount() <= 2, "no carga más de lo permitido en un fotograma");
        T.ok(!cm.isLoaded(0, 0), "el chunk inicial se descargó");
        T.ok(disk.contains("5,0"), "el nuevo centro se cargó");
        cm.loadAllNow();
        T.eq(5, cm.loadedCount(), "precarga completa el nuevo radio");
        T.ok(loadedEvents[0] >= 5, "avisos de carga emitidos");

        // Histéresis: moverse un chunk no descarga los anteriores
        int beforeUnload = unloadedEvents[0];
        cm.setCenter(650f, 50f);
        cm.update();
        T.eq(beforeUnload, unloadedEvents[0], "keepRadius evita descargas al moverse poco");
        T.ok(cm.loadedCount() >= 5, "conserva los chunks cercanos");

        // Presupuesto estricto
        ChunkManager tiny = new ChunkManager(new ChunkManager.Config(100f, 3, 4, 4));
        tiny.setLoader(loader);
        tiny.setCenter(0f, 0f);
        tiny.loadAllNow();
        T.ok(tiny.loadedCount() <= 4, "respeta maxChunks");
        T.ok(tiny.desiredCount() <= 4, "recorta la lista deseada al presupuesto");

        // Errores del loader no rompen el bucle
        ChunkManager failing = new ChunkManager(new ChunkManager.Config(100f, 1, 2, 8));
        failing.setLoader(new ChunkManager.Loader() {
            public boolean load(int cx, int cy) throws Exception {
                throw new Exception("fallo simulado");
            }

            public void unload(int cx, int cy) {
            }
        });
        failing.setCenter(0f, 0f);
        T.noThrow(failing::update, "un error de carga no detiene el juego");
        T.eq(0, failing.loadedCount(), "no marca como cargado un chunk fallido");
        T.ok(failing.failedLoads > 0, "cuenta los fallos");

        // clear descarga todo
        tiny.clear();
        failing.clear();
        int beforeClear = unloadedEvents[0];
        cm.clear();
        T.eq(0, cm.loadedCount(), "clear deja todo descargado");
        T.ok(unloadedEvents[0] > beforeClear, "clear avisa las descargas");
        T.ok(disk.isEmpty(), "el loader liberó los recursos");

        // Configuración inválida se corrige
        ChunkManager.Config bad = new ChunkManager.Config(1f, -5, -2, 0);
        bad.sanitize();
        T.eq(32f, bad.chunkSize, 1e-4f, "corrige tamaño mínimo");
        T.eq(0, bad.loadRadius, "corrige radio negativo");
        T.ok(bad.keepRadius >= bad.loadRadius, "keepRadius no es menor que loadRadius");
        T.eq(1, bad.maxChunks, "corrige presupuesto mínimo");

        // Claves de chunks negativos
        Map<String, Integer> m = new HashMap<String, Integer>();
        m.put(k(-3, -7), 1);
        T.ok(m.containsKey("-3,-7"), "índices negativos representables");
    }
}
