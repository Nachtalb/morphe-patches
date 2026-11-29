package dev.twitchpatches.extension.theme;

import android.app.Activity;
import android.app.Application;
import android.content.res.Resources;
import android.content.res.loader.ResourcesLoader;
import android.content.res.loader.ResourcesProvider;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.system.Os;
import android.util.Log;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.util.HashMap;
import java.util.Map;

/**
 * Pure black dark theme. Twitch's two darkest greys (page body and raised base) are replaced where each
 * UI layer reads them: Android resources through a resource loader, Compose through its palette class and
 * React Native through its theme module. The switch is read once per process, so it applies after a restart.
 */
public final class AmoledTheme implements Application.ActivityLifecycleCallbacks {
    public static final String KEY = "amoled_theme";
    private static final String PREFERENCES = "twitch_patches_ui";
    private static final String[] SURFACES = {"hinted_grey_1", "hinted_grey_2"};
    private static final int BLACK = 0xff000000;
    private static volatile Boolean active;
    private static ResourcesLoader loader;

    private AmoledTheme() { }

    public static synchronized void initialize(Application application) {
        if (!active(application) || loader != null) return;
        try {
            Resources resources = application.getResources();
            String name = application.getPackageName();
            Map<Integer, Integer> colors = new HashMap<>();
            Map<Integer, String> names = new HashMap<>();
            for (String surface : SURFACES) {
                int id = resources.getIdentifier(surface, "color", name);
                if (id == 0) throw new IllegalStateException("Missing colour " + surface);
                colors.put(id, BLACK);
                names.put(id, surface);
            }
            byte[] table = ColorTable.create(name, "color", colors, names);
            FileDescriptor memory = Os.memfd_create("twitch-patches-amoled.arsc", 0);
            ResourcesLoader created = new ResourcesLoader();
            try (FileOutputStream output = new FileOutputStream(memory)) {
                output.write(table);
                try (ParcelFileDescriptor descriptor = ParcelFileDescriptor.dup(memory)) {
                    created.addProvider(ResourcesProvider.loadFromTable(descriptor, null));
                }
            }
            resources.addLoaders(created);
            loader = created;
            application.registerActivityLifecycleCallbacks(new AmoledTheme());
        } catch (Exception | LinkageError error) {
            Log.w("TwitchPatchesUI", "AMOLED resources unavailable: " + error);
        }
    }

    /** Compose palette hook: the two surface greys pass through here when the palette class loads. */
    public static long surface(long color) {
        return active(null) ? 0xff000000L : color;
    }

    private static boolean active(Application application) {
        Boolean value = active;
        if (value != null) return value;
        synchronized (AmoledTheme.class) {
            if (active != null) return active;
            Application current = application != null ? application : currentApplication();
            if (current == null) return false;
            active = current.getSharedPreferences(PREFERENCES, 0).getBoolean(KEY, false);
            return active;
        }
    }

    private static Application currentApplication() {
        try {
            return (Application) Class.forName("android.app.ActivityThread").getMethod("currentApplication").invoke(null);
        } catch (ReflectiveOperationException | RuntimeException error) {
            return null;
        }
    }

    @Override public void onActivityPreCreated(Activity activity, Bundle state) {
        ResourcesLoader current = loader;
        if (current == null) return;
        try {
            // Loaders that are already present are ignored by the platform.
            activity.getResources().addLoaders(current);
        } catch (RuntimeException error) {
            Log.w("TwitchPatchesUI", "AMOLED resources not applied to activity");
        }
    }
    @Override public void onActivityCreated(Activity activity, Bundle state) { }
    @Override public void onActivityStarted(Activity activity) { }
    @Override public void onActivityResumed(Activity activity) { }
    @Override public void onActivityPaused(Activity activity) { }
    @Override public void onActivityStopped(Activity activity) { }
    @Override public void onActivitySaveInstanceState(Activity activity, Bundle state) { }
    @Override public void onActivityDestroyed(Activity activity) { }
}
