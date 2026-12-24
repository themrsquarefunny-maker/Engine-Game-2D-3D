package com.mini.engine;

/**
 * Rasterizador por software de triángulos (Beta). Sin Android.
 *
 * <p>Dibuja en un búfer {@code int[]} con z-buffer y devuelve píxeles ARGB que
 * el motor convierte en un {@code Bitmap}. Pensado para Android: los búferes se
 * reutilizan, la resolución es baja (estilo retro) y el sombreado es plano por
 * triángulo. Estilo PS1 opcional: afinado de texturas, encaje de vértices,
 * niebla y recorte de alfa.</p>
 *
 * <p>Convención: cámara mirando +Z, Y hacia abajo, cara frontal = área de
 * pantalla negativa (orden de los índices ya convertido por los lectores).</p>
 */
public final class Rasterizer3D {
    /** Textura accesible por píxel (ARGB). */
    public interface Texture {
        int width();

        int height();

        int argb(int x, int y);
    }

    /** Ajustes visuales del rasterizador. */
    public static final class Options {
        /** Mapeado de textura afinado (PS1). Desactivado = corrección de perspectiva. */
        public boolean affine = false;
        /** Encaja los vértices proyectados a una rejilla (temblor PS1). */
        public boolean snapVertices = false;
        public int snapPixels = 2;
        public boolean fog = false;
        public int fogColor = 0xFF101018;
        public float fogStart = 300f;
        public float fogEnd = 1600f;
        public float ambient = 0.32f;
        public boolean cull = true;
        public boolean lighting = true;
        public int maxTriangles = 30000;
        public boolean alphaTest = true;
        public int alphaCutoff = 8;

        public void setFrom(Options o) {
            affine = o.affine;
            snapVertices = o.snapVertices;
            snapPixels = o.snapPixels;
            fog = o.fog;
            fogColor = o.fogColor;
            fogStart = o.fogStart;
            fogEnd = o.fogEnd;
            ambient = o.ambient;
            cull = o.cull;
            lighting = o.lighting;
            maxTriangles = o.maxTriangles;
            alphaTest = o.alphaTest;
            alphaCutoff = o.alphaCutoff;
        }
    }

    public final Options options = new Options();
    public int[] pixels = new int[0];
    public float[] depth = new float[0];
    public int width, height;

    // Estadísticas del último fotograma (útiles en el editor)
    public int triangles, culled, clipped, pixelsShaded;
    public boolean budgetExceeded;

    private final float[] mv = new float[16];
    private int lightCount;

    private final float[] vx = new float[3], vy = new float[3], vz = new float[3];
    private final float[] uu = new float[3], vv = new float[3];

    // Polígono recortado (máx. 4 vértices por triángulo contra el plano cercano)
    private final float[] cx = new float[8], cy = new float[8], cz = new float[8];
    private final float[] cu = new float[8], cv = new float[8];
    private final float[] sx = new float[8], sy = new float[8];
    private final float[] lightR = new float[16], lightG = new float[16], lightB = new float[16];
    private final float[] lightX = new float[16], lightY = new float[16], lightZ = new float[16];
    private final int[] lightType = new int[16];
    private final float[] lightPower = new float[16], lightRange = new float[16];

    public void resize(int w, int h) {
        w = Math.max(1, w);
        h = Math.max(1, h);
        if (w == width && h == height && pixels.length == w * h) return;
        width = w;
        height = h;
        pixels = new int[w * h];
        depth = new float[w * h];
    }

    public void clear(int argb) {
        java.util.Arrays.fill(pixels, argb);
        java.util.Arrays.fill(depth, Float.MAX_VALUE);
        triangles = 0;
        culled = 0;
        clipped = 0;
        pixelsShaded = 0;
        budgetExceeded = false;
    }

    /**
     * Dibuja una malla completa.
     *
     * @param model    matriz modelo (posición, rotación y escala del nodo)
     * @param color    color del material ARGB (se combina con la textura)
     * @param texture  textura opcional (puede ser null)
     * @param lights   luces del mundo (máximo 4 usadas)
     */
    public void draw(Mesh3D mesh, Mat4 model, int color, Texture texture, Camera3D camera,
                     Light3D[] lights, int lightsLength) {
        if (mesh == null || camera == null) return;
        if (width <= 0 || height <= 0 || pixels.length != width * height) return;
        Mat4 view = camera.viewMatrix();
        multiplyInto(view.m, model.m, mv);
        prepareLights(camera, lights, lightsLength);
        int texW = texture == null ? 0 : texture.width();
        int texH = texture == null ? 0 : texture.height();
        if (texW <= 0 || texH <= 0) texture = null;

        float ma = ((color >>> 24) & 0xFF) / 255f;
        float mr = ((color >>> 16) & 0xFF) / 255f;
        float mg = ((color >>> 8) & 0xFF) / 255f;
        float mb = (color & 0xFF) / 255f;

        int[] idx = mesh.idx;
        float[] pos = mesh.pos;
        float[] uv = mesh.uv;
        float near = camera.near();
        float far = camera.far();

        for (int t = 0; t + 2 < idx.length; t += 3) {
            if (triangles >= options.maxTriangles) {
                budgetExceeded = true;
                break;
            }
            int count = 0;
            boolean anyInside = false;
            boolean allBeyondFar = true;
            for (int k = 0; k < 3; k++) {
                int vi = idx[t + k] * 3;
                float x = pos[vi], y = pos[vi + 1], z = pos[vi + 2];
                float wx = mv[0] * x + mv[1] * y + mv[2] * z + mv[3];
                float wy = mv[4] * x + mv[5] * y + mv[6] * z + mv[7];
                float wz = mv[8] * x + mv[9] * y + mv[10] * z + mv[11];
                vx[k] = wx;
                vy[k] = wy;
                vz[k] = wz;
                uu[k] = uv[idx[t + k] * 2];
                vv[k] = uv[idx[t + k] * 2 + 1];
                if (wz >= near) anyInside = true;
                if (wz <= far) allBeyondFar = false;
            }
            if (!anyInside || allBeyondFar) continue;

            // Normal de la cara en el espacio de la vista, para la luz plana.
            float e1x = vx[1] - vx[0], e1y = vy[1] - vy[0], e1z = vz[1] - vz[0];
            float e2x = vx[2] - vx[0], e2y = vy[2] - vy[0], e2z = vz[2] - vz[0];
            float fnx = e1y * e2z - e1z * e2y;
            float fny = e1z * e2x - e1x * e2z;
            float fnz = e1x * e2y - e1y * e2x;
            float flen = (float) Math.sqrt(fnx * fnx + fny * fny + fnz * fnz);
            if (flen < 1e-9f) continue;
            fnx /= flen;
            fny /= flen;
            fnz /= flen;

            count = clipNear(vx, vy, vz, uu, vv, near);
            if (count < 3) continue;
            clipped += count == 3 ? 0 : 1;

            // Proyección
            float f = camera.focal(height);
            boolean visible = false;
            for (int i = 0; i < count; i++) {
                float z = cz[i];
                if (z < near) {
                    sx[i] = -1e9f;
                    sy[i] = -1e9f;
                    continue;
                }
                sx[i] = width / 2f + cx[i] * f / z;
                sy[i] = height / 2f + cy[i] * f / z;
                if (options.snapVertices && options.snapPixels > 1) {
                    int g = options.snapPixels;
                    sx[i] = Math.round(sx[i] / g) * g;
                    sy[i] = Math.round(sy[i] / g) * g;
                }
                if (sx[i] > -1e8f) visible = true;
            }
            if (!visible) continue;

            float lr, lg, lb;
            if (options.lighting) {
                shade(fnx, fny, fnz, (vx[0] + vx[1] + vx[2]) / 3f, (vy[0] + vy[1] + vy[2]) / 3f,
                        (vz[0] + vz[1] + vz[2]) / 3f);
                lr = lightR[15];
                lg = lightG[15];
                lb = lightB[15];
            } else {
                lr = lg = lb = 1f;
            }
            float cr = mr * lr, cg = mg * lg, cb = mb * lb;
            if (cr > 1f) cr = 1f;
            if (cg > 1f) cg = 1f;
            if (cb > 1f) cb = 1f;

            for (int i = 1; i + 1 < count; i++) {
                rasterTriangle(0, i, i + 1, texture, texW, texH, cr, cg, cb, ma, near);
            }
            triangles++;
        }
    }

    private void multiplyInto(float[] a, float[] b, float[] out) {
        for (int row = 0; row < 4; row++) {
            int o = row * 4;
            float a0 = a[o], a1 = a[o + 1], a2 = a[o + 2], a3 = a[o + 3];
            out[o] = a0 * b[0] + a1 * b[4] + a2 * b[8] + a3 * b[12];
            out[o + 1] = a0 * b[1] + a1 * b[5] + a2 * b[9] + a3 * b[13];
            out[o + 2] = a0 * b[2] + a1 * b[6] + a2 * b[10] + a3 * b[14];
            out[o + 3] = a0 * b[3] + a1 * b[7] + a2 * b[11] + a3 * b[15];
        }
    }

    /** Recorta el triángulo contra el plano cercano (z >= near) y el lejano. */
    private int clipNear(float[] x, float[] y, float[] z, float[] u, float[] v, float near) {
        int out = 0;
        for (int i = 0; i < 3; i++) {
            int j = (i + 1) % 3;
            float az = z[i], bz = z[j];
            boolean ain = az >= near;
            boolean bin = bz >= near;
            if (ain) {
                cx[out] = x[i];
                cy[out] = y[i];
                cz[out] = az;
                cu[out] = u[i];
                cv[out] = v[i];
                out++;
            }
            if (ain != bin) {
                // Punto de corte con el plano cercano
                float limit = near;
                float denom = bz - az;
                if (Math.abs(denom) < 1e-9f) continue;
                float t = (limit - az) / denom;
                if (t < 0f) t = 0f;
                if (t > 1f) t = 1f;
                cx[out] = x[i] + (x[j] - x[i]) * t;
                cy[out] = y[i] + (y[j] - y[i]) * t;
                cz[out] = limit;
                cu[out] = u[i] + (u[j] - u[i]) * t;
                cv[out] = v[i] + (v[j] - v[i]) * t;
                out++;
            }
        }
        return out;
    }

    private void rasterTriangle(int i0, int i1, int i2, Texture texture, int texW, int texH,
                                float cr, float cg, float cb, float alpha, float near) {
        float x0 = sx[i0], y0 = sy[i0], z0 = cz[i0];
        float x1 = sx[i1], y1 = sy[i1], z1 = cz[i1];
        float x2 = sx[i2], y2 = sy[i2], z2 = cz[i2];
        float area = (x1 - x0) * (y2 - y0) - (y1 - y0) * (x2 - x0);
        if (area > -0.0001f && area < 0.0001f) return;
        if (options.cull && area >= 0f) {
            culled++;
            return;
        }
        int minX = (int) Math.floor(Math.min(x0, Math.min(x1, x2)));
        int maxX = (int) Math.ceil(Math.max(x0, Math.max(x1, x2)));
        int minY = (int) Math.floor(Math.min(y0, Math.min(y1, y2)));
        int maxY = (int) Math.ceil(Math.max(y0, Math.max(y1, y2)));
        if (maxX < 0 || maxY < 0 || minX >= width || minY >= height) return;
        if (minX < 0) minX = 0;
        if (minY < 0) minY = 0;
        if (maxX >= width) maxX = width - 1;
        if (maxY >= height) maxY = height - 1;

        float invArea = 1f / area;
        float iz0 = 1f / Math.max(near, z0), iz1 = 1f / Math.max(near, z1), iz2 = 1f / Math.max(near, z2);
        float u0 = cu[i0], v0 = cv[i0], u1 = cu[i1], v1 = cv[i1], u2 = cu[i2], v2 = cv[i2];
        boolean affine = options.affine;
        float uiz0 = u0 * iz0, viz0 = v0 * iz0;
        float uiz1 = u1 * iz1, viz1 = v1 * iz1;
        float uiz2 = u2 * iz2, viz2 = v2 * iz2;
        float fogStart = options.fogStart, fogEnd = options.fogEnd;
        float fogR = ((options.fogColor >>> 16) & 0xFF) / 255f;
        float fogG = ((options.fogColor >>> 8) & 0xFF) / 255f;
        float fogB = (options.fogColor & 0xFF) / 255f;
        int aByte = (int) (Math.max(0f, Math.min(1f, alpha)) * 255f);
        int texWm = Math.max(1, texW), texHm = Math.max(1, texH);

        for (int y = minY; y <= maxY; y++) {
            float py = y + 0.5f;
            int row = y * width;
            for (int x = minX; x <= maxX; x++) {
                float px = x + 0.5f;
                float w0 = (x2 - x1) * (py - y1) - (y2 - y1) * (px - x1);
                float w1 = (x0 - x2) * (py - y2) - (y0 - y2) * (px - x2);
                float w2 = (x1 - x0) * (py - y0) - (y1 - y0) * (px - x0);
                if (area < 0f) {
                    if (w0 > 0f || w1 > 0f || w2 > 0f) continue;
                } else {
                    if (w0 < 0f || w1 < 0f || w2 < 0f) continue;
                }
                float l0 = w0 * invArea, l1 = w1 * invArea, l2 = w2 * invArea;
                float iz = l0 * iz0 + l1 * iz1 + l2 * iz2;
                if (iz <= 0f) continue;
                float z = 1f / iz;
                int di = row + x;
                if (z >= depth[di]) continue;

                float r = cr, g = cg, b = cb;
                int ta = 255;
                int color;
                if (texture != null) {
                    float u, v;
                    if (affine) {
                        u = l0 * u0 + l1 * u1 + l2 * u2;
                        v = l0 * v0 + l1 * v1 + l2 * v2;
                    } else {
                        u = (l0 * uiz0 + l1 * uiz1 + l2 * uiz2) / iz;
                        v = (l0 * viz0 + l1 * viz1 + l2 * viz2) / iz;
                    }
                    int tx = (int) Math.floor(u * texWm);
                    int ty = (int) Math.floor(v * texHm);
                    tx %= texWm;
                    ty %= texHm;
                    if (tx < 0) tx += texWm;
                    if (ty < 0) ty += texHm;
                    color = texture.argb(tx, ty);
                    ta = (color >>> 24) & 0xFF;
                    if (options.alphaTest && ta < options.alphaCutoff) continue;
                    r = (((color >>> 16) & 0xFF) / 255f) * cr;
                    g = (((color >>> 8) & 0xFF) / 255f) * cg;
                    b = ((color & 0xFF) / 255f) * cb;
                }
                if (options.fog && z > fogStart) {
                    float t = (z - fogStart) / Math.max(1f, fogEnd - fogStart);
                    if (t > 1f) t = 1f;
                    r += (fogR - r) * t;
                    g += (fogG - g) * t;
                    b += (fogB - b) * t;
                }
                int rr = (int) (r * 255f);
                int gg = (int) (g * 255f);
                int bb = (int) (b * 255f);
                if (rr > 255) rr = 255;
                if (gg > 255) gg = 255;
                if (bb > 255) bb = 255;
                if (rr < 0) rr = 0;
                if (gg < 0) gg = 0;
                if (bb < 0) bb = 0;
                int aa = texture == null ? aByte : (aByte * ta) / 255;
                if (aa < options.alphaCutoff) continue;
                depth[di] = z;
                pixels[di] = (aa << 24) | (rr << 16) | (gg << 8) | bb;
                pixelsShaded++;
            }
        }
    }

    /**
     * Iluminación plana de la cara. Escribe el resultado en lightR/G/B[15].
     * Las luces se transforman al espacio de la vista una vez por fotograma.
     */
    private void shade(float nx, float ny, float nz, float px, float py, float pz) {
        float r = options.ambient, g = options.ambient, b = options.ambient;
        for (int i = 0; i < lightCount; i++) {
            float lx, ly, lz;
            float att = 1f;
            if (lightType[i] == Light3D.POINT) {
                lx = lightX[i] - px;
                ly = lightY[i] - py;
                lz = lightZ[i] - pz;
                float d2 = lx * lx + ly * ly + lz * lz;
                if (d2 > lightRange[i] * lightRange[i]) continue;
                float d = (float) Math.sqrt(d2);
                if (d < 1e-4f) continue;
                att = 1f - d / lightRange[i];
                lx /= d;
                ly /= d;
                lz /= d;
            } else {
                lx = lightX[i];
                ly = lightY[i];
                lz = lightZ[i];
            }
            float dot = nx * lx + ny * ly + nz * lz;
            if (dot <= 0f) continue;
            float k = dot * lightPower[i] * att;
            r += lightR[i] * k;
            g += lightG[i] * k;
            b += lightB[i] * k;
        }
        lightR[15] = r > 1f ? 1f : Math.max(0f, r);
        lightG[15] = g > 1f ? 1f : Math.max(0f, g);
        lightB[15] = b > 1f ? 1f : Math.max(0f, b);
    }

    private void prepareLights(Camera3D camera, Light3D[] lights, int count) {
        lightCount = 0;
        if (lights == null) return;
        Mat4 view = camera.viewMatrix();
        float[] p = new float[3];
        for (int i = 0; i < lights.length && i < count && lightCount < 15; i++) {
            Light3D l = lights[i];
            if (l == null) continue;
            int slot = lightCount++;
            lightType[slot] = l.type;
            lightR[slot] = ((l.color >>> 16) & 0xFF) / 255f;
            lightG[slot] = ((l.color >>> 8) & 0xFF) / 255f;
            lightB[slot] = (l.color & 0xFF) / 255f;
            lightPower[slot] = Math.max(0f, l.intensity);
            lightRange[slot] = Math.max(1f, l.range);
            if (l.type == Light3D.POINT) {
                view.transformPoint(l.x, l.y, l.z, p);
                lightX[slot] = p[0];
                lightY[slot] = p[1];
                lightZ[slot] = p[2];
            } else {
                view.transformDirection(l.dx, l.dy, l.dz, p);
                float len = (float) Math.sqrt(p[0] * p[0] + p[1] * p[1] + p[2] * p[2]);
                if (len < 1e-6f) {
                    lightX[slot] = 0f;
                    lightY[slot] = -1f;
                    lightZ[slot] = 0f;
                } else {
                    lightX[slot] = p[0] / len;
                    lightY[slot] = p[1] / len;
                    lightZ[slot] = p[2] / len;
                }
            }
        }
    }
}
