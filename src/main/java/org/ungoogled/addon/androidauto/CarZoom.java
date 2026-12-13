package org.ungoogled.addon.androidauto;

import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

final class CarZoom {
    // Shapes.attachTiles adds this column directly to the decor. Keep its optional power tile.
    static void suppressDuplicates(View root) {
        if (!(root instanceof ViewGroup)) return;
        ViewGroup decor = (ViewGroup) root;
        for (int i = decor.getChildCount()-1; i >= 0; i--) {
            View child = decor.getChildAt(i);
            if (!(child instanceof ViewGroup) ||
                !"org.ungoogled.ui.Shapes$ClipColumn".equals(child.getClass().getName())) continue;
            ViewGroup column = (ViewGroup) child;
            for (int j = 1; j+1 < column.getChildCount(); j++) {
                View reset = column.getChildAt(j-1), plus = column.getChildAt(j), minus = column.getChildAt(j+1);
                if (!(reset instanceof TextView && plus instanceof TextView && minus instanceof TextView)
                    || !"+".contentEquals(((TextView)plus).getText())
                    || !"−".contentEquals(((TextView)minus).getText())) continue;
                reset.setVisibility(View.GONE);
                plus.setVisibility(View.GONE);
                minus.setVisibility(View.GONE);
                return;
            }
        }
    }

    // Maps 26.44, rfh. The bigger *_touch_target views only delegate to these buttons.
    static boolean press(View root, int direction) {
        if (root == null || !root.isAttachedToWindow()) return false;
        View key = root.findViewById(direction > 0 ? 0x7f0b05ef : 0x7f0b05f1);
        if (key == null || !key.isShown() || !key.isEnabled() || !key.hasOnClickListeners()
                || key.getWidth() <= 0 || key.getHeight() <= 0) return false;
        for (View v = key; v != null; v = v.getParent() instanceof View ? (View)v.getParent() : null)
            if (v.getAlpha() <= 0f) return false;
        return key.performClick();
    }
}
