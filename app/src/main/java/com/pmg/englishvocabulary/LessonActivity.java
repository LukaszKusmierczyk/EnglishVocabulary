package com.pmg.englishvocabulary;

import android.app.Activity;
import android.database.sqlite.SQLiteException;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.MenuItem;
import android.widget.LinearLayout;
import android.widget.Button;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONException;
import org.json.JSONObject;

public class LessonActivity extends Activity {
    static final String WORD_ID = "word_id";
    private ScrollView scroll;
    private LinearLayout page;
    private int unit;
    private long wordId;
    private Button regenerate;
    private int loadVersion;
    private int restoreY;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getActionBar().setDisplayHomeAsUpEnabled(true);
        unit = Math.round(4 * getResources().getDisplayMetrics().density);
        scroll = new ScrollView(this);
        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(5 * unit, 4 * unit, 5 * unit, 8 * unit);
        scroll.addView(page);
        setContentView(scroll);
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
        new Thread(() -> {
            try (VocabularyDatabase db = new VocabularyDatabase(getApplicationContext())) {
                String json = db.getLesson(wordId);
                JSONObject lesson = json == null ? null : new JSONObject(json);
                runOnUiThread(() -> { if (version == loadVersion) display(lesson, y); });
            } catch (SQLiteException | JSONException e) {
                runOnUiThread(() -> { if (version == loadVersion) display(null, 0); });
            }
        }, "ReadLesson").start();
    }

    private void display(JSONObject lesson, int y) {
        if (isFinishing() || isDestroyed()) return;
        page.removeAllViews();
        if (lesson == null) {
            text("Nie można odczytać zapisanej lekcji. Wróć do Vocabulary i spróbuj ponownie.", 17, false);
            return;
        }
        String word = lesson.optString("word");
        setTitle(word);
        regenerate = new Button(this);
        regenerate.setAllCaps(false);
        regenerate.setOnClickListener(v -> SingleLesson.confirm(this, wordId, word, true));
        page.addView(regenerate, -1, -2);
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

    @Override public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() != android.R.id.home) return super.onOptionsItemSelected(item);
        finish();
        return true;
    }
}
