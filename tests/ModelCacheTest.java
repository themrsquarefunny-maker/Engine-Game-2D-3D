package tests;

import com.mini.engine.ModelCache;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;

/** Pruebas de la caché de modelos 3D (LRU y presupuesto). */
public final class ModelCacheTest {
    private ModelCacheTest() {
    }

    private static final String OBJ_A = "v 0 0 0\nv 1 0 0\nv 0 1 0\nf 1 2 3\n";
    private static final String OBJ_B = "v 0 0 0\nv 2 0 0\nv 0 2 0\nf 1 2 3\n";

    private static byte[] triangleGlb() {
        ByteBuffer bin = ByteBuffer.allocate(36).order(ByteOrder.LITTLE_ENDIAN);
        bin.putFloat(0).putFloat(0).putFloat(0);
        bin.putFloat(1).putFloat(0).putFloat(0);
        bin.putFloat(0).putFloat(1).putFloat(0);
        byte[] data = bin.array();
        String json = "{\"asset\":{\"version\":\"2.0\"},\"scenes\":[{\"nodes\":[0]}],\"scene\":0,"
                + "\"nodes\":[{\"mesh\":0}],"
                + "\"meshes\":[{\"primitives\":[{\"attributes\":{\"POSITION\":0}}]}],"
                + "\"buffers\":[{\"byteLength\":36}],"
                + "\"bufferViews\":[{\"buffer\":0,\"byteOffset\":0,\"byteLength\":36}],"
                + "\"accessors\":[{\"bufferView\":0,\"componentType\":5126,\"count\":3,\"type\":\"VEC3\"}]}";
        byte[] j = json.getBytes(java.nio.charset.Charset.forName("UTF-8"));
        int jPad = (4 - (j.length % 4)) % 4;
        int total = 12 + 8 + j.length + jPad + 8 + data.length;
        ByteBuffer out = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN);
        out.putInt(0x46546C67).putInt(2).putInt(total);
        out.putInt(j.length + jPad).putInt(0x4E4F534A).put(j);
        for (int i = 0; i < jPad; i++) out.put((byte) ' ');
        out.putInt(data.length).putInt(0x004E4942).put(data);
        return out.array();
    }

    public static void run() {
        T.group("ModelCache");
        final HashMap<String, byte[]> files = new HashMap<String, byte[]>();
        files.put("a.obj", OBJ_A.getBytes());
        files.put("b.obj", OBJ_B.getBytes());
        files.put("roto.glb", new byte[]{1, 2, 3, 4});
        files.put("tri.glb", triangleGlb());
        ModelCache.Source source = new ModelCache.Source() {
            public byte[] read(String name) throws Exception {
                byte[] data = files.get(name);
                if (data == null) throw new java.io.FileNotFoundException(name);
                return data;
            }
        };
        ModelCache cache = new ModelCache(source);
        ModelCache.Model a = cache.get("a.obj");
        T.ok(a != null, "carga un OBJ");
        T.eq(1, a.mesh.triangleCount(), "modelo OBJ válido");
        T.eq(1, cache.size(), "queda en la caché");
        cache.get("a.obj");
        T.eq(1, cache.hitCount, "cuenta aciertos");
        T.eq(1, cache.parseCount, "analiza una sola vez");
        T.ok(cache.usedBytes() > 0, "mide bytes usados");

        ModelCache.Model glb = cache.get("tri.glb");
        T.ok(glb != null && glb.mesh.triangleCount() == 1, "carga un GLB por la caché");
        T.eq(2, cache.size(), "guarda ambos formatos");

        T.eq(null, cache.get(""), "nombre vacío devuelve null");
        T.eq(null, cache.get(null), "nombre nulo devuelve null");

        boolean missing = false;
        try {
            cache.get("noexiste.obj");
        } catch (IllegalArgumentException e) {
            missing = true;
        }
        T.ok(missing, "archivo inexistente produce error controlado");

        boolean invalid = false;
        try {
            cache.get("roto.glb");
        } catch (IllegalArgumentException e) {
            invalid = true;
        }
        T.ok(invalid, "GLB inválido produce error controlado");
        T.ok(cache.errorCount >= 2, "cuenta errores");

        // Expulsión por cantidad
        cache.setMaxModels(1);
        T.eq(1, cache.size(), "respeta el máximo de modelos");
        cache.get("b.obj");
        T.eq(1, cache.size(), "expulsa el menos usado");
        T.ok(!cache.keys().contains("tri.glb"), "el más antiguo se descartó");
        T.ok(cache.evictedCount > 0, "cuenta expulsiones");

        // Quitar manualmente
        T.ok(cache.remove("b.obj"), "remove devuelve true si existía");
        T.eq(0, cache.size(), "caché vacía tras remove");
        T.ok(!cache.remove("b.obj"), "remove de algo ausente devuelve false");

        // Retener solo lo usado por chunks activos
        cache.setMaxModels(10);
        cache.get("a.obj");
        cache.get("b.obj");
        int removed = cache.retainOnly(new HashSet<String>(Arrays.asList("a.obj")));
        T.eq(1, removed, "retainOnly quita lo que no se usa");
        T.ok(cache.keys().contains("a.obj"), "conserva el modelo activo");

        // Presupuesto dentro de límites
        cache.setBudget(1L);
        T.eq(1024L * 1024L, cache.budget(), "presupuesto mínimo de 1 MiB");
        cache.setBudget(Long.MAX_VALUE);
        T.eq(256L * 1024L * 1024L, cache.budget(), "presupuesto máximo de 256 MiB");

        cache.clear();
        T.eq(0, cache.size(), "clear vacía la caché");
        T.eq(0L, cache.usedBytes(), "clear reinicia los bytes");

        ModelCache noSource = new ModelCache();
        T.eq(null, noSource.get("a.obj"), "sin fuente devuelve null");
    }
}
