package es.ivsu.ondia;

/** Ejecuta en la JVM el mismo filtro de recursos que usa MainActivity. */
public final class WebAssetProbe {
    public static void main(String[] paths) {
        for (String path : paths) {
            String type = WebAssets.contentType(path);
            if (type != null) System.out.println(path + "\t" + type);
        }
    }
}
