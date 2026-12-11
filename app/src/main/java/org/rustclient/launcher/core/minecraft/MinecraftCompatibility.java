package org.rustclient.launcher.core.minecraft;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Build;

/**
 * Technical compatibility check for the installed Minecraft Bedrock Edition.
 *
 * <p>The installation source is deliberately ignored: a compatible APK install and a
 * Google Play install expose exactly the same package, version, native ABI and
 * components, so both take the same launch/integration path. Only real technical
 * requirements are verified. Minecraft licensing/signature checks are not touched.
 */
public final class MinecraftCompatibility {
    public static final String MINECRAFT_PACKAGE = "com.mojang.minecraftpe";
    public static final int MIN_VERSION_CODE = 1_021_080; // 1.21.80
    public static final String MIN_VERSION_NAME = "1.21.80";

    public enum Status {
        COMPATIBLE,
        NOT_INSTALLED,
        VERSION_UNSUPPORTED,
        ABI_UNSUPPORTED,
        QUERY_BLOCKED
    }

    public static final class Result {
        public final Status status;
        public final String versionName;
        public final String installerSource;
        public final boolean abiSupported;

        Result(Status status, String versionName, String installerSource, boolean abiSupported) {
            this.status = status;
            this.versionName = versionName == null ? "" : versionName;
            this.installerSource = installerSource == null ? "" : installerSource;
            this.abiSupported = abiSupported;
        }

        public boolean isCompatible() {
            return status == Status.COMPATIBLE;
        }

        /** User-facing explanation; never mentions Play Store as a requirement. */
        public String reason() {
            switch (status) {
                case COMPATIBLE:
                    return "Minecraft " + versionName + " is compatible.";
                case NOT_INSTALLED:
                    return "Minecraft is not installed on this device.";
                case VERSION_UNSUPPORTED:
                    return "Minecraft " + versionName + " is older than " + MIN_VERSION_NAME + ".";
                case ABI_UNSUPPORTED:
                    return "The installed Minecraft does not provide arm64-v8a native libraries.";
                case QUERY_BLOCKED:
                    return "Android package visibility prevented reading Minecraft information.";
                default:
                    return "Unknown compatibility state.";
            }
        }
    }

    private MinecraftCompatibility() {
    }

    public static Result evaluate(Context context) {
        PackageManager pm = context.getPackageManager();
        PackageInfo info;
        try {
            info = pm.getPackageInfo(MINECRAFT_PACKAGE, PackageManager.GET_META_DATA);
        } catch (PackageManager.NameNotFoundException e) {
            return new Result(Status.NOT_INSTALLED, "", "", false);
        } catch (SecurityException e) {
            return new Result(Status.QUERY_BLOCKED, "", "", false);
        }

        String versionName = info.versionName == null ? "" : info.versionName;
        boolean abiSupported = supportsArm64(context, info);
        String installer = installerOf(pm);

        if (!versionSupported(info)) {
            return new Result(Status.VERSION_UNSUPPORTED, versionName, installer, abiSupported);
        }
        if (!abiSupported) {
            return new Result(Status.ABI_UNSUPPORTED, versionName, installer, abiSupported);
        }
        return new Result(Status.COMPATIBLE, versionName, installer, true);
    }

    /** Informational only. Never used to allow or deny a launch. */
    private static String installerOf(PackageManager pm) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                return pm.getInstallSourceInfo(MINECRAFT_PACKAGE).getInstallingPackageName();
            }
            return pm.getInstallerPackageName(MINECRAFT_PACKAGE);
        } catch (Exception ignored) {
            return "";
        }
    }

    private static boolean versionSupported(PackageInfo info) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && info.getLongVersionCode() >= MIN_VERSION_CODE) {
            return true;
        }
        // Fall back to the version name when the long version code is unavailable.
        String versionName = info.versionName == null ? "" : info.versionName;
        return compareVersionNames(versionName, MIN_VERSION_NAME) >= 0;
    }

    /** Compares dotted Minecraft version names numerically, ignoring suffixes such as "-beta". */
    static int compareVersionNames(String left, String right) {
        int[] a = parseVersion(left);
        int[] b = parseVersion(right);
        for (int i = 0; i < 3; i++) {
            if (a[i] != b[i]) {
                return Integer.compare(a[i], b[i]);
            }
        }
        return 0;
    }

    static int[] parseVersion(String version) {
        String[] parts = version.split("\\.");
        int[] result = new int[3];
        for (int i = 0; i < Math.min(parts.length, 3); i++) {
            StringBuilder digits = new StringBuilder();
            for (char c : parts[i].toCharArray()) {
                if (Character.isDigit(c)) digits.append(c);
                else break;
            }
            try {
                result[i] = digits.length() == 0 ? 0 : Integer.parseInt(digits.toString());
            } catch (NumberFormatException ignored) {
                result[i] = 0;
            }
        }
        return result;
    }

    private static boolean supportsArm64(Context context, PackageInfo info) {
        ApplicationInfo app = info.applicationInfo;
        if (app == null) return false;
        String libDir = app.nativeLibraryDir == null ? "" : app.nativeLibraryDir;
        if (libDir.contains("arm64")) {
            return true;
        }
        // ABI-independent APKs (extractNativeLibs=false) report no library directory;
        // accept them only on a device that itself runs arm64-v8a.
        if (libDir.isEmpty() && Build.SUPPORTED_64_BIT_ABIS != null) {
            for (String abi : Build.SUPPORTED_64_BIT_ABIS) {
                if ("arm64-v8a".equals(abi)) {
                    return true;
                }
            }
        }
        return false;
    }
}
