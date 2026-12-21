package com.pmg.englishvocabulary;

import android.Manifest;
import android.app.TimePickerDialog;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.widget.*;
import java.util.Locale;

public class StudySettingsActivity extends StudyScreen {
    private StudyOptions options;
    private final EditText[] fields = new EditText[StudyOptions.NAMES.length];
    private Switch reminders;
    private TextView permission;
    private Button start, end;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setup();
        options = StudyOptions.read(this);
        label("Powiadomienia",22);
        reminders = new Switch(this);
        reminders.setText("Lekcje i fiszki");
        reminders.setChecked(options.enabled);
        reminders.setMinHeight(unit * 12);
        reminders.setId(100);
        page.addView(reminders);
        permission = label("",15);
        button("Test Notification", () -> new AlertDialog.Builder(this)
                .setTitle("Test Notification")
                .setItems(new String[]{"Nowe słowo • lekcja", "Powtórka • fiszka"},
                        (dialog, index) -> test(index == 1))
                .setNegativeButton("Anuluj",null).show());
        label("Test działa od razu, także poza godzinami nauki. Nie zmienia postępów.",15);
        button("Ustawienia powiadomień Androida", () -> {
            Intent i = Build.VERSION.SDK_INT >= 26
                    ? new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,getPackageName())
                    : new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,android.net.Uri.parse("package:"+getPackageName()));
            startActivity(i);
        });
        if (state != null) {
            options.start = state.getInt("start",options.start);
            options.end = state.getInt("end",options.end);
        }
        start = button("", () -> pick(true));
        end = button("", () -> pick(false));
        times();
        label("Android może opóźniać przypomnienia. Later odkłada słowo bez oceny.",15);
        input(7);
        label("Nauka i FSRS",22);
        label("Najpierw zaległe fiszki, potem nowe lekcje według Score. Zero nowych słów wstrzymuje ich wprowadzanie.",15);
        for (int i=0;i<7;i++) input(i);
        label("Po kolejnych Again wrócisz do pełnej lekcji. Hard, Good i Easy zerują licznik błędów. Zmiany terminów dotyczą następnych ocen.",15);
        button("Save",this::save);
        button("Przywróć wartości domyślne", () -> {
            options = new StudyOptions();
            for (int i=0;i<fields.length;i++) fields[i].setText(String.valueOf(options.values[i]));
            reminders.setChecked(false);
            times();
        });
    }

    private void input(int i) {
        TextView title = label(StudyOptions.LABELS[i],16);
        EditText field = fields[i] = new EditText(this);
        field.setId(200+i);
        title.setLabelFor(field.getId());
        field.setInputType(InputType.TYPE_CLASS_NUMBER);
        field.setText(String.valueOf(options.values[i]));
        page.addView(field);
    }

    private void pick(boolean first) {
        int value = first ? options.start : options.end;
        new TimePickerDialog(this,(view,h,m) -> {
            if (first) options.start=h*60+m; else options.end=h*60+m;
            times();
        },value/60,value%60,true).show();
    }

    private void times() {
        start.setText(String.format(Locale.ROOT,"Od %02d:%02d",options.start/60,options.start%60));
        end.setText(String.format(Locale.ROOT,"Do %02d:%02d",options.end/60,options.end%60));
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putInt("start",options.start);
        state.putInt("end",options.end);
        super.onSaveInstanceState(state);
    }

    @Override protected void onResume() {
        super.onResume();
        permission.setText(StudyReminder.allowed(this) ? "Android zezwala na powiadomienia." :
                "Brak zgody Androida. Włącz przypomnienia i wybierz Save lub zmień uprawnienia systemowe.");
        if (StudyOptions.read(this).enabled) StudyReminder.schedule(this);
    }

    private void test(boolean review) {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},review ? 3 : 2);
            return;
        }
        StudyReminder.preview(this,review);
    }

    private void save() {
        if (options.start == options.end) {
            Toast.makeText(this,"Wybierz różne godziny rozpoczęcia i zakończenia.",Toast.LENGTH_LONG).show();
            return;
        }
        for (int i=0;i<fields.length;i++) {
            int value;
            try { value = Integer.parseInt(fields[i].getText().toString()); }
            catch (NumberFormatException e) { value=-1; }
            if (value<StudyOptions.MIN[i] || value>StudyOptions.MAX[i]) {
                fields[i].setError("Zakres: "+StudyOptions.MIN[i]+"–"+StudyOptions.MAX[i]);
                fields[i].requestFocus();
                return;
            }
            options.values[i]=value;
        }
        options.enabled = reminders.isChecked();
        options.save(this);
        StudyReminder.clear(this,-1);
        if (options.enabled && Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},1);
        } else saved();
    }

    @Override public void onRequestPermissionsResult(int code,String[] names,int[] results) {
        super.onRequestPermissionsResult(code,names,results);
        if (code==1) saved();
        if (code==2 || code==3) StudyReminder.preview(this,code==3);
    }

    private void saved() {
        StudyReminder.applySettings(this);
        boolean blocked = options.enabled && !StudyReminder.allowed(this);
        Toast.makeText(this,blocked ? "Zapisano. Zezwól na powiadomienia w Androidzie." : "Zapisano ustawienia nauki.",
                Toast.LENGTH_LONG).show();
        if (!blocked) finish();
    }
}
