package org.ungoogled.addon.androidauto;

import android.app.Activity;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

public final class CarSettingsActivity extends Activity {
    @Override protected void onCreate(Bundle state) {
        String theme = getSharedPreferences("settings_preference", MODE_PRIVATE).getString("dark_mode", "FOLLOW_SYSTEM");
        boolean dark = "ON".equals(theme) || (!"OFF".equals(theme) &&
            (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES);
        setTheme(dark ? android.R.style.Theme_Material : android.R.style.Theme_Material_Light);
        super.onCreate(state);
        setTitle("Android Auto");

        ScrollView scroll = new ScrollView(this);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        int padding = CarSettings.dp(this, 20);
        body.setPadding(padding, padding, padding, padding);
        scroll.addView(body);
        setContentView(scroll);

        toggle(body, CarSettings.SATELLITE, "Satellite view in the car",
            "Use satellite imagery when Maps has no saved choice.");
        toggle(body, CarSettings.RESTORE, "Restore satellite view on startup",
            "Keep the last satellite view where Maps supports restoring it.");
        toggle(body, CarSettings.NAVATAR, "Keep your navatar in the car",
            "Keep the vehicle avatar you already use in Maps.");
        TextView label = new TextView(this);
        label.setText("Starting navigation zoom");
        label.setTextSize(17);
        body.addView(label);
        android.widget.RadioGroup choices = new android.widget.RadioGroup(this);
        int selected = CarSettings.zoom(this);
        for (int step = -4; step <= 4; step++) {
            final int value = step;
            android.widget.RadioButton button = new android.widget.RadioButton(this);
            button.setId(android.view.View.generateViewId());
            button.setText(step == 0 ? "Maps default" : (step > 0 ? "+" : "") + step + (step > 0 ? "  Zoom in" : "  Zoom out"));
            choices.addView(button);
            button.setChecked(step == selected);
            button.setOnClickListener(v -> CarSettings.preferences(this).edit().putInt(CarSettings.ZOOM, value).apply());
        }
        body.addView(choices);
    }

    private void toggle(LinearLayout body, String key, String title, String summary) {
        SharedPreferences prefs = CarSettings.preferences(this);
        Switch control = new Switch(this);
        control.setText(title);
        control.setChecked(prefs.getBoolean(key, false));
        control.setOnCheckedChangeListener((button, checked) -> prefs.edit().putBoolean(key, checked).apply());
        body.addView(control, new LinearLayout.LayoutParams(-1, -2));
        TextView detail = new TextView(this);
        detail.setText(summary);
        detail.setPadding(0, CarSettings.dp(this, 4), 0, CarSettings.dp(this, 20));
        body.addView(detail, new LinearLayout.LayoutParams(-1, -2));
    }
}
