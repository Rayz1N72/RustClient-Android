//! RUST CLIENT native core.
//!
//! The core owns module state, HUD layout/runtime values, profiles and JSON
//! configuration. Kotlin talks to it exclusively through `jni_bridge`; no
//! client business logic is duplicated on the Android side.

pub mod armor;
pub mod clickgui;
pub mod config;
pub mod hud;
pub mod jni_bridge;
pub mod model;
pub mod profiles;
pub mod registry;

use armor::ArmorSettings;
use clickgui::ClickGuiState;
use config::ConfigStore;
use hud::{Coordinates, HudRuntime};
use model::{Category, ClientConfig, HudElement, HudStyle};
use profiles::ProfileStore;
use std::path::PathBuf;
use std::sync::Mutex;

pub struct ClientCore {
    store: ConfigStore,
    profiles: ProfileStore,
    pub hud: HudRuntime,
    pub gui: ClickGuiState,
}

impl ClientCore {
    /// `config_path` is the JSON file; profiles live in a sibling directory.
    pub fn new(config_path: impl Into<PathBuf>) -> Self {
        let path = config_path.into();
        let profile_dir = path
            .parent()
            .map(|p| p.join("profiles"))
            .unwrap_or_else(|| PathBuf::from("profiles"));
        let store = ConfigStore::load(path);
        let profiles = ProfileStore::new(profile_dir);
        let _ = profiles.ensure_default(store.config());
        Self {
            store,
            profiles,
            hud: HudRuntime::default(),
            gui: ClickGuiState::default(),
        }
    }

    pub fn config(&self) -> &ClientConfig {
        self.store.config()
    }

    pub fn config_json(&self) -> String {
        serde_json::to_string(self.store.config()).unwrap_or_else(|_| "{}".to_string())
    }

    pub fn set_module_enabled(&mut self, id: &str, enabled: bool) -> bool {
        if registry::find_module(id).is_none() {
            return false;
        }
        self.store.config_mut().set_module_enabled(id, enabled);
        self.autosave();
        true
    }

    pub fn is_module_enabled(&self, id: &str) -> bool {
        self.store.config().module_enabled(id)
    }

    /// Updates one validated setting for a module implemented by the Android overlay.
    pub fn set_module_setting(&mut self, id: &str, key: &str, raw_value: &str) -> bool {
        let Ok(value) = serde_json::from_str::<serde_json::Value>(raw_value) else {
            return false;
        };
        let valid = if id == armor::ARMOR_MODULE_ID {
            ArmorSettings::validate_setting(key, &value)
        } else {
            match (id, key) {
                ("crosshair", "size") => value.as_i64().is_some_and(|v| (8..=120).contains(&v)),
                ("crosshair", "thickness") => value.as_i64().is_some_and(|v| (1..=12).contains(&v)),
                ("crosshair", "gap") => value.as_i64().is_some_and(|v| (0..=30).contains(&v)),
                ("crosshair", "color") | ("keystrokes", "color") => value
                    .as_i64()
                    .is_some_and(|v| (i32::MIN as i64..=u32::MAX as i64).contains(&v)),
                ("crosshair", "shape") => value
                    .as_str()
                    .is_some_and(|v| matches!(v, "plus" | "cross" | "dot" | "circle")),
                ("crosshair", "outline") | ("keystrokes", "mouse_buttons") => value.is_boolean(),
                ("keystrokes", "size") => value.as_i64().is_some_and(|v| (18..=64).contains(&v)),
                _ => false,
            }
        };
        if !valid {
            return false;
        }
        let Some(state) = self.store.config_mut().modules.get_mut(id) else {
            return false;
        };
        state.settings.insert(key.to_string(), value);
        self.autosave();
        true
    }

    pub fn set_hud_element(&mut self, id: &str, x: i32, y: i32, scale: f32, style: &str) -> bool {
        let Some(element) = HudElement::from_id(id) else {
            return false;
        };
        let Some(style) = HudStyle::from_id(style) else {
            return false;
        };
        let config = self.store.config_mut().hud.element_mut(element);
        config.x = x;
        config.y = y;
        config.scale = scale;
        config.style = style;
        self.store.config_mut().hud.sanitize();
        self.autosave();
        true
    }

    pub fn set_hud_opacity(&mut self, opacity: u8) {
        self.store.config_mut().hud_opacity = opacity.clamp(20, 100);
        self.autosave();
    }

    pub fn set_ingame_button(&mut self, visible: bool, x: i32, y: i32, size: i32) {
        let config = self.store.config_mut();
        config.ingame_button = visible;
        config.button_x = x;
        config.button_y = y;
        config.button_size = size.clamp(36, 96);
        self.autosave();
    }

    pub fn set_accent_color(&mut self, color: u32) {
        self.store.config_mut().accent_color = if color == 0 {
            model::DEFAULT_ACCENT
        } else {
            color
        };
        self.autosave();
    }

    pub fn tick_frame(&mut self, now_nanos: u64) -> u32 {
        self.hud.fps.tick(now_nanos)
    }

    /// Accepts the real frame rate reported by the game process.
    pub fn set_fps(&mut self, fps: u32) {
        self.hud.fps.set_external(fps);
    }

    pub fn register_click(&mut self, now_millis: u64) -> u32 {
        self.hud.cps.register_click(now_millis)
    }

    pub fn sample_cps(&mut self, now_millis: u64) -> u32 {
        self.hud.cps.sample(now_millis)
    }

    pub fn push_ping(&mut self, millis: u32) {
        self.hud.ping.push(millis);
    }

    pub fn set_coordinates(&mut self, x: f64, y: f64, z: f64) {
        if x.is_finite() && y.is_finite() && z.is_finite() {
            self.hud.coords = Some(Coordinates { x, y, z });
        }
    }

    pub fn clear_coordinates(&mut self) {
        self.hud.coords = None;
    }

    /// Accepts live armor data from the Android game bridge.
    pub fn set_armor_state(&mut self, json: &str) -> bool {
        match armor::ArmorState::from_json(json) {
            Ok(state) => {
                self.hud.armor = state;
                true
            }
            Err(_) => false,
        }
    }

    pub fn clear_armor_state(&mut self) {
        self.hud.armor.clear();
    }

    /// Builds the HUD snapshot, enriching the armor element with the structured
    /// armor state and the user's armor HUD settings.
    pub fn hud_json(&self) -> String {
        let mut values = self.hud.snapshot(&self.store.config().hud);
        let settings = ArmorSettings::from_module_state(
            self.store.config().modules.get(armor::ARMOR_MODULE_ID),
        );
        let snapshot = self.hud.armor_snapshot(&settings);
        if let Some(value) = values
            .iter_mut()
            .find(|value| value.id == armor::ARMOR_ELEMENT_ID)
        {
            value.available = snapshot.source != "none" && !snapshot.slots.is_empty();
            value.value = if value.available {
                format!("{} ARMOR  {}%", snapshot.points, snapshot.durability)
            } else {
                "No armor data".to_string()
            };
            value.armor = Some(snapshot);
        }
        serde_json::to_string(&values).unwrap_or_else(|_| "[]".to_string())
    }

    pub fn set_gui(&mut self, open: bool, category: Option<Category>, query: &str) -> String {
        self.gui.set_open(open);
        self.gui.set_category(category);
        self.gui.set_query(query);
        let catalog = registry::module_catalog();
        let visible: Vec<&model::ModuleDef> = self.gui.filtered(&catalog);
        serde_json::to_string(&visible).unwrap_or_else(|_| "[]".to_string())
    }

    pub fn save_profile(&mut self, name: &str) -> Option<String> {
        let config = self.store.config().clone();
        let saved = self.profiles.save_as(name, &config).ok()?;
        self.store.config_mut().active_profile = saved.clone();
        self.autosave();
        Some(saved)
    }

    pub fn activate_profile(&mut self, name: &str) -> bool {
        if self.profiles.activate(name, &mut self.store).is_err() {
            return false;
        }
        true
    }

    pub fn delete_profile(&mut self, name: &str) -> bool {
        let active = self.store.config().active_profile.clone();
        self.profiles.delete(name, &active).unwrap_or(false)
    }

    pub fn profiles_json(&self) -> String {
        let active = self.store.config().active_profile.clone();
        let entries: Vec<serde_json::Value> = self
            .profiles
            .list()
            .into_iter()
            .map(|name| serde_json::json!({ "name": name, "active": name == active }))
            .collect();
        serde_json::to_string(&entries).unwrap_or_else(|_| "[]".to_string())
    }

    pub fn reset(&mut self) {
        let _ = self.store.reset();
        self.hud = HudRuntime::default();
    }

    pub fn save(&mut self) -> bool {
        self.store.save().is_ok()
    }

    fn autosave(&mut self) {
        if self.store.config().module_enabled("config_autosave") {
            let _ = self.store.save();
        }
    }
}

/// Process-wide core instance, created by `nativeInit`.
static CORE: Mutex<Option<ClientCore>> = Mutex::new(None);

pub fn initialize(path: &str) -> bool {
    let mut guard = CORE.lock().unwrap_or_else(|poisoned| poisoned.into_inner());
    *guard = Some(ClientCore::new(path));
    true
}

/// Runs `action` against the core. Returns `None` when the core is not
/// initialized (e.g. the Kotlin layer failed to call `nativeInit`).
pub fn with_core<R>(action: impl FnOnce(&mut ClientCore) -> R) -> Option<R> {
    let mut guard = CORE.lock().unwrap_or_else(|poisoned| poisoned.into_inner());
    guard.as_mut().map(action)
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::model::HudElement;
    use std::fs;

    fn core(name: &str) -> (ClientCore, PathBuf) {
        let dir =
            std::env::temp_dir().join(format!("rust-client-core-{name}-{}", std::process::id()));
        let _ = fs::remove_dir_all(&dir);
        let path = dir.join("client.json");
        (ClientCore::new(&path), dir)
    }

    #[test]
    fn module_toggle_updates_config_and_hud() {
        let (mut core, dir) = core("toggle");
        assert!(!core.is_module_enabled("cps"));
        assert!(core.set_module_enabled("cps", true));
        assert!(core.is_module_enabled("cps"));
        assert!(core.config().hud.element(HudElement::Cps).enabled);
        assert!(!core.set_module_enabled("does-not-exist", true));
        let _ = fs::remove_dir_all(dir);
    }

    #[test]
    fn overlay_module_settings_are_validated_and_persisted() {
        let (mut core, dir) = core("overlay-settings");
        assert!(core.set_module_setting("crosshair", "size", "48"));
        assert!(core.set_module_setting("crosshair", "shape", "\"circle\""));
        assert!(!core.set_module_setting("crosshair", "size", "500"));
        assert!(!core.set_module_setting("keystrokes", "unknown", "true"));
        let saved = core.config_json();
        assert!(saved.contains("\"size\":48"));
        assert!(saved.contains("\"shape\":\"circle\""));
        let _ = fs::remove_dir_all(dir);
    }

    #[test]
    fn hud_element_changes_are_persisted_and_sanitized() {
        let (mut core, dir) = core("hud");
        assert!(core.set_hud_element("fps", 200, 300, 1.4, "outline"));
        let element = core.config().hud.element(HudElement::Fps);
        assert_eq!((element.x, element.y), (200, 300));
        assert_eq!(element.style, HudStyle::Outline);
        assert!(!core.set_hud_element("fps", 1, 1, 9.0, "nope"));
        core.set_hud_element("fps", 1, 1, 9.0, "glass");
        assert_eq!(
            core.config().hud.element(HudElement::Fps).scale,
            crate::model::HudElementConfig::MAX_SCALE
        );
        let _ = fs::remove_dir_all(dir);
    }

    #[test]
    fn profile_lifecycle_switches_configuration() {
        let (mut core, dir) = core("profiles");
        core.set_hud_opacity(40);
        assert_eq!(core.save_profile("pvp"), Some("pvp".to_string()));
        assert_eq!(core.config().active_profile, "pvp");

        core.set_hud_opacity(90);
        assert_eq!(core.save_profile("build"), Some("build".to_string()));
        assert!(core.activate_profile("pvp"));
        assert_eq!(core.config().hud_opacity, 40);
        assert!(!core.activate_profile("missing"));
        assert!(!core.delete_profile("pvp"));
        assert!(core.delete_profile("build"));
        let _ = fs::remove_dir_all(dir);
    }

    #[test]
    fn hud_snapshot_reports_real_values() {
        let (mut core, dir) = core("snapshot");
        core.set_coordinates(10.0, 64.0, -20.0);
        core.push_ping(42);
        core.register_click(1_000);
        let json = core.hud_json();
        assert!(json.contains("X 10.0"));
        assert!(json.contains("42 ms"));
        core.clear_coordinates();
        assert!(core.hud_json().contains("X --"));
        let _ = fs::remove_dir_all(dir);
    }

    #[test]
    fn armor_module_settings_are_validated() {
        let (mut core, dir) = core("armor-settings");
        assert!(core.set_module_setting("armor_hud", "icon_size", "30"));
        assert!(core.set_module_setting("armor_hud", "layout", "\"grid\""));
        assert!(!core.set_module_setting("armor_hud", "layout", "\"spiral\""));
        assert!(!core.set_module_setting("armor_hud", "icon_size", "900"));
        let saved = core.config_json();
        assert!(saved.contains("\"icon_size\":30"));
        assert!(saved.contains("\"layout\":\"grid\""));
        let _ = fs::remove_dir_all(dir);
    }

    #[test]
    fn armor_state_feeds_the_hud_snapshot() {
        let (mut core, dir) = core("armor-live");
        assert!(!core.set_armor_state("not json"));
        let json = serde_json::json!({
            "slots": [
                {"slot": "helmet", "name": "Diamond Helmet", "durability": 300,
                 "max_durability": 363, "protection": 3},
                {"slot": "boots", "name": "Netherite Boots", "durability": 481,
                 "max_durability": 481, "protection": 3}
            ]
        })
        .to_string();
        assert!(core.set_armor_state(&json));
        let hud = core.hud_json();
        assert!(hud.contains("\"source\":\"live\""));
        assert!(hud.contains("Diamond Helmet"));
        assert!(hud.contains("\"points\":6"));
        core.clear_armor_state();
        assert!(core.hud_json().contains("\"source\":\"preview\""));
        let _ = fs::remove_dir_all(dir);
    }

    #[test]
    fn gui_search_returns_json() {
        let (mut core, dir) = core("gui");
        let json = core.set_gui(true, Some(Category::Hud), "cps");
        assert!(json.contains("\"cps\""));
        assert!(core.gui.open);
        let _ = fs::remove_dir_all(dir);
    }

    #[test]
    fn gui_all_category_returns_complete_catalog() {
        let (mut core, dir) = core("gui_all");
        let json = core.set_gui(true, None, "");
        let modules: Vec<model::ModuleDef> = serde_json::from_str(&json).unwrap();
        assert_eq!(modules.len(), registry::module_catalog().len());
        assert_eq!(modules.len(), 21);
        assert!(json.contains("\"toggle_hud\""));
        assert!(json.contains("\"chick_pet\""));
        let _ = fs::remove_dir_all(dir);
    }
}
