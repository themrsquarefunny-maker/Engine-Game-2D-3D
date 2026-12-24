package com.mini.engine;

/**
 * Luz del mundo 3D (Beta). Sin dependencias de Android.
 *
 * <p>Direccional: {@code dx,dy,dz} indica la dirección <b>hacia la luz</b>,
 * igual que en un sol. De punto: usa su posición y un alcance.</p>
 */
public final class Light3D {
    public static final int DIRECTIONAL = 0;
    public static final int POINT = 1;

    public int type = DIRECTIONAL;
    public float x = 0f, y = -300f, z = -400f;
    public float dx = 0.3f, dy = -0.6f, dz = -0.74f;
    public int color = 0xFFFFFFFF;
    public float intensity = 1f;
    public float range = 1600f;

    public Light3D() {
    }

    public Light3D(int type, int color, float intensity) {
        this.type = type;
        this.color = color;
        this.intensity = intensity;
    }

    public void setDirection(float dx, float dy, float dz) {
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1e-6f) {
            this.dx = 0f;
            this.dy = -1f;
            this.dz = 0f;
        } else {
            this.dx = dx / len;
            this.dy = dy / len;
            this.dz = dz / len;
        }
    }

    public void copyFrom(Light3D o) {
        type = o.type;
        x = o.x;
        y = o.y;
        z = o.z;
        dx = o.dx;
        dy = o.dy;
        dz = o.dz;
        color = o.color;
        intensity = o.intensity;
        range = o.range;
    }
}
