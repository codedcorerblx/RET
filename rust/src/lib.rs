//! Native core for the Roblox Event Tracker.
//! All network + JSON + matching work happens here; Kotlin only renders UI.
//! Single JNI entry point: `NativeBridge.call(op, argsJson) -> {"ok":bool,"data"|"error"}`.

mod http;
mod ops;

use jni::objects::{JClass, JString};
use jni::sys::jstring;
use jni::JNIEnv;

#[no_mangle]
pub extern "system" fn Java_com_rbxevents_tracker_NativeBridge_call<'l>(
    mut env: JNIEnv<'l>,
    _class: JClass<'l>,
    op: JString<'l>,
    args: JString<'l>,
) -> jstring {
    let op: String = env.get_string(&op).map(|s| s.into()).unwrap_or_default();
    let args: String = env.get_string(&args).map(|s| s.into()).unwrap_or_default();
    let out = std::panic::catch_unwind(|| ops::dispatch(&op, &args))
        .unwrap_or_else(|_| r#"{"ok":false,"error":"native panic"}"#.to_string());
    env.new_string(out)
        .map(|s| s.into_raw())
        .unwrap_or(std::ptr::null_mut())
}
