package com.pmg.englishvocabulary;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

public class BatchPayloadTest {
    private JSONObject word(int id) throws Exception {
        return new JSONObject().put("id", id).put("word", "word" + id)
                .put("context", id == 1 ? "A \"quote\"\nnext line" : JSONObject.NULL);
    }

    private JSONObject lesson(int id) throws Exception {
        JSONObject lesson = word(id);
        for (String field : "lemma partOfSpeech ipa pronunciation cefrLevel mnemonic".split(" ")) {
            lesson.put(field, "text");
        }
        for (String field : "meanings examples collocations synonyms antonyms relatedWords flashcards exercises".split(" ")) {
            lesson.put(field, new JSONArray().put("one").put("two").put("three").put("four").put("five"));
        }
        return lesson.put("contextExplanation", JSONObject.NULL);
    }

    private String response(String request, String state, JSONArray items) throws Exception {
        JSONObject text = new JSONObject().put("type", "output_text")
                .put("text", new JSONObject().put("lessons", items).toString());
        JSONObject msg = new JSONObject().put("type","message").put("content",new JSONArray().put(text));
        JSONObject body = new JSONObject().put("status",state).put("output", new JSONArray()
                .put(new JSONObject().put("type","reasoning")).put(msg));
        return new JSONObject().put("custom_id",request).put("response",new JSONObject()
                .put("status_code",200).put("body",body)).toString();
    }

    @Test public void preparesJsonLinesAndMatchesUnorderedResults() throws Exception {
        BatchPayload payload = new BatchPayload("gpt-5.4-mini", "JSON\n{{words_json}}");
        JSONArray first = new JSONArray();
        for (int i=1;i<=10;i++) first.put(word(i));
        payload.add(first);
        payload.add(new JSONArray().put(word(11)));
        String[] lines = payload.jsonl.toString().split("\n");
        assertEquals(2, lines.length);
        assertEquals(11, BatchPayload.count(payload.expected));
        JSONObject line = new JSONObject(lines[0]);
        assertEquals("/v1/responses", line.getString("url"));
        assertEquals("JSON\n"+first, line.getJSONObject("body").getString("input"));
        BatchPayload.Results results = new BatchPayload.Results(new JSONObject(payload.expected.toString()));
        results.accept(response("words-11","completed",new JSONArray().put(lesson(11))));
        results.accept(response("words-1","completed",new JSONArray().put(lesson(4)).put(lesson(1))));
        assertEquals(3, results.lessons.size());
        assertTrue(results.lessons.containsKey(11L));
        assertEquals("word4", new JSONObject(results.lessons.get(4L)).getString("word"));
    }

    @Test public void singleResponseMatchesBatchContractAndRejectsBadReplacements() throws Exception {
        JSONObject input = word(1);
        JSONArray words = new JSONArray().put(input);
        BatchPayload payload = new BatchPayload("gpt-5.4-mini", "JSON\n{{words_json}}");
        payload.add(words);
        JSONObject body = payload.body(words);
        assertEquals(new JSONObject(payload.jsonl.toString()).getJSONObject("body").toString(), body.toString());
        assertEquals(1, new JSONArray(body.getString("input").substring(5)).length());
        JSONObject good = new JSONObject(response("words-1", "completed", new JSONArray().put(lesson(1))))
                .getJSONObject("response").getJSONObject("body");
        assertEquals("word1", new JSONObject(BatchPayload.Results.single(good, input)).getString("word"));
        assertNull(BatchPayload.Results.single(good, word(2)));
        assertNull(BatchPayload.Results.single(good, word(1).put("word", "another")));
        assertNull(BatchPayload.Results.single(good.put("status","incomplete"), input));
        JSONObject partial = new JSONObject(response("words-1", "completed", new JSONArray().put(word(1))))
                .getJSONObject("response").getJSONObject("body");
        assertNull(BatchPayload.Results.single(partial, input));
    }

    @Test public void ignoresErrorsAndIncompleteOrMismatchedLessons() throws Exception {
        BatchPayload payload = new BatchPayload("model", "{{words_json}}");
        payload.add(new JSONArray().put(word(1)));
        BatchPayload.Results results = new BatchPayload.Results(payload.expected);
        results.accept("not json");
        results.accept("{\"custom_id\":\"words-1\",\"response\":null}");
        results.accept(response("unknown","completed",new JSONArray().put(lesson(1))));
        results.accept(response("words-1","incomplete",new JSONArray().put(lesson(1))));
        results.accept(response("words-1","completed",new JSONArray().put(lesson(2))
                .put(lesson(1).put("word","other")).put(word(1)).put(lesson(1).put("examples",new JSONArray()))));
        assertTrue(results.lessons.isEmpty());
    }
}
