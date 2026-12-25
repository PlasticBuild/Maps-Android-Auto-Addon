// SPDX-License-Identifier: GPL-3.0
package org.ungoogled.addon.yahoo;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;

/** Runs inside the mail activity. Never retains an activity or draws outside its window. */
public final class MailTools {
    private static final String PREFIX = "org.ungoogled.addon.yahoo.";
    private static final String TAG = PREFIX + "tab";
    private static volatile Context app;
    private static volatile boolean self, domains, reminders;

    public static Context context() { return app; }
    public static boolean domainsEnabled() { return domains; }

    public static void attach(Activity activity) {
        try {
            Context c = activity.getApplicationContext();
            Bundle flags = c.getPackageManager().getApplicationInfo(
                c.getPackageName(), PackageManager.GET_META_DATA).metaData;
            if (flags == null) return;
            self = flags.getBoolean(PREFIX + "self");
            domains = flags.getBoolean(PREFIX + "domains");
            reminders = flags.getBoolean(PREFIX + "reminders");
            if (!self && !domains && !reminders) return;
            app = c;
            if (reminders) Reminders.restore(c);
            View window = activity.getWindow().getDecorView();
            window.post(() -> {
                if (activity.isFinishing() || activity.isDestroyed() || !(window instanceof FrameLayout)) return;
                try {
                    install(activity, (FrameLayout) window);
                } catch (RuntimeException ignored) {
                    // A window getting torn down must not interrupt Yahoo startup.
                }
            });
        } catch (Exception ignored) { }
    }

    private static void menu(Activity a) {
        ArrayList<String> choices = new ArrayList<>();
        ArrayList<Runnable> actions = new ArrayList<>();
        if (self) {
            choices.add("Emails to Myself");
            actions.add(() -> SelfMail.open(a));
        }
        if (domains) {
            choices.add("Blocked domains");
            actions.add(() -> DomainFilter.open(a));
        }
        if (reminders) {
            choices.add("Remind me to reply");
            actions.add(() -> Reminders.create(a));
            choices.add("Manage reminders");
            actions.add(() -> Reminders.manage(a));
        }
        new AlertDialog.Builder(a).setTitle("Mail tools")
            .setItems(choices.toArray(new String[0]), (dialog, index) -> {
                try { actions.get(index).run(); }
                catch (RuntimeException ex) { Toast.makeText(a, "Reopen your inbox and try again.", Toast.LENGTH_SHORT).show(); }
            }).setNegativeButton("Close", null).show();
    }

    private static void install(Activity a, FrameLayout root) {
        if (root.findViewWithTag(TAG) != null) return;
        float density = a.getResources().getDisplayMetrics().density;
        SharedPreferences prefs = a.getSharedPreferences("local_mail_tools", Context.MODE_PRIVATE);
        TextView tab = new TextView(a);
        tab.setTag(TAG);
        tab.setText("\u22ee");
        tab.setGravity(Gravity.CENTER);
        tab.setTextColor(Color.WHITE);
        tab.setTextSize(23);
        tab.setContentDescription("Mail tools. Drag to reposition.");
        tab.setElevation(5 * density);
        tab.setOnClickListener(v -> menu(a));
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
            Math.round(28 * density), Math.round(46 * density), Gravity.LEFT | Gravity.TOP);
        root.addView(tab, params);
        class Handle implements View.OnTouchListener {
            float downX, downY, startX, startY;
            boolean moved, right = prefs.getBoolean("edge", false);
            float level = prefs.getFloat("level", .65f);
            final float slop = ViewConfiguration.get(a).getScaledTouchSlop();
            final float inset = 52 * density;
            float range() { return Math.max(1f, root.getHeight() - params.height - 2 * inset); }
            void position() {
                tab.setTranslationX(right ? root.getWidth() - params.width : 0);
                tab.setTranslationY(inset + range() * level);
                GradientDrawable bg = new GradientDrawable();
                bg.setColor(0xdf5833b6);
                float r = 13 * density;
                bg.setCornerRadii(right ? new float[]{r,r,0,0,0,0,r,r} : new float[]{0,0,r,r,r,r,0,0});
                tab.setBackground(bg);
            }
            @Override public boolean onTouch(View view, MotionEvent e) {
                float x = e.getRawX(), y = e.getRawY();
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = x; downY = y; startX = tab.getTranslationX(); startY = tab.getTranslationY();
                        moved = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        if (Math.abs(x-downX) > slop || Math.abs(y-downY) > slop) moved = true;
                        if (moved) {
                            tab.setTranslationX(Math.max(0, Math.min(root.getWidth()-params.width, startX+x-downX)));
                            tab.setTranslationY(Math.max(inset, Math.min(inset+range(), startY+y-downY)));
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (!moved) { tab.performClick(); return true; }
                        right = tab.getTranslationX() + params.width/2f > root.getWidth()/2f;
                        level = (tab.getTranslationY()-inset)/range();
                        prefs.edit().putBoolean("edge", right).putFloat("level", level).apply();
                        position();
                        return true;
                    case MotionEvent.ACTION_CANCEL:
                        position();
                        return true;
                    default: return true;
                }
            }
        }
        Handle handle = new Handle();
        tab.setOnTouchListener(handle);
        root.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> {
            if (r-l != or-ol || b-t != ob-ot) handle.position();
        });
        handle.position();
    }
}
