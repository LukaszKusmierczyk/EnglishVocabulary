package com.pmg.englishvocabulary;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

public class LessonTextTest {
    @Test public void showsNestedLessonContent() throws Exception {
        JSONArray content = new JSONArray()
                .put(new JSONObject().put("front", "ship").put("back", "statek"))
                .put(new JSONObject().put("question", "Choose").put("options",
                        new JSONArray().put("ship").put("boat")).put("answer", "boat"))
                .put(new JSONObject().put("en", "A ship.").put("pl", "Statek."));
        String text = LessonText.format(content);
        assertTrue(text.contains("Question  ship"));
        assertTrue(text.contains("Answer  statek"));
        assertTrue(text.contains("Answer  boat"));
        assertTrue(text.contains("A ship."));
        assertTrue(text.contains("Translation  Statek."));
        assertFalse(text.contains("{"));
    }

    @Test public void skipsEmptySections() {
        assertEquals("", LessonText.format(JSONObject.NULL));
        assertEquals("", LessonText.format(new JSONArray()));
        assertEquals("• first\n• second", LessonText.format(new JSONArray().put("first").put("second")));
    }
}
