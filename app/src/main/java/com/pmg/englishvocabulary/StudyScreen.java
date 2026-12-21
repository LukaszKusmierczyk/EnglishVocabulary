package com.pmg.englishvocabulary;

import android.app.Activity;
import android.os.Build;
import android.view.MenuItem;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toolbar;

abstract class StudyScreen extends Activity {
    LinearLayout page;
    ScrollView scroll;
    int unit;

    void setup() {
        unit = Math.round(4 * getResources().getDisplayMetrics().density);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        if (Build.VERSION.SDK_INT >= 35) {
            getWindow().setDecorFitsSystemWindows(false);
            root.setOnApplyWindowInsetsListener((v,insets) -> {
                android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                v.setPadding(bars.left,bars.top,bars.right,bars.bottom);
                return insets;
            });
        }
        Toolbar bar = new Toolbar(this);
        root.addView(bar,-1,-2);
        setActionBar(bar);
        getActionBar().setDisplayHomeAsUpEnabled(true);
        scroll = new ScrollView(this);
        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(5*unit,4*unit,5*unit,8*unit);
        scroll.addView(page);
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        setContentView(root);
    }

    TextView label(String content, int size) {
        TextView t = new TextView(this);
        t.setText(content);
        t.setTextSize(size);
        t.setTextColor(size >= 20 ? 0xff00685f : 0xff172d39);
        t.setPadding(0,3*unit,0,2*unit);
        page.addView(t);
        return t;
    }

    Button button(String text, Runnable click) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setOnClickListener(v -> click.run());
        page.addView(b,-1,-2);
        return b;
    }

    @Override public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() != android.R.id.home) return super.onOptionsItemSelected(item);
        finish();
        return true;
    }
}
