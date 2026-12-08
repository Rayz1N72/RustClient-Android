//! Named profiles. Each profile is a full `ClientConfig` snapshot stored as
//! `<profiles_dir>/<name>.json`; the active profile name lives in the main
//! config so a restart restores the same module/HUD setup.

use crate::config::ConfigStore;
use crate::model::ClientConfig;
use std::fs;
use std::io;
use std::path::{Path, PathBuf};

pub const DEFAULT_PROFILE: &str = "default";

/// Keeps profile names filesystem-safe and stable across locales.
pub fn sanitize_profile_name(name: &str) -> String {
    let cleaned: String = name
        .trim()
        .chars()
        .map(|c| {
            if c.is_ascii_alphanumeric() || c == '-' || c == '_' || c == ' ' {
                c
            } else {
                '_'
            }
        })
        .collect();
    let cleaned = cleaned.trim().replace(' ', "-").to_ascii_lowercase();
    if cleaned.is_empty() {
        DEFAULT_PROFILE.to_string()
    } else {
        cleaned.chars().take(32).collect()
    }
}

pub struct ProfileStore {
    dir: PathBuf,
}

impl ProfileStore {
    pub fn new(dir: impl Into<PathBuf>) -> Self {
        Self { dir: dir.into() }
    }

    pub fn dir(&self) -> &Path {
        &self.dir
    }

    fn path_for(&self, name: &str) -> PathBuf {
        self.dir
            .join(format!("{}.json", sanitize_profile_name(name)))
    }

    /// Sorted list of existing profile names (without extension).
    pub fn list(&self) -> Vec<String> {
        let mut names = Vec::new();
        if let Ok(entries) = fs::read_dir(&self.dir) {
            for entry in entries.flatten() {
                let path = entry.path();
                if path.extension().and_then(|e| e.to_str()) == Some("json") {
                    if let Some(stem) = path.file_stem().and_then(|s| s.to_str()) {
                        names.push(stem.to_string());
                    }
                }
            }
        }
        names.sort();
        names
    }

    pub fn exists(&self, name: &str) -> bool {
        self.path_for(name).is_file()
    }

    /// Saves the current config as `name` and marks it active.
    pub fn save_as(&self, name: &str, config: &ClientConfig) -> io::Result<String> {
        let name = sanitize_profile_name(name);
        fs::create_dir_all(&self.dir)?;
        let mut snapshot = config.clone();
        snapshot.active_profile = name.clone();
        snapshot.sanitize();
        let json = serde_json::to_vec_pretty(&snapshot)?;
        let temporary = self.path_for(&name).with_extension("json.tmp");
        fs::write(&temporary, json)?;
        fs::rename(temporary, self.path_for(&name))?;
        Ok(name)
    }

    pub fn load(&self, name: &str) -> io::Result<ClientConfig> {
        let raw = fs::read_to_string(self.path_for(name))?;
        let mut config: ClientConfig = serde_json::from_str(&raw)
            .map_err(|error| io::Error::new(io::ErrorKind::InvalidData, error))?;
        config.active_profile = sanitize_profile_name(name);
        config.sanitize();
        Ok(config)
    }

    /// Loads a profile into the active config store and persists it.
    pub fn activate(&self, name: &str, store: &mut ConfigStore) -> io::Result<()> {
        let mut config = self.load(name)?;
        config.active_profile = sanitize_profile_name(name);
        store.replace(config)
    }

    /// Deletes a profile. The active profile cannot be deleted.
    pub fn delete(&self, name: &str, active: &str) -> io::Result<bool> {
        let name = sanitize_profile_name(name);
        if name == sanitize_profile_name(active) || name == DEFAULT_PROFILE {
            return Ok(false);
        }
        let path = self.path_for(&name);
        if path.is_file() {
            fs::remove_file(path)?;
            Ok(true)
        } else {
            Ok(false)
        }
    }

    /// Ensures the default profile exists and contains the current config.
    pub fn ensure_default(&self, config: &ClientConfig) -> io::Result<()> {
        if !self.exists(DEFAULT_PROFILE) {
            self.save_as(DEFAULT_PROFILE, config)?;
        }
        Ok(())
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::model::HudElement;

    fn temp_dir(name: &str) -> PathBuf {
        let dir = std::env::temp_dir().join(format!(
            "rust-client-profiles-{name}-{}",
            std::process::id()
        ));
        let _ = fs::remove_dir_all(&dir);
        dir
    }

    #[test]
    fn names_are_sanitized() {
        assert_eq!(sanitize_profile_name("My PvP Setup!"), "my-pvp-setup_");
        assert_eq!(sanitize_profile_name("   "), DEFAULT_PROFILE);
        assert_eq!(
            sanitize_profile_name("../../etc/passwd"),
            "______etc_passwd"
        );
    }

    #[test]
    fn save_list_load_and_delete() {
        let dir = temp_dir("crud");
        let store = ProfileStore::new(&dir);
        let mut config = ClientConfig::default();
        config.hud.element_mut(HudElement::Cps).enabled = true;

        store.save_as("PvP", &config).unwrap();
        store.save_as("Build", &config).unwrap();
        assert_eq!(store.list(), vec!["build".to_string(), "pvp".to_string()]);

        let loaded = store.load("pvp").unwrap();
        assert!(loaded.hud.element(HudElement::Cps).enabled);
        assert_eq!(loaded.active_profile, "pvp");

        assert!(store.delete("pvp", "default").unwrap());
        assert!(!store.delete("build", "build").unwrap());
        assert!(!store.exists("pvp"));
        let _ = fs::remove_dir_all(&dir);
    }

    #[test]
    fn activating_a_profile_replaces_the_active_config() {
        let dir = temp_dir("activate");
        let profiles = ProfileStore::new(dir.join("profiles"));
        let mut main_store = ConfigStore::load(dir.join("client.json"));

        let mut config = ClientConfig::default();
        config.hud_opacity = 30;
        config.set_module_enabled("coords", true);
        profiles.save_as("minimal", &config).unwrap();

        profiles.activate("minimal", &mut main_store).unwrap();
        assert_eq!(main_store.config().hud_opacity, 30);
        assert!(main_store.config().module_enabled("coords"));
        assert_eq!(main_store.config().active_profile, "minimal");
        let _ = fs::remove_dir_all(&dir);
    }

    #[test]
    fn default_profile_is_created_once() {
        let dir = temp_dir("default");
        let store = ProfileStore::new(&dir);
        store.ensure_default(&ClientConfig::default()).unwrap();
        store.ensure_default(&ClientConfig::default()).unwrap();
        assert_eq!(store.list(), vec![DEFAULT_PROFILE.to_string()]);
        let _ = fs::remove_dir_all(&dir);
    }
}
