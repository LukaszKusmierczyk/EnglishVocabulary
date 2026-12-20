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
import java.util.Locale;

final class VocabularyDatabase extends SQLiteOpenHelper {
    private static final String CREATE_SETTINGS =
            "CREATE TABLE settings (name TEXT PRIMARY KEY NOT NULL, value TEXT NOT NULL)";
    private static final String KINDLE_QUERY =
            "SELECT w.stem, l.usage FROM WORDS w LEFT JOIN LOOKUPS l ON w.id = l.word_key " +
            "WHERE w.lang = 'en' COLLATE NOCASE AND w.stem IS NOT NULL";

    VocabularyDatabase(Context context) {
        super(context, "vocabulary.db", null, 3);
    }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL(CREATE_SETTINGS);
        db.execSQL("CREATE TABLE words (stem TEXT PRIMARY KEY NOT NULL, imported_at INTEGER)");
        db.execSQL("CREATE TABLE examples (stem TEXT NOT NULL REFERENCES words(stem), " +
                "usage TEXT NOT NULL, PRIMARY KEY(stem, usage))");
    }

    @Override public void onConfigure(SQLiteDatabase db) {
        db.setForeignKeyConstraintsEnabled(true);
    }

    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 2) db.execSQL("ALTER TABLE words ADD COLUMN imported_at INTEGER");
        if (oldVersion < 3) db.execSQL(CREATE_SETTINGS);
    }

    Cursor getWords(boolean byDate, boolean descending) {
        String direction = descending ? " DESC" : " ASC";
        String order = byDate ? "imported_at IS NULL, imported_at" + direction + ", stem ASC"
                              : "stem" + direction;
        return getReadableDatabase().rawQuery(
                "SELECT stem, imported_at FROM words ORDER BY " + order, null);
    }

    String getPrompt() {
        try (Cursor cursor = getReadableDatabase().rawQuery(
                "SELECT value FROM settings WHERE name = 'prompt'", null)) {
            return cursor.moveToFirst() ? cursor.getString(0) : "";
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
