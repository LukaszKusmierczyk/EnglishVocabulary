package com.pmg.englishvocabulary;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.Calendar;

final class StudyOptions {
    static final String[] NAMES = {"daily","retention","failures","first","retry","relearn","difficult","gap"};
    static final String[] LABELS = {"New words per day", "Desired retention (%)", "Consecutive Again ratings before relearning",
            "First review after starting (min)", "Retry after Again (min)", "Delay before relearning (min)",
            "Relearning sessions before marking a word Difficult", "Notification interval and snooze time (min)"};
    static final int[] DEFAULTS = {5,90,2,10,10,60,3,30};
    static final int[] MAX = {100,99,10,1440,1440,10080,100,1440};
    static final int[] MIN = {0,70,1,1,1,1,1,1};
    final int[] values = DEFAULTS.clone();
    boolean enabled;
    int start = 480, end = 1260;

    static SharedPreferences prefs(Context app) {
        return app.getSharedPreferences("study", Context.MODE_PRIVATE);
    }

    static StudyOptions read(Context app) {
        SharedPreferences p = prefs(app);
        StudyOptions o = new StudyOptions();
        for (int i=0; i<NAMES.length; i++) o.values[i] = p.getInt(NAMES[i], DEFAULTS[i]);
        o.enabled = p.getBoolean("enabled", false);
        o.start = p.getInt("start", o.start);
        o.end = p.getInt("end", o.end);
        return o;
    }

    void save(Context app) {
        SharedPreferences.Editor e = prefs(app).edit();
        for (int i=0; i<NAMES.length; i++) e.putInt(NAMES[i], values[i]);
        e.putBoolean("enabled", enabled).putInt("start", start).putInt("end", end).apply();
    }

    long permitted(long time) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(time);
        int minute = c.get(Calendar.HOUR_OF_DAY)*60 + c.get(Calendar.MINUTE);
        if (start < end ? minute >= start && minute < end : minute >= start || minute < end) return time;
        if (minute >= start) c.add(Calendar.DATE, 1);
        c.set(Calendar.HOUR_OF_DAY, start / 60);
        c.set(Calendar.MINUTE, start % 60);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    static long midnight(long now, int offset) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(now);
        c.add(Calendar.DATE, offset);
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    int failures(int previous, int grade) { return grade == 1 ? previous + 1 : 0; }
    boolean relearn(int failures) { return failures >= values[2]; }
    long delay(Fsrs memory, int grade, int failures) {
        if (relearn(failures)) return values[5] * Fsrs.MINUTE;
        return grade == 1 ? values[4] * Fsrs.MINUTE : memory.interval(values[1]);
    }
}
