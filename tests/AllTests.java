package tests;

/**
 * Ejecuta todas las pruebas de los módulos sin Android.
 * Uso: sh tests/run-tests.sh
 */
public final class AllTests {
    private AllTests() {
    }

    public static void main(String[] args) {
        System.out.println("Motor — pruebas de módulos (JVM, sin Android)");
        OfflineImportTest.run();
        Mat4Test.run();
        MiniJsonTest.run();
        ObjParserTest.run();
        GlbParserTest.run();
        RasterizerTest.run();
        RetroFxTest.run();
        RetroSettingsTest.run();
        ChunkManagerTest.run();
        ModelCacheTest.run();
        System.exit(T.summary());
    }
}
