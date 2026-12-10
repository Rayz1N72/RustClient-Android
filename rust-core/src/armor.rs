//! Armor HUD runtime: real equipped-armor readings from the game process.
//!
//! Minecraft runs inside the launcher process, so the core can resolve the
//! exported Bedrock symbols of the already-loaded `libminecraftpe.so` and
//! observe the local player through the preloader hook API. Every required
//! symbol must resolve before anything is hooked; when a game build does not
//! expose them the HUD reports `unsupported` instead of inventing values.

use serde::Serialize;
use std::sync::Mutex;

/// Milliseconds between two game-thread armor reads.
#[cfg_attr(not(target_os = "android"), allow(dead_code))]
const READ_INTERVAL_MS: u64 = 100;
/// A `live` snapshot older than this is reported as `waiting` again.
const STALE_AFTER_MS: u64 = 3_000;

/// One equipped armor piece. `item_id == 0` means the slot is empty.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize)]
pub struct ArmorSlotValue {
    pub slot: u8,
    pub item_id: i32,
    pub damage: i32,
    pub max_damage: i32,
}

impl ArmorSlotValue {
    pub fn empty(slot: u8) -> Self {
        Self {
            slot,
            item_id: 0,
            damage: 0,
            max_damage: 0,
        }
    }

    pub fn is_empty(&self) -> bool {
        self.item_id <= 0
    }

    pub fn remaining(&self) -> i32 {
        (self.max_damage - self.damage).max(0)
    }
}

/// Data-source state reported to the Android HUD renderer.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum ArmorStatus {
    /// The game library is not loaded in this process (yet).
    Unavailable,
    /// The running Minecraft build does not expose the required symbols.
    Unsupported,
    /// Hooks are installed but no local player has been observed recently.
    Waiting,
    /// Real armor values are being read from the local player.
    Live,
}

impl ArmorStatus {
    pub fn id(self) -> &'static str {
        match self {
            ArmorStatus::Unavailable => "unavailable",
            ArmorStatus::Unsupported => "unsupported",
            ArmorStatus::Waiting => "waiting",
            ArmorStatus::Live => "live",
        }
    }
}

/// Snapshot handed to the Android armor HUD renderer.
#[derive(Debug, Clone, Serialize)]
pub struct ArmorSnapshot {
    pub status: &'static str,
    pub sequence: u64,
    pub slots: [ArmorSlotValue; 4],
}

#[derive(Debug)]
struct ArmorState {
    status: ArmorStatus,
    sequence: u64,
    slots: [ArmorSlotValue; 4],
    last_read_ms: u64,
}

const EMPTY_SLOTS: [ArmorSlotValue; 4] = [
    ArmorSlotValue {
        slot: 0,
        item_id: 0,
        damage: 0,
        max_damage: 0,
    },
    ArmorSlotValue {
        slot: 1,
        item_id: 0,
        damage: 0,
        max_damage: 0,
    },
    ArmorSlotValue {
        slot: 2,
        item_id: 0,
        damage: 0,
        max_damage: 0,
    },
    ArmorSlotValue {
        slot: 3,
        item_id: 0,
        damage: 0,
        max_damage: 0,
    },
];

static STATE: Mutex<ArmorState> = Mutex::new(ArmorState {
    status: ArmorStatus::Unavailable,
    sequence: 0,
    slots: EMPTY_SLOTS,
    last_read_ms: 0,
});

fn state() -> std::sync::MutexGuard<'static, ArmorState> {
    STATE
        .lock()
        .unwrap_or_else(|poisoned| poisoned.into_inner())
}

fn now_ms() -> u64 {
    static START: std::sync::OnceLock<std::time::Instant> = std::sync::OnceLock::new();
    START
        .get_or_init(std::time::Instant::now)
        .elapsed()
        .as_millis() as u64
}

fn snapshot_from(state: &ArmorState, now_ms: u64) -> ArmorSnapshot {
    let mut status = state.status;
    if status == ArmorStatus::Live && now_ms.saturating_sub(state.last_read_ms) > STALE_AFTER_MS {
        status = ArmorStatus::Waiting;
    }
    ArmorSnapshot {
        status: status.id(),
        sequence: state.sequence,
        slots: state.slots,
    }
}

/// Installs the real armor reader when the running game exposes it.
pub fn install() -> &'static str {
    #[cfg(target_os = "android")]
    {
        native::install()
    }
    #[cfg(not(target_os = "android"))]
    {
        "unavailable"
    }
}

pub fn snapshot() -> ArmorSnapshot {
    snapshot_from(&state(), now_ms())
}

pub fn snapshot_json() -> String {
    serde_json::to_string(&snapshot())
        .unwrap_or_else(|_| "{\"status\":\"unavailable\",\"sequence\":0,\"slots\":[]}".to_string())
}

/// Records one game-thread read; called only by the native hook.
#[cfg_attr(not(target_os = "android"), allow(dead_code))]
fn publish(slots: [ArmorSlotValue; 4]) {
    let mut state = state();
    state.slots = slots;
    state.sequence = state.sequence.saturating_add(1);
    state.last_read_ms = now_ms();
    state.status = ArmorStatus::Live;
}

#[cfg_attr(not(target_os = "android"), allow(dead_code))]
fn set_status(status: ArmorStatus) {
    state().status = status;
}

/// Validates one `armor_hud` module setting coming from the ClickGUI.
pub fn valid_setting(key: &str, value: &serde_json::Value) -> bool {
    let int_in =
        |range: std::ops::RangeInclusive<i64>| value.as_i64().is_some_and(|v| range.contains(&v));
    match key {
        "layout" => value
            .as_str()
            .is_some_and(|v| matches!(v, "vertical" | "horizontal")),
        "order" => value
            .as_str()
            .is_some_and(|v| matches!(v, "helmet_first" | "boots_first")),
        "scale" => int_in(60..=200),
        "icon_size" => int_in(16..=48),
        "show_icons" | "show_names" | "hide_empty" => value.is_boolean(),
        "show_armor_points" | "warning_blink" | "text_shadow" => value.is_boolean(),
        "name_mode" => value
            .as_str()
            .is_some_and(|v| matches!(v, "full" | "short")),
        "durability_mode" => value
            .as_str()
            .is_some_and(|v| matches!(v, "bar" | "number" | "percent" | "both" | "none")),
        "bar_thickness" => int_in(2..=8),
        "warning_threshold" => int_in(5..=50),
        "color" | "warning_color" => value
            .as_i64()
            .is_some_and(|v| (i32::MIN as i64..=u32::MAX as i64).contains(&v)),
        "background" => value
            .as_str()
            .is_some_and(|v| matches!(v, "glass" | "outline" | "minimal")),
        "opacity" => int_in(20..=100),
        "x" | "y" => int_in(-1..=10_000),
        _ => false,
    }
}

#[cfg(target_os = "android")]
mod native {
    use super::{publish, set_status, ArmorSlotValue, ArmorStatus, READ_INTERVAL_MS};
    use std::ffi::{c_char, c_int, c_void};
    use std::sync::atomic::{AtomicBool, AtomicPtr, AtomicU64, AtomicUsize, Ordering};
    use std::sync::Mutex;

    #[link(name = "dl")]
    extern "C" {
        fn dlopen(filename: *const c_char, flag: c_int) -> *mut c_void;
        fn dlsym(handle: *mut c_void, symbol: *const c_char) -> *mut c_void;
    }

    const RTLD_NOW: c_int = 2;
    const RTLD_NOLOAD: c_int = 4;
    const HOOK_PRIORITY_NORMAL: c_int = 200;
    const MAX_VTABLE_SLOTS: usize = 400;
    const MAX_FAULTS: usize = 16;

    type TickFn = unsafe extern "C" fn(*mut c_void);
    type TickWorldFn = unsafe extern "C" fn(*mut c_void, *const c_void);
    type GetArmorFn = unsafe extern "C" fn(*mut c_void, c_int) -> *mut c_void;
    type IsNullFn = unsafe extern "C" fn(*const c_void) -> bool;
    type ShortFn = unsafe extern "C" fn(*const c_void) -> i16;
    type IntFn = unsafe extern "C" fn(*const c_void) -> c_int;
    type HookFn = unsafe extern "C" fn(*mut c_void, *mut c_void, *mut *mut c_void, c_int) -> c_int;

    static INSTALL_LOCK: Mutex<()> = Mutex::new(());
    static INSTALLED: AtomicBool = AtomicBool::new(false);
    static READ_ENABLED: AtomicBool = AtomicBool::new(false);
    static FAULTS: AtomicUsize = AtomicUsize::new(0);
    static LAST_READ_MS: AtomicU64 = AtomicU64::new(0);
    static ORIG_TICK: AtomicPtr<c_void> = AtomicPtr::new(std::ptr::null_mut());
    static ORIG_TICK_WORLD: AtomicPtr<c_void> = AtomicPtr::new(std::ptr::null_mut());
    static GET_ARMOR: AtomicPtr<c_void> = AtomicPtr::new(std::ptr::null_mut());
    static GET_ARMOR_SLOT: AtomicUsize = AtomicUsize::new(usize::MAX);
    static IS_NULL: AtomicPtr<c_void> = AtomicPtr::new(std::ptr::null_mut());
    static GET_ID: AtomicPtr<c_void> = AtomicPtr::new(std::ptr::null_mut());
    static GET_DAMAGE: AtomicPtr<c_void> = AtomicPtr::new(std::ptr::null_mut());
    static GET_MAX_DAMAGE: AtomicPtr<c_void> = AtomicPtr::new(std::ptr::null_mut());

    /// Rejects null, misaligned and tagged garbage before any dereference.
    fn plausible_pointer(address: *mut c_void) -> bool {
        let value = (address as usize) & 0x00FF_FFFF_FFFF_FFFF;
        value >= 0x10000 && value % 8 == 0
    }

    unsafe fn sym(handle: *mut c_void, name: &[u8]) -> *mut c_void {
        dlsym(handle, name.as_ptr() as *const c_char)
    }

    /// Itanium ABI: the vtable symbol points at [offset-to-top, typeinfo, fn0, ...].
    /// The slot found in the base-class vtable has the same index in every
    /// derived primary vtable, so virtual dispatch stays correct for players.
    unsafe fn find_vtable_slot(vtable_symbol: *mut c_void, implementation: *mut c_void) -> usize {
        let table = vtable_symbol as *const *mut c_void;
        for slot in 0..MAX_VTABLE_SLOTS {
            if *table.add(slot + 2) == implementation {
                return slot;
            }
        }
        usize::MAX
    }

    unsafe fn armor_stack(player: *mut c_void, slot: usize) -> *mut c_void {
        let index = GET_ARMOR_SLOT.load(Ordering::Acquire);
        if index != usize::MAX {
            let vtable = *(player as *const *const *mut c_void);
            if !plausible_pointer(vtable as *mut c_void) {
                return std::ptr::null_mut();
            }
            let function = *vtable.add(index);
            if !plausible_pointer(function) {
                return std::ptr::null_mut();
            }
            let get: GetArmorFn = std::mem::transmute(function);
            get(player, slot as c_int)
        } else {
            let function = GET_ARMOR.load(Ordering::Acquire);
            if function.is_null() {
                return std::ptr::null_mut();
            }
            let get: GetArmorFn = std::mem::transmute(function);
            get(player, slot as c_int)
        }
    }

    unsafe fn read_slot(player: *mut c_void, slot: u8) -> Option<ArmorSlotValue> {
        let stack = armor_stack(player, slot as usize);
        if !plausible_pointer(stack) {
            return None;
        }
        let is_null: IsNullFn = std::mem::transmute(IS_NULL.load(Ordering::Acquire));
        if is_null(stack) {
            return Some(ArmorSlotValue::empty(slot));
        }
        let get_id: ShortFn = std::mem::transmute(GET_ID.load(Ordering::Acquire));
        let item_id = (get_id(stack) as u16) as i32;
        if item_id == 0 {
            return Some(ArmorSlotValue::empty(slot));
        }
        if item_id > 4096 {
            return None;
        }
        let mut damage = 0;
        let mut max_damage = 0;
        let get_damage = GET_DAMAGE.load(Ordering::Acquire);
        if !get_damage.is_null() {
            let function: ShortFn = std::mem::transmute(get_damage);
            damage = (function(stack) as u16) as i32;
        }
        let get_max = GET_MAX_DAMAGE.load(Ordering::Acquire);
        if !get_max.is_null() {
            let function: IntFn = std::mem::transmute(get_max);
            max_damage = (function(stack) & 0xFFFF).max(0);
        }
        if damage > max_damage {
            damage = max_damage;
        }
        Some(ArmorSlotValue {
            slot,
            item_id,
            damage,
            max_damage,
        })
    }

    unsafe fn capture(player: *mut c_void) {
        if !READ_ENABLED.load(Ordering::Acquire) || !plausible_pointer(player) {
            return;
        }
        let now = super::now_ms();
        if now.saturating_sub(LAST_READ_MS.load(Ordering::Relaxed)) < READ_INTERVAL_MS {
            return;
        }
        LAST_READ_MS.store(now, Ordering::Relaxed);
        let mut slots = super::EMPTY_SLOTS;
        for slot in 0..4usize {
            match read_slot(player, slot as u8) {
                Some(value) => slots[slot] = value,
                None => {
                    let faults = FAULTS.fetch_add(1, Ordering::Relaxed) + 1;
                    if faults >= MAX_FAULTS {
                        READ_ENABLED.store(false, Ordering::Release);
                        set_status(ArmorStatus::Unsupported);
                    }
                    return;
                }
            }
        }
        FAULTS.store(0, Ordering::Relaxed);
        publish(slots);
    }

    unsafe extern "C" fn hook_tick(this: *mut c_void) {
        capture(this);
        let original = ORIG_TICK.load(Ordering::Acquire);
        if !original.is_null() {
            let function: TickFn = std::mem::transmute(original);
            function(this);
        }
    }

    unsafe extern "C" fn hook_tick_world(this: *mut c_void, tick: *const c_void) {
        capture(this);
        let original = ORIG_TICK_WORLD.load(Ordering::Acquire);
        if !original.is_null() {
            let function: TickWorldFn = std::mem::transmute(original);
            function(this, tick);
        }
    }

    /// Resolves the exported Bedrock readers and installs one local-player
    /// tick detour through the preloader hook chain. All-or-nothing: a missing
    /// symbol leaves the game completely untouched.
    pub fn install() -> &'static str {
        let _guard = INSTALL_LOCK
            .lock()
            .unwrap_or_else(|poisoned| poisoned.into_inner());
        if INSTALLED.load(Ordering::Acquire) {
            return super::snapshot().status;
        }
        unsafe {
            let game = dlopen(
                b"libminecraftpe.so\0".as_ptr() as *const c_char,
                RTLD_NOLOAD | RTLD_NOW,
            );
            if game.is_null() {
                return "unavailable";
            }
            let preloader = dlopen(
                b"libpreloader.so\0".as_ptr() as *const c_char,
                RTLD_NOLOAD | RTLD_NOW,
            );
            if preloader.is_null() {
                return "unavailable";
            }
            let hook_symbol = sym(
                preloader,
                b"_ZN2pl6memory4hookEPvS1_PS1_NS0_12HookPriorityE\0",
            );
            if hook_symbol.is_null() {
                set_status(ArmorStatus::Unsupported);
                return "unsupported";
            }
            let hook: HookFn = std::mem::transmute(hook_symbol);

            let is_null = sym(game, b"_ZNK13ItemStackBase6isNullEv\0");
            let get_id = sym(game, b"_ZNK13ItemStackBase5getIdEv\0");
            let get_armor = sym(game, b"_ZNK5Actor8getArmorE9ArmorSlot\0");
            if is_null.is_null() || get_id.is_null() || get_armor.is_null() {
                set_status(ArmorStatus::Unsupported);
                return "unsupported";
            }
            let vtable = sym(game, b"_ZTV5Actor\0");
            let slot = if vtable.is_null() {
                usize::MAX
            } else {
                find_vtable_slot(vtable, get_armor)
            };

            let candidates: [(&[u8], bool); 3] = [
                (b"_ZN11LocalPlayer10normalTickEv\0", false),
                (b"_ZN11LocalPlayer6aiStepEv\0", false),
                (b"_ZN11LocalPlayer9tickWorldERK4Tick\0", true),
            ];
            for (name, world) in candidates {
                let target = sym(game, name);
                if target.is_null() {
                    continue;
                }
                let detour: *mut c_void = if world {
                    hook_tick_world as TickWorldFn as *mut c_void
                } else {
                    hook_tick as TickFn as *mut c_void
                };
                let mut original: *mut c_void = std::ptr::null_mut();
                if hook(target, detour, &mut original, HOOK_PRIORITY_NORMAL) != 0
                    || original.is_null()
                {
                    continue;
                }
                // Publish the resolved readers before enabling the detour.
                IS_NULL.store(is_null, Ordering::Release);
                GET_ID.store(get_id, Ordering::Release);
                GET_DAMAGE.store(
                    sym(game, b"_ZNK13ItemStackBase14getDamageValueEv\0"),
                    Ordering::Release,
                );
                GET_MAX_DAMAGE.store(
                    sym(game, b"_ZNK13ItemStackBase12getMaxDamageEv\0"),
                    Ordering::Release,
                );
                GET_ARMOR.store(get_armor, Ordering::Release);
                GET_ARMOR_SLOT.store(slot, Ordering::Release);
                if world {
                    ORIG_TICK_WORLD.store(original, Ordering::Release);
                } else {
                    ORIG_TICK.store(original, Ordering::Release);
                }
                INSTALLED.store(true, Ordering::Release);
                READ_ENABLED.store(true, Ordering::Release);
                set_status(ArmorStatus::Waiting);
                return "waiting";
            }
            set_status(ArmorStatus::Unsupported);
            "unsupported"
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn snapshot_serializes_all_four_slots() {
        let state = ArmorState {
            status: ArmorStatus::Live,
            sequence: 7,
            slots: EMPTY_SLOTS,
            last_read_ms: 1_000,
        };
        let snapshot = snapshot_from(&state, 1_500);
        let json = serde_json::to_string(&snapshot).unwrap();
        assert!(json.contains("\"status\":\"live\""));
        assert!(json.contains("\"sequence\":7"));
        assert_eq!(snapshot.slots.len(), 4);
        assert_eq!(snapshot.slots[3].slot, 3);
    }

    #[test]
    fn stale_live_state_reports_waiting() {
        let state = ArmorState {
            status: ArmorStatus::Live,
            sequence: 1,
            slots: EMPTY_SLOTS,
            last_read_ms: 1_000,
        };
        assert_eq!(
            snapshot_from(&state, 1_000 + STALE_AFTER_MS + 1).status,
            "waiting"
        );
        assert_eq!(snapshot_from(&state, 2_000).status, "live");
    }

    #[test]
    fn remaining_durability_is_never_negative() {
        let value = ArmorSlotValue {
            slot: 0,
            item_id: 310,
            damage: 500,
            max_damage: 400,
        };
        assert_eq!(value.remaining(), 0);
        assert!(ArmorSlotValue::empty(0).is_empty());
    }

    #[test]
    fn every_armor_setting_key_accepts_its_default() {
        let defaults: &[(&str, serde_json::Value)] = &[
            ("layout", serde_json::json!("vertical")),
            ("order", serde_json::json!("helmet_first")),
            ("scale", serde_json::json!(100)),
            ("icon_size", serde_json::json!(26)),
            ("show_icons", serde_json::json!(true)),
            ("show_names", serde_json::json!(true)),
            ("name_mode", serde_json::json!("full")),
            ("durability_mode", serde_json::json!("both")),
            ("bar_thickness", serde_json::json!(4)),
            ("warning_threshold", serde_json::json!(20)),
            ("warning_blink", serde_json::json!(true)),
            ("warning_color", serde_json::json!(0xFFFF6B6Bu32 as i64)),
            ("color", serde_json::json!(0xFFF5F3FFu32 as i64)),
            ("background", serde_json::json!("glass")),
            ("hide_empty", serde_json::json!(false)),
            ("show_armor_points", serde_json::json!(true)),
            ("opacity", serde_json::json!(85)),
            ("text_shadow", serde_json::json!(true)),
            ("x", serde_json::json!(-1)),
            ("y", serde_json::json!(-1)),
        ];
        for (key, value) in defaults {
            assert!(valid_setting(key, value), "{key} rejected its default");
        }
        assert!(!valid_setting("layout", &serde_json::json!("diagonal")));
        assert!(!valid_setting("scale", &serde_json::json!(500)));
        assert!(!valid_setting("unknown", &serde_json::json!(1)));
    }
}
