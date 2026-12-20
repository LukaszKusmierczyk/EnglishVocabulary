package com.pmg.englishvocabulary;

import android.app.Activity;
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

import java.io.IOException;
import java.io.InputStream;

public class MainActivity extends Activity {
    private static final int IMPORT = 1;
    private static final int VOCABULARY = 2;
    private static final int PROMPT = 3;
    private static final int OPEN_AI = 4;
    private TextView message;
    private ImportTask task;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        message = new TextView(this);
        message.setTextSize(22);
        message.setGravity(Gravity.CENTER);
        message.setPadding(48, 48, 48, 48);
        setContentView(message);
        task = (ImportTask) getLastNonConfigurationInstance();
        if (task == null) task = new ImportTask();
        task.activity = this;
        render();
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
        menu.add(Menu.NONE, VOCABULARY, Menu.NONE, "Vocabulary");
        menu.add(Menu.NONE, IMPORT, Menu.NONE, "Import").setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER);
        Menu settings = menu.addSubMenu("Settings");
        settings.add(Menu.NONE, PROMPT, Menu.NONE, "Prompt");
        settings.add(Menu.NONE, OPEN_AI, Menu.NONE, "OpenAI");
        return true;
    }

    @Override public boolean onPrepareOptionsMenu(Menu menu) {
        menu.findItem(IMPORT).setEnabled(!task.running);
        menu.findItem(VOCABULARY).setEnabled(!task.running);
        return true;
    }

    @Override public boolean onOptionsItemSelected(MenuItem item) {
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
        String status = "Wybierz Import z menu ⋮\ni wskaż plik vocab.db z Kindle.";

        void start(Context context, Uri uri) {
            running = true;
            status = "Importowanie słów…";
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
                return "Zaimportowano nowych słów: " + count;
            } catch (IOException | RuntimeException e) {
                return "Nie udało się zaimportować słów. Sprawdź plik vocab.db z Kindle i spróbuj ponownie.";
            }
        }
    }
}
