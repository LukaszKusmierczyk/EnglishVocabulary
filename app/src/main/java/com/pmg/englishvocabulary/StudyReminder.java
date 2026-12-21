package com.pmg.englishvocabulary;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.widget.RemoteViews;
import android.widget.Toast;
import org.json.JSONObject;

public final class StudyReminder extends BroadcastReceiver {
    private static final String CHANNEL = "learning";
    private static final int NOTICE = 420;
    private static final int FLAGS = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
    static final String TOKEN = "cardToken";

    static boolean allowed(Context c) {
        NotificationManager manager = c.getSystemService(NotificationManager.class);
        if (Build.VERSION.SDK_INT >= 33 && c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) return false;
        if (Build.VERSION.SDK_INT >= 24 && !manager.areNotificationsEnabled()) return false;
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = manager.getNotificationChannel(CHANNEL);
            if (channel != null && channel.getImportance() == NotificationManager.IMPORTANCE_NONE) return false;
        }
        return true;
    }

    static void schedule(Context context) {
        Context app = context.getApplicationContext();
        StudyStore.WORK.execute(() -> tick(app, null, false));
    }

    static void applySettings(Context context) {
        Context app = context.getApplicationContext();
        StudyStore.WORK.execute(() -> tick(app, null, true));
    }

    @Override public void onReceive(Context context, Intent intent) {
        PendingResult result = goAsync();
        Context app = context.getApplicationContext();
        StudyStore.WORK.execute(() -> {
            try { tick(app, intent, true); } finally { result.finish(); }
        });
    }

    static void clear(Context c, long id) {
        SharedPreferences p = StudyOptions.prefs(c);
        if (id == -1 || p.getLong("shown", -1) == id) {
            c.getSystemService(NotificationManager.class).cancel(NOTICE);
            p.edit().remove("shown").apply();
        }
    }

    private static void tick(Context app, Intent event, boolean deliver) {
        StudyOptions options = StudyOptions.read(app);
        AlarmManager alarms = app.getSystemService(AlarmManager.class);
        PendingIntent alarm = PendingIntent.getBroadcast(app, 0,
                new Intent(app, StudyReminder.class).setAction("due"), FLAGS);
        if (!options.enabled || !allowed(app)) {
            alarms.cancel(alarm);
            clear(app,-1);
            return;
        }
        SharedPreferences prefs = StudyOptions.prefs(app);
        long now = System.currentTimeMillis();
        long next = now + 15 * Fsrs.MINUTE;
        try (VocabularyDatabase helper = new VocabularyDatabase(app)) {
            StudyStore store = new StudyStore(helper, options);
            if (event != null && event.hasExtra(TOKEN)) {
                long id = event.getLongExtra(LessonActivity.WORD_ID,-1);
                String token = event.getStringExtra(TOKEN);
                StudyStore.Item item = store.forWord(id);
                if (item != null && item.token().equals(token) && prefs.getLong("shown",-1) == id) {
                    if ("reveal".equals(event.getAction()) && !item.lesson()) {
                        post(app,helper,item,true);
                    } else {
                        int grade = event.getIntExtra("grade",-1);
                        if (store.act(id,token,grade,now)) {
                            clear(app,id);
                            if (grade == 1 && store.forWord(id).slot == StudyStore.RELEARN) {
                                toast(app,"Zaplanowano ponowną naukę całej lekcji.");
                            }
                        }
                    }
                }
                deliver = false;
            }
            long gap = options.values[7] * Fsrs.MINUTE;
            long last = prefs.getLong("last",0);
            if (last > now) last = 0;
            if (deliver && options.permitted(now) == now && now >= last + gap) {
                StudyStore.Item item = store.next(now);
                if (item != null && item.due <= now) {
                    post(app,helper,item,false);
                    last = now;
                    prefs.edit().putLong("last",now).putLong("shown",item.id).apply();
                }
            }
            next = Math.max(last + gap, store.wakeAt(now));
        } catch (Exception e) {
            android.util.Log.w("StudyReminder","Reminder unavailable: " + e.getClass().getSimpleName());
        }
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, options.permitted(Math.max(now+2000,next)),alarm);
    }

    private static void toast(Context app,String message) {
        new android.os.Handler(android.os.Looper.getMainLooper()).post(() ->
                Toast.makeText(app,message,Toast.LENGTH_LONG).show());
    }

    private static PendingIntent action(Context app, StudyStore.Item item, int grade) {
        String op = grade == 0 ? "reveal" : "rate";
        Intent i = new Intent(app,StudyReminder.class).setAction(op)
                .setData(Uri.parse("study://action/"+item.token()+"/"+grade))
                .putExtra(TOKEN,item.token()).putExtra(LessonActivity.WORD_ID,item.id).putExtra("grade",grade);
        return PendingIntent.getBroadcast(app,grade,i,FLAGS);
    }

    private static void post(Context app,VocabularyDatabase helper,StudyStore.Item item,boolean reveal)
            throws org.json.JSONException {
        JSONObject lesson = new JSONObject(helper.getLesson(item.id));
        NotificationManager manager = app.getSystemService(NotificationManager.class);
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(new NotificationChannel(CHANNEL,"Lekcje i powtórki",
                    NotificationManager.IMPORTANCE_DEFAULT));
            b = new Notification.Builder(app,CHANNEL);
        } else b = new Notification.Builder(app);
        Intent open = new Intent(app,item.lesson() ? LessonActivity.class : ReviewActivity.class)
                .putExtra(LessonActivity.WORD_ID,item.id).putExtra(TOKEN,item.token())
                .putExtra("reveal",reveal).setData(Uri.parse("study://view/"+item.token()))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent view = PendingIntent.getActivity(app,0,open,FLAGS);
        PendingIntent later = action(app,item,-1);
        b.setSmallIcon(R.drawable.ic_study).setContentIntent(view).setAutoCancel(true)
                .setVisibility(Notification.VISIBILITY_PRIVATE).setOnlyAlertOnce(reveal)
                .setCategory(Notification.CATEGORY_REMINDER);
        if (item.lesson()) {
            String title = (item.slot == StudyStore.NEW ? "Nowe słowo" : "Powrót do lekcji") + " • " + item.word;
            String intro = LessonText.format(lesson.opt("ipa")) + "  " + Flashcard.meaning(lesson);
            String example = lesson.optJSONArray("examples") == null ? "" :
                    LessonText.format(lesson.optJSONArray("examples").opt(0));
            b.setContentTitle(title).setContentText(intro)
                    .setStyle(new Notification.BigTextStyle().bigText(intro + "\n\n" + example))
                    .addAction(0,"Open Lesson",view).addAction(0,"Later",later);
        } else {
            Flashcard card = Flashcard.from(lesson,item.slot);
            if (!reveal) {
                b.setContentTitle("Powtórka • Przypomnij sobie").setContentText(card.question)
                        .setStyle(new Notification.BigTextStyle().bigText(card.question))
                        .addAction(0,"Show Answer",action(app,item,0)).addAction(0,"Later",later);
            } else {
                b.setContentTitle("Odpowiedź • " + item.word).setContentText(card.answer);
                RemoteViews expanded = new RemoteViews(app.getPackageName(),R.layout.review_answer);
                expanded.setTextViewText(R.id.answer,card.answer);
                expanded.setOnClickPendingIntent(R.id.later,later);
                int[] ids = {R.id.grade1,R.id.grade2,R.id.grade3,R.id.grade4};
                for (int i=0;i<ids.length;i++) expanded.setOnClickPendingIntent(ids[i],action(app,item,i+1));
                if (Build.VERSION.SDK_INT >= 24) {
                    b.setStyle(new Notification.DecoratedCustomViewStyle()).setCustomBigContentView(expanded);
                } else {
                    Notification notification = b.build();
                    notification.bigContentView = expanded;
                    manager.notify(NOTICE,notification);
                    return;
                }
            }
        }
        manager.notify(NOTICE,b.build());
    }
}
