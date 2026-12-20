package com.pmg.englishvocabulary;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.database.sqlite.SQLiteException;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.MenuItem;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;

import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class PromptActivity extends Activity {
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();
    private EditText editor;
    private Button paste;
    private Button clear;
    private Button save;
    private boolean loaded;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getActionBar().setDisplayHomeAsUpEnabled(true);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(16 * getResources().getDisplayMetrics().density);
        page.setPadding(pad, pad, pad, pad);

        paste = new Button(this);
        paste.setText("Wklej ze schowka");
        paste.setAllCaps(false);
        paste.setOnClickListener(v -> pasteFromClipboard());
        page.addView(paste, -1, -2);

        editor = new EditText(this);
        editor.setHint("Wklej tutaj prompt do generowania lekcji…");
        editor.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        editor.setGravity(Gravity.TOP | Gravity.START);
        page.addView(editor, new LinearLayout.LayoutParams(-1, 0, 1));
        save = new Button(this);
        save.setText("Save");
        save.setAllCaps(false);
        save.setOnClickListener(v -> accessPrompt(editor.getText().toString()));
        clear = new Button(this);
        clear.setText("Clear");
        clear.setAllCaps(false);
        clear.setOnClickListener(v -> editor.getText().clear());
        LinearLayout actions = new LinearLayout(this);
        actions.addView(clear, new LinearLayout.LayoutParams(0, -2, 1));
        actions.addView(save, new LinearLayout.LayoutParams(0, -2, 1));
        page.addView(actions, -1, -2);
        setContentView(page);

        if (state != null && state.containsKey("draft")) {
            editor.setText(state.getString("draft"));
            loaded = true;
        } else {
            accessPrompt(null);
        }
    }

    private void pasteFromClipboard() {
        ClipboardManager clipboard = getSystemService(ClipboardManager.class);
        ClipData clip = clipboard.getPrimaryClip();
        CharSequence text = clip == null || clip.getItemCount() == 0
                ? null : clip.getItemAt(0).getText();
        if (text == null || text.length() == 0) {
            notifyUser("Schowek nie zawiera tekstu.");
            return;
        }
        editor.requestFocus();
        int start = editor.getSelectionStart();
        int end = editor.getSelectionEnd();
        if (start < 0 || end < 0) start = end = editor.length();
        editor.getText().replace(Math.min(start, end), Math.max(start, end), text.toString());
        editor.setSelection(Math.min(start, end) + text.length());
    }

    // Null requests a read. An empty string explicitly clears the prompt.
    private void accessPrompt(String value) {
        editor.setEnabled(false);
        paste.setEnabled(false);
        clear.setEnabled(false);
        save.setEnabled(false);
        WORKER.execute(() -> {
            try (VocabularyDatabase db = new VocabularyDatabase(getApplicationContext())) {
                if (value == null) {
                    String prompt = db.getPrompt();
                    runOnUiThread(() -> {
                        editor.setText(prompt);
                        loaded = true;
                    });
                } else {
                    db.savePrompt(value);
                    notifyUser("Zapisano prompt.");
                }
            } catch (SQLiteException | IOException e) {
                notifyUser(value == null ? "Nie udało się odczytać prompta." : "Nie udało się zapisać prompta.");
            } finally {
                runOnUiThread(() -> {
                    if (isDestroyed()) return;
                    if (!loaded) {
                        finish();
                        return;
                    }
                    editor.setEnabled(true);
                    paste.setEnabled(true);
                    clear.setEnabled(true);
                    save.setEnabled(true);
                });
            }
        });
    }

    private void notifyUser(String message) {
        runOnUiThread(() -> Toast.makeText(getApplicationContext(), message, Toast.LENGTH_SHORT).show());
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        if (loaded) state.putString("draft", editor.getText().toString());
    }

    @Override public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() != android.R.id.home) return super.onOptionsItemSelected(item);
        finish();
        return true;
    }
}
