package com.pmg.englishvocabulary;

import android.content.res.ColorStateList;
import android.database.sqlite.SQLiteException;
import android.graphics.Typeface;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.view.Gravity;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import java.util.Locale;
import android.view.View;
import android.widget.Toast;
import android.widget.Button;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

public class LessonActivity extends StudyScreen {
    static final String WORD_ID = "word_id";
    private long wordId;
    private Button regenerate;
    private int loadVersion;
    private int restoreY;
    private TextToSpeech speech;
    private boolean ready;
    private int speechSession;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setup();
        text("Loading lesson…", 16, false);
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
        speechSession++;
        ready = false;
        if (speech != null) {
            speech.stop();
            speech.shutdown();
            speech = null;
        }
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
            label("Difficult • Times relearned: " + item.returns, 20);
            label("For different examples, tap Regenerate. Your progress will be preserved.",16);
            button("Regenerate",regenerate::performClick);
        }
        if (!item.lesson()) {
            label("Learning started. Flashcards will appear when they are due.",16);
            return;
        }
        if (item.slot == StudyStore.NEW && limit) {
            label("You've reached your daily limit for new words.",16);
            return;
        }
        label((item.slot == StudyStore.RELEARN ? "Relearning. " : "") +
                "Your first flashcard is due " + options.values[3] + " min after you start.",16);
        Button start = button("Start Learning",() -> startLearning(item));
        start.setTextSize(20);
        start.setTypeface(Typeface.DEFAULT_BOLD);
        start.setMinHeight(16 * unit);
        start.setBackgroundTintList(ColorStateList.valueOf(0xff00685f));
        start.setTextColor(0xffffffff);
        start.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_start_learning, 0, 0, 0);
        start.setCompoundDrawablePadding(2 * unit);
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
                    Toast.makeText(this,ok ? "Reviews scheduled." : "Check your learning progress.",Toast.LENGTH_SHORT).show();
                    if (ok) finish(); else load(0);
                });
            } catch (SQLiteException e) {
                runOnUiThread(() -> Toast.makeText(this,"Could not start learning.",Toast.LENGTH_LONG).show());
            }
        });
    }

    private void display(JSONObject lesson, int y) {
        if (isFinishing() || isDestroyed()) return;
        page.removeAllViews();
        if (lesson == null) {
            text("Could not load the saved lesson. Return to Vocabulary and try again.", 17, false);
            return;
        }
        String word = lesson.optString("word");
        boolean preview = getIntent().getBooleanExtra(StudyReminder.PREVIEW,false);
        setTitle(preview ? "Test • " + word : word);
        regenerate = new Button(this);
        regenerate.setAllCaps(false);
        regenerate.setOnClickListener(v -> SingleLesson.confirm(this, wordId, word, true));
        if (!preview) page.addView(regenerate, -1, -2);
        else label("Test preview • Progress will not be saved",16);
        updateButton();
        text(word, 32, true);
        text(LessonText.format(lesson.opt("partOfSpeech")) + "  •  " +
                LessonText.format(lesson.opt("cefrLevel")), 16, false);
        if (!word.equals(lesson.optString("lemma"))) section("Base form", lesson.opt("lemma"));
        section("IPA pronunciation", lesson.opt("ipa"));
        pronunciation(word, lesson.opt("pronunciation"));
        section("Meanings", lesson.opt("meanings"));
        section("Meaning in context", lesson.opt("contextExplanation"));
        section("Examples", lesson.opt("examples"));
        section("Collocations", lesson.opt("collocations"));
        section("Synonyms", lesson.opt("synonyms"));
        section("Antonyms", lesson.opt("antonyms"));
        section("Related words", lesson.opt("relatedWords"));
        section("Memory aid", lesson.opt("mnemonic"));
        section("Flashcards", lesson.opt("flashcards"));
        exercises(lesson.optJSONArray("exercises"));
        scroll.post(() -> scroll.scrollTo(0, y));
    }

    private void pronunciation(String word, Object description) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        page.addView(row, -1, -2);
        TextView heading = new TextView(this);
        heading.setText("How to pronounce it");
        heading.setTextSize(19);
        heading.setTypeface(Typeface.DEFAULT_BOLD);
        heading.setTextColor(0xff00685f);
        row.addView(heading, new LinearLayout.LayoutParams(0, -2, 1));
        ImageButton play = new ImageButton(this, null, android.R.attr.borderlessButtonStyle);
        play.setImageResource(R.drawable.ic_pronounce);
        play.setContentDescription("Listen to " + word + " in American English");
        play.setOnClickListener(v -> pronounce(word));
        row.addView(play, 12 * unit, 12 * unit);
        String body = LessonText.format(description);
        if (!body.isEmpty()) text(body, 17, false);
    }

    private void pronounce(String word) {
        if (ready) {
            speak(word);
            return;
        }
        if (speech != null) return;
        int session = ++speechSession;
        speech = new TextToSpeech(getApplicationContext(), status -> page.post(() -> {
            if (session != speechSession) return;
            if (status != TextToSpeech.SUCCESS ||
                    speech.setLanguage(Locale.US) < TextToSpeech.LANG_COUNTRY_AVAILABLE) {
                speech.shutdown();
                speech = null;
                speechError();
                return;
            }
            speech.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override public void onStart(String id) {}
                @Override public void onDone(String id) {}
                @Override public void onError(String id) {
                    runOnUiThread(() -> {
                        if (session == speechSession) speechError();
                    });
                }
            });
            ready = true;
            speak(word);
        }));
    }

    private void speak(String word) {
        if (speech.speak(word, TextToSpeech.QUEUE_FLUSH, null, "pronunciation") == TextToSpeech.ERROR)
            speechError();
    }

    private void speechError() {
        Toast.makeText(this, "Cannot play pronunciation. Check the English (US) voice in Android text-to-speech settings.",
                Toast.LENGTH_LONG).show();
    }

    private void styleAnswerToggle(Button button, boolean visible) {
        button.setText(visible ? "Hide" : "Show");
        button.setBackgroundTintList(ColorStateList.valueOf(visible ? 0xffffe3bd : 0xffdceeff));
        int ink = visible ? 0xff803800 : 0xff134e85;
        button.setTextColor(ink);
        button.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0,
                visible ? R.drawable.ic_collapse : R.drawable.ic_expand, 0);
        button.setCompoundDrawableTintList(ColorStateList.valueOf(ink));
    }

    private void exercises(JSONArray items) {
        if (items == null || items.length() == 0) return;
        text("Exercises", 19, true);
        for (int i = 0; i < items.length(); i++) {
            Object item = items.opt(i);
            String question = LessonText.format(item, LessonText.Part.QUESTION);
            String answer = LessonText.format(item, LessonText.Part.ANSWER);
            text((i + 1) + ". " + question, 17, false);
            if (answer.isEmpty()) continue;
            Button toggle = new Button(this);
            toggle.setAllCaps(false);
            toggle.setTypeface(Typeface.DEFAULT_BOLD);
            toggle.setCompoundDrawablePadding(2 * unit);
            styleAnswerToggle(toggle, false);
            page.addView(toggle);
            TextView solution = text(answer, 17, false);
            solution.setVisibility(View.GONE);
            toggle.setOnClickListener(v -> {
                boolean show = solution.getVisibility() == View.GONE;
                solution.setVisibility(show ? View.VISIBLE : View.GONE);
                styleAnswerToggle(toggle, show);
            });
        }
    }

    private void section(String heading, Object value) {
        String body = LessonText.format(value);
        if (body.isEmpty()) return;
        text(heading, 19, true);
        text(body.replace("\n• ", "\n\n• "), 17, false);
    }

    private TextView text(String content, int size, boolean title) {
        TextView view = new TextView(this);
        view.setText(content);
        view.setTextSize(size);
        view.setTextColor(title ? 0xff00685f : 0xff172d39);
        if (title) view.setTypeface(Typeface.DEFAULT_BOLD);
        view.setPadding(0, title ? 4 * unit : unit, 0, unit);
        view.setLineSpacing(unit, 1);
        view.setTextIsSelectable(true);
        page.addView(view);
        return view;
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        out.putInt("scroll", scroll.getScrollY());
        super.onSaveInstanceState(out);
    }

}
