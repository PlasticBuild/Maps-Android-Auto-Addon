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

}
