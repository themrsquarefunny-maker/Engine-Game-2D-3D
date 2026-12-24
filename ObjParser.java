package com.mini.engine;

import java.nio.charset.Charset;
import java.util.HashMap;

/**
 * Lector de modelos Wavefront OBJ (Beta), sin dependencias de Android.
 *
 * <p>Acepta {@code v}, {@code vt}, {@code vn} y caras {@code f} con las formas
 * {@code v}, {@code v/vt}, {@code v//vn} y {@code v/vt/vn}. Las caras de más de
 * tres vértices se triangulan en abanico, los índices negativos se resuelven
 * como en el formato y los materiales se ignoran (el nodo 3D aplica su propio
 * color y textura).</p>
 *
 * <p>Seguridad: límite de tamaño de archivo, de vértices y de triángulos.
 * Las líneas desconocidas o con índices fuera de rango se descartan en vez de
 * detener la importación.</p>
 */
public final class ObjParser {
    /** Tamaño máximo de un OBJ (32 MiB). */
    public static final int MAX_BYTES = 32 * 1024 * 1024;
    private static final Charset UTF8 = Charset.forName("UTF-8");

    /** Última cantidad de líneas descartadas (diagnóstico). */
    public int skippedLines;

    public Mesh3D parse(byte[] data) {
        return parse(data, true);
    }

    public Mesh3D parse(byte[] data, boolean flipY) {
        if (data == null) throw new IllegalArgumentException("Archivo OBJ vacío");
        if (data.length > MAX_BYTES) throw new IllegalArgumentException("El OBJ supera 32 MiB");
        return parse(new String(data, UTF8), flipY);
    }

    /**
     * @param flipY convierte el eje Y habitual de OBJ (hacia arriba) al del motor
     *              (hacia abajo) e invierte el orden de los triángulos para
     *              conservar las caras exteriores. Desactívalo si el modelo ya
     *              viene preparado para este motor.
     */
    public Mesh3D parse(String text) {
        return parse(text, true);
    }

    public Mesh3D parse(String text, boolean flipY) {
        if (text == null || text.isEmpty()) throw new IllegalArgumentException("Archivo OBJ vacío");
        skippedLines = 0;

        Mesh3D.FloatList vx = new Mesh3D.FloatList();
        Mesh3D.FloatList vy = new Mesh3D.FloatList();
        Mesh3D.FloatList vz = new Mesh3D.FloatList();
        Mesh3D.FloatList tu = new Mesh3D.FloatList();
        Mesh3D.FloatList tv = new Mesh3D.FloatList();
        Mesh3D.FloatList nx = new Mesh3D.FloatList();
        Mesh3D.FloatList ny = new Mesh3D.FloatList();
        Mesh3D.FloatList nz = new Mesh3D.FloatList();

        Mesh3D.FloatList outPos = new Mesh3D.FloatList();
        Mesh3D.FloatList outNrm = new Mesh3D.FloatList();
        Mesh3D.FloatList outUv = new Mesh3D.FloatList();
        Mesh3D.IntList outIdx = new Mesh3D.IntList();
        HashMap<Long, Integer> cache = new HashMap<Long, Integer>();

        String objName = "modelo";
        boolean hasNormals = true;
        boolean normalsUsed = false;

        int lineStart = 0;
        int n = text.length();
        int[] face = new int[512];
        int[] faceT = new int[512];
        int[] faceN = new int[512];
        while (lineStart < n) {
            int lineEnd = text.indexOf('\n', lineStart);
            if (lineEnd < 0) lineEnd = n;
            int p = lineStart;
            int end = lineEnd;
            lineStart = lineEnd + 1;
            if (end > p && text.charAt(end - 1) == '\r') end--;
            while (p < end && (text.charAt(p) == ' ' || text.charAt(p) == '\t')) p++;
            if (p >= end || text.charAt(p) == '#') continue;

            if (match(text, p, end, "v ")) {
                float[] t = new float[3];
                int c = floats(text, p + 2, end, t);
                if (c < 3) {
                    skippedLines++;
                    continue;
                }
                vx.add(t[0]);
                vy.add(t[1]);
                vz.add(t[2]);
                if (vx.size() > Mesh3D.MAX_VERTICES) throw new IllegalArgumentException("El OBJ supera el máximo de vértices");
            } else if (match(text, p, end, "vt ")) {
                float[] t = new float[2];
                int c = floats(text, p + 3, end, t);
                if (c < 2) {
                    skippedLines++;
                    continue;
                }
                tu.add(t[0]);
                tv.add(1f - t[1]);
            } else if (match(text, p, end, "vn ")) {
                float[] t = new float[3];
                int c = floats(text, p + 3, end, t);
                if (c < 3) {
                    skippedLines++;
                    continue;
                }
                nx.add(t[0]);
                ny.add(t[1]);
                nz.add(t[2]);
            } else if (match(text, p, end, "f ")) {
                int count = faceTokens(text, p + 2, end, face, faceT, faceN, vx.size(), tu.size(), nx.size());
                if (count < 3) {
                    skippedLines++;
                    continue;
                }
                if (outIdx.size() / 3 + (count - 2) > Mesh3D.MAX_TRIANGLES) {
                    throw new IllegalArgumentException("El OBJ supera el máximo de triángulos");
                }
                if (faceN[0] < 0) hasNormals = false;
                else normalsUsed = true;
                int first = vertexOf(face[0], faceT[0], faceN[0], vx, vy, vz, tu, tv, nx, ny, nz,
                        outPos, outNrm, outUv, cache, flipY);
                if (first < 0) {
                    skippedLines++;
                    continue;
                }
                int prev = -1;
                boolean bad = false;
                for (int i = 1; i < count; i++) {
                    if (faceN[i] < 0) hasNormals = false;
                    else normalsUsed = true;
                    int cur = vertexOf(face[i], faceT[i], faceN[i], vx, vy, vz, tu, tv, nx, ny, nz,
                            outPos, outNrm, outUv, cache, flipY);
                    if (cur < 0) {
                        bad = true;
                        break;
                    }
                    if (prev >= 0) {
                        outIdx.add(first);
                        if (flipY) {
                            outIdx.add(cur);
                            outIdx.add(prev);
                        } else {
                            outIdx.add(prev);
                            outIdx.add(cur);
                        }
                    }
                    prev = cur;
                }
                if (bad) {
                    skippedLines++;
                    // los triángulos ya añadidos de esta cara se quedan: son válidos
                }
            } else if (match(text, p, end, "o ") || match(text, p, end, "g ")) {
                int q = p + 2;
                while (q < end && (text.charAt(q) == ' ' || text.charAt(q) == '\t')) q++;
                if (q < end && "modelo".equals(objName)) {
                    objName = text.substring(q, end).trim();
                    if (objName.length() > 64) objName = objName.substring(0, 64);
                }
            }
        }

        if (outIdx.size() < 3) throw new IllegalArgumentException("El OBJ no tiene caras válidas");
        Mesh3D mesh = new Mesh3D(outPos.toArray(), hasNormals && normalsUsed ? outNrm.toArray() : null, outUv.toArray(),
                outIdx.toArray(), objName);
        return mesh;
    }

    private static boolean match(String s, int p, int end, String word) {
        if (p + word.length() > end) return false;
        for (int i = 0; i < word.length(); i++) if (s.charAt(p + i) != word.charAt(i)) return false;
        return true;
    }

    /** Lee hasta {@code out.length} floats separados por espacios. Devuelve cuántos leyó. */
    private static int floats(String s, int p, int end, float[] out) {
        int count = 0;
        while (p < end && count < out.length) {
            while (p < end && (s.charAt(p) == ' ' || s.charAt(p) == '\t')) p++;
            if (p >= end) break;
            int start = p;
            while (p < end && s.charAt(p) != ' ' && s.charAt(p) != '\t') p++;
            try {
                out[count++] = Float.parseFloat(s.substring(start, p));
            } catch (NumberFormatException e) {
                return count;
            }
        }
        return count;
    }

    /**
     * Lee una cara. Índices internos: -1 = ausente; si no, índice basado en 0.
     * Devuelve la cantidad de vértices válidos de la cara.
     */
    private static int faceTokens(String s, int p, int end, int[] vi, int[] ti, int[] ni,
                                  int vCount, int tCount, int nCount) {
        int count = 0;
        while (p < end && count < vi.length) {
            while (p < end && (s.charAt(p) == ' ' || s.charAt(p) == '\t')) p++;
            if (p >= end) break;
            int start = p;
            while (p < end && s.charAt(p) != ' ' && s.charAt(p) != '\t') p++;
            if (!parseFaceToken(s.substring(start, p), vCount, tCount, nCount, vi, ti, ni, count)) {
                return 0;
            }
            count++;
        }
        return count;
    }

    private static boolean parseFaceToken(String tok, int vCount, int tCount, int nCount,
                                          int[] vi, int[] ti, int[] ni, int at) {
        vi[at] = ti[at] = ni[at] = -1;
        int slash1 = tok.indexOf('/');
        String vs = slash1 < 0 ? tok : tok.substring(0, slash1);
        int v;
        try {
            v = Integer.parseInt(vs);
        } catch (NumberFormatException e) {
            return false;
        }
        v = resolve(v, vCount);
        if (v < 0) return false;
        vi[at] = v;
        if (slash1 < 0) return true;
        int slash2 = tok.indexOf('/', slash1 + 1);
        String ts = slash2 < 0 ? tok.substring(slash1 + 1) : tok.substring(slash1 + 1, slash2);
        if (!ts.isEmpty()) {
            try {
                int t = resolve(Integer.parseInt(ts), tCount);
                if (t < 0) return false;
                ti[at] = t;
            } catch (NumberFormatException e) {
                return false;
            }
        }
        if (slash2 >= 0) {
            String ns = tok.substring(slash2 + 1);
            if (!ns.isEmpty()) {
                try {
                    int q = resolve(Integer.parseInt(ns), nCount);
                    if (q < 0) return false;
                    ni[at] = q;
                } catch (NumberFormatException e) {
                    return false;
                }
            }
        }
        return true;
    }

    /** OBJ: 1 = primero; -1 = último; 0 y fuera de rango = inválido. */
    private static int resolve(int oneBased, int count) {
        if (oneBased > 0) return oneBased - 1 < count ? oneBased - 1 : -1;
        if (oneBased < 0) {
            int idx = count + oneBased;
            return idx >= 0 && idx < count ? idx : -1;
        }
        return -1;
    }

    private static int vertexOf(int v, int t, int n,
                                Mesh3D.FloatList vx, Mesh3D.FloatList vy, Mesh3D.FloatList vz,
                                Mesh3D.FloatList tu, Mesh3D.FloatList tv,
                                Mesh3D.FloatList nx, Mesh3D.FloatList ny, Mesh3D.FloatList nz,
                                Mesh3D.FloatList outPos, Mesh3D.FloatList outNrm, Mesh3D.FloatList outUv,
                                HashMap<Long, Integer> cache, boolean flipY) {
        if (v < 0) return -1;
        long key = ((long) (v + 1) << 42) | ((long) (t + 1) << 21) | (long) (n + 1);
        Integer existing = cache.get(key);
        if (existing != null) return existing;
        int index = outPos.size() / 3;
        outPos.add(vx.get(v));
        outPos.add(flipY ? -vy.get(v) : vy.get(v));
        outPos.add(vz.get(v));
        outUv.add(t >= 0 ? tu.get(t) : 0f);
        outUv.add(t >= 0 ? tv.get(t) : 0f);
        if (n >= 0 && n < nx.size()) {
            outNrm.add(nx.get(n));
            outNrm.add(flipY ? -ny.get(n) : ny.get(n));
            outNrm.add(nz.get(n));
        } else {
            outNrm.add(0f);
            outNrm.add(0f);
            outNrm.add(0f);
        }
        cache.put(key, index);
        return index;
    }
}
