package com.rbxevents.tracker;

/** JNI bridge to the Rust core (librbxevents_core.so). */
public final class NativeBridge {
    static {
        System.loadLibrary("rbxevents_core");
    }

    private NativeBridge() {}

    /** @return JSON string: {"ok":true,"data":...} or {"ok":false,"error":"..."} */
    public static native String call(String op, String argsJson);
}
