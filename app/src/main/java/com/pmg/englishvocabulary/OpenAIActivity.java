package com.pmg.englishvocabulary;

import android.app.AlertDialog;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.MenuItem;
import android.view.View;
import android.view.WindowManager;
import android.widget.*;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class OpenAIActivity extends EnglishActivity {
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();
    private static final String[] MODELS = {"gpt-5.4-mini", "gpt-5.4", "Other model…"};
    private enum Action { LOAD, SAVE, TEST, CLEAR }
    private OpenAISettings settings;
    private LinearLayout page;
    private EditText token, custom;
    private Spinner models;
    private TextView status;
    private Button clear;
    private boolean saved;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        getActionBar().setDisplayHomeAsUpEnabled(true);
        settings = new OpenAISettings(this);
        ScrollView scroll = new ScrollView(this);
        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(20 * getResources().getDisplayMetrics().density);
        page.setPadding(pad, pad, pad, pad);
        scroll.addView(page);
        setContentView(scroll);

        label("API key");
        token = new EditText(this);
        token.setSingleLine(true);
        token.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        token.setSaveEnabled(false);
        if (Build.VERSION.SDK_INT >= 26) token.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        page.addView(token);
        label("Model");
        models = new Spinner(this);
        models.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, MODELS));
        models.setMinimumHeight(3 * pad);
        page.addView(models);
        custom = new EditText(this);
        custom.setSingleLine(true);
        custom.setHint("Model ID");
        custom.setVisibility(View.GONE);
        page.addView(custom);
        models.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onNothingSelected(AdapterView<?> parent) {}
            @Override public void onItemSelected(AdapterView<?> parent, View view, int pos, long id) {
                custom.setVisibility(pos == MODELS.length - 1 ? View.VISIBLE : View.GONE);
            }
        });
        label("Test access to the model without generating a lesson. Tap Save to keep your changes.");
        button("Test Connection", v -> run(Action.TEST));
        button("Save", v -> run(Action.SAVE));
        status = label("");
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        clear = button("Remove saved OpenAI settings", v -> new AlertDialog.Builder(this)
                .setMessage("Remove the API key and model selection from this phone?")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Remove", (dialog, which) -> run(Action.CLEAR)).show());
        run(Action.LOAD);
    }

    private TextView label(String text) {
        TextView label = new TextView(this);
        label.setText(text);
        label.setTextSize(16);
        label.setPadding(0, page.getPaddingTop(), 0, page.getPaddingTop() / 2);
        page.addView(label);
        return label;
    }

    private Button button(String text, View.OnClickListener listener) {
        Button button = new Button(this);
        button.setText(text);
        button.setAllCaps(false);
        button.setOnClickListener(listener);
        page.addView(button);
        return button;
    }

    private void run(Action action) {
        int choice = Math.max(0, models.getSelectedItemPosition());
        String model = choice == MODELS.length - 1 ? custom.getText().toString().trim() : MODELS[choice];
        String input = token.getText().toString().trim();
        if (action == Action.TEST || action == Action.SAVE) {
            if (!OpenAIConnection.validModel(model)) {
                status.setText("Enter a valid model ID.");
                return;
            }
            if (!(saved && input.isEmpty()) && !input.matches("[!-~]+")) {
                status.setText("Paste your API key without spaces or line breaks.");
                return;
            }
        }
        enable(false);
        status.setText(action == Action.TEST ? "Connecting to OpenAI…" : "Please wait…");
        WORKER.execute(() -> {
            try {
                if (action == Action.LOAD || action == Action.CLEAR) {
                    if (action == Action.CLEAR) settings.clear();
                    String[] data = settings.read();
                    runOnUiThread(() -> display(data == null ? null : data[0], ""));
                    return;
                }
                String key = input;
                if (key.isEmpty()) {
                    String[] stored = settings.read();
                    if (stored == null) throw new IOException();
                    key = stored[1];
                }
                if (action == Action.SAVE) {
                    settings.save(model, key);
                    runOnUiThread(() -> display(model, "OpenAI settings saved on this phone."));
                } else {
                    String result = OpenAIConnection.test(model, key);
                    runOnUiThread(() -> status.setText(result));
                }
            } catch (IOException | GeneralSecurityException | RuntimeException e) {
                runOnUiThread(() -> status.setText("Could not complete the operation. Check your settings and try again."));
            } finally {
                runOnUiThread(() -> enable(true));
            }
        });
    }

    private void display(String model, String message) {
        saved = model != null;
        token.setText("");
        token.setHint(saved ? "Key saved • Paste to replace" : "Paste your API key");
        clear.setVisibility(saved ? View.VISIBLE : View.GONE);
        int index = 0;
        while (saved && index < MODELS.length - 1 && !MODELS[index].equals(model)) index++;
        models.setSelection(index);
        custom.setText(index == MODELS.length - 1 ? model : "");
        status.setText(message);
    }

    private void enable(boolean enabled) {
        for (int i = 0; i < page.getChildCount(); i++) page.getChildAt(i).setEnabled(enabled);
    }

    @Override public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() != android.R.id.home) return super.onOptionsItemSelected(item);
        finish();
        return true;
    }
}
