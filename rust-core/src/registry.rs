//! Static module catalog.
//!
//! Modules with a `native_mod` delegate to an existing overlay/native feature
//! inside the launcher (the same implementation used for Play Store installs).
//! HUD modules are rendered by the RUST CLIENT HUD layer and feed real values
//! from the game process.

use crate::model::{Category, HudElement, ModuleDef};

const NATIVE_QUICK_DROP: &str = "quick_drop";
const NATIVE_CAMERA: &str = "camera_perspective";
const NATIVE_AUTO_SPRINT: &str = "auto_sprint";
const NATIVE_ZOOM: &str = "zoom";
const NATIVE_SNAPLOOK: &str = "snaplook";
const NATIVE_FPS_UNLOCKER: &str = "fps_unlocker";

fn module(
    id: &str,
    name: &str,
    description: &str,
    category: Category,
    default_enabled: bool,
    hud_element: Option<HudElement>,
    native_mod: Option<&str>,
) -> ModuleDef {
    ModuleDef {
        id: id.to_string(),
        name: name.to_string(),
        description: description.to_string(),
        category,
        default_enabled,
        hud_element,
        native_mod: native_mod.map(str::to_string),
    }
}

/// Returns the complete catalog in a stable order.
pub fn module_catalog() -> Vec<ModuleDef> {
    vec![
        module(
            "fps",
            "FPS Counter",
            "Shows the real frame rate reported by the game process.",
            Category::Hud,
            true,
            Some(HudElement::Fps),
            None,
        ),
        module(
            "cps",
            "CPS Counter",
            "Counts real touch clicks per second while in game.",
            Category::Hud,
            false,
            Some(HudElement::Cps),
            None,
        ),
        module(
            "crosshair",
            "Crosshair",
            "Shows a configurable reticle at the center of the game screen.",
            Category::Hud,
            false,
            None,
            None,
        ),
        module(
            "keystrokes",
            "Keystrokes",
            "Displays physical WASD, space, and mouse button input states.",
            Category::Hud,
            false,
            None,
            None,
        ),
        module(
            "ping",
            "Ping",
            "Shows server latency when a sample source is available.",
            Category::Hud,
            false,
            Some(HudElement::Ping),
            None,
        ),
        module(
            "coords",
            "Coordinates",
            "Shows player position when the game exposes it.",
            Category::Hud,
            false,
            Some(HudElement::Coords),
            None,
        ),
        module(
            "auto_sprint",
            "Auto Sprint",
            "Sprints automatically while moving forward.",
            Category::Movement,
            false,
            None,
            Some(NATIVE_AUTO_SPRINT),
        ),
        module(
            "zoom",
            "Zoom",
            "Hold-to-zoom camera with configurable level.",
            Category::Movement,
            false,
            None,
            Some(NATIVE_ZOOM),
        ),
        module(
            "snaplook",
            "Snap Look",
            "Hold a key to look behind without turning.",
            Category::Movement,
            false,
            None,
            Some(NATIVE_SNAPLOOK),
        ),
        module(
            "camera_perspective",
            "Camera Perspective",
            "Cycles first/third person camera quickly.",
            Category::Visuals,
            false,
            None,
            Some(NATIVE_CAMERA),
        ),
        module(
            "quick_drop",
            "Quick Drop",
            "Drops the held item with one tap.",
            Category::Visuals,
            false,
            None,
            Some(NATIVE_QUICK_DROP),
        ),
        module(
            "fps_unlocker",
            "FPS Unlocker",
            "Raises the frame rate cap through the native layer.",
            Category::Performance,
            false,
            None,
            Some(NATIVE_FPS_UNLOCKER),
        ),
        module(
            "config_autosave",
            "Config Autosave",
            "Persists every module and HUD change immediately.",
            Category::Client,
            true,
            None,
            None,
        ),
    ]
}

pub fn find_module(id: &str) -> Option<ModuleDef> {
    module_catalog().into_iter().find(|module| module.id == id)
}

/// JSON catalog consumed by Kotlin (`nativeGetModuleCatalog`).
pub fn catalog_json() -> String {
    serde_json::to_string(&module_catalog()).expect("module catalog is always serializable")
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::collections::HashSet;

    #[test]
    fn catalog_ids_are_unique() {
        let ids: HashSet<_> = module_catalog().iter().map(|m| m.id.clone()).collect();
        assert_eq!(ids.len(), module_catalog().len());
    }

    #[test]
    fn catalog_covers_every_category() {
        let catalog = module_catalog();
        for category in [
            Category::Hud,
            Category::Movement,
            Category::Visuals,
            Category::Performance,
            Category::Client,
        ] {
            assert!(
                catalog.iter().any(|m| m.category == category),
                "missing {:?}",
                category
            );
        }
    }

    #[test]
    fn hud_modules_have_a_runtime_or_overlay_implementation() {
        for module in module_catalog()
            .iter()
            .filter(|m| m.category == Category::Hud)
        {
            assert!(
                module.hud_element.is_some()
                    || matches!(module.id.as_str(), "crosshair" | "keystrokes"),
                "{} has no HUD or overlay implementation",
                module.id
            );
        }
    }

    #[test]
    fn catalog_serializes_to_json() {
        let json = catalog_json();
        let parsed: Vec<ModuleDef> = serde_json::from_str(&json).unwrap();
        assert_eq!(parsed.len(), module_catalog().len());
    }
}
