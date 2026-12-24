package com.mini.engine;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * Lector de modelos binarios glTF 2.0 (archivo .GLB) para Android, sin
 * dependencias externas (Beta).
 *
 * <p>Todo se lee del propio archivo: la geometría, las transformaciones de los
 * nodos y la primera textura incrustada. Se rechazan los recursos externos
 * ({@code .bin} o imágenes por ruta) porque la importación debe ser totalmente
 * offline y autocontenida. También se rechazan los buffers en red.</p>
 *
 * <p>Los datos se convierten al sistema del motor: Y hacia abajo. Para no
 * invertir las caras, se cambia el orden de los triángulos.</p>
 */
public final class GlbParser {
    public static final int MAX_BYTES = 32 * 1024 * 1024;
    public static final int MAX_TEXTURE_BYTES = 8 * 1024 * 1024;
    private static final int MAGIC = 0x46546C67;      // "glTF"
    private static final int CHUNK_JSON = 0x4E4F534A; // "JSON"
    private static final int CHUNK_BIN = 0x004E4942;  // "BIN\0"
    private static final int MAX_NODES = 100000;
    private static final int MAX_DEPTH = 64;

    /** Resultado de la importación GLB. */
    public static final class GlbModel {
        public final Mesh3D mesh;
        public final byte[] texture;
        public final String textureMime;
        public final float[] baseColor;
        public int meshCount, primitiveCount, nodeCount;

        GlbModel(Mesh3D mesh, byte[] texture, String textureMime, float[] baseColor) {
            this.mesh = mesh;
            this.texture = texture;
            this.textureMime = textureMime == null ? "" : textureMime;
            this.baseColor = baseColor;
        }
    }

    private Map<String, Object> root;
    private byte[][] buffers;
    private List<Object> meshList;
    private List<Object> nodeList;
    private ArrayList<Object> materialList;
    private ArrayList<Object> textureList;
    private ArrayList<Object> imageList;

    private final Mesh3D.FloatList positions = new Mesh3D.FloatList();
    private final Mesh3D.FloatList normals = new Mesh3D.FloatList();
    private final Mesh3D.FloatList uvs = new Mesh3D.FloatList();
    private final Mesh3D.IntList indices = new Mesh3D.IntList();

    private byte[] textureBytes;
    private String textureMime = "";
    private final float[] baseColor = {1f, 1f, 1f, 1f};
    private int primitiveCount;
    private int nodeCount;
    public int skippedPrimitives;

    public static boolean looksLikeGlb(byte[] data) {
        return data != null && data.length >= 12 && readInt(data, 0) == MAGIC;
    }

    public GlbModel parse(byte[] data) {
        return parse(data, true);
    }

    public GlbModel parse(byte[] data, boolean flipY) {
        if (data == null || data.length < 12) throw new IllegalArgumentException("Archivo GLB vacío");
        if (data.length > MAX_BYTES) throw new IllegalArgumentException("El GLB supera 32 MiB");
        if (readInt(data, 0) != MAGIC) throw new IllegalArgumentException("El archivo no es un GLB válido");
        int version = readInt(data, 4);
        if (version != 2) throw new IllegalArgumentException("Solo se admiten GLB en versión 2");
        int declared = readInt(data, 8);
        if (declared < 20 || declared > data.length) throw new IllegalArgumentException("Tamaño de GLB incorrecto");

        // Reiniciar estado (la instancia se puede reutilizar)
        reset();
        byte[] jsonChunk = null;
        byte[] binChunk = null;
        int p = 12;
        while (p + 8 <= declared) {
            int len = readInt(data, p);
            int type = readInt(data, p + 4);
            p += 8;
            if (len < 0 || p + len > declared) throw new IllegalArgumentException("Bloque GLB dañado");
            if (type == CHUNK_JSON) {
                jsonChunk = Arrays.copyOfRange(data, p, p + len);
            } else if (type == CHUNK_BIN) {
                binChunk = Arrays.copyOfRange(data, p, p + len);
            }
            p += len;
            if ((len & 3) != 0) p += 4 - (len & 3);
        }
        if (jsonChunk == null) throw new IllegalArgumentException("El GLB no tiene bloque JSON");
        Object parsed = MiniJson.parse(jsonChunk, 0, jsonChunk.length);
        root = MiniJson.asObject(parsed);
        Map<String, Object> asset = MiniJson.child(root, "asset");
        if (asset == null || !MiniJson.text(asset, "version", "").startsWith("2")) {
            throw new IllegalArgumentException("El GLB debe ser glTF 2.0");
        }
        resolveBuffers(binChunk);

        meshList = root.get("meshes") instanceof ArrayList ? MiniJson.asArray(root.get("meshes")) : null;
        nodeList = root.get("nodes") instanceof ArrayList ? MiniJson.asArray(root.get("nodes")) : null;
        ArrayList<Object> scenes = root.get("scenes") instanceof ArrayList ? MiniJson.asArray(root.get("scenes")) : null;
        materialList = root.get("materials") instanceof ArrayList ? MiniJson.asArray(root.get("materials")) : null;
        textureList = root.get("textures") instanceof ArrayList ? MiniJson.asArray(root.get("textures")) : null;
        imageList = root.get("images") instanceof ArrayList ? MiniJson.asArray(root.get("images")) : null;

        if (meshList == null || meshList.isEmpty()) throw new IllegalArgumentException("El GLB no contiene mallas");

        // Recorrido de la escena (o de todos los nodos si no hay escena)
        boolean visitedAny = false;
        if (nodeList != null && scenes != null && !scenes.isEmpty()) {
            int sceneIndex = (int) MiniJson.number(root, "scene", 0);
            if (sceneIndex < 0 || sceneIndex >= scenes.size()) sceneIndex = 0;
            Map<String, Object> scene = MiniJson.asObject(scenes.get(sceneIndex));
            ArrayList<Object> sceneNodes = MiniJson.childList(scene, "nodes");
            if (sceneNodes != null) {
                Mat4 identity = new Mat4();
                for (int i = 0; i < sceneNodes.size(); i++) {
                    visitedAny |= visitNode(MiniJson.asInt(sceneNodes.get(i)), identity, 0, flipY);
                }
            }
        }
        if (!visitedAny && nodeList != null) {
            Mat4 identity = new Mat4();
            for (int i = 0; i < nodeList.size(); i++) {
                if (!hasParent(i)) visitedAny |= visitNode(i, identity, 0, flipY);
            }
        }
        if (!visitedAny) {
            Mat4 identity = new Mat4();
            for (int i = 0; i < meshList.size(); i++) addMesh(i, identity, flipY);
        }

        if (indices.size() < 3) throw new IllegalArgumentException("El GLB no tiene triángulos válidos");
        if (indices.size() / 3 > Mesh3D.MAX_TRIANGLES) throw new IllegalArgumentException("Demasiados triángulos");
        Mesh3D mesh = new Mesh3D(positions.toArray(), normals.toArray(), uvs.toArray(),
                indices.toArray(), "modelo");
        GlbModel model = new GlbModel(mesh, textureBytes, textureMime, baseColor);
        model.meshCount = meshList.size();
        model.primitiveCount = primitiveCount;
        model.nodeCount = nodeCount;
        return model;
    }

    private void reset() {
        meshList = null;
        nodeList = null;
        materialList = null;
        textureList = null;
        imageList = null;
        textureBytes = null;
        textureMime = "";
        baseColor[0] = baseColor[1] = baseColor[2] = baseColor[3] = 1f;
        positions.clear();
        normals.clear();
        uvs.clear();
        indices.clear();
        primitiveCount = 0;
        nodeCount = 0;
        skippedPrimitives = 0;
    }

    // -------------------- buffers --------------------

    private void resolveBuffers(byte[] binChunk) {
        buffers = new byte[0][];
        ArrayList<Object> list = root.get("buffers") instanceof ArrayList ? MiniJson.asArray(root.get("buffers")) : null;
        if (list == null) return;
        buffers = new byte[list.size()][];
        for (int i = 0; i < list.size(); i++) {
            Map<String, Object> b = MiniJson.asObject(list.get(i));
            String uri = MiniJson.text(b, "uri", "");
            byte[] bytes = null;
            if (uri.isEmpty()) {
                if (i == 0 && binChunk != null) bytes = binChunk;
                else throw new IllegalArgumentException("Falta el bloque BIN del GLB");
            } else if (uri.startsWith("data:")) {
                int comma = uri.indexOf(',');
                if (comma < 0) throw new IllegalArgumentException("Buffer data URI inválido");
                String meta = uri.substring(5, comma);
                String payload = uri.substring(comma + 1);
                if (!meta.contains("base64")) throw new IllegalArgumentException("Buffer no soportado");
                try {
                    bytes = Base64.decode(payload);
                } catch (IllegalArgumentException e) {
                    throw new IllegalArgumentException("Buffer base64 inválido");
                }
            } else {
                throw new IllegalArgumentException("El GLB usa recursos externos; importa un archivo autocontenido");
            }
            double declared = MiniJson.number(b, "byteLength", bytes.length);
            if (bytes.length < declared) throw new IllegalArgumentException("Buffer GLB incompleto");
            buffers[i] = bytes;
        }
    }

    // -------------------- acceso a datos --------------------

    private static final class Accessor {
        float[] values;
        int components;
        int count;
    }

    private Accessor accessor(int index) {
        ArrayList<Object> list = root.get("accessors") instanceof ArrayList ? MiniJson.asArray(root.get("accessors")) : null;
        if (list == null || index < 0 || index >= list.size()) {
            throw new IllegalArgumentException("Accessor GLB inválido");
        }
        Map<String, Object> a = MiniJson.asObject(list.get(index));
        if (a.get("sparse") != null) throw new IllegalArgumentException("Accessors dispersos no soportados");
        int compType = (int) MiniJson.number(a, "componentType", 0);
        String type = MiniJson.text(a, "type", "");
        int count = (int) MiniJson.number(a, "count", 0);
        int components;
        if (type.equals("SCALAR")) components = 1;
        else if (type.equals("VEC2")) components = 2;
        else if (type.equals("VEC3")) components = 3;
        else if (type.equals("VEC4")) components = 4;
        else throw new IllegalArgumentException("Tipo de accessor GLB no soportado: " + type);
        if (count <= 0 || count > Mesh3D.MAX_VERTICES * 4) throw new IllegalArgumentException("Accessor GLB con demasiados datos");
        boolean normalized = MiniJson.asBool(a.get("normalized"));
        int compSize = componentSize(compType);
        if (compSize < 0) throw new IllegalArgumentException("componentType GLB no soportado");

        ArrayList<Object> views = root.get("bufferViews") instanceof ArrayList ? MiniJson.asArray(root.get("bufferViews")) : null;
        int viewIndex = (int) MiniJson.number(a, "bufferView", -1);
        if (views == null || viewIndex < 0 || viewIndex >= views.size()) {
            throw new IllegalArgumentException("Accessor GLB sin bufferView");
        }
        Map<String, Object> view = MiniJson.asObject(views.get(viewIndex));
        int bufferIndex = (int) MiniJson.number(view, "buffer", 0);
        if (bufferIndex < 0 || bufferIndex >= buffers.length || buffers[bufferIndex] == null) {
            throw new IllegalArgumentException("Buffer GLB inexistente");
        }
        byte[] data = buffers[bufferIndex];
        int viewOffset = (int) MiniJson.number(view, "byteOffset", 0);
        int viewLength = (int) MiniJson.number(view, "byteLength", data.length);
        int stride = (int) MiniJson.number(view, "byteStride", 0);
        if (stride == 0) stride = compSize * components;
        int accessorOffset = (int) MiniJson.number(a, "byteOffset", 0);
        long needed = (long) accessorOffset + (long) stride * (count - 1) + (long) compSize * components;
        if (needed > viewLength || viewOffset + needed > data.length) {
            throw new IllegalArgumentException("Datos GLB fuera de rango");
        }
        Accessor out = new Accessor();
        out.components = components;
        out.count = count;
        out.values = new float[count * components];
        int base = viewOffset + accessorOffset;
        for (int i = 0; i < count; i++) {
            int o = base + i * stride;
            for (int c = 0; c < components; c++) {
                int off = o + c * compSize;
                out.values[i * components + c] = readComponent(data, off, compType, normalized);
            }
        }
        return out;
    }

    private static int componentSize(int type) {
        switch (type) {
            case 5120:
            case 5121:
                return 1;
            case 5122:
            case 5123:
                return 2;
            case 5125:
            case 5126:
                return 4;
            default:
                return -1;
        }
    }

    private static float readComponent(byte[] d, int o, int type, boolean normalized) {
        switch (type) {
            case 5120: {
                float v = d[o];
                return normalized ? Math.max(-1f, v / 127f) : v;
            }
            case 5121: {
                float v = d[o] & 0xFF;
                return normalized ? v / 255f : v;
            }
            case 5122: {
                int v = (short) ((d[o] & 0xFF) | (d[o + 1] << 8));
                return normalized ? Math.max(-1f, v / 32767f) : v;
            }
            case 5123: {
                int v = (d[o] & 0xFF) | ((d[o + 1] & 0xFF) << 8);
                return normalized ? v / 65535f : v;
            }
            case 5125: {
                long v = (d[o] & 0xFFL) | ((d[o + 1] & 0xFFL) << 8) | ((d[o + 2] & 0xFFL) << 16) | ((d[o + 3] & 0xFFL) << 24);
                return (float) v;
            }
            case 5126:
                return Float.intBitsToFloat(readInt(d, o));
            default:
                return 0f;
        }
    }

    private static int readInt(byte[] d, int o) {
        return (d[o] & 0xFF) | ((d[o + 1] & 0xFF) << 8) | ((d[o + 2] & 0xFF) << 16) | ((d[o + 3] & 0xFF) << 24);
    }

    // -------------------- recorrido de nodos --------------------

    private boolean hasParent(int index) {
        if (nodeList == null) return false;
        for (int i = 0; i < nodeList.size(); i++) {
            Map<String, Object> n = MiniJson.asObject(nodeList.get(i));
            ArrayList<Object> ch = MiniJson.childList(n, "children");
            if (ch != null) for (int j = 0; j < ch.size(); j++) {
                if (MiniJson.asInt(ch.get(j)) == index) return true;
            }
        }
        return false;
    }

    private boolean visitNode(int index, Mat4 parent, int depth, boolean flipY) {
        if (depth > MAX_DEPTH) throw new IllegalArgumentException("Jerarquía GLB demasiado profunda");
        if (nodeList == null || index < 0 || index >= nodeList.size()) return false;
        if (++nodeCount > MAX_NODES) throw new IllegalArgumentException("Demasiados nodos en el GLB");
        Map<String, Object> node = MiniJson.asObject(nodeList.get(index));
        Mat4 local = nodeMatrix(node);
        Mat4 world = new Mat4();
        if (parent == null) world.set(local);
        else Mat4.multiply(parent, local, world);
        boolean any = false;
        int mesh = (int) MiniJson.number(node, "mesh", -1);
        if (mesh >= 0) {
            addMesh(mesh, world, flipY);
            any = true;
        }
        ArrayList<Object> children = MiniJson.childList(node, "children");
        if (children != null) {
            for (int i = 0; i < children.size(); i++) {
                any |= visitNode(MiniJson.asInt(children.get(i)), world, depth + 1, flipY);
            }
        }
        return any;
    }

    private Mat4 nodeMatrix(Map<String, Object> node) {
        ArrayList<Object> m = MiniJson.childList(node, "matrix");
        if (m != null && m.size() == 16) {
            float[] row = new float[16];
            for (int r = 0; r < 4; r++) {
                for (int c = 0; c < 4; c++) {
                    row[r * 4 + c] = (float) MiniJson.asNumber(m.get(c * 4 + r));
                }
            }
            return new Mat4(row);
        }
        ArrayList<Object> t = MiniJson.childList(node, "translation");
        ArrayList<Object> r = MiniJson.childList(node, "rotation");
        ArrayList<Object> s = MiniJson.childList(node, "scale");
        float tx = 0, ty = 0, tz = 0, sx = 1, sy = 1, sz = 1;
        if (t != null && t.size() >= 3) {
            tx = (float) MiniJson.asNumber(t.get(0));
            ty = (float) MiniJson.asNumber(t.get(1));
            tz = (float) MiniJson.asNumber(t.get(2));
        }
        if (s != null && s.size() >= 3) {
            sx = (float) MiniJson.asNumber(s.get(0));
            sy = (float) MiniJson.asNumber(s.get(1));
            sz = (float) MiniJson.asNumber(s.get(2));
        }
        Mat4 rot = new Mat4();
        if (r != null && r.size() >= 4) {
            float qx = (float) MiniJson.asNumber(r.get(0));
            float qy = (float) MiniJson.asNumber(r.get(1));
            float qz = (float) MiniJson.asNumber(r.get(2));
            float qw = (float) MiniJson.asNumber(r.get(3));
            float len = (float) Math.sqrt(qx * qx + qy * qy + qz * qz + qw * qw);
            if (len > 1e-8f) {
                qx /= len;
                qy /= len;
                qz /= len;
                qw /= len;
            } else {
                qw = 1f;
            }
            float xx = qx * qx, yy = qy * qy, zz = qz * qz;
            float xy = qx * qy, xz = qx * qz, yz = qy * qz;
            float wx = qw * qx, wy = qw * qy, wz = qw * qz;
            rot.m[0] = 1 - 2 * (yy + zz);
            rot.m[1] = 2 * (xy - wz);
            rot.m[2] = 2 * (xz + wy);
            rot.m[4] = 2 * (xy + wz);
            rot.m[5] = 1 - 2 * (xx + zz);
            rot.m[6] = 2 * (yz - wx);
            rot.m[8] = 2 * (xz - wy);
            rot.m[9] = 2 * (yz + wx);
            rot.m[10] = 1 - 2 * (xx + yy);
        }
        Mat4 scaleM = new Mat4().setScale(sx, sy, sz);
        Mat4 rs = new Mat4();
        Mat4.multiply(rot, scaleM, rs);
        Mat4 out = new Mat4().setTranslation(tx, ty, tz);
        Mat4.multiply(out, rs, out);
        return out;
    }

    // -------------------- mallas --------------------

    private void addMesh(int meshIndex, Mat4 world, boolean flipY) {
        if (meshList == null || meshIndex < 0 || meshIndex >= meshList.size()) return;
        Map<String, Object> mesh = MiniJson.asObject(meshList.get(meshIndex));
        ArrayList<Object> prims = MiniJson.childList(mesh, "primitives");
        if (prims == null) return;
        for (int i = 0; i < prims.size(); i++) {
            try {
                addPrimitive(MiniJson.asObject(prims.get(i)), world, flipY);
            } catch (IllegalArgumentException e) {
                String msg = e.getMessage() == null ? "" : e.getMessage();
                if (msg.startsWith("El GLB") || msg.startsWith("Accessor") || msg.startsWith("Buffer")
                        || msg.startsWith("Datos") || msg.startsWith("Tipo")) {
                    throw e;
                }
                skippedPrimitives++;
            }
        }
    }

    private void addPrimitive(Map<String, Object> prim, Mat4 world, boolean flipY) {
        int mode = (int) MiniJson.number(prim, "mode", 4);
        if (mode != 4 && mode != 5 && mode != 6) {
            skippedPrimitives++;
            return;
        }
        Map<String, Object> attrs = MiniJson.child(prim, "attributes");
        if (attrs == null) {
            skippedPrimitives++;
            return;
        }
        double posIndex = MiniJson.number(attrs, "POSITION", -1);
        if (posIndex < 0) {
            skippedPrimitives++;
            return;
        }
        Accessor pos = accessor((int) posIndex);
        if (pos.components != 3) throw new IllegalArgumentException("POSITION GLB inválido");
        Accessor nrm = null;
        Accessor uv = null;
        if (attrs.get("NORMAL") instanceof Number) {
            nrm = accessor((int) MiniJson.number(attrs, "NORMAL", -1));
            if (nrm.components != 3) nrm = null;
        }
        if (attrs.get("TEXCOORD_0") instanceof Number) {
            uv = accessor((int) MiniJson.number(attrs, "TEXCOORD_0", -1));
            if (uv.components != 2) uv = null;
        }
        int[] tri;
        if (prim.get("indices") instanceof Number) {
            Accessor ia = accessor((int) MiniJson.number(prim, "indices", -1));
            if (ia.components != 1) throw new IllegalArgumentException("Índices GLB inválidos");
            tri = new int[ia.count];
            for (int i = 0; i < ia.count; i++) {
                int v = (int) ia.values[i];
                if (v < 0 || v >= pos.count) throw new IllegalArgumentException("Índice GLB fuera de rango");
                tri[i] = v;
            }
        } else {
            tri = new int[pos.count];
            for (int i = 0; i < pos.count; i++) tri[i] = i;
        }
        if (tri.length < 3) {
            skippedPrimitives++;
            return;
        }
        if (positions.size() / 3 + pos.count > Mesh3D.MAX_VERTICES) {
            throw new IllegalArgumentException("El GLB supera el máximo de vértices");
        }
        if (indices.size() / 3 + tri.length / 3 > Mesh3D.MAX_TRIANGLES) {
            throw new IllegalArgumentException("El GLB supera el máximo de triángulos");
        }

        float[] n9 = new float[9];
        world.normalMatrix(n9);
        int baseVertex = positions.size() / 3;
        float[] p3 = new float[3];
        for (int i = 0; i < pos.count; i++) {
            float x = pos.values[i * 3];
            float y = pos.values[i * 3 + 1];
            float z = pos.values[i * 3 + 2];
            world.transformPoint(x, y, z, p3);
            positions.add(p3[0]);
            positions.add(flipY ? -p3[1] : p3[1]);
            positions.add(p3[2]);
            if (nrm != null) {
                float nx = nrm.values[i * 3];
                float ny = nrm.values[i * 3 + 1];
                float nz = nrm.values[i * 3 + 2];
                float tx = n9[0] * nx + n9[1] * ny + n9[2] * nz;
                float ty = n9[3] * nx + n9[4] * ny + n9[5] * nz;
                float tz = n9[6] * nx + n9[7] * ny + n9[8] * nz;
                float len = (float) Math.sqrt(tx * tx + ty * ty + tz * tz);
                if (len < 1e-8f) {
                    normals.add(0f);
                    normals.add(flipY ? 1f : -1f);
                    normals.add(0f);
                } else {
                    normals.add(tx / len);
                    normals.add(flipY ? -ty / len : ty / len);
                    normals.add(tz / len);
                }
            } else {
                normals.add(0f);
                normals.add(0f);
                normals.add(0f);
            }
            uvs.add(uv != null ? uv.values[i * 2] : 0f);
            uvs.add(uv != null ? uv.values[i * 2 + 1] : 0f);
        }

        int[] order = tri;
        if (mode == 5) {
            order = new int[Math.max(0, (tri.length - 2) * 3)];
            int o = 0;
            for (int i = 0; i + 2 < tri.length; i++) {
                int a = tri[i], b = tri[i + 1], c = tri[i + 2];
                if (i % 2 == 1) {
                    int tmp = b;
                    b = c;
                    c = tmp;
                }
                order[o++] = a;
                order[o++] = b;
                order[o++] = c;
            }
        } else if (mode == 6) {
            order = new int[Math.max(0, (tri.length - 2) * 3)];
            int o = 0;
            for (int i = 1; i + 1 < tri.length; i++) {
                order[o++] = tri[0];
                order[o++] = tri[i];
                order[o++] = tri[i + 1];
            }
        }
        for (int i = 0; i + 2 < order.length; i += 3) {
            int a = order[i], b = order[i + 1], c = order[i + 2];
            indices.add(baseVertex + a);
            if (flipY) {
                indices.add(baseVertex + c);
                indices.add(baseVertex + b);
            } else {
                indices.add(baseVertex + b);
                indices.add(baseVertex + c);
            }
        }
        primitiveCount++;
        readMaterial(prim);
    }

    private void readMaterial(Map<String, Object> prim) {
        if (materialList == null) return;
        int mi = (int) MiniJson.number(prim, "material", -1);
        if (mi < 0 || mi >= materialList.size()) return;
        Map<String, Object> mat = MiniJson.asObject(materialList.get(mi));
        Map<String, Object> pbr = MiniJson.child(mat, "pbrMetallicRoughness");
        if (pbr != null) {
            ArrayList<Object> f = MiniJson.childList(pbr, "baseColorFactor");
            if (f != null && f.size() >= 4 && textureBytes == null) {
                for (int i = 0; i < 4; i++) baseColor[i] = (float) MiniJson.asNumber(f.get(i));
            }
            Map<String, Object> tex = MiniJson.child(pbr, "baseColorTexture");
            if (tex != null && textureBytes == null) {
                int ti = (int) MiniJson.number(tex, "index", -1);
                readTexture(ti);
            }
        }
    }

    private void readTexture(int textureIndex) {
        if (textureList == null || imageList == null) return;
        if (textureIndex < 0 || textureIndex >= textureList.size()) return;
        Map<String, Object> tex = MiniJson.asObject(textureList.get(textureIndex));
        int source = (int) MiniJson.number(tex, "source", -1);
        if (source < 0 || source >= imageList.size()) return;
        Map<String, Object> image = MiniJson.asObject(imageList.get(source));
        byte[] bytes = null;
        String mime = MiniJson.text(image, "mimeType", "");
        int viewIndex = (int) MiniJson.number(image, "bufferView", -1);
        ArrayList<Object> views = root.get("bufferViews") instanceof ArrayList ? MiniJson.asArray(root.get("bufferViews")) : null;
        if (viewIndex >= 0 && views != null && viewIndex < views.size()) {
            Map<String, Object> view = MiniJson.asObject(views.get(viewIndex));
            int bi = (int) MiniJson.number(view, "buffer", 0);
            if (bi >= 0 && bi < buffers.length && buffers[bi] != null) {
                int off = (int) MiniJson.number(view, "byteOffset", 0);
                int len = (int) MiniJson.number(view, "byteLength", 0);
                if (off >= 0 && len > 0 && off + len <= buffers[bi].length) {
                    if (len > MAX_TEXTURE_BYTES) throw new IllegalArgumentException("Textura GLB mayor de 8 MiB");
                    bytes = Arrays.copyOfRange(buffers[bi], off, off + len);
                }
            }
        } else {
            String uri = MiniJson.text(image, "uri", "");
            if (uri.startsWith("data:")) {
                int comma = uri.indexOf(',');
                if (comma > 0 && uri.substring(5, comma).contains("base64")) {
                    bytes = Base64.decode(uri.substring(comma + 1));
                    if (bytes != null && bytes.length > MAX_TEXTURE_BYTES) {
                        throw new IllegalArgumentException("Textura GLB mayor de 8 MiB");
                    }
                }
            } else if (!uri.isEmpty()) {
                throw new IllegalArgumentException("El GLB usa texturas externas; importa un archivo autocontenido");
            }
        }
        if (bytes == null) return;
        if (mime.isEmpty()) mime = sniffImage(bytes);
        if (!mime.equals("image/png") && !mime.equals("image/jpeg") && !mime.equals("image/webp")) {
            throw new IllegalArgumentException("Textura GLB no soportada: " + mime);
        }
        textureBytes = bytes;
        textureMime = mime;
    }

    private static String sniffImage(byte[] b) {
        if (b.length >= 8 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') return "image/png";
        if (b.length >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8) return "image/jpeg";
        if (b.length >= 12 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') return "image/webp";
        return "";
    }

    /** Decodificador Base64 mínimo (sin dependencias de Android). */
    static final class Base64 {
        private static final char[] ALPHABET =
                "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/".toCharArray();
        private static final int[] INDEX = new int[128];

        static {
            for (int i = 0; i < INDEX.length; i++) INDEX[i] = -1;
            for (int i = 0; i < ALPHABET.length; i++) INDEX[ALPHABET[i]] = i;
        }

        static byte[] decode(String text) {
            if (text == null) return new byte[0];
            int len = text.length();
            while (len > 0 && (text.charAt(len - 1) == '=' || text.charAt(len - 1) == '\n' || text.charAt(len - 1) == '\r')) len--;
            int outLen = (len * 6) / 8;
            byte[] out = new byte[outLen];
            int buffer = 0, bits = 0, o = 0;
            for (int i = 0; i < len; i++) {
                char c = text.charAt(i);
                if (c == '\n' || c == '\r' || c == ' ' || c == '\t') continue;
                int v = c < 128 ? INDEX[c] : -1;
                if (v < 0) throw new IllegalArgumentException("base64 inválido");
                buffer = (buffer << 6) | v;
                bits += 6;
                if (bits >= 8) {
                    bits -= 8;
                    if (o < outLen) out[o++] = (byte) ((buffer >> bits) & 0xFF);
                }
            }
            if (o == outLen) return out;
            byte[] trimmed = new byte[o];
            System.arraycopy(out, 0, trimmed, 0, o);
            return trimmed;
        }
    }
}
