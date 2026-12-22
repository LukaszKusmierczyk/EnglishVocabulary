package com.pmg.englishvocabulary;

import android.database.Cursor;
import android.os.Handler;
import android.os.Looper;

final class LearningStats {
    private static volatile Runnable listener;
    static void listen(Runnable callback) { listener = callback; }
    static void changed() {
        Runnable callback = listener;
        if (callback != null) new Handler(Looper.getMainLooper()).post(() -> {
            if (listener == callback) callback.run();
        });
    }

    // One row per word. Only the three most recent actual ratings count toward mastery.
    private static final String QUERY =
            "SELECT count(*), count(CASE WHEN w.score>=?1 THEN 1 END), " +
            "count(CASE WHEN w.score>=?1 AND w.generated=0 THEN 1 END), " +
            "count(l.word_id), count(s.started), " +
            "count(CASE WHEN s.started IS NOT NULL AND s.relearn_at IS NULL AND " +
            "(SELECT sum(grade IN (3,4)) FROM (SELECT grade FROM reviews r WHERE r.word_id=w.id " +
            "ORDER BY reviewed DESC,id DESC LIMIT 3))=3 THEN 1 END) " +
            "FROM words w LEFT JOIN lessons l ON l.word_id=w.id LEFT JOIN studying s ON s.word_id=w.id";

    final int minimum, total, eligible, remaining, generated, completed, learned;

    LearningStats(VocabularyDatabase helper) {
        minimum = helper.threshold();
        try (Cursor c = helper.getReadableDatabase().rawQuery(QUERY,new String[]{String.valueOf(minimum)})) {
            c.moveToFirst();
            total = c.getInt(0);
            eligible = c.getInt(1);
            remaining = c.getInt(2);
            generated = c.getInt(3);
            completed = c.getInt(4);
            learned = c.getInt(5);
        }
    }
}
