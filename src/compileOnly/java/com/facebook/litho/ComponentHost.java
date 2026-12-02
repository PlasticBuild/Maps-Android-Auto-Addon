package com.facebook.litho;

import android.content.Context;
import android.view.ViewGroup;

/** Compile-only signature. This class is excluded from the extension. */
public abstract class ComponentHost extends ViewGroup {
    protected ComponentHost(Context context) { super(context); }
    public abstract TextContent getTextContent();
}
