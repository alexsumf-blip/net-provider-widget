package com.example.netwidget;

import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

public class MainActivity extends Activity {
    @Override
    protected void onResume() {
        super.onResume();
        NetService.start(this);
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(48, 48, 48, 48);

        TextView text = new TextView(this);
        text.setText(R.string.help);
        text.setGravity(Gravity.CENTER);
        text.setTextSize(16);
        box.addView(text);

        AppWidgetManager manager = getSystemService(AppWidgetManager.class);
        if (manager.isRequestPinAppWidgetSupported()) {
            Button add = new Button(this);
            add.setText(R.string.add_widget);
            add.setOnClickListener(v -> manager.requestPinAppWidget(
                    new ComponentName(this, NetWidget.class), null, null));
            box.addView(add);
        }
        setContentView(box);
    }
}
