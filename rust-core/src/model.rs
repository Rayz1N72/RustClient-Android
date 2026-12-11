//! Core data model shared by the Rust client core and its JNI surface.
//!
//! Every structure here is serialized to JSON for the Kotlin layer, so the
//! Android UI never has to duplicate module/HUD bookkeeping logic.

use serde::{Deserialize, Serialize};
use std::collections::BTreeMap;

/// A module category shown as a tab in the in-game ClickGUI.
#[derive(Debug, Clone, Copy, PartialEq, Eq, PartialOrd, Ord, Serialize, Deserialize)]
#[serde(rename_all = "lowercase")]
pub enum Category {
    Hud,
    Movement,
    Visuals,
    Performance,
    Client,
}

impl Category {
    pub fn id(self) -> &'static str {
        match self {
            Category::Hud => "hud",
            Category::Movement => "movement",
            Category::Visuals => "visuals",
            Category::Performance => "performance",
            Category::Client => "client",
        }
    }

    pub fn label(self) -> &'static str {
        match self {
            Category::Hud => "HUD",
            Category::Movement => "Movement",
            Category::Visuals => "Visuals",
            Category::Performance => "Performance",
            Category::Client => "Client",
        }
    }
}

/// HUD elements rendered on top of the running game.
#[derive(Debug, Clone, Copy, PartialEq, Eq, PartialOrd, Ord, Serialize, Deserialize, Hash)]
#[serde(rename_all = "lowercase")]
pub enum HudElement {
    Fps,
    Cps,
    Ping,
    Coords,
    Reach,
}

impl HudElement {
    pub const ALL: [HudElement; 5] = [
        HudElement::Fps,
        HudElement::Cps,
        HudElement::Ping,
        HudElement::Coords,
        HudElement::Reach,
    ];

    pub fn id(self) -> &'static str {
        match self {
            HudElement::Fps => "fps",
            HudElement::Cps => "cps",
            HudElement::Ping => "ping",
            HudElement::Coords => "coords",
            HudElement::Reach => "reach",
        }
    }

    pub fn from_id(id: &str) -> Option<HudElement> {
        HudElement::ALL
            .iter()
            .copied()
            .find(|element| element.id() == id)
    }

    pub fn label(self) -> &'static str {
        match self {
            HudElement::Fps => "FPS",
            HudElement::Cps => "CPS",
            HudElement::Ping => "Ping",
            HudElement::Coords => "Coordinates",
            HudElement::Reach => "Reach",
        }
    }
}

/// Visual style of a HUD element.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "lowercase")]
pub enum HudStyle {
    Glass,
    Outline,
    Minimal,
}

impl HudStyle {
    pub fn id(self) -> &'static str {
        match self {
            HudStyle::Glass => "glass",
            HudStyle::Outline => "outline",
            HudStyle::Minimal => "minimal",
        }
    }

    pub fn from_id(id: &str) -> Option<HudStyle> {
        match id {
            "glass" => Some(HudStyle::Glass),
            "outline" => Some(HudStyle::Outline),
            "minimal" => Some(HudStyle::Minimal),
            _ => None,
        }
    }
}

/// Persisted position, size and appearance of one HUD element.
#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
pub struct HudElementConfig {
    pub enabled: bool,
    pub x: i32,
    pub y: i32,
    /// 0.6 ..= 2.0, applied to text size and padding.
    pub scale: f32,
    pub style: HudStyle,
}

impl Default for HudElementConfig {
    fn default() -> Self {
        Self {
            enabled: false,
            x: 32,
            y: 32,
            scale: 1.0,
            style: HudStyle::Glass,
        }
    }
}

impl HudElementConfig {
    pub const MIN_SCALE: f32 = 0.6;
    pub const MAX_SCALE: f32 = 2.0;

    /// Clamps untrusted input coming from the UI or a hand-edited config file.
    pub fn sanitize(&mut self, fallback_index: i32) {
        if !self.scale.is_finite() {
            self.scale = 1.0;
        }
        self.scale = self.scale.clamp(Self::MIN_SCALE, Self::MAX_SCALE);
        self.x = self.x.clamp(0, 10_000);
        self.y = self.y.clamp(0, 10_000);
        if self.x == 0 && self.y == 0 {
            // Keep stacked elements discoverable on first launch.
            self.x = 32;
            self.y = 32 + fallback_index * 44;
        }
    }
}

/// The complete HUD layout.
#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
pub struct HudConfig {
    pub elements: BTreeMap<HudElement, HudElementConfig>,
}

impl Default for HudConfig {
    fn default() -> Self {
        let mut elements = BTreeMap::new();
        for (index, element) in HudElement::ALL.iter().enumerate() {
            let mut config = HudElementConfig {
                enabled: *element == HudElement::Fps,
                ..Default::default()
            };
            config.x = 32;
            config.y = 32 + index as i32 * 48;
            elements.insert(*element, config);
        }
        Self { elements }
    }
}

impl HudConfig {
    pub fn element(&self, element: HudElement) -> &HudElementConfig {
        self.elements.get(&element).unwrap_or_else(|| {
            static FALLBACK: std::sync::OnceLock<HudElementConfig> = std::sync::OnceLock::new();
            FALLBACK.get_or_init(HudElementConfig::default)
        })
    }

    pub fn element_mut(&mut self, element: HudElement) -> &mut HudElementConfig {
        self.elements
            .entry(element)
            .or_insert_with(HudElementConfig::default)
    }

    pub fn sanitize(&mut self) {
        for (index, element) in HudElement::ALL.iter().enumerate() {
            self.element_mut(*element).sanitize(index as i32);
        }
    }
}

/// Definition of a client module. Static metadata lives in Rust; the Android
/// layer only renders it.
#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
pub struct ModuleDef {
    pub id: String,
    pub name: String,
    pub description: String,
    pub category: Category,
    pub default_enabled: bool,
    /// HUD element controlled by this module, if any.
    pub hud_element: Option<HudElement>,
    /// Existing native/overlay feature this module delegates to, if any.
    pub native_mod: Option<String>,
}

/// User-tunable module state.
#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
pub struct ModuleState {
    pub enabled: bool,
    #[serde(default)]
    pub settings: BTreeMap<String, serde_json::Value>,
}

impl ModuleState {
    pub fn new(enabled: bool) -> Self {
        Self {
            enabled,
            settings: BTreeMap::new(),
        }
    }
}

/// Persisted client configuration. `version` allows forward migrations.
#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
pub struct ClientConfig {
    pub version: u32,
    pub active_profile: String,
    pub modules: BTreeMap<String, ModuleState>,
    pub hud: HudConfig,
    /// Accent colour, ARGB. Defaults to the official #8B5CF6 purple.
    pub accent_color: u32,
    /// Global HUD opacity 20..=100 (%).
    pub hud_opacity: u8,
    /// Whether the round in-game button is shown.
    pub ingame_button: bool,
    /// Round button position and diameter (dp).
    pub button_x: i32,
    pub button_y: i32,
    pub button_size: i32,
}

pub const CONFIG_VERSION: u32 = 1;
pub const DEFAULT_ACCENT: u32 = 0xFF8B5CF6;

impl Default for ClientConfig {
    fn default() -> Self {
        let mut modules = BTreeMap::new();
        for def in crate::registry::module_catalog() {
            modules.insert(def.id.clone(), ModuleState::new(def.default_enabled));
        }
        Self {
            version: CONFIG_VERSION,
            active_profile: "default".to_string(),
            modules,
            hud: HudConfig::default(),
            accent_color: DEFAULT_ACCENT,
            hud_opacity: 85,
            ingame_button: true,
            button_x: -1,
            button_y: -1,
            button_size: 52,
        }
    }
}

impl ClientConfig {
    pub fn sanitize(&mut self) {
        if self.accent_color == 0 {
            self.accent_color = DEFAULT_ACCENT;
        }
        self.hud_opacity = self.hud_opacity.clamp(20, 100);
        self.button_size = self.button_size.clamp(36, 96);
        if self.active_profile.trim().is_empty() {
            self.active_profile = "default".to_string();
        }
        self.hud.sanitize();
        for def in crate::registry::module_catalog() {
            self.modules
                .entry(def.id.clone())
                .or_insert_with(|| ModuleState::new(def.default_enabled));
        }
    }

    pub fn module_enabled(&self, id: &str) -> bool {
        self.modules
            .get(id)
            .map(|state| state.enabled)
            .unwrap_or(false)
    }

    pub fn set_module_enabled(&mut self, id: &str, enabled: bool) {
        self.modules
            .entry(id.to_string())
            .or_insert_with(|| ModuleState::new(enabled))
            .enabled = enabled;
        if let Some(def) = crate::registry::find_module(id) {
            if let Some(element) = def.hud_element {
                self.hud.element_mut(element).enabled = enabled;
            }
        }
    }
}
