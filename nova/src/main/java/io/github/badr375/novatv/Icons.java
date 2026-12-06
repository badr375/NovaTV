package io.github.badr375.novatv;

/**
 * The icons of the approved designs, as SVG path data on a 24-unit grid: {stroke path, fill path, stroke width}.
 * Drawn by {@link Icon}. Original line drawings in the manner of SF Symbols; no Apple artwork.
 */
final class Icons {
    private Icons() {
    }

    private static final String DOT = "a1 1 0 1 0 2 0 1 1 0 1 0-2 0";

    static final String[] SEARCH = {"M10.5 4a6.5 6.5 0 1 0 0 13 6.5 6.5 0 0 0 0-13M15.5 15.5 20.5 20.5", null, "2.1"};
    static final String[] HOME = {"M3.5 11 12 4l8.5 7M6 9.5V20h12V9.5M10 20v-5.5h4V20", null, "2"};
    static final String[] GRID = {"M4 4h6v6H4ZM14 4h6v6h-6ZM4 14h6v6H4ZM14 14h6v6h-6Z", null, "2"};
    static final String[] INPUTS = {"M4.7 4h14.6a2.2 2.2 0 0 1 2.2 2.2v8.6a2.2 2.2 0 0 1-2.2 2.2H4.7a2.2 2.2 0 0 1"
            + "-2.2-2.2V6.2A2.2 2.2 0 0 1 4.7 4ZM8.5 20.5h7M12 7.5v6M9.3 10.9 12 13.6l2.7-2.7", null, "1.8"};
    static final String[] SLIDERS = {"M4 7.5h9.5M18.5 7.5H20M4 16.5h3.5M12.5 16.5H20M16 5.1a2.4 2.4 0 1 0 0 4.8 2.4 2.4"
            + " 0 0 0 0-4.8M10 14.1a2.4 2.4 0 1 0 0 4.8 2.4 2.4 0 0 0 0-4.8", null, "1.9"};
    static final String[] TV = {"M3.5 7h17a1.5 1.5 0 0 1 1.5 1.5v10a1.5 1.5 0 0 1-1.5 1.5h-17A1.5 1.5 0 0 1 2 18.5v-10"
            + "A1.5 1.5 0 0 1 3.5 7ZM8.5 2.5 12 6.5l3.5-4", null, "1.8"};
    static final String[] WIFI = {"M2.5 9.2a14 14 0 0 1 19 0M5.6 12.5a9.5 9.5 0 0 1 12.8 0M8.7 15.7a5 5 0 0 1 6.6 0",
            "M11 19" + DOT, "2.3"};
    static final String[] OFFLINE = {"M2.5 9.2a14 14 0 0 1 19 0M5.6 12.5a9.5 9.5 0 0 1 12.8 0M8.7 15.7a5 5 0 0 1 6.6 0"
            + "M4 3.5 20 19.5", "M11 19" + DOT, "2.1"};
    static final String[] ETHERNET = {"M4 7h16v10H4ZM8 17v-3M12 17v-3M16 17v-3M10 4h4", null, "2"};
    static final String[] BLUETOOTH = {"M7 7.5l10 9-5 4.5v-18l5 4.5-10 9", null, "2.1"};
    static final String[] SOUND = {"M4 9.5h3.5L12 6v12l-4.5-3.5H4ZM15.5 9a4 4 0 0 1 0 6M18 6.5a7.5 7.5 0 0 1 0 11",
            null, "1.9"};
    static final String[] PICTURE = {"M8 12a4 4 0 1 0 8 0 4 4 0 1 0-8 0M12 2.5v2M12 19.5v2M2.5 12h2M19.5 12h2"
            + "M5.3 5.3l1.4 1.4M17.3 17.3l1.4 1.4M5.3 18.7l1.4-1.4M17.3 6.7l1.4-1.4", null, "1.9"};
    static final String[] ACCESSIBILITY = {"M2.5 12a9.5 9.5 0 1 0 19 0 9.5 9.5 0 1 0-19 0M7.6 10.2h8.8M12 10.2v4"
            + "M12 14.2l-2.4 3.8M12 14.2l2.4 3.8", "M10.7 7.4a1.3 1.3 0 1 0 2.6 0 1.3 1.3 0 1 0-2.6 0", "1.8"};
    static final String[] MOON = {"M20 14.5A8 8 0 1 1 9.5 4a6.5 6.5 0 0 0 10.5 10.5Z", null, "1.9"};
    static final String[] CONTROL = {"M6.5 4h11a3.5 3.5 0 0 1 0 7h-11a3.5 3.5 0 0 1 0-7ZM6.5 13h11a3.5 3.5 0 0 1 0 7"
            + "h-11a3.5 3.5 0 0 1 0-7ZM5.9 16.5a1.6 1.6 0 1 0 3.2 0 1.6 1.6 0 1 0-3.2 0",
            "M14.9 7.5a1.6 1.6 0 1 0 3.2 0 1.6 1.6 0 1 0-3.2 0", "2"};
    static final String[] ARTWORK = {"M5.5 4.5h13a2.5 2.5 0 0 1 2.5 2.5v10a2.5 2.5 0 0 1-2.5 2.5h-13A2.5 2.5 0 0 1 3 17"
            + "V7a2.5 2.5 0 0 1 2.5-2.5ZM3.5 16 9 11l4 4 2.5-2.5L20.5 17M15.5 8.5h.01", null, "2"};
    static final String[] TITLE = {"M5 6.5V5h14v1.5M12 5v14M9.5 19h5", null, "2"};
    static final String[] STYLE = {"M4 19.5 9.5 4.5h1L16 19.5M6.2 14h7.6", null, "2"};
    static final String[] FOCUS = {"M4 8V4h4M16 4h4v4M20 16v4h-4M8 20H4v-4M12 9.5a2.5 2.5 0 1 0 0 5 2.5 2.5 0 0 0 0-5",
            null, "2"};
    static final String[] HALF = {"M12 3a9 9 0 0 1 0 18", "M12 3a9 9 0 1 0 0 18Z", "2"};
    static final String[] UPLOAD = {"M12 15V3.5M7.5 8 12 3.5 16.5 8M4 14.5v4A2.5 2.5 0 0 0 6.5 21h11a2.5 2.5 0 0 0 2.5"
            + "-2.5v-4", null, "2"};
    static final String[] DOWNLOAD = {"M12 3.5V15M7.5 10.5 12 15l4.5-4.5M4 14.5v4A2.5 2.5 0 0 0 6.5 21h11a2.5 2.5 0 0 0"
            + " 2.5-2.5v-4", null, "2"};
    static final String[] USB = {"M9 3.5h6v5H9ZM7 8.5h10v9a3.5 3.5 0 0 1-3.5 3.5h-3A3.5 3.5 0 0 1 7 17.5ZM11 5.5h.01"
            + "M13 5.5h.01", null, "2"};
    static final String[] FOLDER = {"M3 7a2 2 0 0 1 2-2h4.5l2 2.5H19a2 2 0 0 1 2 2V18a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2Z",
            null, "2"};
    static final String[] PHONE = {"M8 2.5h8a1.5 1.5 0 0 1 1.5 1.5v16a1.5 1.5 0 0 1-1.5 1.5H8A1.5 1.5 0 0 1 6.5 20V4"
            + "A1.5 1.5 0 0 1 8 2.5ZM11 18.5h2", null, "2"};
    static final String[] SHELF = {"M3 4h18v10H3ZM5 18h3M10.5 18h3M16 18h3", null, "2"};
    static final String[] GLASS = {"M12 3.5 20.5 8v8L12 20.5 3.5 16V8ZM12 3.5v17M3.5 8 12 12.5 20.5 8", null, "1.9"};
    static final String[] MOTION = {"M4 12h3l2.5-6 5 12 2.5-6h3", null, "2"};
    static final String[] CLOCK = {"M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18M12 7.5V12l3 2", null, "2"};
    static final String[] GAMEPAD = {"M7 8h10a4.5 4.5 0 0 1 4.3 5.6l-.8 3.2a2.2 2.2 0 0 1-3.8.9L14.5 15.5h-5l-2.2 2.2"
            + "a2.2 2.2 0 0 1-3.8-.9l-.8-3.2A4.5 4.5 0 0 1 7 8ZM8 10.5v3.5M6.25 12.25h3.5M16 11h.01M17.5 13h.01", null,
            "1.8"};
    static final String[] MOVE = {"M12 3v18M3 12h18M12 3 9.5 5.5M12 3l2.5 2.5M12 21l-2.5-2.5M12 21l2.5-2.5M3 12l2.5-2.5"
            + "M3 12l2.5 2.5M21 12l-2.5-2.5M21 12l-2.5 2.5", null, "2"};
    static final String[] HIDE = {"M3 3l18 18M10.6 5.2A10 10 0 0 1 12 5c5 0 8.5 4.5 9.5 7-.4 1-1.2 2.3-2.3 3.5M6.3 6.5"
            + "C4.4 7.8 3.1 9.7 2.5 12c1 2.5 4.5 7 9.5 7 1.7 0 3.2-.5 4.5-1.2M9.9 9.9a3 3 0 0 0 4.2 4.2", null, "2"};
    static final String[] INFO = {"M3 12a9 9 0 1 0 18 0 9 9 0 1 0-18 0M12 11v6M12 7.5h.01", null, "2"};
    static final String[] CHECK = {"M5 12.5 10 17.5 19 7", null, "2.6"};
    static final String[] CHEVRON = {"M9 5.5 15.5 12 9 18.5", null, "2.2"};
    static final String[] PIN = {"M12 3.5l2.6 5.3 5.9.9-4.3 4.1 1 5.8L12 16.9l-5.2 2.7 1-5.8L3.5 9.7l5.9-.9Z", null,
            "1.9"};
    static final String[] TRASH = {"M4.5 7h15M9.5 7V5a1.5 1.5 0 0 1 1.5-1.5h2A1.5 1.5 0 0 1 14.5 5v2M6.5 7l.9 12.1A2 2"
            + " 0 0 0 9.4 21h5.2a2 2 0 0 0 2-1.9L17.5 7", null, "2"};
    static final String[] KEY = {"M14.5 4a5.5 5.5 0 1 0 0 11 5.5 5.5 0 0 0 0-11M10.6 13.4 3.5 20.5M6 18l2.5 2.5"
            + "M8.5 15.5l2 2", null, "2"};
    static final String[] FILM = {"M3 4.5h18v15H3ZM7.5 4.5v15M16.5 4.5v15M3 9h4.5M3 15h4.5M16.5 9H21M16.5 15H21", null,
            "1.9"};
    static final String[] GLOBE = {"M12 2.5a9.5 9.5 0 1 0 0 19 9.5 9.5 0 0 0 0-19M2.5 12h19M12 2.5c2.6 2.6 3.9 5.8 3.9"
            + " 9.5s-1.3 6.9-3.9 9.5c-2.6-2.6-3.9-5.8-3.9-9.5S9.4 5.1 12 2.5", null, "1.8"};
    static final String[] RESTORE = {"M4 12a8 8 0 1 0 2.3-5.6M4 4v4.5h4.5", null, "2"};
    static final String[] PLUS = {"M12 5v14M5 12h14", null, "2.2"};
    static final String[] PLAY = {"M8.5 5.5v13l10.5-6.5Z", null, "1.8"};
    static final String[] APPS = {"M4 4h6v6H4ZM14 4h6v6h-6ZM4 14h6v6H4ZM14 14h6v6h-6Z", null, "1.9"};
}
