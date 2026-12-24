package com.pmg.englishvocabulary;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.database.sqlite.SQLiteStatement;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Locale;

final class VocabularyDatabase extends SQLiteOpenHelper {
    private static final int WORDS_PER_REQUEST = 10;
    private static final String WORDS_PLACEHOLDER = "{{words_json}}";
    private final Context appContext;
    private static WordFrequency frequency;
    private static final String GENERATED_COLUMN =
            "generated BOOLEAN NOT NULL DEFAULT 0 CHECK (generated IN (0, 1))";
    private static final String CREATE_SETTINGS =
            "CREATE TABLE settings (name TEXT PRIMARY KEY NOT NULL, value TEXT NOT NULL)";
    private static final String CREATE_DELETED_WORDS =
            "CREATE TABLE deleted_words (stem TEXT PRIMARY KEY NOT NULL)";
    private static final String KINDLE_QUERY =
            "SELECT w.stem, l.usage FROM WORDS w LEFT JOIN LOOKUPS l ON w.id = l.word_key " +
            "WHERE w.lang = 'en' COLLATE NOCASE AND w.stem IS NOT NULL ORDER BY l.rowid";
    private static final String WORD_CONTEXT =
            "SELECT w.id, w.stem, (SELECT e.usage FROM examples e WHERE e.stem = w.stem " +
            "ORDER BY e.id LIMIT 1) FROM words w ";
    private static final String PENDING_WORDS = WORD_CONTEXT +
            "WHERE w.generated = 0 AND w.score >= ? ORDER BY w.id";

    VocabularyDatabase(Context context) {
        super(context, "vocabulary.db", null, 10);
        appContext = context.getApplicationContext();
    }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL(CREATE_SETTINGS);
        db.execSQL(CREATE_DELETED_WORDS);
        createVocabularyTables(db);
        createLessonTables(db);
        addScores(db);
        StudyStore.create(db);
    }

    private static void createLessonTables(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE lessons (word_id INTEGER PRIMARY KEY REFERENCES words(id), " +
                "lesson_json TEXT NOT NULL, batch_id TEXT NOT NULL, created_at INTEGER NOT NULL)");
        db.execSQL("CREATE TABLE lesson_job (singleton INTEGER PRIMARY KEY CHECK(singleton=1), " +
                "file_id TEXT, batch_id TEXT, expected TEXT, status TEXT NOT NULL)");
        db.execSQL("INSERT INTO lesson_job(singleton,status) VALUES(1,'')");
    }

    private static void createVocabularyTables(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE words (id INTEGER PRIMARY KEY, stem TEXT NOT NULL UNIQUE, imported_at INTEGER, " +
                GENERATED_COLUMN + ")");
        db.execSQL("CREATE TABLE examples (id INTEGER PRIMARY KEY, stem TEXT NOT NULL REFERENCES words(stem), " +
                "usage TEXT NOT NULL, UNIQUE(stem, usage))");
    }

    @Override public void onConfigure(SQLiteDatabase db) {
        db.setForeignKeyConstraintsEnabled(true);
    }

    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 2) db.execSQL("ALTER TABLE words ADD COLUMN imported_at INTEGER");
        if (oldVersion < 3) db.execSQL(CREATE_SETTINGS);
        if (oldVersion < 4) db.execSQL("ALTER TABLE words ADD COLUMN " + GENERATED_COLUMN);
        if (oldVersion < 5) {
            // Preserve the original insertion order and keep foreign keys enabled.
            db.execSQL("ALTER TABLE examples RENAME TO old_examples");
            db.execSQL("ALTER TABLE words RENAME TO old_words");
            createVocabularyTables(db);
            db.execSQL("INSERT INTO words (id, stem, imported_at, generated) SELECT rowid, stem, imported_at, generated FROM old_words");
            db.execSQL("INSERT INTO examples (id, stem, usage) SELECT rowid, stem, usage FROM old_examples");
            db.execSQL("DROP TABLE old_examples");
            db.execSQL("DROP TABLE old_words");
        }
        if (oldVersion < 6) createLessonTables(db);
        if (oldVersion < 7) addScores(db);
        if (oldVersion < 8) StudyStore.create(db);
        if (oldVersion < 9) translateJobStatus(db);
        if (oldVersion < 10) db.execSQL(CREATE_DELETED_WORDS);
    }

    // Older builds stored rendered messages. Keep counts and batch IDs on upgrade.
    private static void translateJobStatus(SQLiteDatabase db) {
        String status;
        try (Cursor row = db.rawQuery("SELECT status FROM lesson_job", null)) {
            if (!row.moveToFirst() || row.getString(0).isEmpty()) return;
            status = row.getString(0);
        }
        status = status.replace("Sprawdź klucz i uprawnienia Files oraz Batches.", "Check your API key and access to Files and Batches.");
        status = status.replace("Sprawdź projekt, limity i dostęp do modelu.", "Check your project, usage limits, and model access.");
        status = status.replace("Nie można odczytać klucza. Sprawdź Settings → OpenAI.", "Could not read the API key. Check Settings → OpenAI.");
        status = status.replace("Błąd połączenia lub odczytu danych. Spróbuj ponownie.", "Could not connect or read the data. Try again.");
        status = status.replace("Nieprawidłowa odpowiedź OpenAI. Spróbuj ponownie.", "Invalid response from OpenAI. Try again.");
        status = status.replace("Dodaj {{words_json}} w Settings → Prompt.", "Add {{words_json}} in Settings → Prompt.");
        status = status.replace("Zapisz klucz API i model w Settings → OpenAI.", "Save your API key and model in Settings → OpenAI.");
        status = status.replace("Nie ma słów do wygenerowania.", "No words are eligible for generation.");
        status = status.replace("Przesłano plik. Sprawdzam utworzenie zadania…", "File uploaded. Checking batch submission…");
        status = status.replace("Odrzucono zadanie.", "Batch rejected.");
        status = status.replace("Brak potwierdzenia zadania. Sprawdź Batches w OpenAI. Plik: ", "Batch not confirmed. Check Batches in OpenAI. File: ");
        status = status.replace("Zapisano lekcje: ", "Lessons saved: ");
        status = status.replace(" Brakuje: ", " Missing: ");
        status = status.replace(". Sprawdź zadanie ", ". Check batch ");
        status = status.replace(" w OpenAI.", " in OpenAI.");
        status = status.replace(" • Paczki: ", " • Requests: ");
        status = status.replace(", błędy: ", ", errors: ");
        status = status.replace("\nAutomatyczne sprawdzanie niedostępne. Użyj Check Status.", "\nAutomatic checks unavailable. Tap Check Status.");
        db.execSQL("UPDATE lesson_job SET status=?", new Object[]{status});
    }

    private WordFrequency frequencies() {
        synchronized (VocabularyDatabase.class) {
            if (frequency == null) {
                try {
                    frequency = new WordFrequency(appContext.getAssets().open("subtlex-us.tsv"));
                } catch (IOException e) {
                    throw new android.database.sqlite.SQLiteException("Cannot load SUBTLEX-US", e);
                }
            }
            return frequency;
        }
    }

    private void addScores(SQLiteDatabase db) {
        db.execSQL("ALTER TABLE words ADD COLUMN score INTEGER NOT NULL DEFAULT 1 CHECK(score BETWEEN 1 AND 10)");
        db.execSQL("ALTER TABLE words ADD COLUMN frequency_count INTEGER NOT NULL DEFAULT 0");
        try (Cursor rows = db.rawQuery("SELECT id,stem FROM words ORDER BY id", null);
             SQLiteStatement update = db.compileStatement("UPDATE words SET score=?,frequency_count=? WHERE id=?")) {
            while (rows.moveToNext()) {
                int count = frequencies().count(rows.getString(1));
                update.bindLong(1, WordFrequency.score(count));
                update.bindLong(2, count);
                update.bindLong(3, rows.getLong(0));
                update.executeUpdateDelete();
            }
        }
    }

    boolean deleteWord(long id, String stem) throws JSONException {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            if (LessonJob.running() || SingleLesson.pending(id) || batchWordIds().contains(id))
                return false;
            String[] key = {Long.toString(id)};
            for (String table : new String[]{"reviews", "cards", "studying", "lessons"})
                db.delete(table, "word_id=?", key);
            db.delete("examples", "stem=?", new String[]{stem});
            if (db.delete("words", "id=? AND stem=?", new String[]{key[0], stem}) != 1)
                return false;
            db.execSQL("INSERT OR IGNORE INTO deleted_words(stem) VALUES(?)", new Object[]{stem});
            // A stale notification must never point to a different word after import.
            db.execSQL("INSERT OR REPLACE INTO settings(name,value) VALUES('last_deleted_id'," +
                    "MAX(?, COALESCE((SELECT CAST(value AS INTEGER) FROM settings WHERE name='last_deleted_id'),0)))",
                    new Object[]{id});
            db.setTransactionSuccessful();
            return true;
        } finally {
            db.endTransaction();
        }
    }

    void saveScore(long wordId, int score) {
        if (score < 1 || score > 10) throw new IllegalArgumentException();
        getWritableDatabase().execSQL("UPDATE words SET score=? WHERE id=?", new Object[]{score, wordId});
        LearningStats.changed();
    }

    int threshold() {
        try (Cursor row = getReadableDatabase().rawQuery(
                "SELECT value FROM settings WHERE name='minimum_score'", null)) {
            return row.moveToFirst() ? row.getInt(0) : WordFrequency.DEFAULT_THRESHOLD;
        }
    }

    void saveThreshold(int minimum) {
        if (minimum < 1 || minimum > 10) throw new IllegalArgumentException();
        getWritableDatabase().execSQL("INSERT OR REPLACE INTO settings(name,value) VALUES('minimum_score',?)",
                new Object[]{minimum});
        LearningStats.changed();
    }

    int[] pendingCounts() {
        int[] counts = new int[11];
        try (Cursor rows = getReadableDatabase().rawQuery(
                "SELECT score,COUNT(*) FROM words WHERE generated=0 GROUP BY score", null)) {
            while (rows.moveToNext()) counts[rows.getInt(0)] = rows.getInt(1);
        }
        for (int i = 9; i >= 1; i--) counts[i] += counts[i + 1];
        return counts;
    }

    BatchPayload payload(String model) throws IOException {
        String template = getPrompt();
        if (!template.contains(WORDS_PLACEHOLDER)) {
            throw new IllegalArgumentException("The prompt must contain " + WORDS_PLACEHOLDER);
        }
        return new BatchPayload(model, template);
    }

    private static JSONObject word(Cursor row) throws JSONException {
        return new JSONObject().put("id", row.getLong(0)).put("word", row.getString(1))
                .put("context", row.isNull(2) ? JSONObject.NULL : row.getString(2));
    }

    Set<Long> batchWordIds() throws JSONException {
        Set<Long> ids = new HashSet<>();
        try (Cursor row = getReadableDatabase().rawQuery("SELECT expected FROM lesson_job", null)) {
            if (!row.moveToFirst() || row.isNull(0)) return ids;
            JSONObject groups = new JSONObject(row.getString(0));
            for (Iterator<String> it = groups.keys(); it.hasNext();) {
                JSONObject words = groups.getJSONObject(it.next());
                for (Iterator<String> keys = words.keys(); keys.hasNext();) ids.add(Long.valueOf(keys.next()));
            }
        }
        return ids;
    }

    JSONObject singleWord(long id, boolean regenerate) throws JSONException {
        try (Cursor row = getReadableDatabase().rawQuery(WORD_CONTEXT + "WHERE w.id=? AND w.generated=?",
                new String[]{Long.toString(id), regenerate ? "1" : "0"})) {
            return row.moveToFirst() ? word(row) : null;
        }
    }

    void saveSingle(long wordId, String json, String responseId) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            db.execSQL("INSERT OR REPLACE INTO lessons(word_id,lesson_json,batch_id,created_at) VALUES(?,?,?,?)",
                    new Object[]{wordId, json, responseId, System.currentTimeMillis()});
            db.execSQL("UPDATE words SET generated=1 WHERE id=?", new Object[]{wordId});
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        LearningStats.changed();
        StudyReminder.clear(appContext, wordId);
        StudyReminder.schedule(appContext);
    }

    BatchPayload prepareLessonPrompts(String model) throws IOException, JSONException {
        BatchPayload prompts = payload(model);
        try (Cursor rows = getReadableDatabase().rawQuery(PENDING_WORDS, new String[]{String.valueOf(threshold())})) {
            JSONArray words = new JSONArray();
            while (rows.moveToNext()) {
                words.put(word(rows));
                if (words.length() == WORDS_PER_REQUEST) {
                    prompts.add(words);
                    words = new JSONArray();
                }
            }
            if (words.length() > 0) prompts.add(words);
        }
        return prompts;
    }

    String getLesson(long wordId) {
        try (Cursor row = getReadableDatabase().rawQuery(
                "SELECT l.lesson_json FROM lessons l JOIN words w ON w.id=l.word_id " +
                        "WHERE w.generated=1 AND w.id=?", new String[]{Long.toString(wordId)})) {
            return row.moveToFirst() ? row.getString(0) : null;
        }
    }

    void finishJob(String batchId, Map<Long, String> lessons, String status) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            long now = System.currentTimeMillis();
            for (Map.Entry<Long, String> entry : lessons.entrySet()) {
                db.execSQL("INSERT INTO lessons(word_id,lesson_json,batch_id,created_at) VALUES(?,?,?,?)",
                        new Object[]{entry.getKey(), entry.getValue(), batchId, now});
                db.execSQL("UPDATE words SET generated=1 WHERE id=?", new Object[]{entry.getKey()});
            }
            db.execSQL("UPDATE lesson_job SET file_id=NULL,batch_id=NULL,expected=NULL,status=?",
                    new Object[]{status});
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        LearningStats.changed();
        StudyReminder.schedule(appContext);
    }

    enum SortColumn { WORD, IMPORTED, GENERATED, SCORE }

    Cursor getWords(SortColumn column, boolean descending) {
        String direction = descending ? " DESC" : " ASC";
        String order;
        switch (column) {
            case SCORE:
                order = "score" + direction + ", stem ASC";
                break;
            case IMPORTED:
                order = "imported_at IS NULL, imported_at" + direction + ", stem ASC";
                break;
            case GENERATED:
                order = "generated" + direction + ", learning_started" + direction + ", stem ASC";
                break;
            default:
                order = "stem" + direction;
        }
        return getReadableDatabase().rawQuery(
                "SELECT stem, imported_at, generated, score, frequency_count, id, " +
                "s.started IS NOT NULL AS learning_started FROM words w " +
                "LEFT JOIN studying s ON s.word_id=w.id ORDER BY " + order, null);
    }

    String getPrompt() throws IOException {
        try (Cursor cursor = getReadableDatabase().rawQuery(
                "SELECT value FROM settings WHERE name = 'prompt'", null)) {
            if (cursor.moveToFirst()) return cursor.getString(0);
        }
        try (InputStreamReader reader = new InputStreamReader(
                appContext.getAssets().open("default-prompt.txt"), StandardCharsets.UTF_8)) {
            StringBuilder text = new StringBuilder();
            char[] buffer = new char[2048];
            int count;
            while ((count = reader.read(buffer)) != -1) text.append(buffer, 0, count);
            return text.toString();
        }
    }

    void savePrompt(String prompt) {
        getWritableDatabase().execSQL(
                "INSERT OR REPLACE INTO settings (name, value) VALUES ('prompt', ?)",
                new Object[]{prompt});
    }

    int importKindle(File cache, InputStream input) throws IOException {
        if (input == null) throw new IOException("Cannot open file");
        // Document providers may return a stream without a seekable file path.
        File copy = File.createTempFile("kindle-", ".db", cache);
        try {
            try (FileOutputStream output = new FileOutputStream(copy)) {
                byte[] buffer = new byte[32768];
                int size;
                while ((size = input.read(buffer)) != -1) output.write(buffer, 0, size);
            }
            try (SQLiteDatabase source = SQLiteDatabase.openDatabase(copy.getPath(), null,
                    SQLiteDatabase.OPEN_READONLY | SQLiteDatabase.NO_LOCALIZED_COLLATORS);
                 Cursor rows = source.rawQuery(KINDLE_QUERY, null)) {
                return save(rows);
            }
        } finally {
            SQLiteDatabase.deleteDatabase(copy);
        }
    }

    private int save(Cursor rows) {
        SQLiteDatabase db = getWritableDatabase();
        int added = 0;
        db.beginTransaction();
        try (SQLiteStatement word = db.compileStatement("INSERT OR IGNORE INTO words (stem, imported_at, score, frequency_count, id) VALUES (?, ?, ?, ?, ?)");
             SQLiteStatement example = db.compileStatement("INSERT OR IGNORE INTO examples (stem, usage) VALUES (?, ?)")) {
            Set<String> deleted = new HashSet<>();
            try (Cursor excluded = db.rawQuery("SELECT stem FROM deleted_words", null)) {
                while (excluded.moveToNext()) deleted.add(excluded.getString(0));
            }
            word.bindLong(2, System.currentTimeMillis());
            long nextId = android.database.DatabaseUtils.longForQuery(db,
                    "SELECT MAX(COALESCE((SELECT MAX(id) FROM words),0), COALESCE(" +
                    "(SELECT CAST(value AS INTEGER) FROM settings WHERE name='last_deleted_id'),0)) + 1", null);
            while (rows.moveToNext()) {
                String stem = rows.getString(0).trim().toLowerCase(Locale.ROOT);
                if (stem.isEmpty() || deleted.contains(stem)) continue;
                word.bindString(1, stem);
                int count = frequencies().count(stem);
                word.bindLong(3, WordFrequency.score(count));
                word.bindLong(4, count);
                word.bindLong(5, nextId + added);
                added += word.executeUpdateDelete();
                if (!rows.isNull(1)) {
                    String usage = rows.getString(1).trim();
                    if (!usage.isEmpty()) {
                        example.bindString(1, stem);
                        example.bindString(2, usage);
                        example.executeInsert();
                    }
                }
            }
            db.setTransactionSuccessful();
            return added;
        } finally {
            db.endTransaction();
        }
    }
}
