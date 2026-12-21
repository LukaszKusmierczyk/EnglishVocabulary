package com.pmg.englishvocabulary;

import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;
import org.json.JSONObject;
import java.text.DateFormat;
import java.util.Date;

public class ReviewActivity extends StudyScreen {
    private int request;
    private String revealed;
    private boolean submitting;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setup();
        revealed = state == null ? (getIntent().getBooleanExtra("reveal",false) ?
                getIntent().getStringExtra(StudyReminder.TOKEN) : null) : state.getString("revealed");
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putString("revealed",revealed);
        super.onSaveInstanceState(state);
    }

    @Override protected void onStart() {
        super.onStart();
        if (!submitting) load();
    }

    private void load() {
        int version = ++request;
        page.removeAllViews();
        label("Wczytywanie…",16);
        long target = getIntent().getLongExtra(LessonActivity.WORD_ID,-1);
        String token = getIntent().getStringExtra(StudyReminder.TOKEN);
        StudyStore.WORK.execute(() -> {
            try (VocabularyDatabase helper = new VocabularyDatabase(getApplicationContext())) {
                if (getIntent().getBooleanExtra(StudyReminder.PREVIEW,false)) {
                    Flashcard card = Flashcard.from(StudyReminder.previewLesson(helper,target),0);
                    runOnUiThread(() -> {
                        if (isDestroyed() || isFinishing() || version!=request) return;
                        page.removeAllViews();
                        label("Test • bez zapisu postępów",16);
                        showCard(card,0,token,null);
                    });
                    return;
                }
                StudyOptions options = StudyOptions.read(this);
                StudyStore store = new StudyStore(helper,options);
                long now = System.currentTimeMillis();
                StudyStore.Item item = target<0 ? store.next(now) : store.forWord(target);
                boolean stale = target>=0 && (item==null || !item.token().equals(token));
                JSONObject lesson = item == null || item.due>now || stale ? null : new JSONObject(helper.getLesson(item.id));
                int started = store.startedToday(now);
                long wake = store.wakeAt(now);
                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing() || version!=request) return;
                    page.removeAllViews();
                    scroll.scrollTo(0,0);
                    label("Nowe słowa dzisiaj: "+started+" / "+options.values[0],16);
                    if (stale) {
                        label("Ta powtórka jest już nieaktualna.",20);
                        button("Dalej",this::next);
                    } else if (lesson == null) {
                        label("Na teraz wszystko gotowe",23);
                        if (item != null && item.due <= wake) label("Następny termin: "+
                                DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT).format(new Date(item.due)),17);
                        else label("Nowe słowa wymagają zapisanych lekcji i wolnego miejsca w dziennym limicie.",16);
                        button("Vocabulary",() -> startActivity(new Intent(this,VocabularyActivity.class)));
                        button("Settings",() -> startActivity(new Intent(this,StudySettingsActivity.class)));
                    } else if (item.lesson()) {
                        label(item.slot==StudyStore.NEW ? "Nowe słowo" : "Powrót do pełnej lekcji",20);
                        label(item.word,28);
                        label(Flashcard.meaning(lesson),18);
                        button("Open Lesson",() -> startActivity(new Intent(this,LessonActivity.class)
                                .putExtra(LessonActivity.WORD_ID,item.id)));
                        button("Later",() -> submit(item,-1));
                    } else {
                        showCard(Flashcard.from(lesson,item.slot),item.slot,item.token(),item);
                    }
                });
            } catch (Exception e) {
                runOnUiThread(() -> { if (!isDestroyed()) label("Nie udało się odczytać lekcji.",17); });
            }
        });
    }

    private void showCard(Flashcard card,int slot,String token,StudyStore.Item item) {
        label("Powtórka • "+new String[]{"Rozumienie","Przypominanie","Kontekst"}[slot],16);
        label(card.question,23);
        if (token.equals(revealed)) {
            label(card.answer,20);
            for (int i=1;i<=4;i++) {
                int grade=i;
                button(Fsrs.RATINGS[i-1],() -> submit(item,grade));
            }
        } else button("Show Answer",() -> { revealed=token; load(); });
        button("Later",() -> submit(item,-1));
    }

    private void next() {
        getIntent().removeExtra(LessonActivity.WORD_ID);
        getIntent().removeExtra(StudyReminder.TOKEN);
        revealed=null;
        load();
    }

    private void submit(StudyStore.Item item,int grade) {
        if (getIntent().getBooleanExtra(StudyReminder.PREVIEW,false)) {
            Toast.makeText(this,"Test zakończony. Postępy bez zmian.",Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        if (submitting) return;
        submitting=true;
        StudyStore.WORK.execute(() -> {
            String result;
            try (VocabularyDatabase helper = new VocabularyDatabase(getApplicationContext())) {
                StudyStore store = new StudyStore(helper,StudyOptions.read(this));
                boolean ok = store.act(item.id,item.token(),grade,System.currentTimeMillis());
                if (ok) StudyReminder.clear(this,item.id);
                result = !ok ? "Powtórka jest już nieaktualna." : grade<0 ? "Odłożono." :
                        store.forWord(item.id).slot == StudyStore.RELEARN ? "Zaplanowano ponowną lekcję." : "Zapisano ocenę.";
            } catch (RuntimeException e) { result="Nie udało się zapisać odpowiedzi."; }
            StudyReminder.schedule(this);
            String message=result;
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                submitting=false;
                Toast.makeText(this,message,Toast.LENGTH_SHORT).show();
                next();
            });
        });
    }
}
