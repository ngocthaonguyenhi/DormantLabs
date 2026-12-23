pub mod accessibility_fsm;
pub mod meminfo;
pub mod root_script;
pub mod safety;
pub mod scorer;

use accessibility_fsm::{decide_step, FsmStage};
use jni::objects::{JClass, JString};
use jni::sys::{jboolean, jint, jintArray, jlong, jlongArray, jstring, JNI_FALSE, JNI_TRUE};
use jni::JNIEnv;

const ENGINE_VERSION: &str = "Frostify Rust Core v1.0.0 (16KB-Aligned)";

fn jstring_to_rust(env: &mut JNIEnv, input: &JString) -> String {
    env.get_string(input)
        .map(|s| s.to_string_lossy().into_owned())
        .unwrap_or_default()
}

#[no_mangle]
pub extern "system" fn Java_vn_dormant_app_nativebridge_RustBridge_nativeEngineVersion<'local>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
) -> jstring {
    match env.new_string(ENGINE_VERSION) {
        Ok(s) => s.into_raw(),
        Err(_) => std::ptr::null_mut(),
    }
}

#[no_mangle]
pub extern "system" fn Java_vn_dormant_app_nativebridge_RustBridge_nativeReadMemorySnapshot<'local>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
) -> jlongArray {
    let snap = meminfo::read_system_memory().to_array();
    match env.new_long_array(5) {
        Ok(arr) => {
            let _ = env.set_long_array_region(&arr, 0, &snap);
            arr.into_raw()
        }
        Err(_) => std::ptr::null_mut(),
    }
}

#[no_mangle]
pub extern "system" fn Java_vn_dormant_app_nativebridge_RustBridge_nativeIsCriticalPackage<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    package_name: JString<'local>,
) -> jboolean {
    let pkg = jstring_to_rust(&mut env, &package_name);
    if safety::is_critical_package(&pkg) {
        JNI_TRUE
    } else {
        JNI_FALSE
    }
}

#[no_mangle]
pub extern "system" fn Java_vn_dormant_app_nativebridge_RustBridge_nativeComputeHibernateScore<'local>(
    _env: JNIEnv<'local>,
    _class: JClass<'local>,
    is_awake: jboolean,
    is_user_targeted: jboolean,
    is_system_app: jboolean,
    category: jint,
    minutes_since_last_used: jlong,
    has_background_services: jboolean,
) -> jint {
    scorer::compute_hibernate_score(
        is_awake == JNI_TRUE,
        is_user_targeted == JNI_TRUE,
        is_system_app == JNI_TRUE,
        category,
        minutes_since_last_used,
        has_background_services == JNI_TRUE,
    )
}

#[no_mangle]
pub extern "system" fn Java_vn_dormant_app_nativebridge_RustBridge_nativeDecideAccessibilityStep<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    stage: jint,
    serialized_nodes: JString<'local>,
    scroll_attempts: jint,
) -> jintArray {
    let nodes_str = jstring_to_rust(&mut env, &serialized_nodes);
    let pair = decide_step(FsmStage::from_i32(stage), &nodes_str, scroll_attempts).to_jni_pair();
    match env.new_int_array(2) {
        Ok(arr) => {
            let _ = env.set_int_array_region(&arr, 0, &pair);
            arr.into_raw()
        }
        Err(_) => std::ptr::null_mut(),
    }
}

#[no_mangle]
pub extern "system" fn Java_vn_dormant_app_nativebridge_RustBridge_nativeSanitizePackagesForShizuku<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    raw_packages: JString<'local>,
) -> jstring {
    let raw = jstring_to_rust(&mut env, &raw_packages);
    let sanitized = safety::sanitize_packages_for_shizuku(&raw).join("\n");
    match env.new_string(sanitized) {
        Ok(s) => s.into_raw(),
        Err(_) => std::ptr::null_mut(),
    }
}

#[no_mangle]
pub extern "system" fn Java_vn_dormant_app_nativebridge_RustBridge_nativeBuildRootHibernateScript<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    raw_packages: JString<'local>,
    deep_restrict: jboolean,
) -> jstring {
    let raw = jstring_to_rust(&mut env, &raw_packages);
    let script = root_script::build_root_hibernate_script(&raw, deep_restrict == JNI_TRUE);
    match env.new_string(script) {
        Ok(s) => s.into_raw(),
        Err(_) => std::ptr::null_mut(),
    }
}

#[no_mangle]
pub extern "system" fn Java_vn_dormant_app_nativebridge_RustBridge_nativeBuildRootRestoreScript<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    package_name: JString<'local>,
) -> jstring {
    let pkg = jstring_to_rust(&mut env, &package_name);
    let script = root_script::build_root_restore_script(&pkg);
    match env.new_string(script) {
        Ok(s) => s.into_raw(),
        Err(_) => std::ptr::null_mut(),
    }
}
