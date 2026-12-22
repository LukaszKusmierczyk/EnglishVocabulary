package com.pmg.englishvocabulary;

import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;
import java.util.Locale;

// Keep framework widgets inside the app in English without changing the device language.
abstract class EnglishActivity extends Activity {
    @Override protected void attachBaseContext(Context base) {
        Configuration config = new Configuration(base.getResources().getConfiguration());
        config.setLocale(Locale.US);
        super.attachBaseContext(base.createConfigurationContext(config));
    }
}
