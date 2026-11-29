package dev.twitchpatches.extension.ui;

import android.content.res.Resources;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/** Removes the empty slot that the bottom navigation reserves under the Create button. */
final class UiNavigationBar {
    static final String KEY = "hide_create_button";
    private static final String[] PLACEHOLDERS = {
            "viewer_bottom_nav_create_placeholder", "creator_bottom_nav_create_placeholder"};

    private UiNavigationBar() { }

    static void apply(View button, boolean hidden) {
        if (!(button.getParent() instanceof ViewGroup)) return;
        ViewGroup parent = (ViewGroup) button.getParent();
        Resources resources = button.getResources();
        String name = button.getContext().getPackageName();
        for (int index = 0; index < parent.getChildCount(); index++) {
            Menu menu = menu(parent.getChildAt(index));
            if (menu == null) continue;
            for (String placeholder : PLACEHOLDERS) {
                int id = resources.getIdentifier(placeholder, "id", name);
                MenuItem item = id == 0 ? null : menu.findItem(id);
                if (item != null && item.isVisible() == hidden) item.setVisible(!hidden);
            }
        }
    }

    // Material's accessor is renamed by R8, so the navigation view is recognised by its Menu getter.
    private static Menu menu(View view) {
        if (view == null || !view.getClass().getName().contains("BottomNavigationView")) return null;
        for (Class<?> type = view.getClass(); type != null && !type.getName().startsWith("android."); type = type.getSuperclass()) {
            for (Method method : type.getDeclaredMethods()) {
                if (method.getParameterTypes().length != 0 || !Modifier.isPublic(method.getModifiers()) ||
                        Modifier.isStatic(method.getModifiers()) || !Menu.class.isAssignableFrom(method.getReturnType())) continue;
                try {
                    Object value = method.invoke(view);
                    if (value instanceof Menu) return (Menu) value;
                } catch (ReflectiveOperationException | RuntimeException error) {
                    android.util.Log.w("TwitchPatchesUI", "Navigation menu unavailable");
                }
            }
        }
        return null;
    }
}
