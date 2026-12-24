package com.pmg.englishvocabulary;

import com.pmg.englishvocabulary.VocabularyDatabase.SortColumn;

import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Paint;
import android.os.Build;
import android.view.WindowInsets;
import android.widget.Toolbar;
import android.database.Cursor;
import android.database.sqlite.SQLiteException;
import android.os.Bundle;
import android.view.Gravity;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;
import java.util.Set;
import java.util.Collections;
import org.json.JSONException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class VocabularyActivity extends EnglishActivity {
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final WordsAdapter adapter = new WordsAdapter();
    private SortColumn column = SortColumn.WORD;
    private boolean descending;
    private TextView wordHeader, dateHeader, generatedHeader, scoreHeader, empty, summary;
    private ListView list;
    private int request;
    private Button generate, forget;
    private TextView status;
    private boolean active;
    private int pending;
    private int threshold;
    private Set<Long> batchWords = Collections.emptySet();

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (state != null) {
            column = SortColumn.valueOf(state.getString("column", SortColumn.WORD.name()));
            descending = state.getBoolean("descending");
        }
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        if (Build.VERSION.SDK_INT >= 35) {
            getWindow().setDecorFitsSystemWindows(false);
            page.setOnApplyWindowInsetsListener((view, insets) -> {
                android.graphics.Insets bars = insets.getInsets(
                        WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
                return insets;
            });
        }
        Toolbar toolbar = new Toolbar(this);
        page.addView(toolbar, -1, -2);
        setActionBar(toolbar);
        getActionBar().setDisplayHomeAsUpEnabled(true);
        generate = new Button(this);
        generate.setText("Generate Lessons");
        generate.setAllCaps(false);
        generate.setBackgroundTintList(new android.content.res.ColorStateList(
                new int[][]{{android.R.attr.state_enabled}, {}}, new int[]{0xff00685f, 0xff627876}));
        generate.setTextColor(0xffffffff);
        generate.setMinHeight(Math.round(52 * getResources().getDisplayMetrics().density));
        generate.setEnabled(false);
        generate.setOnClickListener(v -> {
            if (active) {
                LessonJob.run(this, false, null);
            } else {
                new AlertDialog.Builder(this).setTitle("Generate Lessons")
                        .setMessage("Words: " + pending + ". Send the prompt, words, and contexts to OpenAI? " +
                                "Standard API charges apply.")
                        .setNegativeButton("Cancel", null)
                        .setPositiveButton("Generate", (dialog, which) -> LessonJob.run(this, true, null)).show();
            }
        });
        page.addView(generate, -1, -2);
        summary = new TextView(this);
        summary.setGravity(Gravity.CENTER);
        summary.setPadding(12, 8, 12, 8);
        page.addView(summary, -1, -2);
        status = new TextView(this);
        status.setGravity(Gravity.CENTER);
        status.setPadding(16, 8, 16, 12);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        page.addView(status, -1, -2);
        forget = new Button(this);
        forget.setText("Remove unconfirmed submission");
        forget.setAllCaps(false);
        forget.setVisibility(View.GONE);
        page.addView(forget, -1, -2);
        LinearLayout header = row(true);
        wordHeader = (TextView) header.getChildAt(0);
        dateHeader = (TextView) header.getChildAt(1);
        generatedHeader = (TextView) header.getChildAt(2);
        scoreHeader = (TextView) header.getChildAt(3);
        scoreHeader.setOnClickListener(v -> sort(SortColumn.SCORE));
        wordHeader.setOnClickListener(v -> sort(SortColumn.WORD));
        dateHeader.setOnClickListener(v -> sort(SortColumn.IMPORTED));
        generatedHeader.setOnClickListener(v -> sort(SortColumn.GENERATED));
        page.addView(header);
        empty = new TextView(this);
        empty.setGravity(Gravity.CENTER);
        empty.setText("Loading…");
        page.addView(empty, new LinearLayout.LayoutParams(-1, 0, 1));
        list = new ListView(this);
        list.setEmptyView(empty);
        list.setAdapter(adapter);
        page.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(page);
    }

    @Override protected void onStart() {
        super.onStart();
        LessonJob.listen(this::updateJob);
        SingleLesson.listen((id, regenerated, success) -> {
            updateJob();
            if (success && !regenerated && !isFinishing()) {
                startActivity(new Intent(this, LessonActivity.class).putExtra(LessonActivity.WORD_ID, id));
            }
        });
        updateJob();
    }

    @Override protected void onStop() {
        LessonJob.listen(null);
        SingleLesson.listen(null);
        super.onStop();
    }

    private void updateJob() {
        generate.setEnabled(false);
        forget.setVisibility(View.GONE);
        adapter.notifyDataSetChanged();
        if (SingleLesson.running()) {
            status.setVisibility(View.VISIBLE);
            status.setText("Generating a lesson…");
        }
        if (LessonJob.running()) {
            status.setVisibility(View.VISIBLE);
            status.setText(active ? "Checking status…" : "Preparing and uploading batches…");
            return;
        }
        refresh(0);
    }

    private LinearLayout row(boolean header) {
        LinearLayout row = new LinearLayout(this);
        int pad = Math.round(12 * getResources().getDisplayMetrics().density);
        for (int i = 0; i < 4; i++) {
            TextView cell = new TextView(this);
            cell.setPadding(pad / 3, pad, pad / 3, pad);
            cell.setGravity(i >= 2 ? Gravity.CENTER : Gravity.CENTER_VERTICAL);
            cell.setTextSize(header ? 13 : i == 0 ? 16 : 13);
            cell.setTextColor(header ? 0xff095b57 : i == 0 ? 0xff172d39 : 0xff465968);
            if (header) {
                cell.setBackgroundColor(0xffdeefec);
                cell.setMinHeight(4 * pad);
                cell.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            }
            row.addView(cell, new LinearLayout.LayoutParams(0, -1, i == 3 ? 0.75f : 1f));
        }
        ImageButton trash = new ImageButton(this, null, android.R.attr.borderlessButtonStyle);
        if (header) {
            trash.setBackgroundColor(0xffdeefec);
            trash.setEnabled(false);
            trash.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        } else {
            trash.setImageResource(android.R.drawable.ic_menu_delete);
            trash.setColorFilter(0xffa33333);
        }
        trash.setMinimumHeight(4 * pad);
        row.addView(trash, 4 * pad, -1);
        return row;
    }

    private void confirmDelete(WordRow item) {
        String word = item.cells[0];
        new AlertDialog.Builder(this)
                .setTitle("Delete “" + word + "”?")
                .setMessage("This permanently removes the word, its examples, lesson and review history. " +
                        "Future Kindle imports will skip this word.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Delete", (dialog, which) -> {
                    generate.setEnabled(false);
                    worker.execute(() -> {
                        String message;
                        try (VocabularyDatabase db = new VocabularyDatabase(getApplicationContext())) {
                            if (db.deleteWord(item.id, word)) {
                                StudyReminder.clear(getApplicationContext(), item.id);
                                StudyReminder.schedule(getApplicationContext());
                                message = "Deleted “" + word + "”.";
                            } else {
                                message = "Word unavailable or generation in progress. Try again later.";
                            }
                        } catch (SQLiteException | JSONException e) {
                            message = "Could not delete the word.";
                        }
                        String result = message;
                        runOnUiThread(() -> Toast.makeText(getApplicationContext(), result, Toast.LENGTH_SHORT).show());
                    });
                    refresh(0);
                }).show();
    }

    private void sort(SortColumn selected) {
        descending = selected == column ? !descending :
                selected == SortColumn.IMPORTED || selected == SortColumn.SCORE;
        column = selected;
        refresh();
    }

    private void editScore(WordRow item) {
        String[] choices = new String[10];
        for (int i = 1; i <= 10; i++) {
            choices[i - 1] = i + "/10" + (i == item.automatic ? "  •  auto" : "")
                    + (i == threshold ? "  •  threshold" : "");
        }
        new AlertDialog.Builder(this)
                .setTitle("Score for “" + item.cells[0] + "”")
                .setSingleChoiceItems(choices, item.score - 1, null)
                .setNeutralButton("Auto (" + item.automatic + ")", (dialog, which) -> saveScore(item, item.automatic))
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Save", (dialog, which) ->
                        saveScore(item, ((AlertDialog) dialog).getListView().getCheckedItemPosition() + 1))
                .show();
    }

    private void saveScore(WordRow item, int score) {
        if (item.score == score) return;
        generate.setEnabled(false);
        worker.execute(() -> {
            try (VocabularyDatabase db = new VocabularyDatabase(getApplicationContext())) {
                db.saveScore(item.id, score);
            } catch (SQLiteException e) {
                runOnUiThread(() -> Toast.makeText(getApplicationContext(),
                        "Could not save the score.", Toast.LENGTH_SHORT).show());
            }
        });
        // The single-thread executor reads the list only after the write finishes.
        refresh(item.id);
    }

    private void refresh() {
        refresh(-1);
    }

    private void refresh(long editedId) {
        int first = list.getFirstVisiblePosition();
        int top = list.getChildCount() == 0 ? 0 : list.getChildAt(0).getTop();
        String arrow = descending ? " ↓" : " ↑";
        wordHeader.setText("Word" + (column == SortColumn.WORD ? arrow : ""));
        dateHeader.setText("Imported" + (column == SortColumn.IMPORTED ? arrow : ""));
        generatedHeader.setText("Generated" + (column == SortColumn.GENERATED ? arrow : ""));
        scoreHeader.setText("Score" + (column == SortColumn.SCORE ? arrow : ""));
        SortColumn selected = column;
        boolean reverse = descending;
        int current = ++request;
        worker.execute(() -> {
            ArrayList<WordRow> rows = new ArrayList<>();
            SimpleDateFormat format = new SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.ROOT);
            try (VocabularyDatabase db = new VocabularyDatabase(getApplicationContext());
                 Cursor cursor = db.getWords(selected, reverse);
                 Cursor job = db.getReadableDatabase().rawQuery("SELECT file_id,status,batch_id FROM lesson_job", null)) {
                job.moveToFirst();
                boolean inProgress = !job.isNull(0);
                String unconfirmed = job.isNull(2) ? job.getString(0) : null;
                String progress = job.getString(1);
                int minimum = db.threshold();
                Set<Long> queued = db.batchWordIds();
                int remaining = 0, skipped = 0;
                while (cursor.moveToNext()) {
                    boolean generated = cursor.getInt(2) != 0;
                    int score = cursor.getInt(3);
                    boolean excluded = !generated && score < minimum;
                    if (excluded) skipped++;
                    else if (!generated) remaining++;
                    String date = cursor.isNull(1) ? "Unknown date" : format.format(new Date(cursor.getLong(1)));
                    rows.add(new WordRow(cursor.getLong(5), cursor.getString(0), date, generated,
                            score, cursor.getInt(4), excluded, cursor.getInt(6) != 0));
                }
                int count = remaining;
                int below = skipped;
                runOnUiThread(() -> {
                    if (current != request || isDestroyed() || LessonJob.running()) return;
                    active = inProgress;
                    batchWords = queued;
                    pending = count;
                    threshold = minimum;
                    summary.setText("Minimum: " + minimum + "/10   •   " + (active ? "Eligible: " : "To send: ")
                            + count + "   •   Skipped: " + below + "\nTap a score to change it.");
                    forget.setVisibility(unconfirmed == null ? View.GONE : View.VISIBLE);
                    forget.setOnClickListener(v -> new AlertDialog.Builder(this)
                            .setTitle("Remove local submission?")
                            .setMessage("First tap Check Status and check Batches in OpenAI. " +
                                    "Removing this record won't cancel the remote batch. Resubmitting may result in a second charge.")
                            .setNegativeButton("Cancel", null)
                            .setPositiveButton("Remove", (d, w) -> LessonJob.forgetUnconfirmed(this, unconfirmed)).show());
                    generate.setText(active ? "Check Status" : "Generate Lessons");
                    generate.setEnabled(!SingleLesson.running() && (active || count > 0));
                    status.setText(SingleLesson.running() ? "Generating a lesson…" : progress);
                    status.setVisibility(status.length() == 0 ? View.GONE : View.VISIBLE);
                });
            } catch (SQLiteException | JSONException e) {
                runOnUiThread(() -> show(current, new ArrayList<>(), "Could not load words."));
                return;
            }
            runOnUiThread(() -> {
                if (current != request || isDestroyed()) return;
                show(current, rows, "No words yet. Go back and choose Import from the ⋮ menu.");
                if (editedId < 0) return;
                if (editedId > 0 && selected == SortColumn.SCORE) {
                    for (int i = 0; i < rows.size(); i++) {
                        if (rows.get(i).id == editedId) {
                            list.setSelection(i);
                            break;
                        }
                    }
                } else {
                    list.setSelectionFromTop(first, top);
                }
            });
        });
    }

    private void show(int current, ArrayList<WordRow> rows, String message) {
        if (current != request || isDestroyed()) return;
        empty.setText(message);
        adapter.rows = rows;
        adapter.notifyDataSetChanged();
        list.setSelection(0);
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putString("column", column.name());
        state.putBoolean("descending", descending);
    }

    @Override protected void onDestroy() {
        worker.shutdownNow();
        super.onDestroy();
    }

    @Override public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() != android.R.id.home) return super.onOptionsItemSelected(item);
        finish();
        return true;
    }

    private static final class WordRow {
        final long id;
        final int score, automatic;
        final String[] cells;
        final boolean excluded, generated, started;

        WordRow(long id, String word, String date, boolean generated, int score, int frequency,
                boolean excluded, boolean started) {
            this.id = id;
            this.score = score;
            this.automatic = WordFrequency.score(frequency);
            this.excluded = excluded;
            this.generated = generated;
            this.started = started;
            String status = started ? "Started" : "Ready";
            cells = new String[]{word, date, generated ? status : "Generate",
                    score + (score != automatic ? " ✎" : frequency == 0 ? "*" : "") + (excluded ? "\nskip" : "")};
        }

        int backgroundColor(boolean pending) {
            if (pending) return 0xffefe6ff;
            if (started) return 0xffd9f4e3;
            if (generated) return 0xfffff9b8;
            if (excluded) return 0xfffff0d4;
            return 0xffffdada;
        }
    }

    private final class WordsAdapter extends BaseAdapter {
        ArrayList<WordRow> rows = new ArrayList<>();
        @Override public int getCount() { return rows.size(); }
        @Override public WordRow getItem(int position) { return rows.get(position); }
        @Override public long getItemId(int position) { return getItem(position).id; }

        @Override public View getView(int position, View recycled, ViewGroup parent) {
            LinearLayout line = recycled == null ? row(false) : (LinearLayout) recycled;
            WordRow item = getItem(position);
            String[] entry = item.cells;
            boolean waiting = batchWords.contains(item.id) || SingleLesson.pending(item.id);
            line.setBackgroundColor(item.backgroundColor(waiting));
            for (int i = 0; i < entry.length; i++) ((TextView) line.getChildAt(i)).setText(entry[i]);
            TextView word = (TextView) line.getChildAt(0);
            word.setTextColor(item.generated ? 0xff00685f : 0xff172d39);
            word.setPaintFlags(item.generated ? word.getPaintFlags() | Paint.UNDERLINE_TEXT_FLAG
                    : word.getPaintFlags() & ~Paint.UNDERLINE_TEXT_FLAG);
            word.setContentDescription(item.generated ? "Open lesson: " + entry[0] : null);
            word.setOnClickListener(item.generated ? v -> startActivity(new Intent(
                    VocabularyActivity.this, LessonActivity.class).putExtra(LessonActivity.WORD_ID, item.id)) : null);
            word.setClickable(item.generated);
            TextView action = (TextView) line.getChildAt(2);
            boolean available = !waiting && !item.generated && !SingleLesson.running() && !LessonJob.running();
            action.setText(waiting ? "Pending" : entry[2]);
            action.setTextColor(waiting ? 0xff603a91 : available || item.generated ? 0xff00685f : 0xff526575);
            action.setPaintFlags(available ? action.getPaintFlags() | Paint.UNDERLINE_TEXT_FLAG
                    : action.getPaintFlags() & ~Paint.UNDERLINE_TEXT_FLAG);
            action.setContentDescription(available ? "Generate lesson: " + entry[0] : null);
            action.setOnClickListener(available ? v ->
                    SingleLesson.confirm(VocabularyActivity.this, item.id, entry[0], false) : null);
            action.setClickable(available);
            TextView score = (TextView) line.getChildAt(3);
            score.setTextColor(0xff00685f);
            score.setMinHeight(Math.round(48 * getResources().getDisplayMetrics().density));
            score.setContentDescription("Change score for " + entry[0] + ", currently " + item.score + " out of 10");
            score.setOnClickListener(v -> editScore(item));
            View trash = line.getChildAt(4);
            trash.setContentDescription("Delete " + entry[0]);
            trash.setEnabled(!waiting);
            trash.setAlpha(waiting ? 0.35f : 1f);
            trash.setOnClickListener(v -> confirmDelete(item));
            return line;
        }
    }
}
