package digital.yoit.postit.android;

import android.graphics.Color;

final class NoteTheme {
    static final String[] IDS = {"sunny", "blush", "mint", "sky", "lilac", "night", "custom"};
    static final String[] LABELS = {"Sunny", "Blush", "Mint", "Sky", "Lilac", "Night", "Custom"};

    private static final String[] PAPERS = {
        "#FFF1A8", "#FFD8E5", "#CFF4DF", "#D6EDFF", "#E7DCFF", "#30344A"
    };
    private static final String[] ACCENTS = {
        "#F4B942", "#EE8FAF", "#6DC49A", "#78B6E5", "#AA8BE3", "#8C92D9"
    };
    private static final String[] INKS = {
        "#493B18", "#542B3B", "#214738", "#23435A", "#3D2F5A", "#F7F1FF"
    };

    private NoteTheme() {}

    static int indexOf(String id) {
        for (int i = 0; i < IDS.length; i++) if (IDS[i].equals(id)) return i;
        return 0;
    }

    static int paper(String id, String customColor) {
        int index = indexOf(id);
        return index == 6 ? parse(customColor, Color.rgb(255, 241, 168)) : Color.parseColor(PAPERS[index]);
    }

    static int accent(String id, String customAccent) {
        int index = indexOf(id);
        return index == 6 ? parse(customAccent, Color.rgb(244, 185, 66)) : Color.parseColor(ACCENTS[index]);
    }

    static int ink(String id, String customColor) {
        int index = indexOf(id);
        if (index != 6) return Color.parseColor(INKS[index]);
        int paper = paper(id, customColor);
        double luminance = (0.299 * Color.red(paper) + 0.587 * Color.green(paper) + 0.114 * Color.blue(paper)) / 255.0;
        return luminance > 0.58 ? Color.rgb(62, 53, 42) : Color.WHITE;
    }

    static int parse(String value, int fallback) {
        try {
            return Color.parseColor(value);
        } catch (Exception ignored) {
            return fallback;
        }
    }

    static String hex(int color) {
        return String.format("#%06X", 0xFFFFFF & color);
    }
}
