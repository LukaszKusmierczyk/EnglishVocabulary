package com.pmg.englishvocabulary;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.database.sqlite.SQLiteException;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.security.GeneralSecurityException;

final class SingleLesson {
    interface Listener {
        void changed(long id, boolean regenerated, boolean success);
    }

    private static Listener listener;
    private static long current = -1;

    static void listen(Listener screen) { listener = screen; }
    static boolean running() { return current != -1; }
    static boolean pending(long id) { return current == id; }

    static void confirm(Activity screen, long id, String word, boolean regenerate) {
        new AlertDialog.Builder(screen)
                .setTitle((regenerate ? "Regenerate" : "Generate") + " • " + word)
                .setMessage("Send the prompt and only this word with its context to OpenAI? This is a paid Responses API request, regardless of the minimum score."
                        + (regenerate ? "\n\nYour current lesson will be replaced only after the new lesson passes validation." : ""))
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Generate", (dialog, which) -> start(screen.getApplicationContext(), id, regenerate))
                .show();
    }

    private static void start(Context app, long id, boolean regenerate) {
        if (running() || LessonJob.running()) {
            Toast.makeText(app, "Another request is in progress. Try again shortly.", Toast.LENGTH_SHORT).show();
            return;
        }
        current = id;
        if (listener != null) listener.changed(id, regenerate, false);
        new Thread(() -> {
            String error = generate(app, id, regenerate);
            new Handler(Looper.getMainLooper()).post(() -> {
                current = -1;
                if (error != null) Toast.makeText(app, error, Toast.LENGTH_LONG).show();
                if (listener != null) listener.changed(id, regenerate, error == null);
            });
        }, "SingleLesson").start();
    }

    private static String generate(Context app, long id, boolean regenerate) {
        try (VocabularyDatabase db = new VocabularyDatabase(app)) {
            if (db.batchWordIds().contains(id)) return "This word is already in a pending batch.";
            JSONObject word = db.singleWord(id, regenerate);
            if (word == null) return "The word status has changed. Reopen Vocabulary.";
            String[] config = new OpenAISettings(app).read();
            if (config == null) return "Save your API key and model in Settings → OpenAI.";
            JSONObject body = db.payload(config[0]).body(new JSONArray().put(word));
            JSONObject response = new BatchApi(config[1]).respond(body);
            String lesson = BatchPayload.Results.single(response, word);
            if (lesson == null) return "The lesson was incomplete or did not match the word. No changes were saved.";
            db.saveSingle(id, lesson, response.getString("id"));
            return null;
        } catch (BatchApi.HttpError e) {
            if (e.code == 401 || e.code == 403) return "Check your API key and access to the Responses API.";
            if (e.code == 429) return "OpenAI limit reached. Check your account limits.";
            return "OpenAI HTTP " + e.code + ". Check the model and settings.";
        } catch (GeneralSecurityException e) {
            return "Could not read the API key. Check Settings → OpenAI.";
        } catch (IOException e) {
            return "Connection or read error. The lesson was not saved.";
        } catch (JSONException e) {
            return "Invalid response. No changes were saved.";
        } catch (IllegalArgumentException e) {
            return "Add {{words_json}} in Settings → Prompt.";
        } catch (SQLiteException e) {
            return "Database error. No changes were saved.";
        }
    }
}
