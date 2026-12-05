package io.github.badr375.novatv;

/** Which clock pattern to ask the locale for. Pure Java, unit-tested. */
final class ClockText {
    static final String AUTO = "auto";
    static final String H12 = "12";
    static final String H24 = "24";

    private ClockText() {
    }

    /** The time skeleton for DateFormat.getBestDateTimePattern: the setting wins, else the TV's own choice. */
    static String timeSkeleton(String mode, boolean system24) {
        boolean use24 = H24.equals(mode) || (!H12.equals(mode) && system24);
        return use24 ? "Hmm" : "hmma";
    }

    static final String DATE_SKELETON = "EEEEdMMMM";
}
