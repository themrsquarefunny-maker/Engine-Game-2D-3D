package com.mini.engine;

/**
 * Matriz 4x4 en formato fila-mayor, sin dependencias de Android.
 *
 * <pre>
 *   m0  m1  m2  m3
 *   m4  m5  m6  m7
 *   m8  m9 m10 m11
 *  m12 m13 m14 m15
 * </pre>
 *
 * <p>La traslación está en m3, m7 y m11. Los puntos se multiplican por la izquierda
 * (columna): {@code p' = M * p}. El sistema del motor 3D usa X a la derecha,
 * Y hacia abajo y Z hacia dentro de la pantalla (igual que el editor 2D).</p>
 *
 * <p>Se reutilizan instancias para no reservar memoria en cada fotograma:
 * los métodos que terminan en {@code out} no crean objetos.</p>
 */
public final class Mat4 {
    public final float[] m = new float[16];

    public Mat4() {
        setIdentity();
    }

    public Mat4(float[] values) {
        if (values == null || values.length < 16) throw new IllegalArgumentException("Matriz incompleta");
        System.arraycopy(values, 0, m, 0, 16);
    }

    public Mat4 setIdentity() {
        for (int i = 0; i < 16; i++) m[i] = 0f;
        m[0] = m[5] = m[10] = m[15] = 1f;
        return this;
    }

    public Mat4 set(Mat4 other) {
        System.arraycopy(other.m, 0, m, 0, 16);
        return this;
    }

    public Mat4 setTranslation(float x, float y, float z) {
        setIdentity();
        m[3] = x;
        m[7] = y;
        m[11] = z;
        return this;
    }

    public Mat4 setScale(float x, float y, float z) {
        setIdentity();
        m[0] = x;
        m[5] = y;
        m[10] = z;
        return this;
    }

    /** Rotación alrededor de X (grados). */
    public static Mat4 rotationX(float deg) {
        double r = Math.toRadians(deg);
        float c = (float) Math.cos(r), s = (float) Math.sin(r);
        Mat4 out = new Mat4();
        out.m[5] = c;
        out.m[6] = -s;
        out.m[9] = s;
        out.m[10] = c;
        return out;
    }

    /** Rotación alrededor de Y (grados). */
    public static Mat4 rotationY(float deg) {
        double r = Math.toRadians(deg);
        float c = (float) Math.cos(r), s = (float) Math.sin(r);
        Mat4 out = new Mat4();
        out.m[0] = c;
        out.m[2] = s;
        out.m[8] = -s;
        out.m[10] = c;
        return out;
    }

    /** Rotación alrededor de Z (grados). */
    public static Mat4 rotationZ(float deg) {
        double r = Math.toRadians(deg);
        float c = (float) Math.cos(r), s = (float) Math.sin(r);
        Mat4 out = new Mat4();
        out.m[0] = c;
        out.m[1] = -s;
        out.m[4] = s;
        out.m[5] = c;
        return out;
    }

    /** out = a * b (a se aplica después de b). */
    public static void multiply(Mat4 a, Mat4 b, Mat4 out) {
        float[] x = a.m, y = b.m, r = out.m;
        for (int row = 0; row < 4; row++) {
            int o = row * 4;
            float a0 = x[o], a1 = x[o + 1], a2 = x[o + 2], a3 = x[o + 3];
            r[o] = a0 * y[0] + a1 * y[4] + a2 * y[8] + a3 * y[12];
            r[o + 1] = a0 * y[1] + a1 * y[5] + a2 * y[9] + a3 * y[13];
            r[o + 2] = a0 * y[2] + a1 * y[6] + a2 * y[10] + a3 * y[14];
            r[o + 3] = a0 * y[3] + a1 * y[7] + a2 * y[11] + a3 * y[15];
        }
    }

    /** Matriz de modelo: traslación * Ry * Rx * Rz * escala. */
    public static Mat4 trs(float tx, float ty, float tz, float rx, float ry, float rz,
                           float sx, float sy, float sz) {
        Mat4 t = new Mat4().setTranslation(tx, ty, tz);
        Mat4 rot = new Mat4();
        Mat4 tmp = new Mat4();
        multiply(rotationY(ry), rotationX(rx), tmp);
        multiply(tmp, rotationZ(rz), rot);
        Mat4 s = new Mat4().setScale(sx, sy, sz);
        Mat4 out = new Mat4();
        multiply(rot, s, out);
        multiply(t, out, out);
        return out;
    }

    /**
     * Escribe directamente T * Ry * Rx * Rz * S sin crear matrices temporales.
     * Equivale a {@link #trs(float, float, float, float, float, float, float, float, float)}
     * y se usa en el dibujado por fotograma del nodo 3D.
     */
    public Mat4 setTrs(float tx, float ty, float tz, float rx, float ry, float rz,
                       float sx, float sy, float sz) {
        double ax = Math.toRadians(rx), ay = Math.toRadians(ry), az = Math.toRadians(rz);
        float cx = (float) Math.cos(ax), sxr = (float) Math.sin(ax);
        float cy = (float) Math.cos(ay), syr = (float) Math.sin(ay);
        float cz = (float) Math.cos(az), szr = (float) Math.sin(az);
        // R = Ry * Rx * Rz, calculada columna por columna
        float c0x = cy * cz + syr * sxr * szr;
        float c0y = cx * szr;
        float c0z = -syr * cz + cy * sxr * szr;
        float c1x = -cy * szr + syr * sxr * cz;
        float c1y = cx * cz;
        float c1z = syr * szr + cy * sxr * cz;
        float c2x = syr * cx;
        float c2y = -sxr;
        float c2z = cy * cx;
        m[0] = c0x * sx;
        m[1] = c1x * sy;
        m[2] = c2x * sz;
        m[3] = tx;
        m[4] = c0y * sx;
        m[5] = c1y * sy;
        m[6] = c2y * sz;
        m[7] = ty;
        m[8] = c0z * sx;
        m[9] = c1z * sy;
        m[10] = c2z * sz;
        m[11] = tz;
        m[12] = 0f;
        m[13] = 0f;
        m[14] = 0f;
        m[15] = 1f;
        return this;
    }

    public void transformPoint(float x, float y, float z, float[] out3) {
        float[] a = m;
        out3[0] = a[0] * x + a[1] * y + a[2] * z + a[3];
        out3[1] = a[4] * x + a[5] * y + a[6] * z + a[7];
        out3[2] = a[8] * x + a[9] * y + a[10] * z + a[11];
    }

    public void transformDirection(float x, float y, float z, float[] out3) {
        float[] a = m;
        out3[0] = a[0] * x + a[1] * y + a[2] * z;
        out3[1] = a[4] * x + a[5] * y + a[6] * z;
        out3[2] = a[8] * x + a[9] * y + a[10] * z;
    }

    /**
     * Inversa general (cofactores). Devuelve {@code false} si la matriz es singular.
     * El resultado se escribe en {@code out} (puede ser esta misma instancia).
     */
    public boolean invert(Mat4 out) {
        float[] a = m;
        float a00 = a[0], a01 = a[1], a02 = a[2], a03 = a[3];
        float a10 = a[4], a11 = a[5], a12 = a[6], a13 = a[7];
        float a20 = a[8], a21 = a[9], a22 = a[10], a23 = a[11];
        float a30 = a[12], a31 = a[13], a32 = a[14], a33 = a[15];

        float b00 = a00 * a11 - a01 * a10;
        float b01 = a00 * a12 - a02 * a10;
        float b02 = a00 * a13 - a03 * a10;
        float b03 = a01 * a12 - a02 * a11;
        float b04 = a01 * a13 - a03 * a11;
        float b05 = a02 * a13 - a03 * a12;
        float b06 = a20 * a31 - a21 * a30;
        float b07 = a20 * a32 - a22 * a30;
        float b08 = a20 * a33 - a23 * a30;
        float b09 = a21 * a32 - a22 * a31;
        float b10 = a21 * a33 - a23 * a31;
        float b11 = a22 * a33 - a23 * a32;

        float det = b00 * b11 - b01 * b10 + b02 * b09 + b03 * b08 - b04 * b07 + b05 * b06;
        if (Math.abs(det) < 1e-9f) return false;
        float id = 1f / det;
        float[] r = out.m;
        r[0] = (a11 * b11 - a12 * b10 + a13 * b09) * id;
        r[1] = (a02 * b10 - a01 * b11 - a03 * b09) * id;
        r[2] = (a31 * b05 - a32 * b04 + a33 * b03) * id;
        r[3] = (a22 * b04 - a21 * b05 - a23 * b03) * id;
        r[4] = (a12 * b08 - a10 * b11 - a13 * b07) * id;
        r[5] = (a00 * b11 - a02 * b08 + a03 * b07) * id;
        r[6] = (a32 * b02 - a30 * b05 - a33 * b01) * id;
        r[7] = (a20 * b05 - a22 * b02 + a23 * b01) * id;
        r[8] = (a10 * b10 - a11 * b08 + a13 * b06) * id;
        r[9] = (a01 * b08 - a00 * b10 - a03 * b06) * id;
        r[10] = (a30 * b04 - a31 * b02 + a33 * b00) * id;
        r[11] = (a21 * b02 - a20 * b04 - a23 * b00) * id;
        r[12] = (a11 * b07 - a10 * b09 - a12 * b06) * id;
        r[13] = (a00 * b09 - a01 * b07 + a02 * b06) * id;
        r[14] = (a31 * b01 - a30 * b03 - a32 * b00) * id;
        r[15] = (a20 * b03 - a21 * b01 + a22 * b00) * id;
        return true;
    }

    /**
     * Matriz 3x3 para normales: transpuesta de la inversa de la parte lineal.
     * Se escribe en {@code out9} en fila-mayor.
     */
    public void normalMatrix(float[] out9) {
        float[] a = m;
        float det = a[0] * (a[5] * a[10] - a[6] * a[9])
                - a[1] * (a[4] * a[10] - a[6] * a[8])
                + a[2] * (a[4] * a[9] - a[5] * a[8]);
        if (Math.abs(det) < 1e-9f) {
            out9[0] = out9[4] = out9[8] = 1f;
            out9[1] = out9[2] = out9[3] = out9[5] = out9[6] = out9[7] = 0f;
            return;
        }
        float id = 1f / det;
        // inversa (fila-mayor) de la 3x3
        float i0 = (a[5] * a[10] - a[6] * a[9]) * id;
        float i1 = (a[2] * a[9] - a[1] * a[10]) * id;
        float i2 = (a[1] * a[6] - a[2] * a[5]) * id;
        float i3 = (a[6] * a[8] - a[4] * a[10]) * id;
        float i4 = (a[0] * a[10] - a[2] * a[8]) * id;
        float i5 = (a[2] * a[4] - a[0] * a[6]) * id;
        float i6 = (a[4] * a[9] - a[5] * a[8]) * id;
        float i7 = (a[1] * a[8] - a[0] * a[9]) * id;
        float i8 = (a[0] * a[5] - a[1] * a[4]) * id;
        // transpuesta
        out9[0] = i0;
        out9[1] = i3;
        out9[2] = i6;
        out9[3] = i1;
        out9[4] = i4;
        out9[5] = i7;
        out9[6] = i2;
        out9[7] = i5;
        out9[8] = i8;
    }

    /** Copia defensiva de los 16 valores. */
    public float[] toArray() {
        float[] out = new float[16];
        System.arraycopy(m, 0, out, 0, 16);
        return out;
    }
}
