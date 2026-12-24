package com.mini.engine;

/**
 * Geometría triangular preparada para el rasterizador. Sin dependencias de Android.
 *
 * <p>Los datos son planos (float[]/int[]) para no crear miles de objetos y para
 * mantener la memoria bajo control en Android. Los índices son triángulos
 * consecutivos: {@code idx[0], idx[1], idx[2]} forman el primer triángulo.</p>
 */
public final class Mesh3D {
    /** Límites de seguridad para archivos importados. */
    public static final int MAX_VERTICES = 200000;
    public static final int MAX_TRIANGLES = 400000;

    public final int vertexCount;
    public final float[] pos;   // 3 por vértice
    public final float[] nrm;   // 3 por vértice
    public final float[] uv;    // 2 por vértice
    public final int[] idx;     // 3 por triángulo
    public String name = "modelo";

    public Mesh3D(float[] pos, float[] nrm, float[] uv, int[] idx, String name) {
        if (pos == null || pos.length < 9 || pos.length % 3 != 0) {
            throw new IllegalArgumentException("Geometría inválida");
        }
        if (idx == null || idx.length < 3 || idx.length % 3 != 0) {
            throw new IllegalArgumentException("Índices inválidos");
        }
        this.vertexCount = pos.length / 3;
        if (this.vertexCount > MAX_VERTICES) throw new IllegalArgumentException("Demasiados vértices");
        if (idx.length / 3 > MAX_TRIANGLES) throw new IllegalArgumentException("Demasiados triángulos");
        for (int i = 0; i < idx.length; i++) {
            if (idx[i] < 0 || idx[i] >= vertexCount) throw new IllegalArgumentException("Índice fuera de rango");
        }
        this.pos = pos;
        this.nrm = nrm != null && nrm.length == pos.length ? nrm : new float[pos.length];
        this.uv = uv != null && uv.length == this.vertexCount * 2 ? uv : new float[this.vertexCount * 2];
        this.idx = idx;
        if (name != null && !name.isEmpty()) this.name = name;
        if (nrm == null || nrm.length != pos.length) computeNormals(this.nrm, pos, idx);
    }

    public int triangleCount() {
        return idx.length / 3;
    }

    /** Calcula normales suaves acumulando las caras y normalizando. */
    public static void computeNormals(float[] out, float[] pos, int[] idx) {
        for (int i = 0; i < out.length; i++) out[i] = 0f;
        for (int t = 0; t + 2 < idx.length; t += 3) {
            int a = idx[t] * 3, b = idx[t + 1] * 3, c = idx[t + 2] * 3;
            float ax = pos[a], ay = pos[a + 1], az = pos[a + 2];
            float bx = pos[b], by = pos[b + 1], bz = pos[b + 2];
            float cx = pos[c], cy = pos[c + 1], cz = pos[c + 2];
            float e1x = bx - ax, e1y = by - ay, e1z = bz - az;
            float e2x = cx - ax, e2y = cy - ay, e2z = cz - az;
            float nx = e1y * e2z - e1z * e2y;
            float ny = e1z * e2x - e1x * e2z;
            float nz = e1x * e2y - e1y * e2x;
            out[a] += nx;
            out[a + 1] += ny;
            out[a + 2] += nz;
            out[b] += nx;
            out[b + 1] += ny;
            out[b + 2] += nz;
            out[c] += nx;
            out[c + 1] += ny;
            out[c + 2] += nz;
        }
        for (int i = 0; i < out.length; i += 3) {
            float x = out[i], y = out[i + 1], z = out[i + 2];
            float len = (float) Math.sqrt(x * x + y * y + z * z);
            if (len < 1e-8f) {
                out[i] = 0f;
                out[i + 1] = -1f;
                out[i + 2] = 0f;
            } else {
                out[i] = x / len;
                out[i + 1] = y / len;
                out[i + 2] = z / len;
            }
        }
    }

    /** Caja envolvente: {minX, minY, minZ, maxX, maxY, maxZ}. */
    public float[] bounds() {
        float[] b = new float[]{Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE,
                -Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
        for (int i = 0; i < pos.length; i += 3) {
            if (pos[i] < b[0]) b[0] = pos[i];
            if (pos[i + 1] < b[1]) b[1] = pos[i + 1];
            if (pos[i + 2] < b[2]) b[2] = pos[i + 2];
            if (pos[i] > b[3]) b[3] = pos[i];
            if (pos[i + 1] > b[4]) b[4] = pos[i + 1];
            if (pos[i + 2] > b[5]) b[5] = pos[i + 2];
        }
        return b;
    }

    /** Dimensión mayor de la caja envolvente (0 si no hay geometría). */
    public float maxDimension() {
        float[] b = bounds();
        return Math.max(b[3] - b[0], Math.max(b[4] - b[1], b[5] - b[2]));
    }

    /**
     * Copia centrada en el origen y escalada para que su dimensión mayor mida
     * {@code targetSize} unidades de mundo. Se usa al importar para que los
     * modelos de distinta escala se comporten igual en el nodo 3D.
     */
    public Mesh3D normalized(float targetSize) {
        float[] b = bounds();
        float cx = (b[0] + b[3]) / 2f;
        float cy = (b[1] + b[4]) / 2f;
        float cz = (b[2] + b[5]) / 2f;
        float dim = Math.max(b[3] - b[0], Math.max(b[4] - b[1], b[5] - b[2]));
        float k = dim > 1e-8f ? targetSize / dim : 1f;
        float[] p = new float[pos.length];
        for (int i = 0; i < pos.length; i += 3) {
            p[i] = (pos[i] - cx) * k;
            p[i + 1] = (pos[i + 1] - cy) * k;
            p[i + 2] = (pos[i + 2] - cz) * k;
        }
        String nm = name;
        return new Mesh3D(p, nrm, uv, idx, nm);
    }

    /** Lista de floats dinámica para los lectores OBJ/GLB. */
    public static final class FloatList {
        private float[] data = new float[64];
        private int size;

        public void add(float v) {
            if (size == data.length) {
                float[] next = new float[data.length * 2];
                System.arraycopy(data, 0, next, 0, size);
                data = next;
            }
            data[size++] = v;
        }

        public int size() {
            return size;
        }

        public float get(int i) {
            return data[i];
        }

        public void set(int i, float v) {
            data[i] = v;
        }

        public void clear() {
            size = 0;
        }

        public float[] toArray() {
            float[] out = new float[size];
            System.arraycopy(data, 0, out, 0, size);
            return out;
        }
    }

    /** Lista de enteros dinámica para índices. */
    public static final class IntList {
        private int[] data = new int[64];
        private int size;

        public void add(int v) {
            if (size == data.length) {
                int[] next = new int[data.length * 2];
                System.arraycopy(data, 0, next, 0, size);
                data = next;
            }
            data[size++] = v;
        }

        public int size() {
            return size;
        }

        public int get(int i) {
            return data[i];
        }

        public void clear() {
            size = 0;
        }

        public int[] toArray() {
            int[] out = new int[size];
            System.arraycopy(data, 0, out, 0, size);
            return out;
        }
    }
}
