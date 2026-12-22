package com.pmg.englishvocabulary;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteFullException;
import android.database.sqlite.SQLiteException;
import android.util.Log;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.util.Collections;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class LessonJob extends JobService {
    private static final int JOB_ID = 101;
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static boolean busy;
    private static Runnable listener;
    private JobParameters current;

    static void listen(Runnable callback) { listener = callback; }
    static boolean running() { return busy; }

    static void forgetUnconfirmed(Context context, String file) {
        if (file != null) run(context, false, null, file);
    }

    @Override public boolean onStartJob(JobParameters params) {
        if (busy || SingleLesson.running()) return false;
        current = params;
        run(this, false, () -> {
            if (current == params) {
                current = null;
                jobFinished(params, false);
            }
        });
        return true;
    }

    @Override public boolean onStopJob(JobParameters params) {
        current = null;
        return false;
    }

    static void run(Context context, boolean submit, Runnable done) {
        run(context, submit, done, null);
    }

    private static void run(Context context, boolean submit, Runnable done, String forgetFile) {
        if (busy || SingleLesson.running()) return;
        busy = true;
        Context app = context.getApplicationContext();
        if (listener != null) listener.run();
        WORKER.execute(() -> {
            try (VocabularyDatabase helper = new VocabularyDatabase(app)) {
                SQLiteDatabase db = helper.getWritableDatabase();
                try {
                    if (forgetFile == null) {
                        execute(app, helper, db, submit);
                    } else {
                        db.execSQL("UPDATE lesson_job SET file_id=NULL,expected=NULL,status='' " +
                                "WHERE file_id=? AND batch_id IS NULL", new Object[]{forgetFile});
                    }
                } catch (BatchApi.HttpError e) {
                    message(db, "OpenAI HTTP " + e.code + ". " + (e.code == 401 || e.code == 403
                            ? "Sprawdź klucz i uprawnienia Files oraz Batches."
                            : "Sprawdź projekt, limity i dostęp do modelu."));
                } catch (GeneralSecurityException e) {
                    message(db, "Nie można odczytać klucza. Sprawdź Settings → OpenAI.");
                } catch (IOException e) {
                    message(db, "Błąd połączenia lub odczytu danych. Spróbuj ponownie.");
                } catch (JSONException e) {
                    message(db, "Nieprawidłowa odpowiedź OpenAI. Spróbuj ponownie.");
                } catch (IllegalArgumentException e) {
                    message(db, "Dodaj {{words_json}} w Settings → Prompt.");
                }
                try (Cursor row = db.rawQuery("SELECT file_id FROM lesson_job", null)) {
                    if (row.moveToFirst() && row.isNull(0)) app.getSystemService(JobScheduler.class).cancel(JOB_ID);
                }
            } catch (RuntimeException e) {
                logFailure("Batch", e);
                String reason = e instanceof SQLiteFullException ? "Brak miejsca na zapis lekcji."
                        : e instanceof SQLiteException ? "Błąd lokalnej bazy danych."
                        : "Błąd obsługi Batch API (" + e.getClass().getSimpleName() + ").";
                MAIN.post(() -> android.widget.Toast.makeText(app, reason,
                        android.widget.Toast.LENGTH_LONG).show());
            } finally {
                MAIN.post(() -> {
                    busy = false;
                    if (done != null) done.run();
                    if (listener != null) listener.run();
                });
            }
        });
    }

    private static void message(SQLiteDatabase db, String text) {
        db.execSQL("UPDATE lesson_job SET status=?", new Object[]{text});
    }

    private static void execute(Context app, VocabularyDatabase helper, SQLiteDatabase db, boolean submit)
            throws IOException, JSONException, GeneralSecurityException {
        String file, batchId, expected;
        try (Cursor row = db.rawQuery("SELECT file_id,batch_id,expected FROM lesson_job", null)) {
            row.moveToFirst();
            file = row.getString(0);
            batchId = row.getString(1);
            expected = row.getString(2);
        }
        if (file == null && !submit) return;
        String[] config = new OpenAISettings(app).read();
        if (config == null) {
            message(db, "Zapisz klucz API i model w Settings → OpenAI.");
            return;
        }
        BatchApi api = new BatchApi(config[1]);
        JSONObject batch;
        boolean scheduled;
        if (file == null) {
            BatchPayload payload = helper.prepareLessonPrompts(config[0]);
            if (payload.expected.length() == 0) {
                message(db, "Nie ma słów do wygenerowania.");
                return;
            }
            file = api.upload(payload.jsonl);
            expected = payload.expected.toString();
            db.execSQL("UPDATE lesson_job SET file_id=?,expected=?,status=?",
                    new Object[]{file, expected, "Przesłano plik. Sprawdzam utworzenie zadania…"});
            // Persist the upload before attempting background work or a billable request.
            scheduled = schedule(app);
            try {
                batch = api.create(file);
            } catch (BatchApi.HttpError e) {
                if (e.code >= 400 && e.code < 500 && e.code != 408) {
                    helper.finishJob(null, Collections.emptyMap(), "Odrzucono zadanie.");
                }
                throw e;
            }
        } else {
            scheduled = schedule(app);
            batch = batchId == null ? api.find(file) : api.status(batchId);
            if (batch == null) {
                message(db, "Brak potwierdzenia zadania. Sprawdź Batches w OpenAI. Plik: " + file);
                return;
            }
        }

        String id = batch.getString("id");
        if (!file.equals(batch.getString("input_file_id"))) throw new JSONException("Wrong file");
        db.execSQL("UPDATE lesson_job SET batch_id=?", new Object[]{id});
        String state = batch.getString("status");
        switch (state) {
            case "completed": case "failed": case "expired": case "cancelled":
                JSONObject ids = new JSONObject(expected);
                BatchPayload.Results results = new BatchPayload.Results(ids);
                if (!batch.isNull("output_file_id")) api.download(batch.getString("output_file_id"), results);
                int saved = results.lessons.size();
                int total = BatchPayload.count(ids);
                String summary = "Zapisano lekcje: " + saved + "/" + total + " (" + state + ").";
                if (saved < total) {
                    summary += " Brakuje: " + (total - saved) + ". Sprawdź zadanie " + id + " w OpenAI.";
                }
                helper.finishJob(id, results.lessons, summary);
                return;
            default:
                JSONObject counts = batch.optJSONObject("request_counts");
                String progress = counts == null ? "" : " • Paczki: " + counts.optInt("completed")
                        + "/" + counts.optInt("total") + ", błędy: " + counts.optInt("failed");
                String hint = scheduled ? "" : "\nAutomatyczne sprawdzanie niedostępne. Użyj Check Status.";
                message(db, "OpenAI: " + state + progress + hint);
        }
    }

    private static void logFailure(String stage, RuntimeException error) {
        // Avoid logging exception messages, which may contain user data or HTTP headers.
        Log.e("LessonJob", stage + ": " + error.getClass().getSimpleName()
                + " " + java.util.Arrays.toString(error.getStackTrace()));
    }

    private static boolean schedule(Context context) {
        try {
            JobScheduler scheduler = context.getSystemService(JobScheduler.class);
            for (JobInfo job : scheduler.getAllPendingJobs()) if (job.getId() == JOB_ID) return true;
            JobInfo job = new JobInfo.Builder(JOB_ID, new ComponentName(context, LessonJob.class))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPersisted(true).setPeriodic(15 * 60 * 1000L).build();
            return scheduler.schedule(job) == JobScheduler.RESULT_SUCCESS;
        } catch (RuntimeException e) {
            logFailure("JobScheduler", e);
            return false;
        }
    }
}
