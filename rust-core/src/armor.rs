//! Armor HUD state and render settings.
//!
//! The HUD layer renders whatever [`ArmorState::snapshot`] returns: the four
//! armor slots, their durability, the armour points they contribute and every
//! visual setting the user can tune in the ClickGUI. Live armor values are
//! pushed in through the JNI bridge; when the game does not expose them the
//! module can render a clearly labelled preview loadout so the layout can be
//! positioned and styled.

use crate::model::ModuleState;
use serde::{Deserialize, Serialize};
use serde_json::Value;
use std::collections::BTreeMap;

/// Module id of the Armor HUD entry in the ClickGUI catalog.
pub const ARMOR_MODULE_ID: &str = "armor_hud";
/// HUD element id used for position, scale and style persistence.
pub const ARMOR_ELEMENT_ID: &str = "armor";

/// The four vanilla armor slots, in display order.
#[derive(Debug, Clone, Copy, PartialEq, Eq, PartialOrd, Ord, Serialize, Deserialize)]
#[serde(rename_all = "lowercase")]
pub enum ArmorSlot {
    Helmet,
    Chestplate,
    Leggings,
    Boots,
}

impl ArmorSlot {
    pub const ALL: [ArmorSlot; 4] = [
        ArmorSlot::Helmet,
        ArmorSlot::Chestplate,
        ArmorSlot::Leggings,
        ArmorSlot::Boots,
    ];

    pub fn id(self) -> &'static str {
        match self {
            ArmorSlot::Helmet => "helmet",
            ArmorSlot::Chestplate => "chestplate",
            ArmorSlot::Leggings => "leggings",
            ArmorSlot::Boots => "boots",
        }
    }

    pub fn from_id(id: &str) -> Option<Self> {
        match id.trim().to_ascii_lowercase().as_str() {
            "helmet" | "head" | "helm" => Some(ArmorSlot::Helmet),
            "chestplate" | "chest" | "body" => Some(ArmorSlot::Chestplate),
            "leggings" | "legs" | "leg" => Some(ArmorSlot::Leggings),
            "boots" | "boot" | "feet" => Some(ArmorSlot::Boots),
            _ => None,
        }
    }

    pub fn label(self) -> &'static str {
        match self {
            ArmorSlot::Helmet => "Helmet",
            ArmorSlot::Chestplate => "Chestplate",
            ArmorSlot::Leggings => "Leggings",
            ArmorSlot::Boots => "Boots",
        }
    }

    pub fn index(self) -> usize {
        match self {
            ArmorSlot::Helmet => 0,
            ArmorSlot::Chestplate => 1,
            ArmorSlot::Leggings => 2,
            ArmorSlot::Boots => 3,
        }
    }
}

/// One equipped armor piece.
#[derive(Debug, Clone, PartialEq)]
pub struct ArmorPiece {
    pub slot: ArmorSlot,
    pub name: String,
    pub durability: u32,
    pub max_durability: u32,
    pub protection: u32,
}

impl ArmorPiece {
    pub const MAX_NAME_CHARS: usize = 48;
    pub const MAX_DURABILITY: u32 = 100_000;
    pub const MAX_PROTECTION: u32 = 20;

    /// Sanitizes untrusted input coming from the game bridge or a hand edited
    /// config file.
    pub fn sanitize(mut self) -> Self {
        let name = self.name.trim();
        let name = if name.is_empty() {
            self.slot.label().to_string()
        } else {
            name.chars().take(Self::MAX_NAME_CHARS).collect()
        };
        self.name = name;
        self.max_durability = self.max_durability.min(Self::MAX_DURABILITY);
        self.durability = self.durability.min(self.max_durability);
        self.protection = self.protection.min(Self::MAX_PROTECTION);
        self
    }

    /// Remaining durability as a rounded percentage (0..=100).
    pub fn percent(&self) -> u32 {
        if self.max_durability == 0 {
            0
        } else {
            ((self.durability as u64 * 100 + self.max_durability as u64 / 2)
                / self.max_durability as u64) as u32
        }
    }
}

/// Live armor state reported by the game bridge.
#[derive(Debug, Clone, Default, PartialEq)]
pub struct ArmorState {
    pieces: [Option<ArmorPiece>; 4],
}

impl ArmorState {
    pub fn set_piece(&mut self, piece: ArmorPiece) {
        let piece = piece.sanitize();
        let index = piece.slot.index();
        self.pieces[index] = Some(piece);
    }

    pub fn clear_slot(&mut self, slot: ArmorSlot) {
        self.pieces[slot.index()] = None;
    }

    pub fn clear(&mut self) {
        self.pieces = Default::default();
    }

    pub fn piece(&self, slot: ArmorSlot) -> Option<&ArmorPiece> {
        self.pieces[slot.index()].as_ref()
    }

    pub fn is_empty(&self) -> bool {
        self.pieces.iter().all(Option::is_none)
    }

    /// Parses the JSON payload pushed by the Android layer.
    ///
    /// ```json
    /// {"slots":[{"slot":"helmet","name":"Netherite Helmet",
    ///            "durability":407,"max_durability":481,"protection":3}]}
    /// ```
    pub fn from_json(json: &str) -> Result<Self, String> {
        let payload: ArmorPayload = serde_json::from_str(json)
            .map_err(|error| format!("invalid armor payload: {error}"))?;
        let mut state = Self::default();
        for slot in payload.slots {
            let Some(kind) = ArmorSlot::from_id(&slot.slot) else {
                continue;
            };
            if !slot.present {
                continue;
            }
            state.set_piece(ArmorPiece {
                slot: kind,
                name: slot.name,
                durability: slot.durability,
                max_durability: slot.max_durability,
                protection: slot.protection,
            });
        }
        Ok(state)
    }

    /// Sample loadout used by the preview mode so the HUD can be positioned
    /// and styled even when the game exposes no armor data.
    pub fn preview() -> Self {
        let mut state = Self::default();
        for (slot, name, durability, max_durability, protection) in [
            (ArmorSlot::Helmet, "Netherite Helmet", 407, 481, 3),
            (ArmorSlot::Chestplate, "Diamond Chestplate", 528, 528, 8),
            (ArmorSlot::Leggings, "Iron Leggings", 123, 225, 5),
            (ArmorSlot::Boots, "Leather Boots", 42, 65, 1),
        ] {
            state.set_piece(ArmorPiece {
                slot,
                name: name.to_string(),
                durability,
                max_durability,
                protection,
            });
        }
        state
    }

    /// Builds the render snapshot for the given settings.
    ///
    /// `live` armor always wins; the preview loadout is only used when no
    /// piece has been reported and the user enabled the preview option.
    pub fn snapshot(&self, settings: &ArmorSettings) -> ArmorSnapshot {
        let (state, source) = if !self.is_empty() {
            (self.clone(), "live")
        } else if settings.preview {
            (Self::preview(), "preview")
        } else {
            (Self::default(), "none")
        };

        let mut slots: Vec<ArmorSlotSnapshot> = Vec::with_capacity(4);
        for slot in ArmorSlot::ALL {
            let piece = state.piece(slot);
            if piece.is_none() && !settings.show_empty {
                continue;
            }
            slots.push(match piece {
                Some(piece) => ArmorSlotSnapshot {
                    slot: slot.id(),
                    label: slot.label(),
                    name: piece.name.clone(),
                    present: true,
                    durability: piece.durability,
                    max_durability: piece.max_durability,
                    percent: piece.percent(),
                    protection: piece.protection,
                    tint: tint_for_name(&piece.name),
                },
                None => ArmorSlotSnapshot {
                    slot: slot.id(),
                    label: slot.label(),
                    name: "Empty".to_string(),
                    present: false,
                    durability: 0,
                    max_durability: 0,
                    percent: 0,
                    protection: 0,
                    tint: settings.empty,
                },
            });
        }
        if settings.reverse {
            slots.reverse();
        }

        let present: Vec<&ArmorSlotSnapshot> = slots.iter().filter(|slot| slot.present).collect();
        let points: u32 = present.iter().map(|slot| slot.protection).sum();
        let durability = if present.is_empty() {
            0
        } else {
            present.iter().map(|slot| slot.percent).sum::<u32>() / present.len() as u32
        };

        ArmorSnapshot {
            source,
            slots,
            points,
            durability,
            settings: settings.clone(),
        }
    }
}

/// Visual arrangement of the armor slots.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "lowercase")]
pub enum ArmorLayout {
    Vertical,
    Horizontal,
    Grid,
}

impl ArmorLayout {
    pub fn id(self) -> &'static str {
        match self {
            ArmorLayout::Vertical => "vertical",
            ArmorLayout::Horizontal => "horizontal",
            ArmorLayout::Grid => "grid",
        }
    }

    pub fn from_id(id: &str) -> Option<Self> {
        match id {
            "vertical" => Some(ArmorLayout::Vertical),
            "horizontal" => Some(ArmorLayout::Horizontal),
            "grid" => Some(ArmorLayout::Grid),
            _ => None,
        }
    }
}

/// Every tunable value of the Armor HUD module.
#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
pub struct ArmorSettings {
    pub layout: ArmorLayout,
    pub show_names: bool,
    pub show_bar: bool,
    pub show_percent: bool,
    pub show_points: bool,
    pub show_empty: bool,
    pub show_background: bool,
    pub show_border: bool,
    pub reverse: bool,
    /// Draws the sample loadout when the game reports no armor.
    pub preview: bool,
    pub spacing: u32,
    pub icon_size: u32,
    pub bar_height: u32,
    pub text_scale: u32,
    pub opacity: u32,
    pub accent: u32,
    pub low: u32,
    pub mid: u32,
    pub empty: u32,
}

impl Default for ArmorSettings {
    fn default() -> Self {
        Self {
            layout: ArmorLayout::Vertical,
            show_names: true,
            show_bar: true,
            show_percent: true,
            show_points: true,
            show_empty: true,
            show_background: true,
            show_border: true,
            reverse: false,
            preview: true,
            spacing: 6,
            icon_size: 22,
            bar_height: 4,
            text_scale: 100,
            opacity: 85,
            accent: 0xFF8B5CF6,
            low: 0xFFFF5A5A,
            mid: 0xFFFFC857,
            empty: 0xFF3A3350,
        }
    }
}

impl ArmorSettings {
    pub const MIN_SPACING: u32 = 0;
    pub const MAX_SPACING: u32 = 24;
    pub const MIN_ICON_SIZE: u32 = 14;
    pub const MAX_ICON_SIZE: u32 = 48;
    pub const MIN_BAR_HEIGHT: u32 = 2;
    pub const MAX_BAR_HEIGHT: u32 = 10;
    pub const MIN_TEXT_SCALE: u32 = 70;
    pub const MAX_TEXT_SCALE: u32 = 150;
    pub const MIN_OPACITY: u32 = 30;
    pub const MAX_OPACITY: u32 = 100;

    /// Reads settings out of the module state, clamping anything that does
    /// not match the schema and falling back to the documented defaults.
    pub fn from_module_state(state: Option<&ModuleState>) -> Self {
        let mut settings = Self::default();
        let Some(state) = state else {
            return settings;
        };
        let values = &state.settings;

        if let Some(layout) = values
            .get("layout")
            .and_then(Value::as_str)
            .and_then(ArmorLayout::from_id)
        {
            settings.layout = layout;
        }
        for (key, target) in [
            ("show_names", &mut settings.show_names),
            ("show_bar", &mut settings.show_bar),
            ("show_percent", &mut settings.show_percent),
            ("show_points", &mut settings.show_points),
            ("show_empty", &mut settings.show_empty),
            ("show_background", &mut settings.show_background),
            ("show_border", &mut settings.show_border),
            ("reverse", &mut settings.reverse),
            ("preview", &mut settings.preview),
        ] {
            if let Some(value) = values.get(key).and_then(Value::as_bool) {
                *target = value;
            }
        }
        if let Some(value) = number(values, "spacing") {
            settings.spacing = value.clamp(Self::MIN_SPACING, Self::MAX_SPACING);
        }
        if let Some(value) = number(values, "icon_size") {
            settings.icon_size = value.clamp(Self::MIN_ICON_SIZE, Self::MAX_ICON_SIZE);
        }
        if let Some(value) = number(values, "bar_height") {
            settings.bar_height = value.clamp(Self::MIN_BAR_HEIGHT, Self::MAX_BAR_HEIGHT);
        }
        if let Some(value) = number(values, "text_scale") {
            settings.text_scale = value.clamp(Self::MIN_TEXT_SCALE, Self::MAX_TEXT_SCALE);
        }
        if let Some(value) = number(values, "opacity") {
            settings.opacity = value.clamp(Self::MIN_OPACITY, Self::MAX_OPACITY);
        }
        for (key, target) in [
            ("accent", &mut settings.accent),
            ("low", &mut settings.low),
            ("mid", &mut settings.mid),
            ("empty", &mut settings.empty),
        ] {
            if let Some(value) = values.get(key).and_then(Value::as_i64) {
                *target = value as u32;
            }
        }
        settings
    }

    /// Validates one `set_module_setting` call coming from the ClickGUI.
    pub fn validate_setting(key: &str, value: &Value) -> bool {
        let integer = |minimum: i64, maximum: i64| {
            value
                .as_i64()
                .is_some_and(|number| (minimum..=maximum).contains(&number))
        };
        let color = || {
            value
                .as_i64()
                .is_some_and(|number| (i32::MIN as i64..=u32::MAX as i64).contains(&number))
        };
        match key {
            "layout" => value
                .as_str()
                .is_some_and(|layout| matches!(layout, "vertical" | "horizontal" | "grid")),
            "show_names" | "show_bar" | "show_percent" | "show_points" | "show_empty"
            | "show_background" | "show_border" | "reverse" | "preview" => value.is_boolean(),
            "spacing" => integer(Self::MIN_SPACING as i64, Self::MAX_SPACING as i64),
            "icon_size" => integer(Self::MIN_ICON_SIZE as i64, Self::MAX_ICON_SIZE as i64),
            "bar_height" => integer(Self::MIN_BAR_HEIGHT as i64, Self::MAX_BAR_HEIGHT as i64),
            "text_scale" => integer(Self::MIN_TEXT_SCALE as i64, Self::MAX_TEXT_SCALE as i64),
            "opacity" => integer(Self::MIN_OPACITY as i64, Self::MAX_OPACITY as i64),
            "accent" | "low" | "mid" | "empty" => color(),
            _ => false,
        }
    }
}

/// One rendered armor slot.
#[derive(Debug, Clone, PartialEq, Serialize)]
pub struct ArmorSlotSnapshot {
    pub slot: &'static str,
    pub label: &'static str,
    pub name: String,
    pub present: bool,
    pub durability: u32,
    pub max_durability: u32,
    pub percent: u32,
    pub protection: u32,
    /// Tier tint derived from the item name (netherite, diamond, iron, ...).
    pub tint: u32,
}

/// Full armor HUD snapshot handed to the Android renderer.
#[derive(Debug, Clone, PartialEq, Serialize)]
pub struct ArmorSnapshot {
    /// `live`, `preview` or `none`.
    pub source: &'static str,
    pub slots: Vec<ArmorSlotSnapshot>,
    pub points: u32,
    pub durability: u32,
    pub settings: ArmorSettings,
}

fn number(values: &BTreeMap<String, Value>, key: &str) -> Option<u32> {
    values
        .get(key)
        .and_then(Value::as_u64)
        .map(|value| value.min(u32::MAX as u64) as u32)
}

fn tint_for_name(name: &str) -> u32 {
    let name = name.to_ascii_lowercase();
    if name.contains("netherite") {
        0xFF8A6A9E
    } else if name.contains("diamond") {
        0xFF6EE7E0
    } else if name.contains("gold") || name.contains("golden") {
        0xFFFFD966
    } else if name.contains("iron") {
        0xFFD8DEE9
    } else if name.contains("chain") {
        0xFFB0B7C3
    } else if name.contains("leather") {
        0xFFB5764A
    } else if name.contains("turtle") {
        0xFF7BC86C
    } else {
        0xFFFFFFFF
    }
}

#[derive(Debug, Deserialize)]
struct ArmorPayload {
    #[serde(default)]
    slots: Vec<ArmorSlotPayload>,
}

#[derive(Debug, Deserialize)]
struct ArmorSlotPayload {
    #[serde(default)]
    slot: String,
    #[serde(default)]
    name: String,
    #[serde(default)]
    durability: u32,
    #[serde(default)]
    max_durability: u32,
    #[serde(default)]
    protection: u32,
    #[serde(default = "default_present")]
    present: bool,
}

fn default_present() -> bool {
    true
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;

    fn state_with(piece: ArmorPiece) -> ArmorState {
        let mut state = ArmorState::default();
        state.set_piece(piece);
        state
    }

    #[test]
    fn slot_aliases_are_accepted() {
        assert_eq!(ArmorSlot::from_id("chest"), Some(ArmorSlot::Chestplate));
        assert_eq!(ArmorSlot::from_id("LEGS"), Some(ArmorSlot::Leggings));
        assert_eq!(ArmorSlot::from_id("boot"), Some(ArmorSlot::Boots));
        assert_eq!(ArmorSlot::from_id("hat"), None);
    }

    #[test]
    fn piece_sanitizes_input() {
        let piece = ArmorPiece {
            slot: ArmorSlot::Helmet,
            name: "   ".to_string(),
            durability: 999,
            max_durability: 100,
            protection: 50,
        }
        .sanitize();
        assert_eq!(piece.name, "Helmet");
        assert_eq!(piece.durability, 100);
        assert_eq!(piece.protection, ArmorPiece::MAX_PROTECTION);
        assert_eq!(piece.percent(), 100);
    }

    #[test]
    fn percent_rounds_to_nearest_point() {
        let piece = ArmorPiece {
            slot: ArmorSlot::Boots,
            name: "Boots".to_string(),
            durability: 42,
            max_durability: 65,
            protection: 1,
        };
        assert_eq!(piece.percent(), 65);
        assert_eq!(
            ArmorPiece {
                max_durability: 0,
                ..piece
            }
            .percent(),
            0
        );
    }

    #[test]
    fn json_payload_populates_slots() {
        let json = json!({
            "slots": [
                {"slot": "helmet", "name": "Netherite Helmet", "durability": 400,
                 "max_durability": 481, "protection": 3},
                {"slot": "boots", "name": "Iron Boots", "durability": 10,
                 "max_durability": 195, "protection": 1},
                {"slot": "unknown", "present": true}
            ]
        })
        .to_string();
        let state = ArmorState::from_json(&json).unwrap();
        assert_eq!(state.piece(ArmorSlot::Helmet).unwrap().percent(), 83);
        assert_eq!(state.piece(ArmorSlot::Boots).unwrap().name, "Iron Boots");
        assert!(state.piece(ArmorSlot::Chestplate).is_none());
        assert!(!state.is_empty());
        assert!(ArmorState::from_json("not json").is_err());
    }

    #[test]
    fn json_payload_respects_absent_slots() {
        let json = json!({"slots": [{"slot": "helmet", "present": false}]}).to_string();
        assert!(ArmorState::from_json(&json).unwrap().is_empty());
    }

    #[test]
    fn preview_snapshot_reports_demo_data() {
        let settings = ArmorSettings::default();
        let snapshot = ArmorState::default().snapshot(&settings);
        assert_eq!(snapshot.source, "preview");
        assert_eq!(snapshot.slots.len(), 4);
        assert_eq!(snapshot.points, 17);
        assert!(snapshot.durability > 60 && snapshot.durability < 90);
        assert_eq!(snapshot.slots[0].tint, 0xFF8A6A9E);
    }

    #[test]
    fn live_data_wins_over_preview() {
        let state = state_with(ArmorPiece {
            slot: ArmorSlot::Boots,
            name: "Iron Boots".to_string(),
            durability: 100,
            max_durability: 200,
            protection: 2,
        });
        let snapshot = state.snapshot(&ArmorSettings::default());
        assert_eq!(snapshot.source, "live");
        assert_eq!(snapshot.points, 2);
        assert_eq!(snapshot.durability, 50);
        let boots = snapshot
            .slots
            .iter()
            .find(|slot| slot.slot == "boots")
            .unwrap();
        assert!(boots.present);
    }

    #[test]
    fn preview_off_and_no_live_data_reports_none() {
        let settings = ArmorSettings {
            preview: false,
            show_empty: false,
            ..ArmorSettings::default()
        };
        let snapshot = ArmorState::default().snapshot(&settings);
        assert_eq!(snapshot.source, "none");
        assert!(snapshot.slots.is_empty());
        assert_eq!(snapshot.points, 0);
    }

    #[test]
    fn empty_slots_can_be_hidden_and_reversed() {
        let mut state = state_with(ArmorPiece {
            slot: ArmorSlot::Helmet,
            name: "Diamond Helmet".to_string(),
            durability: 300,
            max_durability: 363,
            protection: 3,
        });
        state.set_piece(ArmorPiece {
            slot: ArmorSlot::Boots,
            name: "Netherite Boots".to_string(),
            durability: 400,
            max_durability: 481,
            protection: 3,
        });
        let settings = ArmorSettings {
            show_empty: false,
            reverse: true,
            ..ArmorSettings::default()
        };
        let snapshot = state.snapshot(&settings);
        assert_eq!(snapshot.slots.len(), 2);
        assert_eq!(snapshot.slots[0].slot, "boots");
        assert_eq!(snapshot.slots[1].slot, "helmet");
        assert_eq!(snapshot.points, 6);
    }

    #[test]
    fn settings_are_read_from_module_state() {
        let mut state = ModuleState::new(true);
        state.settings.insert("layout".into(), json!("grid"));
        state.settings.insert("spacing".into(), json!(999));
        state.settings.insert("preview".into(), json!(false));
        state
            .settings
            .insert("accent".into(), json!(0xFF00FF00u32 as i64));
        state.settings.insert("text_scale".into(), json!(120));
        let settings = ArmorSettings::from_module_state(Some(&state));
        assert_eq!(settings.layout, ArmorLayout::Grid);
        assert_eq!(settings.spacing, ArmorSettings::MAX_SPACING);
        assert!(!settings.preview);
        assert_eq!(settings.accent, 0xFF00FF00);
        assert_eq!(settings.text_scale, 120);
    }

    #[test]
    fn missing_state_uses_defaults() {
        assert_eq!(
            ArmorSettings::from_module_state(None),
            ArmorSettings::default()
        );
    }

    #[test]
    fn setting_validation_rejects_out_of_range_values() {
        assert!(ArmorSettings::validate_setting("layout", &json!("grid")));
        assert!(!ArmorSettings::validate_setting("layout", &json!("spiral")));
        assert!(ArmorSettings::validate_setting("icon_size", &json!(32)));
        assert!(!ArmorSettings::validate_setting("icon_size", &json!(200)));
        assert!(ArmorSettings::validate_setting("bar_height", &json!(4)));
        assert!(!ArmorSettings::validate_setting("bar_height", &json!(40)));
        assert!(ArmorSettings::validate_setting("preview", &json!(true)));
        assert!(!ArmorSettings::validate_setting("preview", &json!("yes")));
        assert!(ArmorSettings::validate_setting(
            "accent",
            &json!(0xFF8B5CF6u32 as i64)
        ));
        assert!(!ArmorSettings::validate_setting("accent", &json!("purple")));
        assert!(!ArmorSettings::validate_setting("unknown", &json!(1)));
    }
}
