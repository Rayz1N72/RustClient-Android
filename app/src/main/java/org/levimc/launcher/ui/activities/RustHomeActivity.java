package org.levimc.launcher.ui.activities;

import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.Toast;

import org.json.JSONObject;
import org.levimc.launcher.BuildConfig;
import org.levimc.launcher.R;
import org.levimc.launcher.core.auth.MsftAccountStore;
import org.levimc.launcher.core.minecraft.MinecraftCompatibility;
import org.levimc.launcher.core.minecraft.MinecraftLauncher;
import org.levimc.launcher.core.versions.GameVersion;
import org.levimc.launcher.core.versions.VersionManager;
import org.levimc.launcher.databinding.ActivityRustHomeBinding;
import org.levimc.launcher.rust.RustCore;
import org.levimc.launcher.ui.dialogs.CustomAlertDialog;
import org.levimc.launcher.ui.dialogs.PlayStoreValidationDialog;
import org.levimc.launcher.util.LanguageManager;

import java.util.List;

import static org.levimc.launcher.core.minecraft.MinecraftProcessRestarterKt.ACTION_MAIN_ACTIVITY_FIRST_DRAWN;
import static org.levimc.launcher.core.minecraft.MinecraftProcessRestarterKt.EXTRA_CLOSE_RESTART_ACTIVITY_ON_FIRST_DRAW;

/**
 * RUST CLIENT portrait home screen.
 *
 * <p>Minecraft is detected automatically through real Android package data; the
 * user never imports or selects an APK here. Launching delegates to the same
 * {@link MinecraftLauncher} used by every other entry point, so Play Store and
 * sideloaded installs share one code path.
 */
public class RustHomeActivity extends BaseActivity {
    private static final String SUPPORT_URL = "https://github.com/Rayz1N72/RustClient-Android/issues";
    private static final String PREFS = "LauncherPrefs";

    private ActivityRustHomeBinding binding;
    private VersionManager versionManager;
    private MinecraftLauncher minecraftLauncher;
    private LanguageManager languageManager;

    @Override
    protected boolean shouldSkipNavBar() {
        return true;
    }

    /** Do not let generic cutout padding shrink this full-screen page to a narrow column. */
    @Override
    protected boolean avoidsCutoutWithoutShell() {
        return false;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        RustCore.INSTANCE.initialize(this);
        binding = ActivityRustHomeBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        closeLauncherRestartAfterFirstDraw();
        minecraftLauncher = new MinecraftLauncher(this);
        languageManager = new LanguageManager(this);
        binding.footerVersion.setText(getString(R.string.rust_home_version_footer,
                BuildConfig.VERSION_NAME, "1.0.0"));
        binding.heroVersion.setText(getString(R.string.version_prefix) + BuildConfig.VERSION_NAME);
        bindActions();
        updateRustCoreStatus();
        showEulaIfNeeded();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        closeLauncherRestartAfterFirstDraw();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshMinecraftStatus();
        refreshAccount();
        ensureVersionManager();
    }

    private void bindActions() {
        binding.launchButton.setOnClickListener(v -> launchMinecraft());
        binding.homeSettingsButton.setOnClickListener(v ->
                startActivity(new Intent(this, SettingsActivity.class)));
        binding.quickSettings.setOnClickListener(v ->
                startActivity(new Intent(this, SettingsActivity.class)));
        binding.quickLanguage.setOnClickListener(v -> languageManager.showLanguageMenu(v));
        binding.quickSupport.setOnClickListener(v -> openSupport());
        binding.homeModsButton.setOnClickListener(v ->
                startActivity(new Intent(this, ModsFullscreenActivity.class)));
        binding.homeResourcePacksButton.setOnClickListener(v ->
                startActivity(new Intent(this, ContentManagementActivity.class)));
        binding.accountCard.setOnClickListener(v ->
                startActivity(new Intent(this, AccountsActivity.class)));
        binding.accountAction.setOnClickListener(v ->
                startActivity(new Intent(this, AccountsActivity.class)));
    }

    private void openSupport() {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(SUPPORT_URL)));
        } catch (Exception e) {
            Toast.makeText(this, R.string.error_no_browser, Toast.LENGTH_SHORT).show();
        }
    }

    private void closeLauncherRestartAfterFirstDraw() {
        Intent incoming = getIntent();
        if (incoming == null || !incoming.getBooleanExtra(EXTRA_CLOSE_RESTART_ACTIVITY_ON_FIRST_DRAW, false)) return;
        incoming.removeExtra(EXTRA_CLOSE_RESTART_ACTIVITY_ON_FIRST_DRAW);
        setIntent(incoming);
        View root = binding.getRoot();
        root.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override
            public boolean onPreDraw() {
                if (root.getViewTreeObserver().isAlive()) {
                    root.getViewTreeObserver().removeOnPreDrawListener(this);
                }
                root.post(() -> {
                    hideSystemUI();
                    sendBroadcast(new Intent(ACTION_MAIN_ACTIVITY_FIRST_DRAWN).setPackage(getPackageName()));
                });
                return true;
            }
        });
    }

    private void refreshMinecraftStatus() {
        MinecraftCompatibility.Result result = MinecraftCompatibility.evaluate(this);
        binding.minecraftAbiValue.setText("arm64-v8a");

        switch (result.status) {
            case COMPATIBLE:
                binding.minecraftStatusChip.setBackgroundResource(R.drawable.bg_rust_chip_accent);
                binding.minecraftStatusChip.setText(R.string.rust_home_compatible);
                binding.minecraftStatusChip.setTextColor(getColor(R.color.primary_light));
                binding.minecraftStatusTitle.setText(getString(R.string.rust_home_version, result.versionName));
                binding.minecraftStatusDetail.setText(result.abiSupported
                        ? getString(R.string.rust_home_auto) + " · arm64-v8a"
                        : getString(R.string.rust_home_incompatible));
                binding.launchButton.setAlpha(1f);
                break;
            case NOT_INSTALLED:
                binding.minecraftStatusChip.setBackgroundResource(R.drawable.bg_rust_chip_error);
                binding.minecraftStatusChip.setText(R.string.rust_home_not_installed);
                binding.minecraftStatusChip.setTextColor(getColor(R.color.rust_error));
                binding.minecraftStatusTitle.setText(R.string.rust_home_not_installed);
                binding.minecraftStatusDetail.setText(R.string.minecraft_not_installed_message);
                break;
            default:
                binding.minecraftStatusChip.setBackgroundResource(R.drawable.bg_rust_chip_error);
                binding.minecraftStatusChip.setText(R.string.rust_home_incompatible);
                binding.minecraftStatusChip.setTextColor(getColor(R.color.rust_error));
                binding.minecraftStatusTitle.setText(result.versionName.isEmpty()
                        ? getString(R.string.rust_home_incompatible)
                        : getString(R.string.rust_home_version, result.versionName));
                binding.minecraftStatusDetail.setText(result.reason());
                break;
        }

        // Informational only: installation source never affects compatibility.
        if ("com.android.vending".equals(result.installerSource)) {
            binding.minecraftSourceValue.setText(R.string.rust_home_source_play);
        } else if (!result.installerSource.isEmpty()) {
            binding.minecraftSourceValue.setText(R.string.rust_home_source_apk);
        } else {
            binding.minecraftSourceValue.setText(R.string.rust_home_auto);
        }
    }

    private void refreshAccount() {
        MsftAccountStore.MsftAccount account = MsftAccountStore.getActive(this);
        if (account == null) {
            binding.accountName.setText(R.string.rust_home_signed_out);
            binding.accountAction.setText(R.string.rust_home_sign_in);
            binding.accountAvatar.setText("R");
            return;
        }
        String display = !TextUtils.isEmpty(account.xboxGamertag)
                ? account.xboxGamertag
                : (!TextUtils.isEmpty(account.minecraftUsername) ? account.minecraftUsername : account.msUserId);
        binding.accountName.setText(TextUtils.isEmpty(display) ? getString(R.string.rust_home_signed_out) : display);
        binding.accountAction.setText(R.string.rust_home_manage);
        binding.accountAvatar.setText(TextUtils.isEmpty(display) ? "R" : display.substring(0, 1).toUpperCase());
    }

    private void updateRustCoreStatus() {
        if (!RustCore.INSTANCE.isAvailable()) {
            binding.rustCoreStatus.setText(R.string.rust_home_core_unavailable);
            binding.rustCoreDot.setAlpha(0.35f);
            return;
        }
        List<RustCore.ModuleDef> modules = RustCore.INSTANCE.modules();
        JSONObject config = RustCore.INSTANCE.config();
        String profile = config == null ? "default" : config.optString("active_profile", "default");
        binding.rustCoreStatus.setText(getString(R.string.rust_home_core_ready, modules.size(), profile));
        binding.rustCoreDot.setAlpha(1f);
    }

    private void ensureVersionManager() {
        if (versionManager != null) return;
        versionManager = VersionManager.getIfInitialized();
        if (versionManager != null) {
            ensureSelectedVersion();
            return;
        }
        VersionManager.initializeAsync(this, manager -> runOnUiThread(() -> {
            if (isFinishing() || isDestroyed()) return;
            versionManager = manager;
            ensureSelectedVersion();
        }));
    }

    private void ensureSelectedVersion() {
        if (versionManager == null) return;
        if (versionManager.getSelectedVersion() == null) {
            List<GameVersion> installed = versionManager.getInstalledVersions();
            if (!installed.isEmpty()) {
                versionManager.selectVersion(installed.get(0));
            }
        }
    }

    private void launchMinecraft() {
        MinecraftCompatibility.Result compatibility = MinecraftCompatibility.evaluate(this);
        if (compatibility.status == MinecraftCompatibility.Status.NOT_INSTALLED) {
            PlayStoreValidationDialog.showNotInstalledDialog(this);
            return;
        }
        if (!compatibility.isCompatible()) {
            PlayStoreValidationDialog.showIncompatibleDialog(this, compatibility.reason());
            return;
        }
        if (versionManager == null) {
            ensureVersionManager();
            Toast.makeText(this, R.string.loading, Toast.LENGTH_SHORT).show();
            return;
        }
        GameVersion version = versionManager.getSelectedVersion();
        if (version == null) {
            ensureSelectedVersion();
            version = versionManager.getSelectedVersion();
        }
        if (version == null) {
            new CustomAlertDialog(this)
                    .setTitleText(getString(R.string.dialog_title_no_version))
                    .setMessage(getString(R.string.dialog_message_no_version))
                    .setPositiveButton(getString(R.string.dialog_positive_ok), null)
                    .show();
            return;
        }

        binding.launchButton.setEnabled(false);
        binding.launchLabel.setText(R.string.loading);
        final GameVersion target = version;
        minecraftLauncher.launch(new Intent(), target, new MinecraftLauncher.LaunchCallback() {
            @Override
            public void onLaunchStarted() {
                runOnUiThread(() -> {
                    binding.launchButton.setEnabled(true);
                    binding.launchLabel.setText(R.string.rust_home_launch);
                });
            }

            @Override
            public void onLaunchFailed(Exception e) {
                runOnUiThread(() -> {
                    binding.launchButton.setEnabled(true);
                    binding.launchLabel.setText(R.string.rust_home_launch);
                    new CustomAlertDialog(RustHomeActivity.this)
                            .setTitleText(getString(R.string.dialog_title_launch_failed))
                            .setMessage(getString(R.string.dialog_message_launch_failed, e.getMessage()))
                            .setPositiveButton(getString(R.string.dialog_positive_ok), null)
                            .show();
                });
            }
        });
    }

    private void showEulaIfNeeded() {
        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        if (prefs.getBoolean("eula_accepted", false)) return;
        new CustomAlertDialog(this)
                .setTitleText(getString(R.string.eula_title))
                .setMessage(getString(R.string.eula_message))
                .setPositiveButton(getString(R.string.eula_agree), v -> prefs.edit()
                        .putBoolean("eula_accepted", true).apply())
                .setNegativeButton(getString(R.string.eula_exit), v -> finishAffinity())
                .show();
    }

    @Override
    public void onBackPressed() {
        new CustomAlertDialog(this)
                .setTitleText(getString(R.string.dialog_title_exit_app))
                .setMessage(getString(R.string.dialog_message_exit_app))
                .setPositiveButton(getString(R.string.dialog_positive_exit), v -> finishAffinity())
                .setNegativeButton(getString(R.string.dialog_negative_cancel), null)
                .show();
    }
}
