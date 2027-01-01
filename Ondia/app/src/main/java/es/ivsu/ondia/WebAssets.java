package es.ivsu.ondia;

/** Recursos públicos del reproductor. No se exponen otros archivos de assets. */
final class WebAssets {
    private WebAssets() {}

    static String contentType(String path) {
        switch (path) {
            case "/index.html":
                return "text/html";
            case "/air.css": case "/amp-pill.css": case "/amp-shell.css":
            case "/amp.css": case "/classicwheel.css": case "/collection24.css":
            case "/collections.css": case "/desk.css": case "/dial.css":
            case "/dj-strip.css": case "/ediciones24.css": case "/editions.css":
            case "/fitting.css": case "/frame.css": case "/gestures.css":
            case "/identity.css": case "/layout.css": case "/lyrics.css":
            case "/personal.css": case "/roller.css": case "/scenes.css":
            case "/skins.css": case "/sleeves.css": case "/styles.css":
            case "/player-layout.css": case "/special-player.css": case "/studio-layout.css":
            case "/surco.css": case "/titles.css": case "/vinyl.css":
            case "/wide-dialog.css": case "/wide-library.css": case "/wide-player.css":
            case "/wide.css": case "/world.css":
                return "text/css";
            case "/air.js": case "/amp.js": case "/app.js":
            case "/classicwheel.js": case "/collection24.js": case "/dial.js":
            case "/ediciones24.js": case "/gestures.js": case "/listening24.js":
            case "/lyrics.js": case "/press.js": case "/queue-motion.js":
            case "/roller.js": case "/scenes.js": case "/sleeves.js":
            case "/tempo.js": case "/titles.js": case "/vinyl.js":
            case "/wide.js": case "/wings.js":
                return "application/javascript";
            case "/Billb.ttf": case "/Billr.ttf": case "/Chip.ttf":
            case "/Cinemab.ttf": case "/Cinemar.ttf": case "/Cloud.ttf":
            case "/Elder.ttf": case "/Foliob.ttf": case "/Folioi.ttf":
            case "/Folior.ttf": case "/Panelr.ttf": case "/Sora.ttf":
            case "/Stationb.ttf": case "/Volt.ttf": case "/dm.ttf":
                return "font/ttf";
            case "/demo/covers.png":
                return "image/png";
            case "/booth/groove.mp3":
                return "audio/mpeg";
            default:
                return null;
        }
    }
}
