package com.pmg.englishvocabulary;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

final class WordFrequency {
    static final int DEFAULT_THRESHOLD = 4;
    // Lower bounds for scores 2..10, in occurrences per million tokens.
    private static final double[] LIMITS = {0.1, 0.3, 1, 3, 10, 30, 100, 300, 1000};
    private final Map<String, Integer> counts = new HashMap<>(100000);

    WordFrequency(InputStream input) throws IOException {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                int tab = line.indexOf('\t');
                counts.put(line.substring(0, tab), Integer.parseInt(line.substring(tab + 1)));
            }
        }
        if (counts.isEmpty()) throw new IOException("Empty frequency list");
    }

    int count(String stem) {
        String key = stem.toLowerCase(Locale.ROOT).trim().replaceFirst(" \\([0-9]+\\)$", "");
        // Only normalize for lookup; keep the original Kindle entry intact.
        switch (key) {
            case "colour": key = "color"; break;
            case "fibre": key = "fiber"; break;
            case "scandalise": key = "scandalize"; break;
            case "draughty": key = "drafty"; break;
            case "acknowledgement": key = "acknowledgment"; break;
            case "centre": key = "center"; break;
            case "honour": key = "honor"; break;
            case "favour": key = "favor"; break;
            case "labour": key = "labor"; break;
            case "behaviour": key = "behavior"; break;
            case "defence": key = "defense"; break;
            case "recognise": key = "recognize"; break;
            case "realise": key = "realize"; break;
            case "organisation": key = "organization"; break;
            case "theatre": key = "theater"; break;
            case "neighbour": key = "neighbor"; break;
        }
        Integer n = counts.get(key);
        return n == null ? 0 : n;
    }

    static int score(int count) {
        int value = 1;
        for (double limit : LIMITS) {
            if (count < limit * 51) break;
            value++;
        }
        return value;
    }
}
