package org.telegram.ui.ActionBar;

import android.graphics.PorterDuff;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Map;
import java.util.WeakHashMap;

public final class ThemeBind {
    private static final WeakHashMap<View, Binding> bindings = new WeakHashMap<>();
    private static final class Binding {
        int key, kind;
        Theme.ResourcesProvider resources;
        Binding(int key, int kind, Theme.ResourcesProvider resources) { this.key = key; this.kind = kind; this.resources = resources; }
        void apply(View view) {
            int color = Theme.getColor(key, resources);
            if (kind == 0) ((TextView) view).setTextColor(color);
            else if (kind == 1) view.setBackgroundColor(color);
            else if (view.getBackground() != null) view.getBackground().setColorFilter(color, PorterDuff.Mode.SRC_IN);
        }
    }
    public static int of(int key) { return key; }
    private static void bind(View view, int key, int kind, Theme.ResourcesProvider resources) {
        Binding binding = new Binding(key, kind, resources);
        bindings.put(view, binding);
        binding.apply(view);
    }
    public static void textColor(TextView view, int key, Theme.ResourcesProvider resources) { bind(view, key, 0, resources); }
    public static void backgroundColor(View view, int key, Theme.ResourcesProvider resources) { bind(view, key, 1, resources); }
    public static void fillBackground(View view, Drawable drawable, int key, Theme.ResourcesProvider resources) {
        view.setBackground(drawable);
        bind(view, key, 2, resources);
    }
    public static void updateAll() {
        for (Map.Entry<View, Binding> entry : new ArrayList<>(bindings.entrySet())) if (entry.getKey() != null) entry.getValue().apply(entry.getKey());
    }
}
