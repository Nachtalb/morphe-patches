package dev.twitchpatches.extension.ui;

import android.app.Application;
import android.content.SharedPreferences;
import dev.twitchpatches.extension.settings.SettingEntry;
import dev.twitchpatches.extension.settings.SettingGroup;
import dev.twitchpatches.extension.settings.SettingSection;
import dev.twitchpatches.extension.settings.ToggleSetting;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONException;

/** Hides entries of Twitch's Settings page. Entries are learned from the page as it renders them. */
public final class SettingsMenuOptions implements SettingGroup {
    public static final String PATCH_ENTRY = "Patch settings";
    private static final String[] CREATOR_STRINGS = {
            "creator_create_option_dashboard_title", "stream_manager", "monetization_settings"};
    private static volatile SettingsMenuOptions instance;
    private final Application application;
    private final SharedPreferences preferences;
    private final LinkedHashSet<String> seen = new LinkedHashSet<>();
    private final Set<String> hidden = new HashSet<>();
    private Set<String> creatorTitles;

    private final ToggleSetting highlight;

    private SettingsMenuOptions(Application application, ToggleSetting highlight) {
        this.application = application;
        this.highlight = highlight;
        preferences = application.getSharedPreferences("twitch_patches_settings_menu", 0);
        try {
            JSONArray titles = new JSONArray(preferences.getString("seen", "[]"));
            for (int index = 0; index < titles.length() && index < 64; index++) seen.add(titles.getString(index));
        } catch (JSONException error) {
            android.util.Log.w("TwitchPatchesUI", "Settings menu entries reset");
        }
        hidden.addAll(preferences.getStringSet("hidden", new HashSet<>()));
    }

    static synchronized SettingsMenuOptions create(Application application, ToggleSetting highlight) {
        if (instance == null) instance = new SettingsMenuOptions(application, highlight);
        return instance;
    }

    /** Called by the native settings row before it composes. */
    public static boolean hidden(String title) {
        SettingsMenuOptions options = instance;
        if (options == null || title == null || title.isEmpty() || PATCH_ENTRY.equals(title)) return false;
        return options.resolve(title);
    }

    private synchronized boolean resolve(String title) {
        if (seen.size() < 64 && seen.add(title))
            preferences.edit().putString("seen", new JSONArray(seen).toString()).apply();
        if (hidden.contains(title)) return true;
        return UiSettings.enabled("hide_creator_tools") && creatorTitles().contains(title);
    }

    private Set<String> creatorTitles() {
        if (creatorTitles == null) {
            Set<String> titles = new HashSet<>();
            for (String name : CREATOR_STRINGS) {
                int id = application.getResources().getIdentifier(name, "string", application.getPackageName());
                if (id != 0) titles.add(application.getString(id));
            }
            creatorTitles = titles;
        }
        return creatorTitles;
    }

    private synchronized boolean isHidden(String title) { return hidden.contains(title); }

    private synchronized void setHidden(String title, boolean value) {
        if (value ? !hidden.add(title) : !hidden.remove(title)) return;
        preferences.edit().putStringSet("hidden", new HashSet<>(hidden)).apply();
    }

    @Override public String key() { return "ui_settings_menu"; }
    @Override public String title() { return "Settings menu"; }
    @Override public synchronized String summary() {
        return "Highlight Patch settings and hide entries of Twitch's Settings page. " + (hidden.isEmpty() ? "All visible." : hidden.size() + " hidden.");
    }
    @Override public SettingSection section() { return SettingSection.SETTINGS_MENU; }
    @Override public String icon() { return "ic_settings"; }

    @Override public synchronized List<SettingEntry> children() {
        List<SettingEntry> entries = new ArrayList<>();
        entries.add(highlight);
        int index = 0;
        for (String title : seen) {
            String key = "settings_menu_entry_" + index++;
            entries.add(new ToggleSetting() {
                @Override public String key() { return key; }
                @Override public String title() { return "Hide " + title; }
                @Override public String summary() { return "Applies the next time Settings opens."; }
                @Override public SettingSection section() { return SettingSection.SETTINGS_MENU; }
                @Override public boolean isEnabled() { return isHidden(title); }
                @Override public void setEnabled(boolean enabled) { setHidden(title, enabled); }
            });
        }
        return entries;
    }
}
