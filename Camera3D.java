package com.mini.engine;

/**
 * Cámara 3D en perspectiva (Beta). X a la derecha, Y hacia abajo, Z hacia
 * dentro de la pantalla. La cámara mira siempre hacia +Z en su espacio local.
 *
 * <p>Sin Android: se puede probar en la JVM y se usa tanto en el editor como en
 * el juego. Calcula una matriz de vista con {@link Mat4} y proyecta puntos a
 * píxeles.</p>
 */
public final class Camera3D {
    public float x = 0f, y = 0f, z = -600f;
    public float rx = 0f, ry = 0f, rz = 0f;
    public float fov = 60f;
    public float near = 1f;
    public float far = 5000f;

    private final Mat4 rot = new Mat4();
    private final Mat4 tmp = new Mat4();
    private final Mat4 view = new Mat4();
    private boolean dirty = true;
    private float lastFov = Float.NaN;
    private float focalCache;
    private int focalHeight = -1;

    public void set(float x, float y, float z, float rx, float ry, float rz, float fov) {
        if (this.x != x || this.y != y || this.z != z || this.rx != rx || this.ry != ry || this.rz != rz
                || this.fov != fov) dirty = true;
        this.x = x;
        this.y = y;
        this.z = z;
        this.rx = rx;
        this.ry = ry;
        this.rz = rz;
        this.fov = clampFov(fov);
    }

    public static float clampFov(float fov) {
        return Math.max(10f, Math.min(140f, fov));
    }

    /** Marca la cámara para recalcular su matriz en el próximo uso. */
    public void invalidate() {
        dirty = true;
    }

    /** Matriz de vista (mundo → vista). Recalcula solo si cambió la cámara. */
    public Mat4 viewMatrix() {
        if (!dirty) return view;
        Mat4.multiply(Mat4.rotationY(ry), Mat4.rotationX(rx), tmp);
        Mat4.multiply(tmp, Mat4.rotationZ(rz), rot);
        // inversa de una rotación = su transpuesta
        float[] r = rot.m;
        Mat4 inv = new Mat4(new float[]{
                r[0], r[4], r[8], 0f,
                r[1], r[5], r[9], 0f,
                r[2], r[6], r[10], 0f,
                0f, 0f, 0f, 1f});
        Mat4 t = new Mat4().setTranslation(-x, -y, -z);
        Mat4.multiply(inv, t, view);
        dirty = false;
        return view;
    }

    public void worldToView(float wx, float wy, float wz, float[] out3) {
        viewMatrix().transformPoint(wx, wy, wz, out3);
    }

    public float near() {
        return Math.max(0.01f, near);
    }

    public float far() {
        return Math.max(near() + 1f, far);
    }

    /**
     * Escala focal en píxeles para una altura de pantalla dada.
     * Un objeto de una unidad a z=1 mide {@code focal} píxeles.
     */
    public float focal(int screenHeight) {
        if (screenHeight != focalHeight || fov != lastFov) {
            double half = Math.toRadians(clampFov(fov)) / 2.0;
            focalCache = (float) ((screenHeight / 2.0) / Math.tan(half));
            focalHeight = screenHeight;
            lastFov = fov;
        }
        return focalCache;
    }

    /**
     * Proyecta un punto del espacio de vista a píxeles.
     * {@code out} recibe {x, y, profundidad, visible}. No reserva memoria.
     */
    public void projectView(float vx, float vy, float vz, int w, int h, float[] out4) {
        if (vz <= near()) {
            out4[3] = 0f;
            return;
        }
        float f = focal(h);
        out4[0] = w / 2f + vx * f / vz;
        out4[1] = h / 2f + vy * f / vz;
        out4[2] = vz;
        out4[3] = 1f;
    }

    /** Proyecta un punto del mundo. */
    public void project(float wx, float wy, float wz, int w, int h, float[] out4) {
        float[] v = new float[3];
        worldToView(wx, wy, wz, v);
        projectView(v[0], v[1], v[2], w, h, out4);
    }
}
