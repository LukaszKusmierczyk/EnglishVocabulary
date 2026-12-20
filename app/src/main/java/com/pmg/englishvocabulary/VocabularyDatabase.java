package com.pmg.englishvocabulary;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.database.sqlite.SQLiteStatement;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

final class VocabularyDatabase extends SQLiteOpenHelper {
    private final Context appContext;
    private static final String GENERATED_COLUMN =
            "generated BOOLEAN NOT NULL DEFAULT 0 CHECK (generated IN (0, 1))";
    private static final String CREATE_SETTINGS =
            "CREATE TABLE settings (name TEXT PRIMARY KEY NOT NULL, value TEXT NOT NULL)";
    private static final String KINDLE_QUERY =
            "SELECT w.stem, l.usage FROM WORDS w LEFT JOIN LOOKUPS l ON w.id = l.word_key " +
            "WHERE w.lang = 'en' COLLATE NOCASE AND w.stem IS NOT NULL";

    VocabularyDatabase(Context context) {
        super(context, "vocabulary.db", null, 4);
        appContext = context.getApplicationContext();
    }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL(CREATE_SETTINGS);
        db.execSQL("CREATE TABLE words (stem TEXT PRIMARY KEY NOT NULL, imported_at INTEGER, " +
                GENERATED_COLUMN + ")");
        db.execSQL("CREATE TABLE examples (stem TEXT NOT NULL REFERENCES words(stem), " +
                "usage TEXT NOT NULL, PRIMARY KEY(stem, usage))");
    }

    @Override public void onConfigure(SQLiteDatabase db) {
        db.setForeignKeyConstraintsEnabled(true);
    }

    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 2) db.execSQL("ALTER TABLE words ADD COLUMN imported_at INTEGER");
        if (oldVersion < 3) db.execSQL(CREATE_SETTINGS);
        if (oldVersion < 4) db.execSQL("ALTER TABLE words ADD COLUMN " + GENERATED_COLUMN);
    }

    enum SortColumn { WORD, IMPORTED, GENERATED }

    Cursor getWords(SortColumn column, boolean descending) {
        String direction = descending ? " DESC" : " ASC";
        String order;
        switch (column) {
            case IMPORTED:
                order = "imported_at IS NULL, imported_at" + direction + ", stem ASC";
                break;
            case GENERATED:
                order = "generated" + direction + ", stem ASC";
                break;
            default:
                order = "stem" + direction;
        }
        return getReadableDatabase().rawQuery(
                "SELECT stem, imported_at, generated FROM words ORDER BY " + order, null);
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
        try (SQLiteStatement word = db.compileStatement("INSERT OR IGNORE INTO words (stem, imported_at) VALUES (?, ?)");
             SQLiteStatement example = db.compileStatement("INSERT OR IGNORE INTO examples VALUES (?, ?)")) {
            word.bindLong(2, System.currentTimeMillis());
            while (rows.moveToNext()) {
                String stem = rows.getString(0).trim().toLowerCase(Locale.ROOT);
                if (stem.isEmpty()) continue;
                word.bindString(1, stem);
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
