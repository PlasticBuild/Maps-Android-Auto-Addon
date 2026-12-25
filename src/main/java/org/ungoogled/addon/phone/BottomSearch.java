package org.ungoogled.addon.phone;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.WindowInsets;
import android.widget.Switch;
import java.lang.ref.WeakReference;
import java.util.WeakHashMap;

/** Phone MainLayout only. All callbacks run on the UI thread. */
public final class BottomSearch implements ViewTreeObserver.OnPreDrawListener,
        ViewTreeObserver.OnGlobalLayoutListener, View.OnAttachStateChangeListener,
        SharedPreferences.OnSharedPreferenceChangeListener {
    private static final String KEY = "bottomSearch";
    private static final String STACK_KEY = "stackButtons";
    private static final int SEARCH = 0x7f0b0a2e;
    private static final int SHORTCUTS = 0x7f0b0161;
    private static final WeakHashMap<ViewGroup, WeakReference<BottomSearch>> active = new WeakHashMap<>();
    // Maps can bind the controls before or after committing the home screen.
    private static final WeakHashMap<ViewGroup, WeakReference<Object>> states = new WeakHashMap<>();

    private static SharedPreferences settings(Context context) {
        return context.getSharedPreferences("maps_phone_layout", Context.MODE_PRIVATE);
    }

    // The companion hides a section if none of its own patches supplied a summary.
    public static String sectionSummary(String key, String summary) {
        if (!"ui".equals(key)) return summary;
        String options = "Bottom search bar, Stack map buttons";
        return summary == null || summary.isEmpty() ? options : options + ", " + summary;
    }

    public static Switch searchToggle(Context context) {
        return toggle(context, KEY);
    }

    public static Switch stackToggle(Context context) {
        return toggle(context, STACK_KEY);
    }

    private static Switch toggle(Context context, String key) {
        SharedPreferences prefs = settings(context);
        Switch toggle = new Switch(context);
        toggle.setChecked(prefs.getBoolean(key, true));
        toggle.setOnCheckedChangeListener((button, value) -> prefs.edit().putBoolean(key, value).apply());
        return toggle;
    }

    // Replaced by the patch with a write to Maps' own Compose MutableState.
    private static void publish(Object state, boolean value) {}

    public static void bindControls(ViewGroup root, Object state) {
        WeakReference<Object> prior = states.get(root);
        Object old = prior == null ? null : prior.get();
        if (old == state) return;
        WeakReference<BottomSearch> ref = active.get(root);
        BottomSearch owner = ref == null ? null : ref.get();
        boolean stacked = owner != null && owner.stacked;
        if (old != null && stacked) publish(old, false);
        states.put(root, new WeakReference<>(state));
        if (stacked) publish(state, true);
    }

    private void stack(boolean value) {
        if (stacked == value) return;
        stacked = value;
        WeakReference<Object> ref = states.get(root);
        Object state = ref == null ? null : ref.get();
        if (state != null) publish(state, value);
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

    // Both Maps control layouts read the header bounds on later passes. A translated
    // search row is still a header to them, so reporting its on-screen Y would leave
    // no space for controls. Only the header measurements use this accessor.
    public static float nativeTranslationY(View view) {
        int id = view.getId();
        if (id == SEARCH || id == SHORTCUTS) {
            WeakReference<BottomSearch> ref = active.get(view.getParent());
            BottomSearch owner = ref == null ? null : ref.get();
            if (owner != null && owner.observer != null) {
                Shift shift = id == SEARCH ? owner.bar : owner.shortcuts;
                if (shift.view == view) return shift.base();
            }
        }
        return view.getTranslationY();
    }

    private final ViewGroup root;
    private final SharedPreferences prefs;
    private final Shift bar, shortcuts, directions, location, tools;
    private final View sheetHost, overlay, secondaryOverlay, footer, weather, nav;
    private final ViewGroup controls;
    private boolean bottomSearch, stackButtons, stacked;
    private int nativePadding, appliedPadding = -1;
    private final int[] position = new int[2];
    private View sheet, tabs, bottomNav;
    private ViewTreeObserver observer;

    private BottomSearch(ViewGroup root) {
        this.root = root;
        prefs = settings(root.getContext());
        // Stable direct children in base_main_internal. Do not reparent or clone the controls.
        bar = new Shift(child(SEARCH));
        shortcuts = new Shift(child(SHORTCUTS));
        View host = child(0x7f0b05f3); // map_controls_container
        controls = host instanceof ViewGroup ? (ViewGroup) host : null;
        directions = new Shift(child(0x7f0b07c2));
        location = new Shift(child(0x7f0b07c5));
        sheetHost = child(0x7f0b04ae);
        overlay = child(0x7f0b0195);
        secondaryOverlay = child(0x7f0b0a43);
        footer = child(0x7f0b044f);
        tools = new Shift(child(0x7f0b024e));
        weather = tools.view == null ? null : tools.view.findViewById(0x7f0b0d60);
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
        watch(true);
    }

    @Override public void onViewDetachedFromWindow(View v) {
        prefs.unregisterOnSharedPreferenceChangeListener(this);
        watch(false);
    }

    @Override public void onSharedPreferenceChanged(SharedPreferences p, String key) {
        if (key == null || KEY.equals(key) || STACK_KEY.equals(key)) watch(true);
    }

    private void watch(boolean enabled) {
        if (observer != null && observer.isAlive()) {
            observer.removeOnPreDrawListener(this);
            observer.removeOnGlobalLayoutListener(this);
        }
        observer = null;
        sheet = tabs = bottomNav = null;
        reset();
        bottomSearch = enabled && prefs.getBoolean(KEY, true);
        stackButtons = enabled && prefs.getBoolean(STACK_KEY, true);
        if ((bottomSearch || stackButtons) && bar.view != null && root.isAttachedToWindow()) {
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
        tools.set(0);
        stack(false);
        reserveControls(0);
    }

    // Newer home screens render all controls inside one full-size FrameLayout.
    // Shorten its content area, leaving the top edge and Maps' own sheet offsets
    // intact. Never accumulate padding or undo a later write made by Maps.
    private void reserveControls(int extra) {
        if (controls == null || (extra == 0 && appliedPadding < 0)) return;
        int current = controls.getPaddingBottom();
        if (appliedPadding < 0 || current != appliedPadding) nativePadding = current;
        int target = nativePadding + extra;
        appliedPadding = extra == 0 ? -1 : target;
        if (current != target) {
            controls.setPadding(controls.getPaddingLeft(), controls.getPaddingTop(),
                    controls.getPaddingRight(), target);
        }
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
        boolean grouped = visible(controls) && controls.getChildCount() != 0;
        int delta = bottomSearch ? limit - gap - bottom : 0;
        if (delta <= 0 || top + delta < height / 3 ||
                (grouped && top + delta - gap - bottom < 32 * gap)) delta = 0;
        int reserve = delta == 0 ? 0 : bottom - top + 2 * gap;
        // A native column needs four touch targets, their gaps and outer margins.
        boolean room = limit - reserve - bottom >= 32 * gap;

        // Legacy layouts position location and directions as individual views.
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
        int lift = delta == 0 ? 0 : Math.min(0, top + delta - gap - end);
        boolean hasTools = visible(tools.view);
        int clear = hasTools ? tools.bottom() : root.getPaddingTop();
        if (lift < 0 && start + lift < clear + gap) return false;

        // Move the whole legacy container, preserving taps inside its bounds.
        int drop = 0;
        if (stackButtons && !grouped && hasTools && !visible(weather) && (dir || loc)) {
            drop = Math.max(0, start + lift - gap - clear);
        }
        tools.set(drop);
        reserveControls(grouped ? reserve : 0);
        stack(grouped && stackButtons && room);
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
