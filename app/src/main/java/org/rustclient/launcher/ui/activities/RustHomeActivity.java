package org.rustclient.launcher.ui.activities;

import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.Toast;

import org.rustclient.launcher.BuildConfig;
import org.rustclient.launcher.R;
import org.rustclient.launcher.core.auth.MsftAccountStore;
import org.rustclient.launcher.core.minecraft.MinecraftCompatibility;
import org.rustclient.launcher.core.minecraft.MinecraftLauncher;
import org.rustclient.launcher.core.versions.GameVersion;
import org.rustclient.launcher.core.versions.VersionManager;
import org.rustclient.launcher.databinding.ActivityRustHomeBinding;
import org.rustclient.launcher.rust.RustCore;
import org.rustclient.launcher.ui.dialogs.CustomAlertDialog;
import org.rustclient.launcher.ui.dialogs.PlayStoreValidationDialog;
import org.rustclient.launcher.util.LanguageManager;

import java.text.NumberFormat;
import java.util.List;

import static org.rustclient.launcher.core.minecraft.MinecraftProcessRestarterKt.ACTION_MAIN_ACTIVITY_FIRST_DRAWN;
import static org.rustclient.launcher.core.minecraft.MinecraftProcessRestarterKt.EXTRA_CLOSE_RESTART_ACTIVITY_ON_FIRST_DRAW;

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
    private boolean launchInProgress;
    private boolean launchAwaitingReturn;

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
        bindActions();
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
        if (launchAwaitingReturn) {
            launchAwaitingReturn = false;
            setLaunchInProgress(false);
        }
        refreshMinecraftStatus();
        refreshAccount();
        ensureVersionManager();
    }

    private void bindActions() {
        binding.launchButton.setOnClickListener(v -> launchMinecraft());
        binding.homeSettingsButton.setOnClickListener(v ->
                startActivity(new Intent(this, SettingsActivity.class)));
        binding.quickLanguage.setOnClickListener(v -> languageManager.showLanguageMenu(v));
        binding.homeSupportButton.setOnClickListener(v -> openSupport());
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

        switch (result.status) {
            case COMPATIBLE:
                binding.minecraftStatusChip.setBackgroundResource(R.drawable.bg_rust_chip_accent);
                binding.minecraftStatusChip.setText(R.string.rust_home_compatible);
                binding.minecraftStatusChip.setTextColor(getColor(R.color.primary_light));
                binding.minecraftStatusTitle.setText(getString(R.string.rust_home_version, result.versionName));
                binding.minecraftStatusDetail.setText("");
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

    }

    private void refreshAccount() {
        MsftAccountStore.MsftAccount account = MsftAccountStore.getActive(this);
        if (account == null) {
            binding.accountName.setText(R.string.rust_home_signed_out);
            binding.accountAction.setText(R.string.rust_home_sign_in);
            return;
        }
        String display = !TextUtils.isEmpty(account.xboxGamertag)
                ? account.xboxGamertag
                : (!TextUtils.isEmpty(account.minecraftUsername) ? account.minecraftUsername : account.msUserId);
        binding.accountName.setText(TextUtils.isEmpty(display) ? getString(R.string.rust_home_signed_out) : display);
        binding.accountAction.setText(R.string.rust_home_manage);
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
        if (launchInProgress) return;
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

        setLaunchInProgress(true);
        final GameVersion target = version;
        minecraftLauncher.launchInline(new Intent(), target, new MinecraftLauncher.LaunchCallback() {
            @Override
            public void onLaunchStarted() {
                runOnUiThread(() -> {
                    launchAwaitingReturn = true;
                    updateLaunchProgress(100);
                });
            }

            @Override
            public void onLaunchProgress(int progress) {
                runOnUiThread(() -> {
                    if (launchInProgress) updateLaunchProgress(progress);
                });
            }

            @Override
            public void onLaunchFailed(Exception ignored) {
                runOnUiThread(() -> {
                    launchAwaitingReturn = false;
                    setLaunchInProgress(false);
                    new CustomAlertDialog(RustHomeActivity.this)
                            .setTitleText(getString(R.string.minecraft))
                            .setMessage(getString(R.string.minecraft_loading_failed))
                            .setPositiveButton(getString(R.string.dialog_positive_ok), null)
                            .show();
                });
            }
        });
    }

    private void setLaunchInProgress(boolean inProgress) {
        launchInProgress = inProgress;
        binding.launchButton.setEnabled(!inProgress);
        binding.launchButton.setAlpha(1f);
        binding.launchButton.setBackgroundTintList(inProgress
                ? ColorStateList.valueOf(getColor(R.color.surface_variant)) : null);
        binding.launchIcon.setVisibility(inProgress ? View.GONE : View.VISIBLE);
        binding.launchProgress.setVisibility(inProgress ? View.VISIBLE : View.GONE);
        binding.launchProgress.setIndeterminateTintList(ColorStateList.valueOf(
                getColor(inProgress ? R.color.primary_light : R.color.on_primary)));
        binding.launchLabel.setTextColor(getColor(inProgress ? R.color.primary_light : R.color.on_primary));
        binding.launchLabel.setText(inProgress
                ? R.string.minecraft_loading_title : R.string.rust_home_launch);
        binding.launchHint.setVisibility(inProgress ? View.GONE : View.VISIBLE);
        binding.launchStatePanel.setVisibility(inProgress ? View.VISIBLE : View.GONE);
        if (inProgress) updateLaunchProgress(0);
    }

    private void updateLaunchProgress(int progress) {
        if (binding == null) return;
        int boundedProgress = Math.max(0, Math.min(progress, 100));
        binding.launchProgressBar.setProgress(boundedProgress);
        binding.launchStatus.setText(boundedProgress >= 100
                ? R.string.minecraft_loading_entering_game
                : R.string.minecraft_loading_status_preparing);
        java.util.Locale locale = getResources().getConfiguration().getLocales().get(0);
        binding.launchPercent.setText(NumberFormat.getPercentInstance(locale)
                .format(boundedProgress / 100.0d));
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
