# Keep JNI bridge methods called or linked with libfrostify_core.so
-keep class vn.dormant.app.nativebridge.RustBridge {
    native <methods>;
}

# Keep Shizuku UserService & AIDL generated classes
-keep class vn.dormant.app.shizuku.** { *; }
-keep class rikka.shizuku.** { *; }
-dontwarn rikka.shizuku.**
