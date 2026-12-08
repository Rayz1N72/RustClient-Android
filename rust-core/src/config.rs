//! Configuration persistence.
//!
//! Writes are atomic (temporary file + rename) so a process kill during a
//! Minecraft launch can never leave a truncated config behind.

use crate::model::{ClientConfig, CONFIG_VERSION};
use std::fs;
use std::io::{self, Write};
use std::path::{Path, PathBuf};

pub struct ConfigStore {
    path: PathBuf,
    config: ClientConfig,
}

impl ConfigStore {
    /// Loads `path`, falling back to defaults for missing/corrupt files.
    pub fn load(path: impl Into<PathBuf>) -> Self {
        let path = path.into();
        let config = Self::read(&path).unwrap_or_default();
        let mut store = Self { path, config };
        store.config.sanitize();
        store
    }

    fn read(path: &Path) -> Option<ClientConfig> {
        let raw = fs::read_to_string(path).ok()?;
        let mut config: ClientConfig = serde_json::from_str(&raw).ok()?;
        if config.version > CONFIG_VERSION {
            // Written by a newer build: keep only the parts we understand.
            let defaults = ClientConfig::default();
            config.hud = defaults.hud;
            config.version = CONFIG_VERSION;
        }
        config.sanitize();
        Some(config)
    }

    pub fn config(&self) -> &ClientConfig {
        &self.config
    }

    pub fn config_mut(&mut self) -> &mut ClientConfig {
        &mut self.config
    }

    pub fn path(&self) -> &Path {
        &self.path
    }

    pub fn save(&mut self) -> io::Result<()> {
        self.config.version = CONFIG_VERSION;
        self.config.sanitize();
        if let Some(parent) = self.path.parent() {
            fs::create_dir_all(parent)?;
        }
        let json = serde_json::to_vec_pretty(&self.config)?;
        let temporary = self.path.with_extension("json.tmp");
        {
            let mut file = fs::File::create(&temporary)?;
            file.write_all(&json)?;
            file.sync_all()?;
        }
        fs::rename(&temporary, &self.path)?;
        Ok(())
    }

    /// Replaces the in-memory config and persists it.
    pub fn replace(&mut self, config: ClientConfig) -> io::Result<()> {
        self.config = config;
        self.save()
    }

    pub fn reset(&mut self) -> io::Result<()> {
        self.config = ClientConfig::default();
        self.save()
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::model::{HudElement, HudStyle};

    fn temp_dir(name: &str) -> PathBuf {
        let dir =
            std::env::temp_dir().join(format!("rust-client-test-{name}-{}", std::process::id()));
        let _ = fs::remove_dir_all(&dir);
        dir
    }

    #[test]
    fn missing_file_returns_defaults() {
        let dir = temp_dir("missing");
        let store = ConfigStore::load(dir.join("client.json"));
        assert_eq!(store.config().active_profile, "default");
        assert_eq!(store.config().accent_color, crate::model::DEFAULT_ACCENT);
    }

    #[test]
    fn config_round_trips_through_disk() {
        let dir = temp_dir("roundtrip");
        let path = dir.join("client.json");
        let mut store = ConfigStore::load(&path);
        store.config_mut().hud_opacity = 42;
        store.config_mut().set_module_enabled("cps", true);
        store.config_mut().hud.element_mut(HudElement::Coords).style = HudStyle::Outline;
        store.config_mut().hud.element_mut(HudElement::Coords).x = 120;
        store.save().unwrap();

        let reloaded = ConfigStore::load(&path);
        assert_eq!(reloaded.config().hud_opacity, 42);
        assert!(reloaded.config().module_enabled("cps"));
        assert_eq!(
            reloaded.config().hud.element(HudElement::Coords).style,
            HudStyle::Outline
        );
        assert_eq!(reloaded.config().hud.element(HudElement::Coords).x, 120);
        let _ = fs::remove_dir_all(&dir);
    }

    #[test]
    fn corrupt_file_returns_defaults() {
        let dir = temp_dir("corrupt");
        fs::create_dir_all(&dir).unwrap();
        let path = dir.join("client.json");
        fs::write(&path, "{not json").unwrap();
        let store = ConfigStore::load(&path);
        assert_eq!(store.config().hud_opacity, 85);
        let _ = fs::remove_dir_all(&dir);
    }

    #[test]
    fn out_of_range_values_are_sanitized() {
        let dir = temp_dir("sanitize");
        fs::create_dir_all(&dir).unwrap();
        let path = dir.join("client.json");
        fs::write(&path, r#"{"version":1,"active_profile":"","modules":{},"hud":{"elements":{}},"accent_color":0,"hud_opacity":250,"ingame_button":true,"button_x":-5,"button_y":-5,"button_size":400}"#).unwrap();
        let store = ConfigStore::load(&path);
        assert_eq!(store.config().hud_opacity, 100);
        assert_eq!(store.config().button_size, 96);
        assert_eq!(store.config().active_profile, "default");
        assert_eq!(store.config().accent_color, crate::model::DEFAULT_ACCENT);
        assert_eq!(store.config().hud.elements.len(), HudElement::ALL.len());
        let _ = fs::remove_dir_all(&dir);
    }

    #[test]
    fn enabling_a_hud_module_updates_the_hud_element() {
        let dir = temp_dir("hudlink");
        let mut store = ConfigStore::load(dir.join("client.json"));
        store.config_mut().set_module_enabled("ping", true);
        assert!(store.config().hud.element(HudElement::Ping).enabled);
        store.config_mut().set_module_enabled("ping", false);
        assert!(!store.config().hud.element(HudElement::Ping).enabled);
    }
}
