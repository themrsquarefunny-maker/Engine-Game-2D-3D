package tests;

import com.mini.engine.Camera3D;
import com.mini.engine.Light3D;
import com.mini.engine.Mat4;
import com.mini.engine.Mesh3D;
import com.mini.engine.Rasterizer3D;

/** Pruebas del rasterizador 3D por software. */
public final class RasterizerTest {
    private RasterizerTest() {
    }

    private static Mesh3D triangle(float z) {
        float[] pos = new float[]{
                -50f, -50f, z,
                0f, 50f, z,
                50f, -50f, z};
        float[] uv = new float[]{0f, 0f, 0f, 0f, 0f, 0f};
        int[] idx = new int[]{0, 1, 2};
        return new Mesh3D(pos, null, uv, idx, "tri");
    }

    private static Camera3D camera() {
        Camera3D cam = new Camera3D();
        cam.set(0f, 0f, -100f, 0f, 0f, 0f, 60f);
        return cam;
    }

    private static int center(Rasterizer3D r) {
        return r.pixels[(r.height / 2) * r.width + r.width / 2];
    }

    public static void run() {
        T.group("Rasterizer3D");
        Rasterizer3D r = new Rasterizer3D();
        r.resize(64, 64);
        r.options.ambient = 1f;
        r.options.lighting = false;
        r.clear(0x00000000);
        r.draw(triangle(0f), new Mat4(), 0xFFFF0000, null, camera(), new Light3D[0], 0);
        int c = center(r);
        T.eq(255, (c >>> 24) & 0xFF, "triángulo visible (alfa)");
        T.eq(255, (c >>> 16) & 0xFF, "color del material (rojo)");
        T.eq(0, c & 0xFF, "sin azul");
        T.ok(r.triangles == 1, "un triángulo procesado");
        T.ok(r.pixelsShaded > 100, "píxeles sombreados razonables");

        // Cara trasera: mismo triángulo con el orden invertido no se dibuja
        r.clear(0x00000000);
        Mesh3D back = new Mesh3D(triangle(0f).pos, null, triangle(0f).uv,
                new int[]{0, 2, 1}, "back");
        r.draw(back, new Mat4(), 0xFFFF0000, null, camera(), new Light3D[0], 0);
        T.eq(0, (center(r) >>> 24) & 0xFF, "descarta las caras traseras");
        T.ok(r.culled >= 1, "cuenta las caras descartadas");

        // Sin descarte de caras se ve
        r.options.cull = false;
        r.clear(0x00000000);
        r.draw(back, new Mat4(), 0xFFFF0000, null, camera(), new Light3D[0], 0);
        T.ok(((center(r) >>> 24) & 0xFF) > 0, "con cull desactivado dibuja la cara trasera");
        r.options.cull = true;

        // Traslación del modelo: sale de pantalla
        r.clear(0x00000000);
        r.draw(triangle(0f), Mat4.trs(1000f, 0f, 0f, 0f, 0f, 0f, 1f, 1f, 1f),
                0xFFFF0000, null, camera(), new Light3D[0], 0);
        T.eq(0, (center(r) >>> 24) & 0xFF, "respeta la posición del modelo");

        // El triángulo cercano tapa al lejano
        r.clear(0x00000000);
        r.options.lighting = false;
        r.draw(triangle(50f), new Mat4(), 0xFF0000FF, null, camera(), new Light3D[0], 0);
        r.draw(triangle(0f), new Mat4(), 0xFFFF0000, null, camera(), new Light3D[0], 0);
        T.eq(255, (center(r) >>> 16) & 0xFF, "z-buffer: el más cercano gana");
        T.eq(0, center(r) & 0xFF, "z-buffer: no mezcla el color lejano");

        // Textura: 2x2 con colores distintos
        final int[] tex = new int[]{0xFFFF0000, 0xFF00FF00, 0xFF0000FF, 0xFFFFFFFF};
        Rasterizer3D.Texture texture = new Rasterizer3D.Texture() {
            public int width() {
                return 2;
            }

            public int height() {
                return 2;
            }

            public int argb(int x, int y) {
                return tex[(y & 1) * 2 + (x & 1)];
            }
        };
        Mesh3D uvAll = new Mesh3D(triangle(0f).pos, null,
                new float[]{0.1f, 0.1f, 0.1f, 0.1f, 0.1f, 0.1f}, new int[]{0, 1, 2}, "uv");
        r.clear(0x00000000);
        r.draw(uvAll, new Mat4(), 0xFFFFFFFF, texture, camera(), new Light3D[0], 0);
        T.eq(255, (center(r) >>> 16) & 0xFF, "textura: rojo del texel (0,0)");
        T.eq(0, center(r) & 0xFF, "textura: sin azul");

        Mesh3D uvGreen = new Mesh3D(triangle(0f).pos, null,
                new float[]{0.6f, 0.1f, 0.6f, 0.1f, 0.6f, 0.1f}, new int[]{0, 1, 2}, "uv2");
        r.clear(0x00000000);
        r.draw(uvGreen, new Mat4(), 0xFFFFFFFF, texture, camera(), new Light3D[0], 0);
        T.eq(255, (center(r) >>> 8) & 0xFF, "textura: verde del texel (1,0)");
        T.eq(0, (center(r) >>> 16) & 0xFF, "textura: sin rojo");

        // Niebla
        r.options.fog = true;
        r.options.fogColor = 0xFF000000;
        r.options.fogStart = 50f;
        r.options.fogEnd = 150f;
        r.clear(0x00000000);
        r.draw(triangle(0f), new Mat4(), 0xFFFF0000, null, camera(), new Light3D[0], 0);
        int fogged = center(r);
        int red = (fogged >>> 16) & 0xFF;
        T.ok(red > 100 && red < 160, "niebla mezcla a la mitad (rojo≈128): " + red);
        r.options.fog = false;

        // Luz direccional
        r.options.lighting = true;
        r.options.ambient = 0f;
        Light3D[] lights = new Light3D[1];
        lights[0] = new Light3D(Light3D.DIRECTIONAL, 0xFFFFFFFF, 1f);
        lights[0].setDirection(0f, 0f, -1f);
        r.clear(0x00000000);
        r.draw(triangle(0f), new Mat4(), 0xFFFF0000, null, camera(), lights, 1);
        T.ok(((center(r) >>> 16) & 0xFF) > 240, "luz frontal ilumina la cara");
        lights[0].setDirection(0f, 0f, 1f);
        r.clear(0x00000000);
        r.draw(triangle(0f), new Mat4(), 0xFFFF0000, null, camera(), lights, 1);
        T.ok(((center(r) >>> 16) & 0xFF) < 10, "luz desde atrás deja la cara a oscuras");

        // Recorte cercano: un vértice detrás de la cámara
        float[] pos = new float[]{-50f, -50f, -200f, 0f, 50f, 0f, 50f, -50f, 0f};
        Mesh3D crossing = new Mesh3D(pos, null, new float[6], new int[]{0, 1, 2}, "cross");
        r.options.lighting = false;
        r.clear(0x00000000);
        r.draw(crossing, new Mat4(), 0xFFFF0000, null, camera(), new Light3D[0], 0);
        T.ok(r.clipped >= 1, "recorta contra el plano cercano");
        T.ok(r.pixelsShaded > 0, "dibuja la parte recortada");

        // Presupuesto de triángulos
        r.options.maxTriangles = 1;
        r.clear(0x00000000);
        Mesh3D many = triangle(0f);
        r.draw(many, new Mat4(), 0xFFFFFFFF, null, camera(), new Light3D[0], 0);
        r.draw(many, new Mat4(), 0xFFFFFFFF, null, camera(), new Light3D[0], 0);
        T.ok(r.budgetExceeded, "respeta el máximo de triángulos por fotograma");
        r.options.maxTriangles = 30000;

        // Búfer transparente de fondo
        r.clear(0x00000000);
        T.eq(0, r.pixels[0], "fondo transparente");
        T.ok(r.depth[0] > 1e30f, "z-buffer limpio");

        // Redimensionar conserva estadísticas coherentes
        r.resize(32, 32);
        T.eq(1024, r.pixels.length, "búfer redimensionado");
    }
}
