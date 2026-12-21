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
                .setMessage("Wysłać prompt i tylko to słowo z kontekstem do OpenAI? To płatne zapytanie Responses API, niezależne od progu Score."
                        + (regenerate ? "\n\nPoprzednia lekcja zostanie zastąpiona po sprawdzeniu nowej." : ""))
                .setNegativeButton("Anuluj", null)
                .setPositiveButton("Generuj", (dialog, which) -> start(screen.getApplicationContext(), id, regenerate))
                .show();
    }

    private static void start(Context app, long id, boolean regenerate) {
        if (running() || LessonJob.running()) {
            Toast.makeText(app, "Trwa inne zapytanie. Spróbuj za chwilę.", Toast.LENGTH_SHORT).show();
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
            if (db.batchWordIds().contains(id)) return "Słowo już czeka na wynik Batch API.";
            JSONObject word = db.singleWord(id, regenerate);
            if (word == null) return "Stan słowa się zmienił. Otwórz ponownie Vocabulary.";
            String[] config = new OpenAISettings(app).read();
            if (config == null) return "Zapisz klucz API i model w Settings → OpenAI.";
            JSONObject body = db.payload(config[0]).body(new JSONArray().put(word));
            JSONObject response = new BatchApi(config[1]).respond(body);
            String lesson = BatchPayload.Results.single(response, word);
            if (lesson == null) return "Niepełna lub niedopasowana lekcja. Nie zapisano zmian.";
            db.saveSingle(id, lesson, response.getString("id"));
            return null;
        } catch (BatchApi.HttpError e) {
            if (e.code == 401 || e.code == 403) return "Sprawdź klucz i dostęp do Responses API.";
            if (e.code == 429) return "Przekroczono limit OpenAI. Sprawdź limity konta.";
            return "OpenAI HTTP " + e.code + ". Sprawdź model i ustawienia.";
        } catch (GeneralSecurityException e) {
            return "Nie można odczytać klucza. Sprawdź Settings → OpenAI.";
        } catch (IOException e) {
            return "Błąd połączenia lub odczytu. Nie zapisano lekcji.";
        } catch (JSONException e) {
            return "Nieprawidłowa odpowiedź. Nie zapisano zmian.";
        } catch (IllegalArgumentException e) {
            return "Dodaj {{words_json}} w Settings → Prompt.";
        } catch (SQLiteException e) {
            return "Błąd bazy danych. Nie zapisano zmian.";
        }
    }
}
