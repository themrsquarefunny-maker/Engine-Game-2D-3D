package tests;

import com.mini.engine.MiniJson;
import java.util.ArrayList;
import java.util.Map;

/** Pruebas del lector JSON usado por GLB. */
public final class MiniJsonTest {
    private MiniJsonTest() {
    }

    private static boolean throwsParse(String text) {
        try {
            MiniJson.parse(text);
            return false;
        } catch (MiniJson.ParseException e) {
            return true;
        }
    }

    public static void run() {
        T.group("MiniJson");
        Object v = MiniJson.parse("{\"a\":1,\"b\":[true,null,\"x\"],\"c\":{\"d\":-2.5e2,\"e\":\"ñ\"}}");
        Map<String, Object> o = MiniJson.asObject(v);
        T.eq(1.0, MiniJson.asNumber(o.get("a")), "número entero");
        ArrayList<Object> list = MiniJson.childList(o, "b");
        T.ok(list != null && list.size() == 3, "lista anidada");
        T.eq(Boolean.TRUE, list.get(0), "booleano true");
        T.eq(null, list.get(1), "null");
        T.eq("x", list.get(2), "cadena en lista");
        Map<String, Object> c = MiniJson.child(o, "c");
        T.eq(-250.0, MiniJson.number(c, "d", 0), "notación científica");
        T.eq("ñ", MiniJson.text(c, "e", ""), "texto UTF-8");
        T.eq("def", MiniJson.text(c, "nada", "def"), "valor por defecto");

        T.eq("a\"b\\c\nd", MiniJson.parse("\"a\\\"b\\\\c\\nd\""), "escapes");
        T.eq("\u00e1", MiniJson.parse("\"\\u00e1\""), "unicode \\u");
        T.ok(MiniJson.asArray(MiniJson.parse("[ ]")).isEmpty(), "lista vacía");
        T.ok(MiniJson.asObject(MiniJson.parse("{ }")).isEmpty(), "objeto vacío");
        T.eq(23, MiniJson.asInt(MiniJson.parse("23")), "número raíz");
        T.eq(3.5, MiniJson.number(MiniJson.asObject(MiniJson.parse("{ \"n\": 3.5 }")), "n", 0), "decimal");

        T.ok(throwsParse("{\"a\":}"), "rechaza valor faltante");
        T.ok(throwsParse("{\"a\":1"), "rechaza objeto sin cerrar");
        T.ok(throwsParse("[1,]"), "rechaza coma final");
        T.ok(throwsParse("nada"), "rechaza texto basura");
        T.ok(throwsParse("{\"a\":1} x"), "rechaza texto sobrante");
        T.ok(throwsParse("\"sin cerrar"), "rechaza cadena sin cerrar");

        byte[] utf8 = "{\"mensaje\":\"hola\"}".getBytes(java.nio.charset.Charset.forName("UTF-8"));
        T.eq("hola", MiniJson.text(MiniJson.asObject(MiniJson.parse(utf8, 0, utf8.length)), "mensaje", ""),
                "parsea desde bytes UTF-8");
    }
}
