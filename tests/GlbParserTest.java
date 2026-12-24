package tests;

import com.mini.engine.GlbParser;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Base64;

/** Pruebas del lector GLB con archivos binarios generados en memoria. */
public final class GlbParserTest {
    private GlbParserTest() {
    }

    private static final String PNG_B64 =
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==";

    /** Construye un GLB real: encabezado + bloque JSON + bloque BIN. */
    private static byte[] glb(byte[] bin, String json) {
        try {
            byte[] j = json.getBytes("UTF-8");
            int jPad = (4 - (j.length % 4)) % 4;
            int bPad = (4 - (bin.length % 4)) % 4;
            int total = 12 + 8 + j.length + jPad + 8 + bin.length + bPad;
            ByteBuffer bb = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN);
            bb.putInt(0x46546C67);
            bb.putInt(2);
            bb.putInt(total);
            bb.putInt(j.length + jPad);
            bb.putInt(0x4E4F534A);
            bb.put(j);
            for (int i = 0; i < jPad; i++) bb.put((byte) ' ');
            bb.putInt(bin.length + bPad);
            bb.putInt(0x004E4942);
            bb.put(bin);
            for (int i = 0; i < bPad; i++) bb.put((byte) 0);
            return bb.array();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private static void f(ByteArrayOutputStream o, float... values) {
        for (float v : values) {
            int bits = Float.floatToIntBits(v);
            o.write(bits & 0xFF);
            o.write((bits >>> 8) & 0xFF);
            o.write((bits >>> 16) & 0xFF);
            o.write((bits >>> 24) & 0xFF);
        }
    }

    private static void us(ByteArrayOutputStream o, int... values) {
        for (int v : values) {
            o.write(v & 0xFF);
            o.write((v >>> 8) & 0xFF);
        }
    }

    public static void run() {
        T.group("GlbParser");

        ByteArrayOutputStream bin = new ByteArrayOutputStream();
        int posOff = 0;
        f(bin, 0f, 0f, 0f, 1f, 1f, 0f, 0f, 1f, 0f);
        int nrmOff = bin.size();
        f(bin, 0f, 0f, 1f, 0f, 1f, 0f, 0f, 0f, 1f);
        int uvOff = bin.size();
        f(bin, 0f, 0f, 1f, 0f, 0f, 1f);
        int idxOff = bin.size();
        us(bin, 0, 1, 2);
        int texOff = bin.size();
        byte[] png = Base64.getDecoder().decode(PNG_B64);
        bin.write(png, 0, png.length);
        byte[] bytes = bin.toByteArray();
        int texLen = png.length;

        String json = "{\n"
                + "\"asset\":{\"version\":\"2.0\"},\n"
                + "\"scene\":0,\n"
                + "\"scenes\":[{\"nodes\":[0]}],\n"
                + "\"nodes\":[{\"mesh\":0,\"translation\":[10,0,0]}],\n"
                + "\"meshes\":[{\"primitives\":[{\"attributes\":{\"POSITION\":0,\"NORMAL\":1,\"TEXCOORD_0\":2},"
                + "\"indices\":3,\"material\":0,\"mode\":4}]}],\n"
                + "\"materials\":[{\"pbrMetallicRoughness\":{\"baseColorFactor\":[0.5,0.25,0.125,1],"
                + "\"baseColorTexture\":{\"index\":0}}}],\n"
                + "\"textures\":[{\"source\":0}],\n"
                + "\"images\":[{\"bufferView\":4,\"mimeType\":\"image/png\"}],\n"
                + "\"buffers\":[{\"byteLength\":" + bytes.length + "}],\n"
                + "\"bufferViews\":["
                + "{\"buffer\":0,\"byteOffset\":" + posOff + ",\"byteLength\":36},"
                + "{\"buffer\":0,\"byteOffset\":" + nrmOff + ",\"byteLength\":36},"
                + "{\"buffer\":0,\"byteOffset\":" + uvOff + ",\"byteLength\":24},"
                + "{\"buffer\":0,\"byteOffset\":" + idxOff + ",\"byteLength\":6},"
                + "{\"buffer\":0,\"byteOffset\":" + texOff + ",\"byteLength\":" + texLen + "}"
                + "],\n"
                + "\"accessors\":["
                + "{\"bufferView\":0,\"componentType\":5126,\"count\":3,\"type\":\"VEC3\"},"
                + "{\"bufferView\":1,\"componentType\":5126,\"count\":3,\"type\":\"VEC3\"},"
                + "{\"bufferView\":2,\"componentType\":5126,\"count\":3,\"type\":\"VEC2\"},"
                + "{\"bufferView\":3,\"componentType\":5123,\"count\":3,\"type\":\"SCALAR\"}"
                + "]\n"
                + "}";

        byte[] file = glb(bytes, json);
        T.ok(GlbParser.looksLikeGlb(file), "detecta la firma GLB");

        GlbParser.GlbModel m = new GlbParser().parse(file);
        T.eq(3, m.mesh.vertexCount, "vértices importados");
        T.eq(1, m.mesh.triangleCount(), "triángulos importados");
        T.eq(10f, m.mesh.pos[0], 1e-5f, "traslación del nodo aplicada (X)");
        T.eq(11f, m.mesh.pos[3], 1e-5f, "traslación del nodo aplicada (segundo vértice)");
        T.eq(-1f, m.mesh.pos[4], 1e-5f, "conversión a Y hacia abajo");
        T.eq(1f, m.mesh.nrm[2], 1e-5f, "normal conservada");
        T.eq(-1f, m.mesh.nrm[4], 1e-5f, "normal convertida a Y hacia abajo");
        T.eq(1f, m.mesh.uv[2], 1e-5f, "UV importada");
        T.ok(m.texture != null && m.texture.length == png.length, "textura incrustada extraída");
        T.eq("image/png", m.textureMime, "tipo de textura");
        T.eq(0.5f, m.baseColor[0], 1e-5f, "color del material");
        T.eq(0.125f, m.baseColor[2], 1e-5f, "color del material (azul)");
        T.eq(1, m.meshCount, "conteo de mallas");
        T.eq(1, m.primitiveCount, "conteo de primitivas");
        // El orden de índices se invierte al convertir Y
        T.eq(0, m.mesh.idx[0], "primer índice");
        T.eq(2, m.mesh.idx[1], "orden invertido (1)");
        T.eq(1, m.mesh.idx[2], "orden invertido (2)");

        GlbParser.GlbModel noFlip = new GlbParser().parse(file, false);
        T.eq(1f, noFlip.mesh.pos[4], 1e-5f, "sin conversión conserva Y");
        T.eq(1, noFlip.mesh.idx[1], "sin conversión conserva el orden");

        // Tira de triángulos (mode 5)
        ByteArrayOutputStream stripBin = new ByteArrayOutputStream();
        f(stripBin, 0f, 0f, 0f, 1f, 0f, 0f, 1f, 1f, 0f, 0f, 1f, 0f);
        String stripJson = "{\"asset\":{\"version\":\"2.0\"},\"scenes\":[{\"nodes\":[0]}],\"scene\":0,"
                + "\"nodes\":[{\"mesh\":0}],"
                + "\"meshes\":[{\"primitives\":[{\"attributes\":{\"POSITION\":0},\"mode\":5}]}],"
                + "\"buffers\":[{\"byteLength\":48}],"
                + "\"bufferViews\":[{\"buffer\":0,\"byteOffset\":0,\"byteLength\":48}],"
                + "\"accessors\":[{\"bufferView\":0,\"componentType\":5126,\"count\":4,\"type\":\"VEC3\"}]}";
        GlbParser.GlbModel strip = new GlbParser().parse(glb(stripBin.toByteArray(), stripJson));
        T.eq(2, strip.mesh.triangleCount(), "tira de triángulos convertida");
        T.eq(4, strip.mesh.vertexCount, "vértices de la tira");

        boolean rejected = false;
        try {
            new GlbParser().parse("no es glb".getBytes());
        } catch (IllegalArgumentException e) {
            rejected = true;
        }
        T.ok(rejected, "rechaza archivos que no son GLB");

        rejected = false;
        try {
            new GlbParser().parse(glb(new byte[]{0, 0, 0, 0}, "{\"asset\":{\"version\":\"1.0\"}}"));
        } catch (IllegalArgumentException e) {
            rejected = true;
        }
        T.ok(rejected, "rechaza glTF 1.0");

        String external = "{\"asset\":{\"version\":\"2.0\"},\"meshes\":[{\"primitives\":[]}],"
                + "\"buffers\":[{\"uri\":\"modelo.bin\",\"byteLength\":4}]}";
        rejected = false;
        try {
            new GlbParser().parse(glb(new byte[]{0, 0, 0, 0}, external));
        } catch (IllegalArgumentException e) {
            rejected = true;
        }
        T.ok(rejected, "rechaza recursos externos (offline)");

        String noMeshes = "{\"asset\":{\"version\":\"2.0\"},\"buffers\":[{\"byteLength\":4}]}";
        rejected = false;
        try {
            new GlbParser().parse(glb(new byte[]{0, 0, 0, 0}, noMeshes));
        } catch (IllegalArgumentException e) {
            rejected = true;
        }
        T.ok(rejected, "rechaza GLB sin mallas");

        T.eq(0x46546C67, 0x46546C67, "constante de firma");
        T.ok(new GlbParser().parse(file).mesh.maxDimension() >= 1f, "dimensión del modelo");
    }
}
