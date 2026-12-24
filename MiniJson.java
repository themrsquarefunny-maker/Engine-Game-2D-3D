package com.mini.engine;

import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Lector JSON mínimo y sin dependencias, usado por el importador GLB.
 * El motor usa {@code org.json} en Android para los proyectos; este lector
 * evita depender de Android dentro del módulo 3D y permite probarlo en la JVM.
 *
 * <p>Objetos → {@link LinkedHashMap}, listas → {@link ArrayList}, números →
 * {@link Double}, cadenas → {@link String}, booleanos → {@link Boolean} y
 * nulos → {@code null}. Respeta el orden de las claves.</p>
 */
public final class MiniJson {
    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static final int MAX_DEPTH = 64;

    public static final class ParseException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        public ParseException(String message) {
            super(message);
        }
    }

    private final String s;
    private int i;
    private int depth;

    private MiniJson(String text) {
        this.s = text;
    }

    public static Object parse(String text) {
        if (text == null) throw new ParseException("JSON vacío");
        MiniJson p = new MiniJson(text);
        p.skipSpace();
        Object value = p.value();
        p.skipSpace();
        if (p.i != text.length()) throw p.error("texto sobrante");
        return value;
    }

    public static Object parse(byte[] data, int offset, int length) {
        if (data == null) throw new ParseException("JSON vacío");
        if (offset < 0 || length < 0 || offset + length > data.length) throw new ParseException("rango inválido");
        return parse(new String(data, offset, length, UTF8));
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> asObject(Object value) {
        if (!(value instanceof Map)) throw new ParseException("se esperaba un objeto JSON");
        return (Map<String, Object>) value;
    }

    @SuppressWarnings("unchecked")
    public static ArrayList<Object> asArray(Object value) {
        if (!(value instanceof ArrayList)) throw new ParseException("se esperaba una lista JSON");
        return (ArrayList<Object>) value;
    }

    public static double asNumber(Object value) {
        if (value instanceof Double) return (Double) value;
        if (value instanceof Number) return ((Number) value).doubleValue();
        throw new ParseException("se esperaba un número");
    }

    public static int asInt(Object value) {
        return (int) Math.round(asNumber(value));
    }

    public static String asString(Object value) {
        if (value instanceof String) return (String) value;
        if (value == null) return "";
        return String.valueOf(value);
    }

    public static boolean asBool(Object value) {
        return value instanceof Boolean && (Boolean) value;
    }

    /** Lectura segura de un objeto hijo. */
    public static Map<String, Object> child(Map<String, Object> map, String key) {
        Object v = map.get(key);
        return v instanceof Map ? asObject(v) : null;
    }

    /** Lectura segura de una lista hija. */
    public static ArrayList<Object> childList(Map<String, Object> map, String key) {
        Object v = map.get(key);
        return v instanceof ArrayList ? asArray(v) : null;
    }

    /** Número de una clave con valor por defecto. */
    public static double number(Map<String, Object> map, String key, double def) {
        Object v = map.get(key);
        return v instanceof Number ? ((Number) v).doubleValue() : def;
    }

    /** Texto de una clave con valor por defecto. */
    public static String text(Map<String, Object> map, String key, String def) {
        Object v = map.get(key);
        return v instanceof String ? (String) v : def;
    }

    private ParseException error(String message) {
        int from = Math.max(0, i - 24);
        int to = Math.min(s.length(), i + 24);
        return new ParseException(message + " en la posición " + i + " («" + s.substring(from, to) + "»)");
    }

    private void skipSpace() {
        while (i < s.length()) {
            char c = s.charAt(i);
            if (c == ' ' || c == '\n' || c == '\r' || c == '\t') i++;
            else break;
        }
    }

    private Object value() {
        if (++depth > MAX_DEPTH) throw error("JSON demasiado anidado");
        try {
            skipSpace();
            if (i >= s.length()) throw error("fin inesperado");
            char c = s.charAt(i);
            switch (c) {
                case '{':
                    return object();
                case '[':
                    return array();
                case '"':
                    return string();
                case 't':
                    expect("true");
                    return Boolean.TRUE;
                case 'f':
                    expect("false");
                    return Boolean.FALSE;
                case 'n':
                    expect("null");
                    return null;
                default:
                    return number();
            }
        } finally {
            depth--;
        }
    }

    private Map<String, Object> object() {
        LinkedHashMap<String, Object> map = new LinkedHashMap<String, Object>();
        i++; // {
        skipSpace();
        if (i < s.length() && s.charAt(i) == '}') {
            i++;
            return map;
        }
        while (true) {
            skipSpace();
            if (i >= s.length() || s.charAt(i) != '"') throw error("se esperaba nombre de propiedad");
            String key = string();
            skipSpace();
            if (i >= s.length() || s.charAt(i) != ':') throw error("se esperaba ':'");
            i++;
            Object v = value();
            map.put(key, v);
            skipSpace();
            if (i >= s.length()) throw error("objeto sin cerrar");
            char c = s.charAt(i++);
            if (c == '}') return map;
            if (c != ',') throw error("se esperaba ',' o '}'");
        }
    }

    private ArrayList<Object> array() {
        ArrayList<Object> list = new ArrayList<Object>();
        i++; // [
        skipSpace();
        if (i < s.length() && s.charAt(i) == ']') {
            i++;
            return list;
        }
        while (true) {
            list.add(value());
            skipSpace();
            if (i >= s.length()) throw error("lista sin cerrar");
            char c = s.charAt(i++);
            if (c == ']') return list;
            if (c != ',') throw error("se esperaba ',' o ']'");
        }
    }

    private String string() {
        i++; // "
        StringBuilder sb = new StringBuilder();
        while (i < s.length()) {
            char c = s.charAt(i++);
            if (c == '"') return sb.toString();
            if (c == '\\') {
                if (i >= s.length()) throw error("escape incompleto");
                char e = s.charAt(i++);
                switch (e) {
                    case '"':
                    case '\\':
                    case '/':
                        sb.append(e);
                        break;
                    case 'b':
                        sb.append('\b');
                        break;
                    case 'f':
                        sb.append('\f');
                        break;
                    case 'n':
                        sb.append('\n');
                        break;
                    case 'r':
                        sb.append('\r');
                        break;
                    case 't':
                        sb.append('\t');
                        break;
                    case 'u':
                        if (i + 4 > s.length()) throw error("unicode incompleto");
                        try {
                            sb.append((char) Integer.parseInt(s.substring(i, i + 4), 16));
                        } catch (NumberFormatException ex) {
                            throw error("unicode inválido");
                        }
                        i += 4;
                        break;
                    default:
                        throw error("escape desconocido");
                }
            } else if (c < 0x20) {
                throw error("carácter de control en texto");
            } else {
                sb.append(c);
            }
        }
        throw error("texto sin cerrar");
    }

    private Double number() {
        int start = i;
        if (i < s.length() && (s.charAt(i) == '-' || s.charAt(i) == '+')) i++;
        while (i < s.length()) {
            char c = s.charAt(i);
            if ((c >= '0' && c <= '9') || c == '.' || c == 'e' || c == 'E' || c == '-' || c == '+') i++;
            else break;
        }
        if (start == i) throw error("valor desconocido");
        try {
            return Double.valueOf(s.substring(start, i));
        } catch (NumberFormatException ex) {
            throw error("número inválido");
        }
    }

    private void expect(String word) {
        if (!s.startsWith(word, i)) throw error("se esperaba " + word);
        i += word.length();
    }
}
