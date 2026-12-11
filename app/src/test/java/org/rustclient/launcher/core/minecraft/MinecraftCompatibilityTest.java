package org.rustclient.launcher.core.minecraft;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Pure-logic checks for the installation-source independent compatibility gate.
 * The Play Store installer must never influence these results.
 */
public class MinecraftCompatibilityTest {

    @Test
    public void parsesPlainVersion() {
        assertArrayEquals(new int[]{1, 21, 80}, MinecraftCompatibility.parseVersion("1.21.80"));
    }

    @Test
    public void parsesVersionWithSuffixAndExtraParts() {
        assertArrayEquals(new int[]{1, 21, 90}, MinecraftCompatibility.parseVersion("1.21.90.2"));
        assertArrayEquals(new int[]{1, 21, 80}, MinecraftCompatibility.parseVersion("1.21.80-beta"));
    }

    @Test
    public void treatsMissingOrMalformedPartsAsZero() {
        assertArrayEquals(new int[]{1, 21, 0}, MinecraftCompatibility.parseVersion("1.21"));
        assertArrayEquals(new int[]{0, 0, 0}, MinecraftCompatibility.parseVersion(""));
        assertArrayEquals(new int[]{1, 0, 0}, MinecraftCompatibility.parseVersion("1.x.0"));
    }

    @Test
    public void comparesVersionsNumericallyNotLexically() {
        assertTrue(MinecraftCompatibility.compareVersionNames("1.21.9", "1.21.10") < 0);
        assertTrue(MinecraftCompatibility.compareVersionNames("1.22.0", "1.21.80") > 0);
        assertEquals(0, MinecraftCompatibility.compareVersionNames("1.21.80", "1.21.80.1"));
    }

    @Test
    public void minimumSupportedVersionIsInclusive() {
        assertTrue(MinecraftCompatibility.compareVersionNames("1.21.80", MinecraftCompatibility.MIN_VERSION_NAME) >= 0);
        assertTrue(MinecraftCompatibility.compareVersionNames("1.21.79", MinecraftCompatibility.MIN_VERSION_NAME) < 0);
        assertTrue(MinecraftCompatibility.compareVersionNames("1.20.80", MinecraftCompatibility.MIN_VERSION_NAME) < 0);
    }

    @Test
    public void installerPackageNeverAffectsCompatibility() {
        MinecraftCompatibility.Result apk = new MinecraftCompatibility.Result(
                MinecraftCompatibility.Status.COMPATIBLE, "1.21.80", "com.android.packageinstaller", true);
        MinecraftCompatibility.Result play = new MinecraftCompatibility.Result(
                MinecraftCompatibility.Status.COMPATIBLE, "1.21.80", "com.android.vending", true);
        assertTrue(apk.isCompatible());
        assertTrue(play.isCompatible());
        assertEquals(apk.reason(), play.reason());
    }
}
