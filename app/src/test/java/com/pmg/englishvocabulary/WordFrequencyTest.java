package com.pmg.englishvocabulary;

import org.junit.Test;
import java.io.FileInputStream;
import static org.junit.Assert.*;

public class WordFrequencyTest {
    @Test public void scaleUsesOccurrencesPerMillion() {
        int[] lower = {0, 6, 16, 51, 153, 510, 1530, 5100, 15300, 51000};
        for (int i = 0; i < lower.length; i++) {
            assertEquals(i + 1, WordFrequency.score(lower[i]));
            if (i > 0) assertEquals(i, WordFrequency.score(lower[i] - 1));
        }
        assertEquals(10, WordFrequency.score(Integer.MAX_VALUE));
    }

    @Test public void readsPackagedDataAndNormalizesKindleWords() throws Exception {
        WordFrequency list = new WordFrequency(new FileInputStream("src/main/assets/subtlex-us.tsv"));
        assertEquals(0, list.count("unknown-test-word"));
        assertEquals(2011, list.count("Colour"));
        assertEquals(list.count("color"), list.count("colour"));
        assertEquals(list.count("count"), list.count("count (1)"));
        assertEquals(4, WordFrequency.score(list.count("predicament")));
        assertEquals(2, WordFrequency.score(list.count("monocle")));
    }
}
