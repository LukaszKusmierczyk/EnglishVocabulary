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
import android.view.Menu;
import android.view.MenuItem;
import android.widget.TextView;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.Toast;

import java.io.IOException;
import java.io.InputStream;

public class MainActivity extends EnglishActivity {
    private static final int IMPORT = 1;
    private static final int VOCABULARY = 2;
    private static final int PROMPT = 3;
    private static final int OPEN_AI = 4;
    private static final int FREQUENCY = 5;
    private static final int STUDY = 6, LEARNING = 7;
    private TextView message;
    private ImportTask task;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        message = new TextView(this);
        message.setTextSize(22);
        message.setGravity(Gravity.CENTER);
        message.setPadding(48, 48, 48, 48);
        LinearLayout home = new LinearLayout(this);
        home.setGravity(Gravity.CENTER);
        home.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(24 * getResources().getDisplayMetrics().density);
        home.setPadding(pad,pad,pad,pad);
        home.addView(message,-1,-2);
        Button learn = new Button(this);
        learn.setAllCaps(false);
        learn.setText("Learn / Review");
        learn.setOnClickListener(v -> startActivity(new Intent(this,ReviewActivity.class)));
        home.addView(learn,-1,-2);
        Button settings = new Button(this);
        settings.setAllCaps(false);
        settings.setText("Learning & Notifications");
        settings.setOnClickListener(v -> startActivity(new Intent(this,StudySettingsActivity.class)));
        home.addView(settings,-1,-2);
        setContentView(home);
        task = (ImportTask) getLastNonConfigurationInstance();
        if (task == null) task = new ImportTask();
        task.activity = this;
        render();
        StudyReminder.schedule(this);
    }

    private void render() {
        message.setText(task.status);
        invalidateOptionsMenu();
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
        String status = "Learn and review\n\nOpen the ⋮ menu to import words or browse Vocabulary.";

        void start(Context context, Uri uri) {
            running = true;
            status = "Importing words…";
            new Thread(() -> {
                String result = read(context, uri);
                new Handler(Looper.getMainLooper()).post(() -> {
                    running = false;
                    status = result;
                    if (activity != null) activity.render();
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
