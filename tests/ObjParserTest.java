package tests;

import com.mini.engine.Mesh3D;
import com.mini.engine.ObjParser;

/** Pruebas del lector OBJ con archivos reales en memoria. */
public final class ObjParserTest {
    private ObjParserTest() {
    }

    static final String CUBE = ""
            + "# cubo de prueba\n"
            + "o Cubo\n"
            + "v -1 -1 -1\n"
            + "v  1 -1 -1\n"
            + "v  1  1 -1\n"
            + "v -1  1 -1\n"
            + "v -1 -1  1\n"
            + "v  1 -1  1\n"
            + "v  1  1  1\n"
            + "v -1  1  1\n"
            + "vt 0 0\n"
            + "vt 1 0\n"
            + "vt 1 1\n"
            + "vt 0 1\n"
            + "f 1 2 3 4\n"
            + "f 5 8 7 6\n"
            + "f 1 5 6 2\n"
            + "f 2 6 7 3\n"
            + "f 3 7 8 4\n"
            + "f 5 1 4 8\n";

    public static void run() {
        T.group("ObjParser");

        Mesh3D cube = new ObjParser().parse(CUBE);
        T.eq("Cubo", cube.name, "nombre del objeto");
        T.eq(8, cube.vertexCount, "vértices del cubo");
        T.eq(12, cube.triangleCount(), "6 caras → 12 triángulos");
        float[] b = cube.bounds();
        T.eq(-1f, b[0], 1e-5f, "caja minX");
        T.eq(1f, b[3], 1e-5f, "caja maxX");
        T.eq(1f, b[5], 1e-5f, "caja maxZ");

        String tri = "v 0 0 0\nv 4 0 0\nv 0 4 0\nf -3 -2 -1\n";
        Mesh3D t = new ObjParser().parse(tri);
        T.eq(1, t.triangleCount(), "índices negativos");
        T.eq(4f, t.maxDimension(), 1e-4f, "dimensión máxima");
        boolean normalsOk = true;
        for (int i = 0; i < t.nrm.length; i += 3) {
            float len = (float) Math.sqrt(t.nrm[i] * t.nrm[i] + t.nrm[i + 1] * t.nrm[i + 1] + t.nrm[i + 2] * t.nrm[i + 2]);
            if (Math.abs(len - 1f) > 1e-3f) normalsOk = false;
        }
        T.ok(normalsOk, "normales calculadas y normalizadas");
        T.eq(1f, t.nrm[2], 1e-4f, "normal del plano XY apunta a Z");

        String quadWithNormals = "v 0 0 0\nv 1 0 0\nv 1 1 0\nv 0 1 0\n"
                + "vn 0 0 1\nf 1//1 2//1 3//1 4//1\n";
        Mesh3D q = new ObjParser().parse(quadWithNormals);
        T.eq(2, q.triangleCount(), "cara con normales y 4 vértices");
        T.eq(1f, q.nrm[2], 1e-4f, "usa las normales del archivo");

        String withUv = "v 0 0 0\nv 1 0 0\nv 1 1 0\nvt 0 0\nvt 1 0\nvt 1 1\nf 1/1 2/2 3/3\n";
        Mesh3D u = new ObjParser().parse(withUv);
        T.eq(1f, u.uv[2], 1e-4f, "UV leída (u)");
        T.eq(1f, u.uv[4], 1e-4f, "UV: segunda coordenada U");
        T.eq(0f, u.uv[5], 1e-4f, "UV invertida en V (origen arriba)");

        String mixed = "v 0 0 0\nv 1 0 0\nv 1 1 0\nf 1 2 3\nf 1 2 99\nf 0 1 2\n";
        ObjParser p = new ObjParser();
        Mesh3D m = p.parse(mixed);
        T.eq(1, m.triangleCount(), "descarta caras con índices inválidos");
        T.ok(p.skippedLines >= 2, "cuenta las líneas descartadas");

        String normalized = "v 10 10 10\nv 14 10 10\nv 10 14 10\nf 1 2 3\n";
        Mesh3D nrm = new ObjParser().parse(normalized).normalized(2f);
        T.eq(2f, nrm.maxDimension(), 1e-4f, "normaliza al tamaño pedido");
        float[] nb = nrm.bounds();
        T.eq(0f, (nb[0] + nb[3]) / 2f, 1e-4f, "centra en X");
        T.eq(0f, (nb[1] + nb[4]) / 2f, 1e-4f, "centra en Y");

        boolean rejected = false;
        try {
            new ObjParser().parse("v 0 0 0\nv 1 0 0\n");
        } catch (IllegalArgumentException e) {
            rejected = true;
        }
        T.ok(rejected, "rechaza OBJ sin caras");

        rejected = false;
        try {
            new ObjParser().parse((String) null);
        } catch (IllegalArgumentException e) {
            rejected = true;
        }
        T.ok(rejected, "rechaza texto nulo");

        rejected = false;
        try {
            new ObjParser().parse(new byte[ObjParser.MAX_BYTES + 1]);
        } catch (IllegalArgumentException e) {
            rejected = true;
        }
        T.ok(rejected, "rechaza archivos mayores de 32 MiB");

        T.eq(3, new ObjParser().parse("v 0 0 0\nv 1 0 0\nv 0 1 0\nf 1 2 3\n").vertexCount,
                "vértices compartidos sin duplicar");
    }
}
