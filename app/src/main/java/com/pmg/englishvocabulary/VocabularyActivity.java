package com.pmg.englishvocabulary;

import com.pmg.englishvocabulary.VocabularyDatabase.SortColumn;

import android.app.Activity;
import android.database.Cursor;
import android.database.sqlite.SQLiteException;
import android.os.Bundle;
import android.view.Gravity;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class VocabularyActivity extends Activity {
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final WordsAdapter adapter = new WordsAdapter();
    private SortColumn column = SortColumn.WORD;
    private boolean descending;
    private TextView wordHeader, dateHeader, generatedHeader, empty;
    private ListView list;
    private int request;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getActionBar().setDisplayHomeAsUpEnabled(true);
        if (state != null) {
            column = SortColumn.valueOf(state.getString("column", SortColumn.WORD.name()));
            descending = state.getBoolean("descending");
        }
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        Button generate = new Button(this);
        generate.setText("Generate Lessons");
        generate.setAllCaps(false);
        generate.setEnabled(false);
        page.addView(generate, -1, -2);
        LinearLayout header = row(true);
        wordHeader = (TextView) header.getChildAt(0);
        dateHeader = (TextView) header.getChildAt(1);
        generatedHeader = (TextView) header.getChildAt(2);
        wordHeader.setOnClickListener(v -> sort(SortColumn.WORD));
        dateHeader.setOnClickListener(v -> sort(SortColumn.IMPORTED));
        generatedHeader.setOnClickListener(v -> sort(SortColumn.GENERATED));
        page.addView(header);
        empty = new TextView(this);
        empty.setGravity(Gravity.CENTER);
        empty.setText("Wczytywanie…");
        page.addView(empty, -1, -1);
        list = new ListView(this);
        list.setEmptyView(empty);
        list.setAdapter(adapter);
        page.addView(list, -1, -1);
        setContentView(page);
        refresh();
    }

    private LinearLayout row(boolean header) {
        LinearLayout row = new LinearLayout(this);
        int pad = Math.round(12 * getResources().getDisplayMetrics().density);
        for (int i = 0; i < 3; i++) {
            TextView cell = new TextView(this);
            cell.setPadding(pad / 2, pad, pad / 2, pad);
            cell.setGravity(i == 2 ? Gravity.CENTER : Gravity.CENTER_VERTICAL);
            cell.setTextSize(header ? 14 : i == 0 ? 17 : 14);
            cell.setTextColor(header ? 0xff095b57 : i == 0 ? 0xff172d39 : 0xff465968);
            if (header) {
                cell.setBackgroundColor(0xffdeefec);
                cell.setMinHeight(4 * pad);
                cell.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            }
            row.addView(cell, new LinearLayout.LayoutParams(0, -1, 1));
        }
        return row;
    }

    private void sort(SortColumn selected) {
        descending = selected == column ? !descending : selected == SortColumn.IMPORTED;
        column = selected;
        refresh();
    }

    private void refresh() {
        String arrow = descending ? " ↓" : " ↑";
        wordHeader.setText("Word" + (column == SortColumn.WORD ? arrow : ""));
        dateHeader.setText("Imported" + (column == SortColumn.IMPORTED ? arrow : ""));
        generatedHeader.setText("Generated" + (column == SortColumn.GENERATED ? arrow : ""));
        SortColumn selected = column;
        boolean reverse = descending;
        int current = ++request;
        worker.execute(() -> {
            ArrayList<String[]> rows = new ArrayList<>();
            SimpleDateFormat format = new SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.ROOT);
            try (VocabularyDatabase db = new VocabularyDatabase(getApplicationContext());
                 Cursor cursor = db.getWords(selected, reverse)) {
                while (cursor.moveToNext()) {
                    String date = cursor.isNull(1) ? "Brak daty" : format.format(new Date(cursor.getLong(1)));
                    rows.add(new String[]{cursor.getString(0), date, Boolean.toString(cursor.getInt(2) != 0)});
                }
            } catch (SQLiteException e) {
                runOnUiThread(() -> show(current, new ArrayList<>(), "Nie udało się odczytać słów."));
                return;
            }
            runOnUiThread(() -> show(current, rows, "Brak słów. Wróć i wybierz Import z menu ⋮."));
        });
    }

    private void show(int current, ArrayList<String[]> rows, String message) {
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

    private final class WordsAdapter extends BaseAdapter {
        ArrayList<String[]> rows = new ArrayList<>();
        @Override public int getCount() { return rows.size(); }
        @Override public String[] getItem(int position) { return rows.get(position); }
        @Override public long getItemId(int position) { return position; }
        @Override public boolean areAllItemsEnabled() { return false; }
        @Override public boolean isEnabled(int position) { return false; }

        @Override public View getView(int position, View recycled, ViewGroup parent) {
            LinearLayout line = recycled == null ? row(false) : (LinearLayout) recycled;
            String[] entry = getItem(position);
            for (int i = 0; i < entry.length; i++) ((TextView) line.getChildAt(i)).setText(entry[i]);
            return line;
        }
    }
}
