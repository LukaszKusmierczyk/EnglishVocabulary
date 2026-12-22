package com.pmg.englishvocabulary;

import android.app.AlertDialog;
import android.database.sqlite.SQLiteException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.content.res.ColorStateList;
import android.widget.ProgressBar;
import android.view.Menu;
import android.view.MenuItem;
import android.widget.TextView;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.Toast;

import java.io.IOException;
import java.io.InputStream;

public class MainActivity extends StudyScreen {
    private static final int IMPORT = 1;
    private static final int VOCABULARY = 2;
    private static final int PROMPT = 3;
    private static final int OPEN_AI = 4;
    private static final int FREQUENCY = 5;
    private static final int STUDY = 6, LEARNING = 7;
    private TextView message, learned, total, eligible, generated, completed, minimum, remaining;
    private ProgressBar progress;
    private int statsVersion;
    private ImportTask task;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setup();
        getActionBar().setDisplayHomeAsUpEnabled(false);
        setTitle("My progress");
        scroll.setBackgroundColor(0xfff5f8f7);
        LinearLayout hero = new LinearLayout(this);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setPadding(5*unit,4*unit,5*unit,4*unit);
        hero.setBackground(panel(0xff005c54));
        page.addView(hero,-1,-2);
        line(hero,"Words learned",17,0xffd0fff2);
        learned = line(hero,"—",38,0xffffffff);
        learned.setTypeface(Typeface.DEFAULT_BOLD);
        progress = new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
        progress.setProgressTintList(ColorStateList.valueOf(0xff86eed0));
        progress.setProgressBackgroundTintList(ColorStateList.valueOf(0xff488982));
        hero.addView(progress,-1,5*unit);
        line(hero,"A word counts when its last 3 reviews were all Good or Easy.",14,0xffe6fff7);

        LinearLayout details = new LinearLayout(this);
        details.setOrientation(LinearLayout.VERTICAL);
        details.setBackground(panel(0xffffffff));
        details.setPadding(4*unit,2*unit,4*unit,2*unit);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1,-2);
        params.setMargins(0,4*unit,0,2*unit);
        page.addView(details,params);
        total = metric(details,"Total words");
        eligible = metric(details,"Eligible for lessons");
        minimum = line(details,"",14,0xff526575);
        generated = metric(details,"Lessons generated");
        completed = metric(details,"Lessons completed");
        line(details,"Counted once when you tap Start Learning.",14,0xff526575);
        remaining = label("",15);
        message = label("",15);
        Button learn = button("Learn / Review",() -> startActivity(new Intent(this,ReviewActivity.class)));
        learn.setBackgroundTintList(ColorStateList.valueOf(0xff00685f));
        learn.setTextColor(0xffffffff);
        button("Vocabulary",() -> startActivity(new Intent(this,VocabularyActivity.class)));
        button("Learning & Notifications",() -> startActivity(new Intent(this,StudySettingsActivity.class)));
        task = (ImportTask) getLastNonConfigurationInstance();
        if (task == null) task = new ImportTask();
        task.activity = this;
        render();
        StudyReminder.schedule(this);
    }

    private void render() {
        message.setText(task.status);
        message.setVisibility(task.status.isEmpty() ? View.GONE : View.VISIBLE);
        invalidateOptionsMenu();
    }

    private GradientDrawable panel(int color) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(color);
        background.setCornerRadius(4*unit);
        return background;
    }

    private TextView line(LinearLayout parent,String text,int size,int color) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextColor(color);
        view.setTextSize(size);
        parent.addView(view,-1,-2);
        return view;
    }

    private TextView metric(LinearLayout parent,String title) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0,2*unit,0,unit);
        parent.addView(row,-1,-2);
        line(row,title,16,0xff172d39).setLayoutParams(new LinearLayout.LayoutParams(0,-2,1));
        TextView value = line(row,"—",20,0xff00685f);
        value.setLayoutParams(new LinearLayout.LayoutParams(-2,-2));
        value.setTypeface(Typeface.DEFAULT_BOLD);
        return value;
    }

    @Override protected void onStart() {
        super.onStart();
        LearningStats.listen(this::refreshStats);
        refreshStats();
    }

    @Override protected void onStop() {
        LearningStats.listen(null);
        statsVersion++;
        super.onStop();
    }

    private void refreshStats() {
        int version = ++statsVersion;
        StudyStore.WORK.execute(() -> {
            try (VocabularyDatabase db = new VocabularyDatabase(getApplicationContext())) {
                LearningStats stats = new LearningStats(db);
                runOnUiThread(() -> {
                    if (version != statsVersion || isDestroyed()) return;
                    learned.setText(stats.learned + " / " + stats.total);
                    progress.setMax(Math.max(1,stats.total));
                    progress.setProgress(stats.learned);
                    total.setText(String.valueOf(stats.total));
                    eligible.setText(String.valueOf(stats.eligible));
                    minimum.setText("Score of " + stats.minimum + "/10 or higher");
                    generated.setText(String.valueOf(stats.generated));
                    completed.setText(String.valueOf(stats.completed));
                    remaining.setText(stats.total == 0 ? "Choose Import from the ⋮ menu to add Kindle words."
                            : "Eligible words without a lesson: " + stats.remaining);
                });
            } catch (SQLiteException e) {
                runOnUiThread(() -> {
                    if (version == statsVersion) remaining.setText("Could not load progress.");
                });
            }
        });
    }

    @Override public Object onRetainNonConfigurationInstance() {
        return task;
    }

    @Override protected void onDestroy() {
        if (task.activity == this) task.activity = null;
        super.onDestroy();
    }

    @Override public boolean onCreateOptionsMenu(Menu menu) {
        menu.add(Menu.NONE, STUDY, Menu.NONE, "Learn / Review");
        menu.add(Menu.NONE, VOCABULARY, Menu.NONE, "Vocabulary");
        menu.add(Menu.NONE, IMPORT, Menu.NONE, "Import").setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER);
        Menu settings = menu.addSubMenu("Settings");
        settings.add(Menu.NONE, PROMPT, Menu.NONE, "Prompt");
        settings.add(Menu.NONE, OPEN_AI, Menu.NONE, "OpenAI");
        settings.add(Menu.NONE, FREQUENCY, Menu.NONE, "Minimum Score");
        settings.add(Menu.NONE, LEARNING, Menu.NONE, "Learning & Notifications");
        return true;
    }

    @Override public boolean onPrepareOptionsMenu(Menu menu) {
        menu.findItem(IMPORT).setEnabled(!task.running);
        menu.findItem(VOCABULARY).setEnabled(!task.running);
        menu.findItem(FREQUENCY).setEnabled(!task.running);
        return true;
    }

    @Override public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == STUDY || item.getItemId() == LEARNING) {
            startActivity(new Intent(this, item.getItemId() == STUDY ? ReviewActivity.class : StudySettingsActivity.class));
            return true;
        }
        if (item.getItemId() == FREQUENCY) {
            showThreshold();
            return true;
        }
        if (item.getItemId() == OPEN_AI) {
            startActivity(new Intent(this, OpenAIActivity.class));
            return true;
        }
        if (item.getItemId() == PROMPT) {
            startActivity(new Intent(this, PromptActivity.class));
            return true;
        }
        if (item.getItemId() == VOCABULARY) {
            startActivity(new Intent(this, VocabularyActivity.class));
            return true;
        }
        if (item.getItemId() != IMPORT) return super.onOptionsItemSelected(item);
        startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), IMPORT);
        return true;
    }

    private void showThreshold() {
        new Thread(() -> {
            try (VocabularyDatabase db = new VocabularyDatabase(getApplicationContext())) {
                int current = db.threshold();
                int[] counts = db.pendingCounts();
                String[] choices = new String[10];
                for (int i = 1; i <= 10; i++) {
                    choices[i - 1] = i + "/10   •   Eligible: " + counts[i] + " of " + counts[1];
                }
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    AlertDialog picker = new AlertDialog.Builder(this).setTitle("Minimum word score")
                            .setSingleChoiceItems(choices, current - 1, null)
                            .setNegativeButton("Cancel", null)
                            .setNeutralButton("About scores", null)
                            .setPositiveButton("Save", (dialog, which) -> {
                                int minimum = ((AlertDialog) dialog).getListView().getCheckedItemPosition() + 1;
                                saveThreshold(minimum);
                            }).show();
                    picker.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v ->
                            new AlertDialog.Builder(this).setTitle("Word frequency in US dialogue")
                                    .setMessage("Scores are based on occurrences per million words in SUBTLEX-US film and TV subtitles (Brysbaert and New, 2009). They do not distinguish between meanings or reflect recent changes in usage.\n\n" +
                                            "1 – below 0.1\n2 – at least 0.1\n3 – at least 0.3\n4 – at least 1\n5 – at least 3\n6 – at least 10\n7 – at least 30\n8 – at least 100\n9 – at least 300\n10 – at least 1,000\n\n" +
                                            "1* means the word was not found. A minimum score of 1 includes all words. Changes apply to future batches and preserve existing lessons.")
                                    .setPositiveButton("OK", null).show());
                });
            } catch (SQLiteException e) {
                thresholdMessage("Could not load the minimum score.");
            }
        }, "ReadThreshold").start();
    }

    private void saveThreshold(int minimum) {
        new Thread(() -> {
            try (VocabularyDatabase db = new VocabularyDatabase(getApplicationContext())) {
                db.saveThreshold(minimum);
                thresholdMessage("Minimum score saved: " + minimum + "/10.");
            } catch (SQLiteException e) {
                thresholdMessage("Could not save the minimum score.");
            }
        }, "SaveThreshold").start();
    }

    private void thresholdMessage(String text) {
        runOnUiThread(() -> Toast.makeText(getApplicationContext(), text, Toast.LENGTH_SHORT).show());
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == IMPORT && resultCode == RESULT_OK && data != null && data.getData() != null) {
            task.start(getApplicationContext(), data.getData());
            render();
        }
    }

    // Keep progress and the result across screen rotations.
    private static final class ImportTask {
        MainActivity activity;
        boolean running;
        String status = "";

        void start(Context context, Uri uri) {
            running = true;
            status = "Importing words…";
            new Thread(() -> {
                String result = read(context, uri);
                new Handler(Looper.getMainLooper()).post(() -> {
                    running = false;
                    status = result;
                    if (activity != null) activity.render();
                    LearningStats.changed();
                });
            }, "KindleImport").start();
        }

        private String read(Context context, Uri uri) {
            try (InputStream input = context.getContentResolver().openInputStream(uri);
                 VocabularyDatabase db = new VocabularyDatabase(context)) {
                int count = db.importKindle(context.getCacheDir(), input);
                return "New words imported: " + count;
            } catch (IOException | RuntimeException e) {
                return "Could not import words. Check your Kindle vocab.db file and try again.";
            }
        }
    }
}
