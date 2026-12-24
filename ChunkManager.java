package com.mini.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Sistema de chunks para mundos grandes (sin Android).
 *
 * <p>Divide el mundo en celdas cuadradas y mantiene cargadas solo las que rodean
 * un centro (cámara o jugador). La carga está limitada por fotograma y por
 * presupuesto total; lo que queda fuera se descarga. El motor conecta este
 * administrador con sus nodos y recursos (modelos y texturas), de modo que un
 * mundo grande nunca tiene todo en memoria a la vez.</p>
 *
 * <p>No reserva objetos por fotograma salvo cuando cambia el centro o hay
 * cargas/descargas. La carga la realiza el llamador mediante {@link Loader}.</p>
 */
public final class ChunkManager {
    /** Carga y descarga recursos de un chunk. */
    public interface Loader {
        /** Debe devolver true si el chunk quedó listo. Puede lanzar excepciones. */
        boolean load(int cx, int cy) throws Exception;

        /** Libera los recursos del chunk. */
        void unload(int cx, int cy);
    }

    /** Avisos de carga y descarga. */
    public interface Listener {
        void onChunkLoaded(int cx, int cy);

        void onChunkUnloaded(int cx, int cy);
    }

    /** Configuración del mundo de chunks. */
    public static final class Config {
        /** Tamaño de cada chunk en unidades del mundo (px o unidades 3D). */
        public float chunkSize = 1024f;
        /** Radio (en chunks) que se intenta mantener cargado. */
        public int loadRadius = 1;
        /** Radio hasta el que NO se descarga (histéresis para evitar parpadeos). */
        public int keepRadius = 2;
        /** Máximo de chunks cargados a la vez. */
        public int maxChunks = 48;
        /** Máximo de cargas nuevas por fotograma. */
        public int loadsPerFrame = 2;
        /** Tiempo máximo de carga por fotograma (ms). */
        public float millisPerFrame = 4f;

        public Config() {
        }

        public Config(float chunkSize, int loadRadius, int keepRadius, int maxChunks) {
            this.chunkSize = chunkSize;
            this.loadRadius = loadRadius;
            this.keepRadius = keepRadius;
            this.maxChunks = maxChunks;
        }

        public void setFrom(Config o) {
            if (o == null) return;
            chunkSize = o.chunkSize;
            loadRadius = o.loadRadius;
            keepRadius = o.keepRadius;
            maxChunks = o.maxChunks;
            loadsPerFrame = o.loadsPerFrame;
            millisPerFrame = o.millisPerFrame;
        }

        public Config copy() {
            Config c = new Config();
            c.chunkSize = chunkSize;
            c.loadRadius = loadRadius;
            c.keepRadius = keepRadius;
            c.maxChunks = maxChunks;
            c.loadsPerFrame = loadsPerFrame;
            c.millisPerFrame = millisPerFrame;
            return c;
        }

        /** Corrige valores imposibles. */
        public void sanitize() {
            chunkSize = Math.max(32f, Math.min(65536f, chunkSize));
            loadRadius = Math.max(0, Math.min(16, loadRadius));
            keepRadius = Math.max(loadRadius, Math.min(24, keepRadius));
            maxChunks = Math.max(1, Math.min(4096, maxChunks));
            loadsPerFrame = Math.max(1, Math.min(64, loadsPerFrame));
            millisPerFrame = Math.max(0f, Math.min(100f, millisPerFrame));
        }
    }

    private static final class Entry {
        final int cx, cy;

        Entry(int cx, int cy) {
            this.cx = cx;
            this.cy = cy;
        }
    }

    private final Config config = new Config();
    private final HashMap<Long, Entry> loaded = new HashMap<Long, Entry>();
    private final ArrayList<int[]> desired = new ArrayList<int[]>();
    private Loader loader;
    public Listener listener;

    private int centerCx, centerCy;
    private float centerX = Float.NaN, centerY = Float.NaN;
    private boolean centerDirty = true;
    private boolean configDirty = true;

    public int loadCount, unloadCount, failedLoads;
    public int chunkCount;

    public ChunkManager() {
    }

    public ChunkManager(Config cfg) {
        configure(cfg);
    }

    public Config config() {
        return config;
    }

    /** Reemplaza la configuración (se corrige y se recalculan los chunks). */
    public void configure(Config cfg) {
        if (cfg != null) config.setFrom(cfg);
        config.sanitize();
        configDirty = true;
        centerDirty = true;
    }

    public Loader loader() {
        return loader;
    }

    public void setLoader(Loader loader) {
        this.loader = loader;
    }

    public int chunkX(float x) {
        return (int) Math.floor(x / config.chunkSize);
    }

    public int chunkY(float y) {
        return (int) Math.floor(y / config.chunkSize);
    }

    private static long key(int cx, int cy) {
        return (((long) cx) << 32) ^ (cy & 0xFFFFFFFFL);
    }

    public int centerChunkX() {
        return centerCx;
    }

    public int centerChunkY() {
        return centerCy;
    }

    public float centerX() {
        return centerX;
    }

    public float centerY() {
        return centerY;
    }

    /** Cambia el centro del mundo (normalmente la cámara o el jugador). */
    public void setCenter(float x, float y) {
        if (!Float.isNaN(centerX) && x == centerX && y == centerY) return;
        centerX = x;
        centerY = y;
        int cx = chunkX(x), cy = chunkY(y);
        if (cx != centerCx || cy != centerCy) {
            centerCx = cx;
            centerCy = cy;
            centerDirty = true;
        }
    }

    public boolean isLoaded(int cx, int cy) {
        return loaded.containsKey(key(cx, cy));
    }

    public boolean isLoadedAt(float x, float y) {
        return isLoaded(chunkX(x), chunkY(y));
    }

    /** Alias: el chunk de esa posición está disponible para dibujarse/actualizarse. */
    public boolean isActiveAt(float x, float y) {
        return isLoadedAt(x, y);
    }

    public int loadedCount() {
        return loaded.size();
    }

    /** Cantidad de chunks que se quieren cargar (para barras de progreso). */
    public int desiredCount() {
        rebuildDesiredIfNeeded();
        return desired.size();
    }

    public int pendingCount() {
        rebuildDesiredIfNeeded();
        int n = 0;
        for (int i = 0; i < desired.size(); i++) {
            int[] c = desired.get(i);
            if (!isLoaded(c[0], c[1])) n++;
        }
        return n;
    }

    /**
     * Procesa cargas y descargas. Debe llamarse una vez por fotograma.
     * Devuelve true si hubo cambios (útil para refrescar la escena).
     */
    public boolean update() {
        rebuildDesiredIfNeeded();
        boolean changed = false;
        long start = System.nanoTime();

        if (loader != null) {
            int budget = config.loadsPerFrame;
            for (int i = 0; i < desired.size() && budget > 0; i++) {
                int[] c = desired.get(i);
                if (isLoaded(c[0], c[1])) continue;
                if (loaded.size() >= config.maxChunks) break;
                if ((System.nanoTime() - start) / 1000000L >= config.millisPerFrame) break;
                try {
                    if (loader.load(c[0], c[1])) {
                        loaded.put(key(c[0], c[1]), new Entry(c[0], c[1]));
                        loadCount++;
                        if (listener != null) listener.onChunkLoaded(c[0], c[1]);
                        changed = true;
                    } else {
                        failedLoads++;
                    }
                } catch (Exception e) {
                    failedLoads++;
                }
                budget--;
            }
        }

        // Descargar lo que queda fuera del radio de conservación
        ArrayList<int[]> remove = null;
        for (Iterator<Map.Entry<Long, Entry>> it = loaded.entrySet().iterator(); it.hasNext(); ) {
            Entry e = it.next().getValue();
            int dx = e.cx - centerCx, dy = e.cy - centerCy;
            if (dx * dx + dy * dy > config.keepRadius * config.keepRadius) {
                it.remove();
                if (remove == null) remove = new ArrayList<int[]>();
                remove.add(new int[]{e.cx, e.cy});
            }
        }
        // Presupuesto: si aún sobran, quitar los más lejanos
        while (loaded.size() > config.maxChunks) {
            Entry worst = null;
            int worstD = -1;
            for (Entry e : loaded.values()) {
                int dx = e.cx - centerCx, dy = e.cy - centerCy;
                int d = dx * dx + dy * dy;
                if (d > worstD) {
                    worstD = d;
                    worst = e;
                }
            }
            if (worst == null) break;
            loaded.remove(key(worst.cx, worst.cy));
            if (remove == null) remove = new ArrayList<int[]>();
            remove.add(new int[]{worst.cx, worst.cy});
        }
        if (remove != null) {
            for (int i = 0; i < remove.size(); i++) {
                int[] c = remove.get(i);
                try {
                    if (loader != null) loader.unload(c[0], c[1]);
                } catch (Exception ignored) {
                }
                unloadCount++;
                if (listener != null) listener.onChunkUnloaded(c[0], c[1]);
                changed = true;
            }
        }
        chunkCount = loaded.size();
        return changed;
    }

    private void rebuildDesiredIfNeeded() {
        if (!centerDirty && !configDirty) return;
        centerDirty = false;
        configDirty = false;
        desired.clear();
        int r = config.loadRadius;
        for (int dy = -r; dy <= r; dy++) {
            for (int dx = -r; dx <= r; dx++) {
                if (dx * dx + dy * dy > r * r) continue;
                desired.add(new int[]{centerCx + dx, centerCy + dy});
            }
        }
        // Ordenar por distancia (más cerca primero) con un ordenamiento simple:
        // la lista es pequeña (a lo sumo 17x17).
        for (int i = 1; i < desired.size(); i++) {
            int[] cur = desired.get(i);
            int d = cur[0] * cur[0] + cur[1] * cur[1];
            int j = i - 1;
            while (j >= 0) {
                int[] prev = desired.get(j);
                if ((prev[0] * prev[0] + prev[1] * prev[1]) <= d) break;
                desired.set(j + 1, prev);
                j--;
            }
            desired.set(j + 1, cur);
        }
        // Ajustar al presupuesto: los más lejanos no se cargan
        while (desired.size() > config.maxChunks) desired.remove(desired.size() - 1);
    }

    /** Descarga todo (al cambiar de escena o cerrar el juego). */
    public void clear() {
        ArrayList<int[]> all = new ArrayList<int[]>();
        for (Entry e : loaded.values()) all.add(new int[]{e.cx, e.cy});
        loaded.clear();
        for (int i = 0; i < all.size(); i++) {
            int[] c = all.get(i);
            try {
                if (loader != null) loader.unload(c[0], c[1]);
            } catch (Exception ignored) {
            }
            if (listener != null) listener.onChunkUnloaded(c[0], c[1]);
        }
        chunkCount = 0;
        centerDirty = true;
    }

    /** Lista de chunks cargados (copia), útil para depuración. */
    public List<int[]> loadedChunks() {
        ArrayList<int[]> out = new ArrayList<int[]>();
        for (Entry e : loaded.values()) out.add(new int[]{e.cx, e.cy});
        return out;
    }

    /** Fuerza la carga inmediata hasta completar el radio (para pruebas o precarga). */
    public boolean loadAllNow() {
        if (loader == null) return false;
        rebuildDesiredIfNeeded();
        boolean any = false;
        for (int i = 0; i < desired.size(); i++) {
            int[] c = desired.get(i);
            if (isLoaded(c[0], c[1]) || loaded.size() >= config.maxChunks) continue;
            try {
                if (loader.load(c[0], c[1])) {
                    loaded.put(key(c[0], c[1]), new Entry(c[0], c[1]));
                    loadCount++;
                    if (listener != null) listener.onChunkLoaded(c[0], c[1]);
                    any = true;
                } else {
                    failedLoads++;
                }
            } catch (Exception e) {
                failedLoads++;
            }
        }
        chunkCount = loaded.size();
        return any;
    }
}
