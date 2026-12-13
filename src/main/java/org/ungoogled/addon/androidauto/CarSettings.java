package org.ungoogled.addon.androidauto;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.widget.LinearLayout;
import android.widget.TextView;

public final class CarSettings {
    static final String SATELLITE = "satellite";
    static final String RESTORE = "restoreSatellite";
    static final String NAVATAR = "keepNavatar";
    static final String ZOOM = "startingNavigationZoom";
    static int zoom(Context context) {
        return Math.max(-4, Math.min(4, preferences(context).getInt(ZOOM, 2)));
    }
    private static volatile Application application;

    private CarSettings() {}

    public static void initialize(Application app) { application = app; }

    static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences("maps_android_auto_addon", Context.MODE_PRIVATE);
    }

    private static boolean enabled(String key) {
        Application app = application;
        return app != null && preferences(app).getBoolean(key, false);
    }

    public static boolean satellite() { return enabled(SATELLITE); }
    public static boolean restoreSatellite() { return enabled(RESTORE); }
    public static boolean keepNavatar() { return enabled(NAVATAR); }

    public static void addCustomizationRow(Activity activity, LinearLayout body) {
        TextView row = new TextView(activity);
        row.setText("Android Auto");
        row.setTextSize(16);
        row.setMinHeight(dp(activity, 60));
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setPadding(dp(activity, 20), 0, dp(activity, 20), 0);
        if (body.getChildAt(0) instanceof LinearLayout) {
            LinearLayout first = (LinearLayout) body.getChildAt(0);
            if (first.getChildAt(0) instanceof TextView) {
                row.setTextColor(((TextView) first.getChildAt(0)).getTextColors());
            }
        }
        row.setOnClickListener(view -> activity.startActivity(new Intent(activity, CarSettingsActivity.class)));
        body.addView(row, new LinearLayout.LayoutParams(-1, -2));
    }

    static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
