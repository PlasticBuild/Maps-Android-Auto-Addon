package org.ungoogled.addon.phone;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.WindowInsets;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;
import java.lang.ref.WeakReference;
import java.util.WeakHashMap;

/** Phone MainLayout only. All callbacks run on the UI thread. */
public final class BottomSearch implements ViewTreeObserver.OnPreDrawListener,
        ViewTreeObserver.OnGlobalLayoutListener, View.OnAttachStateChangeListener,
        SharedPreferences.OnSharedPreferenceChangeListener {
    private static final String KEY = "bottomSearch";
    private static final WeakHashMap<ViewGroup, WeakReference<BottomSearch>> active = new WeakHashMap<>();

    private static SharedPreferences settings(Context context) {
        return context.getSharedPreferences("maps_phone_layout", Context.MODE_PRIVATE);
    }

    public static void row(LinearLayout body) {
        Context context = body.getContext();
        SharedPreferences prefs = settings(context);
        Switch toggle = new Switch(context);
        float density = context.getResources().getDisplayMetrics().density;
        int pad = Math.round(20 * density);
        toggle.setText("Bottom search bar and shortcuts");
        toggle.setTextSize(16);
        toggle.setGravity(Gravity.CENTER_VERTICAL);
        toggle.setPadding(pad, pad / 2, pad, pad / 2);
        toggle.setSwitchPadding(pad / 2);
        toggle.setMinHeight(3 * pad);
        if (body.getChildAt(0) instanceof LinearLayout) {
            View label = ((LinearLayout) body.getChildAt(0)).getChildAt(0);
            if (label instanceof TextView) toggle.setTextColor(((TextView) label).getTextColors());
        }
        toggle.setChecked(prefs.getBoolean(KEY, true));
        toggle.setOnCheckedChangeListener((button, value) -> prefs.edit().putBoolean(KEY, value).apply());
        body.addView(toggle, new LinearLayout.LayoutParams(-1, -2));
    }

    // Called during the native screen transition, before Maps builds animations.
    public static void state(ViewGroup root, boolean home) {
        WeakReference<BottomSearch> ref = active.get(root);
        BottomSearch controller = ref == null ? null : ref.get();
        if (!home) {
            if (controller != null) {
                controller.onViewDetachedFromWindow(root);
                root.removeOnAttachStateChangeListener(controller);
            }
            active.remove(root);
        } else if (controller == null) {
            controller = new BottomSearch(root);
            active.put(root, new WeakReference<>(controller));
            root.addOnAttachStateChangeListener(controller);
            if (root.isAttachedToWindow()) controller.onViewAttachedToWindow(root);
        } else {
            controller.reset();
            root.invalidate();
        }
    }

    private final ViewGroup root;
    private final SharedPreferences prefs;
    private final Shift bar, shortcuts, directions, location;
    private final View sheetHost, overlay, secondaryOverlay, footer, compass, nav;
    private final int[] position = new int[2];
    private View sheet, tabs, bottomNav;
    private ViewTreeObserver observer;

    private BottomSearch(ViewGroup root) {
        this.root = root;
        prefs = settings(root.getContext());
        // Stable direct children in base_main_internal. Do not reparent or clone the controls.
        bar = new Shift(child(0x7f0b0a2e));
        shortcuts = new Shift(child(0x7f0b0161));
        directions = new Shift(child(0x7f0b07c2));
        location = new Shift(child(0x7f0b07c5));
        sheetHost = child(0x7f0b04ae);
        overlay = child(0x7f0b0195);
        secondaryOverlay = child(0x7f0b0a43);
        footer = child(0x7f0b044f);
        compass = child(0x7f0b024e);
        nav = child(0x7f0b069e);
    }

    private View child(int id) {
        for (int i = 0; i < root.getChildCount(); i++) {
            View v = root.getChildAt(i);
            if (v.getId() == id) return v;
        }
        return null;
    }

    @Override public void onViewAttachedToWindow(View v) {
        prefs.registerOnSharedPreferenceChangeListener(this);
        watch(prefs.getBoolean(KEY, true));
    }

    @Override public void onViewDetachedFromWindow(View v) {
        prefs.unregisterOnSharedPreferenceChangeListener(this);
        watch(false);
    }

    @Override public void onSharedPreferenceChanged(SharedPreferences p, String key) {
        if (KEY.equals(key)) watch(p.getBoolean(KEY, true));
    }

    private void watch(boolean enabled) {
        if (observer != null && observer.isAlive()) {
            observer.removeOnPreDrawListener(this);
            observer.removeOnGlobalLayoutListener(this);
        }
        observer = null;
        sheet = tabs = bottomNav = null;
        reset();
        if (enabled && bar.view != null && root.isAttachedToWindow()) {
            observer = root.getViewTreeObserver();
            observer.addOnGlobalLayoutListener(this);
            observer.addOnPreDrawListener(this);
            onGlobalLayout();
            root.invalidate();
        }
    }

    @Override public void onGlobalLayout() {
        // The sheet and tabs can be rebuilt on folding, rotation or tab changes.
        sheet = sheetHost == null ? null : sheetHost.findViewById(0x7f0b040b);
        tabs = root.findViewById(0x7f0b04b2);
        bottomNav = root.findViewById(0x7f0b018c);
    }

    private static boolean visible(View v) {
        return v != null && v.getHeight() > 0 && v.getWidth() > 0 && v.getAlpha() > 0 && v.isShown();
    }

    // Preserve translation controlled by Maps, even when Maps overwrites it mid-animation.
    // Moving the actual views leaves layout measurements and native click/scroll handlers intact.
    private static final class Shift {
        final View view;
        float applied, original;
        boolean moved;
        Shift(View view) { this.view = view; }

        float base() {
            float y = view.getTranslationY();
            return moved && y == applied ? original : y;
        }
        int top() { return view.getTop() + Math.round(base()); }
        int bottom() { return top() + view.getHeight(); }
        void set(int delta) {
            if (view == null) return;
            original = base();
            applied = original + delta;
            moved = delta != 0;
            if (view.getTranslationY() != applied) view.setTranslationY(applied);
        }
    }

    private void reset() {
        bar.set(0);
        shortcuts.set(0);
        directions.set(0);
        location.set(0);
    }

    private int reserve(int limit, View v, int windowTop) {
        if (!visible(v)) return limit;
        v.getLocationInWindow(position);
        int y = position[1] - windowTop;
        // Ignore the side rail on wide layouts and avoid reserving empty full-height holders.
        if (v.getWidth() < root.getWidth() / 3 && v.getHeight() > v.getWidth()) return limit;
        if (v.getHeight() >= root.getHeight() && y <= 0) return limit;
        return y + v.getHeight() > 0 ? Math.min(limit, y) : limit;
    }

    @SuppressWarnings("deprecation")
    private boolean place() {
        if (!visible(bar.view) || visible(nav)) return false;
        View focus = root.findFocus();
        if (focus != null && focus.isShown() && focus.onCheckIsTextEditor()) return false;

        int gap = Math.round(8 * root.getResources().getDisplayMetrics().density);
        int height = root.getHeight();
        WindowInsets insets = root.getRootWindowInsets();
        root.getLocationInWindow(position);
        int windowTop = position[1];
        int limit = height - root.getPaddingBottom();
        if (insets != null) {
            if (Build.VERSION.SDK_INT >= 30 && insets.isVisible(WindowInsets.Type.ime())) return false;
            int inset = insets.getSystemWindowInsetBottom();
            if (Build.VERSION.SDK_INT < 30 && inset > insets.getStableInsetBottom() + 10 * gap) return false;
            limit = Math.min(limit, root.getRootView().getHeight() - windowTop - inset);
        }

        // HomeBottomSheetView is a full-screen host. Its moving first child marks the real edge.
        if (visible(sheet) && sheet instanceof ViewGroup) {
            View content = ((ViewGroup) sheet).getChildAt(0);
            if (visible(content)) {
                content.getLocationInWindow(position);
                limit = Math.min(limit, position[1] - windowTop);
            }
        }
        limit = reserve(limit, tabs, windowTop);
        limit = reserve(limit, bottomNav, windowTop);
        limit = reserve(limit, overlay, windowTop);
        limit = reserve(limit, secondaryOverlay, windowTop);
        limit = reserve(limit, footer, windowTop);
        if (limit < height / 2) return false;

        // A wide display can put the shortcuts beside the bar. A single delta preserves
        // both that arrangement and the stacked portrait layout, including native margins.
        boolean chips = visible(shortcuts.view);
        int top = bar.view.getTop(), bottom = bar.view.getBottom();
        if (chips) {
            top = Math.min(top, shortcuts.view.getTop());
            bottom = Math.max(bottom, shortcuts.view.getBottom());
        }
        int delta = limit - gap - bottom;
        if (delta <= 0 || top + delta < height / 3) return false;

        // Make space for the row without hiding either location or directions.
        int end = 0, start = height;
        boolean dir = visible(directions.view), loc = visible(location.view);
        if (dir) {
            end = directions.bottom();
            start = directions.top();
        }
        if (loc) {
            end = Math.max(end, location.bottom());
            start = Math.min(start, location.top());
        }
        int lift = Math.min(0, top + delta - gap - end);
        int clear = visible(compass) ? Math.round(compass.getY()) + compass.getHeight() : root.getPaddingTop();
        if (lift < 0 && start + lift < clear + gap) return false;

        directions.set(dir ? lift : 0);
        location.set(loc ? lift : 0);
        shortcuts.set(chips ? delta : 0);
        bar.set(delta);
        return true;
    }

    @Override public boolean onPreDraw() {
        if (observer == null || !place()) reset();
        return true;
    }
}
