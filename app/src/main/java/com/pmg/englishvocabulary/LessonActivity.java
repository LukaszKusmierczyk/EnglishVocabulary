package com.pmg.englishvocabulary;

import android.database.sqlite.SQLiteException;
import android.graphics.Typeface;
import android.os.Bundle;
import android.widget.Toast;
import android.widget.Button;
import android.widget.TextView;

import org.json.JSONException;
import org.json.JSONObject;

public class LessonActivity extends StudyScreen {
    static final String WORD_ID = "word_id";
    private long wordId;
    private Button regenerate;
    private int loadVersion;
    private int restoreY;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setup();
        text("Wczytywanie lekcji…", 16, false);
        wordId = getIntent().getLongExtra(WORD_ID, -1);
        restoreY = state == null ? 0 : state.getInt("scroll");
    }

    @Override protected void onStart() {
        super.onStart();
        SingleLesson.listen((id, regenerated, success) -> {
            if (success && id == wordId) load(0);
            else updateButton();
        });
        load(restoreY);
    }

    @Override protected void onStop() {
        restoreY = scroll.getScrollY();
        SingleLesson.listen(null);
        super.onStop();
    }

    private void updateButton() {
        if (regenerate == null) return;
        regenerate.setEnabled(!SingleLesson.running());
        regenerate.setText(SingleLesson.pending(wordId) ? "Pending…" : "Regenerate");
    }

    private void load(int y) {
        int version = ++loadVersion;
        StudyStore.WORK.execute(() -> {
            try (VocabularyDatabase db = new VocabularyDatabase(getApplicationContext())) {
                if (getIntent().getBooleanExtra(StudyReminder.PREVIEW,false)) {
                    JSONObject sample = StudyReminder.previewLesson(db,wordId);
                    runOnUiThread(() -> { if (version == loadVersion) display(sample,y); });
                    return;
                }
                String json = db.getLesson(wordId);
                JSONObject lesson = json == null ? null : new JSONObject(json);
                StudyOptions options = StudyOptions.read(this);
                StudyStore store = new StudyStore(db,options);
                StudyStore.Item item = store.forWord(wordId);
                boolean limit = store.startedToday(System.currentTimeMillis()) >= options.values[0];
                runOnUiThread(() -> {
                    if (version != loadVersion || isDestroyed() || isFinishing()) return;
                    display(lesson, y);
                    if (lesson != null && item != null) studyControls(item,options,limit);
                });
            } catch (SQLiteException | JSONException e) {
                runOnUiThread(() -> { if (version == loadVersion) display(null, 0); });
            }
        });
    }

    private void studyControls(StudyStore.Item item, StudyOptions options, boolean limit) {
        if (item.returns >= options.values[6]) {
            label("Difficult • Powroty do lekcji: " + item.returns, 20);
            label("Jeśli potrzebujesz innych przykładów, możesz użyć Regenerate. Dotychczasowe postępy zostaną zachowane.",16);
            button("Regenerate",regenerate::performClick);
        }
        if (!item.lesson()) {
            label("Nauka rozpoczęta. Fiszki pojawią się w terminie powtórki.",16);
            return;
        }
        if (item.slot == StudyStore.NEW && limit) {
            label("Dzienny limit nowych słów został osiągnięty.",16);
            return;
        }
        label((item.slot == StudyStore.RELEARN ? "Powtórna nauka. " : "") +
                "Pierwsza fiszka za " + options.values[3] + " min po rozpoczęciu.",16);
        Button start = button("Start Learning",() -> startLearning(item));
        start.setTextSize(18);
    }

    private void startLearning(StudyStore.Item item) {
        StudyStore.WORK.execute(() -> {
            try (VocabularyDatabase helper = new VocabularyDatabase(getApplicationContext())) {
                StudyStore store = new StudyStore(helper,StudyOptions.read(this));
                boolean ok = store.act(wordId,item.token(),0,System.currentTimeMillis());
                if (ok) StudyReminder.clear(this,wordId);
                StudyReminder.schedule(this);
                runOnUiThread(() -> {
                    if (isDestroyed()) return;
                    Toast.makeText(this,ok ? "Zaplanowano powtórki." : "Sprawdź aktualny stan nauki.",Toast.LENGTH_SHORT).show();
                    if (ok) finish(); else load(0);
                });
            } catch (SQLiteException e) {
                runOnUiThread(() -> Toast.makeText(this,"Nie udało się rozpocząć nauki.",Toast.LENGTH_LONG).show());
            }
        });
    }

    private void display(JSONObject lesson, int y) {
        if (isFinishing() || isDestroyed()) return;
        page.removeAllViews();
        if (lesson == null) {
            text("Nie można odczytać zapisanej lekcji. Wróć do Vocabulary i spróbuj ponownie.", 17, false);
            return;
        }
        String word = lesson.optString("word");
        boolean preview = getIntent().getBooleanExtra(StudyReminder.PREVIEW,false);
        setTitle(preview ? "Test • " + word : word);
        regenerate = new Button(this);
        regenerate.setAllCaps(false);
        regenerate.setOnClickListener(v -> SingleLesson.confirm(this, wordId, word, true));
        if (!preview) page.addView(regenerate, -1, -2);
        else label("Podgląd testowy • bez zapisu postępów",16);
        updateButton();
        text(word, 32, true);
        text(LessonText.format(lesson.opt("partOfSpeech")) + "  •  " +
                LessonText.format(lesson.opt("cefrLevel")), 16, false);
        if (!word.equals(lesson.optString("lemma"))) section("Forma podstawowa", lesson.opt("lemma"));
        section("Wymowa IPA", lesson.opt("ipa"));
        section("Jak wymówić", lesson.opt("pronunciation"));
        section("Znaczenia", lesson.opt("meanings"));
        section("Znaczenie w kontekście", lesson.opt("contextExplanation"));
        section("Przykłady", lesson.opt("examples"));
        section("Kolokacje", lesson.opt("collocations"));
        section("Synonimy", lesson.opt("synonyms"));
        section("Antonimy", lesson.opt("antonyms"));
        section("Słowa pokrewne", lesson.opt("relatedWords"));
        section("Skojarzenie", lesson.opt("mnemonic"));
        section("Fiszki", lesson.opt("flashcards"));
        section("Ćwiczenia", lesson.opt("exercises"));
        scroll.post(() -> scroll.scrollTo(0, y));
    }

    private void section(String heading, Object value) {
        String body = LessonText.format(value);
        if (body.isEmpty()) return;
        text(heading, 19, true);
        text(body.replace("\n• ", "\n\n• "), 17, false);
    }

    private void text(String content, int size, boolean title) {
        TextView view = new TextView(this);
        view.setText(content);
        view.setTextSize(size);
        view.setTextColor(title ? 0xff00685f : 0xff172d39);
        if (title) view.setTypeface(Typeface.DEFAULT_BOLD);
        view.setPadding(0, title ? 4 * unit : unit, 0, unit);
        view.setLineSpacing(unit, 1);
        view.setTextIsSelectable(true);
        page.addView(view);
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        out.putInt("scroll", scroll.getScrollY());
        super.onSaveInstanceState(out);
    }

}
