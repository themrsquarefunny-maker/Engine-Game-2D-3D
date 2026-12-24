package com.mini.engine;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Caché de modelos 3D con presupuesto de memoria y expulsión LRU (sin Android).
 *
 * <p>El nodo 3D pide su modelo por nombre; la caché lo lee y lo analiza una sola
 * vez. Si se supera el presupuesto se descartan los modelos usados hace más
 * tiempo, de modo que un mundo con chunks grandes no agota la memoria. Las
 * texturas incrustadas en GLB se guardan junto al modelo.</p>
 */
public final class ModelCache {
    /** Lectura de bytes de un recurso (archivo local en el proyecto). */
    public interface Source {
        byte[] read(String name) throws Exception;
    }

    /** Modelo ya analizado. */
    public static final class Model {
        public final Mesh3D mesh;
        public final byte[] textureBytes;
        public final String textureMime;
        public final float[] baseColor;
        public final long bytes;

        Model(Mesh3D mesh, byte[] textureBytes, String textureMime, float[] baseColor) {
            this.mesh = mesh;
            this.textureBytes = textureBytes;
            this.textureMime = textureMime == null ? "" : textureMime;
            this.baseColor = baseColor == null ? new float[]{1f, 1f, 1f, 1f} : baseColor;
            long b = 512L;
            b += (long) mesh.pos.length * 4L + (long) mesh.nrm.length * 4L
                    + (long) mesh.uv.length * 4L + (long) mesh.idx.length * 4L;
            if (textureBytes != null) b += textureBytes.length;
            this.bytes = b;
        }
    }

    /** Presupuesto inicial: 24 MiB, adecuado para Android con largeHeap. */
    public static final long DEFAULT_BUDGET = 24L * 1024L * 1024L;

    private final LinkedHashMap<String, Model> cache = new LinkedHashMap<String, Model>(16, 0.75f, true);
    private Source source;
    private long budget = DEFAULT_BUDGET;
    private long used;
    private int maxModels = 96;

    public int parseCount, hitCount, missCount, evictedCount, errorCount;

    public ModelCache() {
    }

    public ModelCache(Source source) {
        this.source = source;
    }

    public void setSource(Source source) {
        this.source = source;
        cache.clear();
        used = 0;
    }

    public void setBudget(long bytes) {
        budget = Math.max(1024L * 1024L, Math.min(256L * 1024L * 1024L, bytes));
        trim();
    }

    public long budget() {
        return budget;
    }

    /** Límite de modelos en memoria (además del presupuesto de bytes). */
    public void setMaxModels(int count) {
        maxModels = Math.max(1, Math.min(4096, count));
        trimCount();
    }

    public long usedBytes() {
        return used;
    }

    public int size() {
        return cache.size();
    }

    /**
     * Devuelve el modelo (analizándolo si hace falta) o {@code null} si el
     * nombre está vacío. Puede lanzar IllegalArgumentException si el archivo
     * no es válido; el motor lo trata como recurso ausente.
     */
    public Model get(String name) {
        if (name == null || name.isEmpty() || source == null) return null;
        Model cached = cache.get(name);
        if (cached != null) {
            hitCount++;
            return cached;
        }
        missCount++;
        byte[] data;
        try {
            data = source.read(name);
        } catch (Exception e) {
            errorCount++;
            throw new IllegalArgumentException("No pude leer «" + name + "»: " + e.getMessage());
        }
        if (data == null || data.length == 0) {
            errorCount++;
            throw new IllegalArgumentException("El archivo «" + name + "» está vacío");
        }
        Model model;
        try {
            if (OfflineImport.isModel(name) && name.toLowerCase(java.util.Locale.ROOT).endsWith(".glb")) {
                GlbParser.GlbModel g = new GlbParser().parse(data);
                model = new Model(g.mesh, g.texture, g.textureMime, g.baseColor);
            } else {
                Mesh3D mesh = new ObjParser().parse(data);
                model = new Model(mesh, null, "", null);
            }
        } catch (IllegalArgumentException e) {
            errorCount++;
            throw e;
        }
        parseCount++;
        cache.put(name, model);
        used += model.bytes;
        trim();
        return model;
    }

    /** Quita un modelo concreto (por ejemplo al descargar su chunk). */
    public boolean remove(String name) {
        Model m = cache.remove(name);
        if (m == null) return false;
        used -= m.bytes;
        return true;
    }

    public void clear() {
        cache.clear();
        used = 0;
    }

    private void trim() {
        trimBudget();
        trimCount();
    }

    private void trimBudget() {
        Iterator<Map.Entry<String, Model>> it = cache.entrySet().iterator();
        while (used > budget && it.hasNext()) {
            Map.Entry<String, Model> e = it.next();
            used -= e.getValue().bytes;
            it.remove();
            evictedCount++;
        }
    }

    private void trimCount() {
        Iterator<Map.Entry<String, Model>> it = cache.entrySet().iterator();
        while (cache.size() > maxModels && it.hasNext()) {
            Map.Entry<String, Model> e = it.next();
            used -= e.getValue().bytes;
            it.remove();
            evictedCount++;
        }
    }

    /** Nombres en orden de uso (el primero es el menos usado). */
    public ArrayList<String> keys() {
        return new ArrayList<String>(cache.keySet());
    }

    /** Libera modelos que ya no estén en la lista (chunks descargados). */
    public int retainOnly(java.util.Collection<String> keep) {
        int removed = 0;
        ArrayList<String> names = new ArrayList<String>(cache.keySet());
        for (int i = 0; i < names.size(); i++) {
            if (keep == null || !keep.contains(names.get(i))) {
                if (remove(names.get(i))) removed++;
            }
        }
        return removed;
    }
}
