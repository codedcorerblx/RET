# JNI: the Rust library looks these up by exact name.
-keep class com.rbxevents.tracker.NativeBridge { *; }
-keepclasseswithmembernames class * { native <methods>; }
