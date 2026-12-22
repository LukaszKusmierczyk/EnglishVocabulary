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
        label("Notifications",22);
        reminders = new Switch(this);
        reminders.setText("Lessons and flashcards");
        reminders.setChecked(options.enabled);
        reminders.setMinHeight(unit * 12);
        reminders.setId(100);
        page.addView(reminders);
        permission = label("",15);
        button("Test Notification", () -> new AlertDialog.Builder(this)
                .setTitle("Test Notification")
                .setItems(new String[]{"New word • Lesson", "Review • Flashcard"},
                        (dialog, index) -> test(index == 1))
                .setNegativeButton("Cancel",null).show());
        label("Tests run immediately, even outside study hours. They do not affect your progress.",15);
        button("Android notification settings", () -> {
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
        label("Android may delay reminders. Tap Later to snooze without rating the card.",15);
        input(7);
        label("Learning and FSRS",22);
        label("Due cards come first, followed by new lessons in order of score. Set the daily limit to zero to pause new words.",15);
        for (int i=0;i<7;i++) input(i);
        label("Consecutive Again ratings bring back the full lesson. Hard, Good, and Easy reset the error count. Schedule changes apply to future ratings.",15);
        button("Save",this::save);
        button("Restore defaults", () -> {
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
        start.setText(String.format(Locale.ROOT,"From %02d:%02d",options.start/60,options.start%60));
        end.setText(String.format(Locale.ROOT,"Until %02d:%02d",options.end/60,options.end%60));
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putInt("start",options.start);
        state.putInt("end",options.end);
        super.onSaveInstanceState(state);
    }

    @Override protected void onResume() {
        super.onResume();
        permission.setText(StudyReminder.allowed(this) ? "Notifications are allowed." :
                "Notifications are blocked. Turn on reminders and tap Save, or change Android permissions.");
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
            Toast.makeText(this,"Choose different start and end times.",Toast.LENGTH_LONG).show();
            return;
        }
        for (int i=0;i<fields.length;i++) {
            int value;
            try { value = Integer.parseInt(fields[i].getText().toString()); }
            catch (NumberFormatException e) { value=-1; }
            if (value<StudyOptions.MIN[i] || value>StudyOptions.MAX[i]) {
                fields[i].setError("Range: "+StudyOptions.MIN[i]+"–"+StudyOptions.MAX[i]);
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
        Toast.makeText(this,blocked ? "Saved. Allow notifications in Android settings." : "Learning settings saved.",
                Toast.LENGTH_LONG).show();
        if (!blocked) finish();
    }
}
