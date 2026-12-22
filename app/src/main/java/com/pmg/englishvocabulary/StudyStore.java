package com.pmg.englishvocabulary;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

final class StudyStore {
    static final ExecutorService WORK = Executors.newSingleThreadExecutor();
    static final int NEW = -1, RELEARN = -2;
    final SQLiteDatabase db;
    final StudyOptions options;

    static void create(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE studying(word_id INTEGER PRIMARY KEY REFERENCES words(id), started INTEGER, " +
                "failures INTEGER DEFAULT 0, returns INTEGER DEFAULT 0, retry_card INTEGER, " +
                "relearn_at INTEGER, postponed INTEGER DEFAULT 0, revision INTEGER DEFAULT 0)");
        db.execSQL("CREATE TABLE cards(word_id INTEGER REFERENCES studying(word_id), slot INTEGER, due INTEGER NOT NULL, " +
                "stability REAL DEFAULT 0, difficulty REAL DEFAULT 0, last_review INTEGER DEFAULT 0, PRIMARY KEY(word_id,slot))");
        db.execSQL("CREATE TABLE reviews(id INTEGER PRIMARY KEY, word_id INTEGER REFERENCES words(id), slot INTEGER, " +
                "reviewed INTEGER, grade INTEGER, stability REAL, difficulty REAL, due INTEGER)");
        db.execSQL("CREATE INDEX reviews_word ON reviews(word_id,reviewed)");
    }

    StudyStore(VocabularyDatabase helper, StudyOptions settings) {
        db = helper.getWritableDatabase();
        options = settings;
    }

    static final class Item {
        final long id, due, revision, created;
        final int slot, returns;
        final String word;
        // A preview never uses a real scheduling token, even for an existing lesson.
        Item(long wordId, String stem, boolean review) {
            id = wordId;
            word = stem;
            slot = review ? 0 : NEW;
            revision = -1;
            due = created = returns = 0;
        }
        boolean preview() { return revision == -1; }
        Item(Cursor c) {
            id = c.getLong(0);
            word = c.getString(1);
            slot = c.getInt(2);
            due = c.getLong(3);
            revision = c.getLong(4);
            returns = c.getInt(5);
            created = c.getLong(6);
        }
        String token() { return id + ":" + slot + ":" + revision + ":" + created; }
        boolean lesson() { return slot < 0; }
    }

    // Only the earliest eligible card of each word competes for the next turn.
    private static final String QUEUE =
            "SELECT w.id,w.stem,CASE WHEN s.started IS NULL THEN -1 WHEN s.relearn_at IS NOT NULL THEN -2 ELSE c.slot END AS kind," +
            " max(coalesce(s.postponed,0),coalesce(s.relearn_at,c.due,0)) AS ready,coalesce(s.revision,0),coalesce(s.returns,0),l.created_at " +
            "FROM lessons l JOIN words w ON w.id=l.word_id LEFT JOIN studying s ON s.word_id=w.id " +
            "LEFT JOIN cards c ON c.word_id=w.id AND c.slot=coalesce(s.retry_card," +
            "(SELECT slot FROM cards WHERE word_id=w.id ORDER BY due,slot LIMIT 1)) WHERE w.generated=1 ";

    Item forWord(long id) {
        try (Cursor c = db.rawQuery(QUEUE + "AND w.id=?", new String[]{String.valueOf(id)})) {
            return c.moveToFirst() ? new Item(c) : null;
        }
    }

    int startedToday(long now) {
        try (Cursor c = db.rawQuery("SELECT count(*) FROM studying WHERE started>=? AND started<?",
                new String[]{String.valueOf(StudyOptions.midnight(now,0)),String.valueOf(StudyOptions.midnight(now,1))})) {
            c.moveToFirst();
            return c.getInt(0);
        }
    }

    Item next(long now) {
        boolean limit = startedToday(now) >= options.values[0];
        String query = QUEUE + (limit ? "AND s.started IS NOT NULL " : "") +
                "ORDER BY CASE WHEN ready<=CAST(? AS INTEGER) THEN 0 ELSE 1 END," +
                "CASE WHEN kind=-1 THEN 1 ELSE 0 END, CASE WHEN kind=-1 THEN 0 ELSE ready END,w.score DESC,w.id LIMIT 1";
        try (Cursor c = db.rawQuery(query,new String[]{String.valueOf(now)})) {
            return c.moveToFirst() ? new Item(c) : null;
        }
    }

    long wakeAt(long now) {
        // Find the earliest future event separately from priority among due items.
        try (Cursor c = db.rawQuery("SELECT min(ready) FROM (" + QUEUE +
                (startedToday(now) >= options.values[0] ? "AND s.started IS NOT NULL" : "") + ")",null)) {
            long tomorrow = StudyOptions.midnight(now,1);
            return c.moveToFirst() && !c.isNull(0) ? Math.min(tomorrow,c.getLong(0)) : tomorrow;
        }
    }

    // Recheck the token inside the transaction so a stale notification can't double-grade.
    boolean act(long id, String token, int grade, long now) {
        db.beginTransaction();
        try {
            Item item = forWord(id);
            if (item == null || !item.token().equals(token)) return false;
            db.execSQL("INSERT OR IGNORE INTO studying(word_id) VALUES(?)", new Object[]{id});
            if (grade == -1) {
                db.execSQL("UPDATE studying SET postponed=?,revision=revision+1 WHERE word_id=?",
                        new Object[]{now + options.values[7]*Fsrs.MINUTE,id});
            } else if (grade == 0 && item.lesson()) {
                long first = now + options.values[3]*Fsrs.MINUTE;
                if (item.slot == NEW) {
                    if (startedToday(now) >= options.values[0]) return false;
                    for (int i=0; i<3; i++) db.execSQL("INSERT INTO cards(word_id,slot,due) VALUES(?,?,?)",
                            new Object[]{id,i,first + i*Fsrs.DAY});
                } else {
                    db.execSQL("UPDATE cards SET due=? WHERE word_id=? AND slot=(SELECT retry_card FROM studying WHERE word_id=?)",
                            new Object[]{first,id,id});
                    db.execSQL("UPDATE cards SET due=max(due,?) WHERE word_id=? AND slot<>(SELECT retry_card FROM studying WHERE word_id=?)",
                            new Object[]{first + options.values[7]*Fsrs.MINUTE,id,id});
                }
                db.execSQL("UPDATE studying SET started=coalesce(started,?),failures=0,retry_card=NULL,relearn_at=NULL," +
                        "postponed=0,revision=revision+1 WHERE word_id=?",new Object[]{now,id});
            } else if (!item.lesson() && grade>=1 && grade<=4 && item.due<=now) {
                rate(item,grade,now);
            } else return false;
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
        if (grade != -1) LearningStats.changed();
        return true;
    }

    private void rate(Item item,int grade,long now) {
        int failures;
        Fsrs memory;
        try (Cursor c = db.rawQuery("SELECT stability,difficulty,last_review,failures FROM cards JOIN studying USING(word_id) WHERE word_id=? AND slot=?",
                new String[]{String.valueOf(item.id),String.valueOf(item.slot)})) {
            c.moveToFirst();
            memory = Fsrs.review(c.getDouble(0), c.getDouble(1), now-c.getLong(2), grade);
            failures = options.failures(c.getInt(3),grade);
        }
        boolean repeat = options.relearn(failures);
        long due = now + options.delay(memory,grade,failures);
        db.execSQL("UPDATE cards SET stability=?,difficulty=?,last_review=?,due=? WHERE word_id=? AND slot=?",
                new Object[]{memory.stability,memory.difficulty,now,due,item.id,item.slot});
        db.execSQL("INSERT INTO reviews(word_id,slot,reviewed,grade,stability,difficulty,due) VALUES(?,?,?,?,?,?,?)",
                new Object[]{item.id,item.slot,now,grade,memory.stability,memory.difficulty,due});
        db.execSQL("UPDATE studying SET revision=revision+1,postponed=0,failures=?,retry_card=?,relearn_at=?,returns=returns+? WHERE word_id=?",
                new Object[]{failures,grade==1?item.slot:null,repeat?due:null,repeat?1:0,item.id});
    }
}
