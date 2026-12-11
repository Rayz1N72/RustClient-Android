package org.rustclient.launcher.core.discord;

import android.app.Application;

/** Optional Discord integration hook. Disabled when the private partner SDK is absent. */
public final class DiscordPresence {
    private DiscordPresence() {}

    public static void initialize(Application application) {
        // Discord Rich Presence is unavailable in the public build.
    }

    public static boolean isConfigured() {
        return false;
    }

    public static void refresh() {
        // No-op without the optional SDK.
    }

    public static void shutdown() {
        // No-op without the optional SDK.
    }
}
