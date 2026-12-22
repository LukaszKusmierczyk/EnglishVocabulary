package com.pmg.englishvocabulary;

import org.json.JSONArray;
import org.json.JSONObject;
import java.util.regex.Pattern;

final class Flashcard {
    final String question, answer;
    Flashcard(String q, String a) { question = q; answer = a; }

    private static String field(JSONObject obj, String... names) {
        if (obj != null) for (String name : names) {
            String text = LessonText.format(obj.opt(name));
            if (!text.isEmpty()) return text;
        }
        return "";
    }

    static String meaning(JSONObject lesson) {
        JSONArray meanings = lesson.optJSONArray("meanings");
        Object first = meanings == null ? null : meanings.opt(0);
        String definition = field(meanings == null ? null : meanings.optJSONObject(0),
                "definition", "definitionEn", "definitionEN", "englishDefinition", "en", "english", "meaning");
        return definition.isEmpty() ? LessonText.format(first) : definition;
    }

    static Flashcard from(JSONObject lesson, int index) {
        JSONArray cards = lesson.optJSONArray("flashcards");
        JSONObject card = cards == null ? null : cards.optJSONObject(index);
        String q = field(card, "front","question","prompt","cue","frontText","sentenceWithGap","cloze");
        String a = field(card, "back","answer","solution","response","backText","correctAnswer");
        if (!q.isEmpty() && !a.isEmpty()) return new Flashcard(q,a);
        String word = lesson.optString("word");
        String translation = meaning(lesson);
        if (index == 0) return new Flashcard(word, translation);
        if (index == 2 && !word.isEmpty()) {
            Pattern pattern = Pattern.compile("(?iu)\\b" + Pattern.quote(word) + "\\b");
            JSONArray examples = lesson.optJSONArray("examples");
            for (int i=0; examples != null && i<examples.length(); i++) {
                String sentence = field(examples.optJSONObject(i), "en","english","sentence","sentenceEN","example");
                if (examples.opt(i) instanceof String) sentence = examples.optString(i);
                if (pattern.matcher(sentence).find()) return new Flashcard(pattern.matcher(sentence).replaceAll("____"), word);
            }
            return new Flashcard("Make a sentence with “" + word + "”.",
                    examples == null ? translation : LessonText.format(examples.opt(0)));
        }
        return new Flashcard("Which word matches this definition?\n" + translation, word);
    }
}
