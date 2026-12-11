package org.rustclient.launcher.util;

import android.content.Context;

import org.rustclient.launcher.core.minecraft.MinecraftCompatibility;

/**
 * Compatibility entry point kept for existing call sites.
 *
 * <p>Historically this class enforced a Google Play installation source. That gate
 * has been removed: the launcher now only checks technical compatibility, so a
 * sideloaded APK and a Play Store install behave identically.
 */
public final class PlayStoreValidator {

    private PlayStoreValidator() {
    }

    public static boolean isMinecraftInstalled(Context context) {
        return MinecraftCompatibility.evaluate(context).status != MinecraftCompatibility.Status.NOT_INSTALLED;
    }

    public static boolean isMinecraftCompatible(Context context) {
        return MinecraftCompatibility.evaluate(context).isCompatible();
    }

    /**
     * Kept for source compatibility with older call sites. Installation source is no
     * longer part of compatibility, so this returns the technical result.
     */
    public static boolean isMinecraftFromPlayStore(Context context) {
        return isMinecraftCompatible(context);
    }

    public static boolean isLicenseVerified(Context context) {
        return isMinecraftCompatible(context);
    }
}
