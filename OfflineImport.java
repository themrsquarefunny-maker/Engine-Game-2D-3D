package com.mini.engine;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;

/**
 * Reglas de importación totalmente offline (sin red).
 *
 * <p>Esta clase no depende de Android ni de org.json: se puede probar en la JVM.
 * La usan {@code ProjectsActivity} (importar proyecto .zip) y
 * {@code EditorActivity} (importar recursos desde el almacenamiento).</p>
 *
 * <p>Reglas comunes:</p>
 * <ul>
 *   <li>Nada se descarga: solo se leen archivos locales elegidos con el selector del sistema.</li>
 *   <li>Los nombres se sanean y nunca pueden escapar de la carpeta del proyecto.</li>
 *   <li>Hay límites de tamaño, de cantidad de entradas y de longitud de nombre.</li>
 *   <li>Las extensiones se reconocen en minúsculas.</li>
 * </ul>
 */
public final class OfflineImport {
    /** Máximo de entradas que se aceptan dentro de un ZIP de proyecto. */
    public static final int MAX_ENTRIES = 4096;
    /** Tamaño máximo de un archivo importado (64 MiB). */
    public static final long MAX_FILE = 64L * 1024L * 1024L;
    /** Tamaño total máximo descomprimido de un ZIP (256 MiB). */
    public static final long MAX_TOTAL = 256L * 1024L * 1024L;
    /** Longitud máxima del nombre de un recurso. */
    public static final int MAX_NAME = 96;

    /** Modelos 3D aceptados por el nodo 3D (Beta). */
    public static final String[] MODEL_EXT = {".obj", ".glb"};
    /** Texturas aceptadas para materiales 3D. */
    public static final String[] TEXTURE_EXT = {".png", ".jpg", ".jpeg", ".webp"};
    /** Imágenes 2D aceptadas por el motor. */
    public static final String[] IMAGE_EXT = {".png", ".jpg", ".jpeg", ".webp", ".bmp"};
    /** Audio aceptado por el nodo Sound. */
    public static final String[] AUDIO_EXT = {".mp3", ".ogg", ".wav", ".m4a", ".aac", ".flac"};
    /** Video aceptado por el nodo Video. */
    public static final String[] VIDEO_EXT = {".mp4", ".webm", ".mkv"};
    /** Fuentes aceptadas por los nodos de texto. */
    public static final String[] FONT_EXT = {".ttf", ".otf"};

    private OfflineImport() {
    }

    /**
     * Convierte un nombre visible (por ejemplo "mi_imagen (1).PNG") en un nombre de archivo
     * seguro: sin carpetas, sin caracteres problemáticos y con longitud limitada.
     * Conserva la extensión.
     */
    public static String sanitizeName(String raw) {
        if (raw == null) return "recurso";
        String name = raw.replace('\\', '/');
        int slash = name.lastIndexOf('/');
        if (slash >= 0) name = name.substring(slash + 1);
        name = name.replaceAll("[^A-Za-z0-9._-]", "_");
        while (name.startsWith(".")) name = name.substring(1);
        if (name.isEmpty()) name = "recurso";
        if (name.length() > MAX_NAME) {
            int dot = name.lastIndexOf('.');
            String ext = dot > 0 && name.length() - dot <= 8 ? name.substring(dot) : "";
            int keep = MAX_NAME - ext.length();
            if (keep < 1) keep = 1;
            name = name.substring(0, Math.min(keep, name.length())) + ext;
        }
        return name;
    }

    /**
     * Devuelve la ruta normalizada de una entrada de ZIP, o {@code null} si es insegura.
     * Rechaza rutas absolutas, "..", enlaces simbólicos y nombres vacíos.
     */
    public static String normalizeEntry(String raw) {
        if (raw == null) return null;
        String path = raw.replace('\\', '/').trim();
        while (path.startsWith("./")) path = path.substring(2);
        if (path.isEmpty() || path.startsWith("/") || path.endsWith("/")) return null;
        if (path.indexOf('\u0000') >= 0) return null;
        String[] parts = path.split("/", -1);
        if (parts.length > 8) return null;
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            String p = parts[i];
            if (p.isEmpty() || p.equals(".") || p.equals("..")) return null;
            if (i > 0) out.append('/');
            out.append(p);
        }
        String clean = out.toString();
        String lower = clean.toLowerCase(Locale.ROOT);
        if (lower.startsWith("meta-inf/") || lower.indexOf("__macosx/") >= 0) return null;
        return clean;
    }

    /**
     * Muchos ZIP contienen una única carpeta raíz (por ejemplo "mi_juego/game.json").
     * Si todas las entradas comparten el primer componente, devuelve el prefijo a quitar
     * (incluida la barra final). Si no hay prefijo común devuelve "".
     */
    public static String commonRoot(Collection<String> entries) {
        if (entries == null || entries.isEmpty()) return "";
        String first = null;
        for (String e : entries) {
            if (e == null) continue;
            int slash = e.indexOf('/');
            if (slash <= 0) return "";
            String root = e.substring(0, slash);
            if (first == null) first = root;
            else if (!first.equals(root)) return "";
        }
        return first == null ? "" : first + "/";
    }

    /** Quita un prefijo de raíz ya validado por {@link #commonRoot(Collection)}. */
    public static String stripRoot(String path, String root) {
        if (path == null) return null;
        if (root != null && !root.isEmpty() && path.startsWith(root)) return path.substring(root.length());
        return path;
    }

    /**
     * Indica si una ruta ya normalizada es una entrada válida de proyecto.
     * Solo se aceptan los archivos del formato y recursos planos dentro de {@code assets/}.
     */
    public static boolean isProjectEntry(String path) {
        if (path == null) return false;
        String clean = normalizeEntry(path);
        if (clean == null || !clean.equals(path)) return false;
        if (clean.equals("game.json") || clean.equals("name.txt") || clean.equals("icon.png")) return true;
        if (!clean.startsWith("assets/")) return false;
        String file = clean.substring("assets/".length());
        if (file.isEmpty() || file.indexOf('/') >= 0) return false;
        return isSafeFileName(file);
    }

    /** Nombre de archivo plano permitido como recurso. */
    public static boolean isSafeFileName(String file) {
        if (file == null || file.isEmpty() || file.length() > MAX_NAME + 8) return false;
        for (int i = 0; i < file.length(); i++) {
            char c = file.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9')
                    || c == '.' || c == '_' || c == '-';
            if (!ok) return false;
        }
        return !file.equals(".") && !file.equals("..");
    }

    /** Extensión en minúsculas, incluido el punto ("" si no tiene). */
    public static String extension(String name) {
        if (name == null) return "";
        int dot = name.lastIndexOf('.');
        if (dot < 0) return "";
        return name.substring(dot).toLowerCase(Locale.ROOT);
    }

    public static boolean hasExtension(String name, String[] ext) {
        String e = extension(name);
        for (int i = 0; i < ext.length; i++) if (ext[i].equals(e)) return true;
        return false;
    }

    public static boolean isModel(String name) {
        return hasExtension(name, MODEL_EXT);
    }

    public static boolean isTexture(String name) {
        return hasExtension(name, TEXTURE_EXT);
    }

    public static boolean isImage(String name) {
        return hasExtension(name, IMAGE_EXT);
    }

    public static boolean isAudio(String name) {
        return hasExtension(name, AUDIO_EXT);
    }

    public static boolean isVideo(String name) {
        return hasExtension(name, VIDEO_EXT);
    }

    public static boolean isFont(String name) {
        return hasExtension(name, FONT_EXT);
    }

    /** Categoría legible para mensajes de la interfaz (en español). */
    public static String kindLabel(String name) {
        if (isModel(name)) return "modelo 3D";
        if (isAudio(name)) return "audio";
        if (isVideo(name)) return "video";
        if (isFont(name)) return "fuente";
        if (isImage(name)) return "imagen";
        return "archivo";
    }

    /**
     * Nombre libre dentro de un conjunto: agrega "1_", "2_", ... delante si el nombre ya existe.
     * No modifica el conjunto (el llamador decide cuándo agregarlo).
     */
    public static String uniqueName(Collection<String> used, String name) {
        String clean = sanitizeName(name);
        if (used == null || !used.contains(clean)) return clean;
        String ext = extension(clean);
        String base = ext.isEmpty() ? clean : clean.substring(0, clean.length() - ext.length());
        for (int i = 1; i < 100000; i++) {
            String candidate = i + "_" + base + ext;
            if (candidate.length() > MAX_NAME + 8) candidate = i + "_" + base.substring(0, Math.min(base.length(), MAX_NAME - 8)) + ext;
            if (!used.contains(candidate)) return candidate;
        }
        return System.nanoTime() + "_" + base + ext;
    }

    /** Copia de la lista de nombres de una carpeta, útil para {@link #uniqueName}. */
    public static List<String> names(Collection<String> source) {
        return source == null ? new ArrayList<String>() : new ArrayList<String>(source);
    }
}
