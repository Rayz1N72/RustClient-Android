//! JNI surface for `org.levimc.launcher.rust.RustCore`.
//!
//! Every function is a thin, panic-safe adapter: business logic lives in the
//! modules above and is covered by host-side `cargo test`.

#![cfg(target_os = "android")]

use crate::model::Category;
use crate::{initialize, with_core};
use jni::objects::{JClass, JString};
use jni::sys::{jboolean, jdouble, jint, jstring, JNI_FALSE, JNI_TRUE};
use jni::JNIEnv;

fn read(env: &mut JNIEnv, value: &JString) -> String {
    env.get_string(value).map(|s| s.into()).unwrap_or_default()
}

fn output(env: &mut JNIEnv, value: &str) -> jstring {
    env.new_string(value)
        .map(|s| s.into_raw())
        .unwrap_or(std::ptr::null_mut())
}

fn bool_value(value: bool) -> jboolean {
    if value {
        JNI_TRUE
    } else {
        JNI_FALSE
    }
}

#[no_mangle]
pub extern "system" fn Java_org_levimc_launcher_rust_RustCore_nativeInit(
    mut env: JNIEnv,
    _class: JClass,
    config_path: JString,
) -> jboolean {
    let path = read(&mut env, &config_path);
    bool_value(!path.is_empty() && initialize(&path))
}

#[no_mangle]
pub extern "system" fn Java_org_levimc_launcher_rust_RustCore_nativeModuleCatalog(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    output(&mut env, &crate::registry::catalog_json())
}

#[no_mangle]
pub extern "system" fn Java_org_levimc_launcher_rust_RustCore_nativeGetConfig(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    let json = with_core(|core| core.config_json()).unwrap_or_else(|| "{}".to_string());
    output(&mut env, &json)
}

#[no_mangle]
pub extern "system" fn Java_org_levimc_launcher_rust_RustCore_nativeSetModuleEnabled(
    mut env: JNIEnv,
    _class: JClass,
    id: JString,
    enabled: jboolean,
) -> jboolean {
    let id = read(&mut env, &id);
    let enabled = enabled != JNI_FALSE;
    bool_value(with_core(|core| core.set_module_enabled(&id, enabled)).unwrap_or(false))
}

#[no_mangle]
pub extern "system" fn Java_org_levimc_launcher_rust_RustCore_nativeSetModuleSetting(
    mut env: JNIEnv,
    _class: JClass,
    id: JString,
    key: JString,
    value: JString,
) -> jboolean {
    let id = read(&mut env, &id);
    let key = read(&mut env, &key);
    let value = read(&mut env, &value);
    bool_value(with_core(|core| core.set_module_setting(&id, &key, &value)).unwrap_or(false))
}

#[no_mangle]
pub extern "system" fn Java_org_levimc_launcher_rust_RustCore_nativeIsModuleEnabled(
    mut env: JNIEnv,
    _class: JClass,
    id: JString,
) -> jboolean {
    let id = read(&mut env, &id);
    bool_value(with_core(|core| core.is_module_enabled(&id)).unwrap_or(false))
}

#[no_mangle]
pub extern "system" fn Java_org_levimc_launcher_rust_RustCore_nativeSetHudElement(
    mut env: JNIEnv,
    _class: JClass,
    id: JString,
    x: jint,
    y: jint,
    scale: jint,
    style: JString,
) -> jboolean {
    let id = read(&mut env, &id);
    let style = read(&mut env, &style);
    bool_value(
        with_core(|core| core.set_hud_element(&id, x, y, scale as f32 / 100.0, &style))
            .unwrap_or(false),
    )
}

#[no_mangle]
pub extern "system" fn Java_org_levimc_launcher_rust_RustCore_nativeSetHudOpacity(
    _env: JNIEnv,
    _class: JClass,
    opacity: jint,
) {
    with_core(|core| core.set_hud_opacity(opacity.clamp(0, 100) as u8));
}

#[no_mangle]
pub extern "system" fn Java_org_levimc_launcher_rust_RustCore_nativeSetIngameButton(
    _env: JNIEnv,
    _class: JClass,
    visible: jboolean,
    x: jint,
    y: jint,
    size: jint,
) {
    with_core(|core| core.set_ingame_button(visible != JNI_FALSE, x, y, size));
}

#[no_mangle]
pub extern "system" fn Java_org_levimc_launcher_rust_RustCore_nativeSetAccentColor(
    _env: JNIEnv,
    _class: JClass,
    color: jint,
) {
    with_core(|core| core.set_accent_color(color as u32));
}

#[no_mangle]
pub extern "system" fn Java_org_levimc_launcher_rust_RustCore_nativeFrameTick(
    _env: JNIEnv,
    _class: JClass,
    now_nanos: jni::sys::jlong,
) -> jint {
    with_core(|core| core.tick_frame(now_nanos as u64)).unwrap_or(0) as jint
}

#[no_mangle]
pub extern "system" fn Java_org_levimc_launcher_rust_RustCore_nativeSetFps(
    _env: JNIEnv,
    _class: JClass,
    fps: jint,
) {
    with_core(|core| core.set_fps(fps.max(0) as u32));
}

#[no_mangle]
pub extern "system" fn Java_org_levimc_launcher_rust_RustCore_nativeRegisterClick(
    _env: JNIEnv,
    _class: JClass,
    now_millis: jni::sys::jlong,
) -> jint {
    with_core(|core| core.register_click(now_millis as u64)).unwrap_or(0) as jint
}

#[no_mangle]
pub extern "system" fn Java_org_levimc_launcher_rust_RustCore_nativeSampleCps(
    _env: JNIEnv,
    _class: JClass,
    now_millis: jni::sys::jlong,
) -> jint {
    with_core(|core| core.sample_cps(now_millis as u64)).unwrap_or(0) as jint
}

#[no_mangle]
pub extern "system" fn Java_org_levimc_launcher_rust_RustCore_nativePushPing(
    _env: JNIEnv,
    _class: JClass,
    millis: jint,
) {
    with_core(|core| core.push_ping(millis.max(0) as u32));
}

#[no_mangle]
pub extern "system" fn Java_org_levimc_launcher_rust_RustCore_nativeSetCoordinates(
    _env: JNIEnv,
    _class: JClass,
    x: jdouble,
    y: jdouble,
    z: jdouble,
) {
    with_core(|core| core.set_coordinates(x, y, z));
}

#[no_mangle]
pub extern "system" fn Java_org_levimc_launcher_rust_RustCore_nativeClearCoordinates(
    _env: JNIEnv,
    _class: JClass,
) {
    with_core(|core| core.clear_coordinates());
}

#[no_mangle]
pub extern "system" fn Java_org_levimc_launcher_rust_RustCore_nativeHudSnapshot(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    let json = with_core(|core| core.hud_json()).unwrap_or_else(|| "[]".to_string());
    output(&mut env, &json)
}

#[no_mangle]
pub extern "system" fn Java_org_levimc_launcher_rust_RustCore_nativeSetGui(
    mut env: JNIEnv,
    _class: JClass,
    open: jboolean,
    category: JString,
    query: JString,
) -> jstring {
    let category = read(&mut env, &category);
    let query = read(&mut env, &query);
    let parsed = match category.as_str() {
        "hud" => Some(Category::Hud),
        "movement" => Some(Category::Movement),
        "visuals" => Some(Category::Visuals),
        "performance" => Some(Category::Performance),
        "client" => Some(Category::Client),
        _ => None,
    };
    let json = with_core(|core| core.set_gui(open != JNI_FALSE, parsed, &query))
        .unwrap_or_else(|| "[]".to_string());
    output(&mut env, &json)
}

#[no_mangle]
pub extern "system" fn Java_org_levimc_launcher_rust_RustCore_nativeSaveProfile(
    mut env: JNIEnv,
    _class: JClass,
    name: JString,
) -> jstring {
    let name = read(&mut env, &name);
    let saved = with_core(|core| core.save_profile(&name))
        .flatten()
        .unwrap_or_default();
    output(&mut env, &saved)
}

#[no_mangle]
pub extern "system" fn Java_org_levimc_launcher_rust_RustCore_nativeActivateProfile(
    mut env: JNIEnv,
    _class: JClass,
    name: JString,
) -> jboolean {
    let name = read(&mut env, &name);
    bool_value(with_core(|core| core.activate_profile(&name)).unwrap_or(false))
}

#[no_mangle]
pub extern "system" fn Java_org_levimc_launcher_rust_RustCore_nativeDeleteProfile(
    mut env: JNIEnv,
    _class: JClass,
    name: JString,
) -> jboolean {
    let name = read(&mut env, &name);
    bool_value(with_core(|core| core.delete_profile(&name)).unwrap_or(false))
}

#[no_mangle]
pub extern "system" fn Java_org_levimc_launcher_rust_RustCore_nativeProfiles(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    let json = with_core(|core| core.profiles_json()).unwrap_or_else(|| "[]".to_string());
    output(&mut env, &json)
}

#[no_mangle]
pub extern "system" fn Java_org_levimc_launcher_rust_RustCore_nativeSetArmorState(
    mut env: JNIEnv,
    _class: JClass,
    json: JString,
) -> jboolean {
    let json = read(&mut env, &json);
    bool_value(with_core(|core| core.set_armor_state(&json)).unwrap_or(false))
}

#[no_mangle]
pub extern "system" fn Java_org_levimc_launcher_rust_RustCore_nativeClearArmorState(
    _env: JNIEnv,
    _class: JClass,
) {
    with_core(|core| core.clear_armor_state());
}

#[no_mangle]
pub extern "system" fn Java_org_levimc_launcher_rust_RustCore_nativeReset(
    _env: JNIEnv,
    _class: JClass,
) {
    with_core(|core| core.reset());
}

#[no_mangle]
pub extern "system" fn Java_org_levimc_launcher_rust_RustCore_nativeSave(
    _env: JNIEnv,
    _class: JClass,
) -> jboolean {
    bool_value(with_core(|core| core.save()).unwrap_or(false))
}
