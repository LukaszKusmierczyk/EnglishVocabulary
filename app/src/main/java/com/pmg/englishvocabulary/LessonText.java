package com.pmg.englishvocabulary;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Iterator;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class LessonText {
    enum Part { ALL, QUESTION, ANSWER }

    private static final Pattern ANSWER_FIELD = Pattern.compile(
            ".*(answer|solution|explanation|rationale|feedback|response).*|(?:is)?correct.*|back|key");
    private static final Pattern INLINE_ANSWER = Pattern.compile(
            "(?i)\\b(?:(?:correct |sample |possible )?answer|solution|explanation)\\s*:");

    static String format(Object value) {
        return format(value, Part.ALL);
    }

    static String format(Object value, Part partToShow) {
        if (value == null || value == JSONObject.NULL) return "";
        StringBuilder text = new StringBuilder();
        if (value instanceof JSONArray) {
            JSONArray array = (JSONArray) value;
            for (int i = 0; i < array.length(); i++) {
                String part = format(array.opt(i), partToShow);
                if (part.isEmpty()) continue;
                if (text.length() > 0) text.append('\n');
                text.append("• ").append(part);
            }
        } else if (value instanceof JSONObject) {
            JSONObject object = (JSONObject) value;
            for (Iterator<String> it = object.keys(); it.hasNext();) {
                String key = it.next();
                Part child = partToShow;
                if (child != Part.ALL && ANSWER_FIELD.matcher(key.toLowerCase(Locale.ROOT)).matches()) {
                    if (child == Part.QUESTION) continue;
                    child = Part.ALL;
                }
                String part = format(object.opt(key), child);
                if (part.isEmpty()) continue;
                if (text.length() > 0) text.append('\n');
                String label = label(key);
                if (!label.isEmpty()) text.append(label).append("  ");
                text.append(part);
            }
        } else {
            String raw = value.toString().trim();
            if (partToShow == Part.ALL) return raw;
            Matcher marker = INLINE_ANSWER.matcher(raw);
            if (marker.find()) {
                return (partToShow == Part.QUESTION ? raw.substring(0, marker.start())
                        : raw.substring(marker.start())).trim();
            }
            return partToShow == Part.QUESTION ? raw : "";
        }
        return text.toString();
    }

    private static String label(String key) {
        switch (key.toLowerCase(Locale.ROOT)) {
            case "en": case "english": case "sentence": case "sentenceen":
            case "phrase": case "collocation": case "example": case "text": return "";
            case "pl": case "polish": case "translation": case "translationpl":
            case "meaningpl": case "sentencepl": return "Translation";
            case "definition": case "definitionen": case "englishdefinition": return "Definition";
            case "question": case "front": case "prompt": return "Question";
            case "answer": case "back": case "correctanswer": return "Answer";
            case "type": return "Type";
            case "hint": return "Hint";
            case "options": return "Options";
            case "explanation": return "Explanation";
            case "instruction": return "Instructions";
            default: return key.replace('_', ' ').replaceAll("([a-z])([A-Z])", "$1 $2");
        }
    }
}
