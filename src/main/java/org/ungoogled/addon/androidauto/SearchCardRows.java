package org.ungoogled.addon.androidauto;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Application;
import android.content.Context;
import android.content.res.Resources;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.webkit.WebView;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.facebook.litho.ComponentHost;
import com.facebook.litho.TextContent;

import java.lang.ref.WeakReference;
import java.util.WeakHashMap;

/** A last check on the phone search list, after a server-defined card has bound its views. */
public final class SearchCardRows {
    static final int RESULTS = 0x7f0b0a29;
    private static final int SPONSORED = 0x7f1401bd;
    private static final int ABOUT = 0x7f14001a;
    private static final int ABOUT_AI = 0x7f140019;
    private static final int DIRECTIONS = 0x7f140dca;
    private static final int CALL = 0x7f14051d;
    private static final int WEBSITE = 0x7f141977;
    private static final int BADGE = 1, MENU = 2, ACTION = 4;
    private static final WeakHashMap<View, Boolean> collapsed = new WeakHashMap<>();
    private static final WeakHashMap<ViewGroup, Labels> lists = new WeakHashMap<>();
    private static int measurements;
    private static int matches;

    // The patch binds this method to bearinmindcat's live flag in the output APK.
    static boolean enabled() { return false; }

    static final class Labels {
        final String badge, about, aboutAi, directions, call, website;
        Labels(Resources r) {
            this(r.getString(SPONSORED), r.getString(ABOUT), r.getString(ABOUT_AI),
                r.getString(DIRECTIONS), r.getString(CALL), r.getString(WEBSITE));
        }
        Labels(String badge, String about, String aboutAi, String directions, String call, String website) {
            this.badge = badge;
            this.about = about;
            this.aboutAi = aboutAi;
            this.directions = directions;
            this.call = call;
            this.website = website;
        }
        int classify(CharSequence value) {
            if (value == null || value.length() == 0 || value.length() > 256) return 0;
            String s = value.toString().trim();
            if (s.equalsIgnoreCase(badge)) return BADGE;
            if (s.length() > badge.length() && s.regionMatches(true, 0, badge, 0, badge.length())) {
                String rest = s.substring(badge.length()).trim();
                if (rest.startsWith("·") || rest.startsWith("•")) return BADGE;
            }
            if (s.equalsIgnoreCase(about) || s.equalsIgnoreCase(aboutAi)) return MENU;
            if (s.equalsIgnoreCase(directions) || s.equalsIgnoreCase(call) || s.equalsIgnoreCase(website)) return ACTION;
            return 0;
        }
    }

    private static final int MOUNTED = 8;

    private static boolean paid(int bits) {
        bits &= BADGE | MENU | ACTION;
        return (bits & (BADGE | MENU)) != 0 && (bits & (bits - 1)) != 0;
    }

    private static boolean recycler(View view) {
        for (Class<?> type = view.getClass(); type != null && type != ViewGroup.class; type = type.getSuperclass()) {
            if (type.getName().equals("android.support.v7.widget.RecyclerView")) return true;
        }
        return false;
    }

    private static int mountedSignals(View view, Labels labels) {
        if (!(view instanceof ComponentHost)) return 0;
        TextContent content = ((ComponentHost) view).getTextContent();
        if (content == null) return 0;
        int bits = 0;
        for (CharSequence item : content.getTextItems()) {
            bits |= labels.classify(item);
            if (paid(bits)) break;
        }
        return bits == 0 ? 0 : bits | MOUNTED;
    }

    static int inspectRow(View v, Labels labels) {
        if (v.getVisibility() != View.VISIBLE) return 0;
        int bits = labels.classify(v.getContentDescription()) | mountedSignals(v, labels);
        if (v instanceof TextView) bits |= labels.classify(((TextView) v).getText());
        if (v instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) v;
            // A nested list can contain several independent places. Its disclosure cannot
            // classify the entire enclosing row. A horizontal action strip is part of one card.
            if (recycler(group) && !group.canScrollHorizontally(1) && !group.canScrollHorizontally(-1)) return bits;
            for (int i = 0; i < group.getChildCount() && !paid(bits); i++) {
                bits |= inspectRow(group.getChildAt(i), labels);
            }
        }
        return bits;
    }

    private static Labels labels(ViewGroup list) {
        Labels result = lists.get(list);
        if (result != null) return result;
        result = new Labels(list.getResources());
        lists.put(list, result);
        final Labels words = result;
        // ViewTreeObserver is shared by a window. Remove the listener when the list leaves it.
        ViewTreeObserver.OnGlobalLayoutListener observer = () -> {
            boolean on = enabled();
            for (int i = 0; i < list.getChildCount(); i++) {
                View child = list.getChildAt(i);
                boolean wasHidden = collapsed.containsKey(child);
                if (on && Boolean.TRUE.equals(collapsed.get(child))) continue;
                if ((on && paid(inspectRow(child, words))) != wasHidden) {
                    child.requestLayout();
                }
            }
        };
        list.getViewTreeObserver().addOnGlobalLayoutListener(observer);
        list.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            public void onViewAttachedToWindow(View v) {}
            public void onViewDetachedFromWindow(View v) {
                if (v.getViewTreeObserver().isAlive()) v.getViewTreeObserver().removeOnGlobalLayoutListener(observer);
                v.removeOnAttachStateChangeListener(this);
                lists.remove(list);
            }
        });
        return result;
    }

    public static void beforeBind(View row) {
        if (collapsed.remove(row) != null) row.forceLayout();
    }

    public static int heightSpec(ViewGroup list, View row, int nativeSpec) {
        if (list == null || list.getId() != RESULTS) {
            if (collapsed.remove(row) != null) row.forceLayout();
            return nativeSpec;
        }
        measurements++;
        boolean on = enabled();
        // A zero-height Litho host can unmount its text. Keep its decision only until
        // the adapter binds the holder again, including a rebind at the same position.
        if (on && Boolean.TRUE.equals(collapsed.get(row))) {
            return View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.EXACTLY);
        }
        int bits = on ? inspectRow(row, labels(list)) : 0;
        boolean hide = paid(bits);
        boolean wasHidden = collapsed.containsKey(row);
        if (hide != wasHidden) {
            if (hide) { collapsed.put(row, (bits & MOUNTED) != 0); matches++; }
            else collapsed.remove(row);
            // An unconstrained WRAP_CONTENT spec may otherwise reuse a previous zero height.
            row.forceLayout();
        }
        return hide ? View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.EXACTLY) : nativeSpec;
    }

    private static final String REPORT = "maps_addon_search_filter";
    private static String report(Context c) {
        return c.getSharedPreferences(REPORT, 0).getString("inspection", "No screen inspection yet.");
    }

    public static void addStatus(Activity activity, LinearLayout body) {
        Button button = new Button(activity);
        button.setAllCaps(false);
        button.setText("Search filter status");
        body.addView(button);
        button.setOnClickListener(v -> new AlertDialog.Builder(activity)
            .setTitle("Search filter 0.2.4")
            .setMessage("Live filter " + (enabled() ? "on" : "off") +
                "\nSearch row measurements this session: " + measurements +
                "\nSponsored row collapses: " + matches + "\n\n" + report(activity))
            .setPositiveButton("Close", null)
            .setNeutralButton("Inspect next search", (d, w) -> Capture.start(activity))
            .show());
    }

    // User-triggered, bounded inspection of view types and resource IDs only.
    // Keep it local so it can be read from the phone after returning to Customization.
    private static final class Capture implements Application.ActivityLifecycleCallbacks, Runnable {
        static Capture current;
        final Application app;
        final Handler handler = new Handler(Looper.getMainLooper());
        final long deadline = SystemClock.uptimeMillis() + 60000;
        WeakReference<Activity> maps = new WeakReference<>(null);
        String last = "The Maps screen was not observed.";

        Capture(Application app) { this.app = app; }
        static void start(Activity activity) {
            if (current != null) current.stop();
            Capture c = new Capture(activity.getApplication());
            current = c;
            c.save("Inspection armed. Search for food within one minute.");
            c.app.registerActivityLifecycleCallbacks(c);
            c.handler.postDelayed(c, 1000);
            android.widget.Toast.makeText(activity, "Search for food. Then reopen Search filter status.", 1).show();
            activity.finish();
        }

        void save(String text) { app.getSharedPreferences(REPORT, 0).edit().putString("inspection", text).apply(); }
        void stop() {
            handler.removeCallbacks(this);
            app.unregisterActivityLifecycleCallbacks(this);
            current = null;
        }
        public void run() {
            Activity a = maps.get();
            if (a != null && a.hasWindowFocus()) {
                View decor = a.getWindow().getDecorView();
                Sample sample = new Sample(new Labels(a.getResources()));
                sample.visit(decor);
                last = "Search list " + (decor.findViewById(RESULTS) == null ? "absent" : "present") +
                    " · Text views " + sample.texts + " · Compose views " + sample.compose + " · Web views " + sample.web;
                if (sample.path != null) {
                    save(last + "\nDisclosure view → parents\n" + sample.path);
                    stop();
                    return;
                }
                save(last + "\nNo visible disclosure found in native views.");
            }
            if (SystemClock.uptimeMillis() >= deadline) { save(last + "\nInspection ended."); stop(); }
            else handler.postDelayed(this, 1200);
        }
        public void onActivityResumed(Activity a) {
            if (a.getClass().getName().equals("com.google.android.maps.MapsActivity")) maps = new WeakReference<>(a);
        }
        public void onActivityPaused(Activity a) { if (maps.get() == a) maps.clear(); }
        public void onActivityCreated(Activity a, Bundle s) {}
        public void onActivityStarted(Activity a) {}
        public void onActivityStopped(Activity a) {}
        public void onActivitySaveInstanceState(Activity a, Bundle s) {}
        public void onActivityDestroyed(Activity a) {}
    }

    private static final class Sample {
        final Labels labels;
        int texts, compose, web;
        String path;
        Sample(Labels labels) { this.labels = labels; }
        void visit(View v) {
            if (path != null || v.getVisibility() != View.VISIBLE) return;
            int bits = labels.classify(v.getContentDescription()) | mountedSignals(v, labels);
            if (v instanceof TextView) { texts++; bits |= labels.classify(((TextView)v).getText()); }
            if (v instanceof WebView) web++;
            if (v.getClass().getName().contains("ComposeView")) compose++;
            if ((bits & (BADGE | MENU)) != 0 && v.getGlobalVisibleRect(new android.graphics.Rect())) {
                StringBuilder info = new StringBuilder();
                for (View item = v; item != null && info.length() < 1800;) {
                    if (info.length() > 0) info.append(" → ");
                    info.append(item.getClass().getSimpleName());
                    if (item.getId() != View.NO_ID) {
                        try { info.append(" #").append(item.getResources().getResourceEntryName(item.getId())); }
                        catch (Resources.NotFoundException ignored) {}
                    }
                    ViewParent parent = item.getParent();
                    item = parent instanceof View ? (View) parent : null;
                }
                path = info.toString();
            }
            if (v instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) v;
                for (int i = 0; path == null && i < group.getChildCount(); i++) visit(group.getChildAt(i));
            }
        }
    }
}
