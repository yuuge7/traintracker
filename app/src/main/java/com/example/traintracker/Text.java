package com.example.traintracker;

import java.text.Normalizer;
import java.util.Locale;

/** Text comparison that ignores case and diacritics, so "Pitesti" matches "Pitești". */
final class Text {

    private Text() {}

    static String fold(String value) {
        if (value == null) return "";
        return Normalizer.normalize(value, Normalizer.Form.NFD)
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "")
                .toLowerCase(Locale.ROOT)
                .trim();
    }
}
