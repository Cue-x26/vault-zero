# Vault Zero R8 / ProGuard Configuration

# Keep Compose runtime annotations and layout inspectors
-keepclassmembers class * {
    @androidx.compose.runtime.Composable *;
}

# UniFFI and JNA native interoperability rules
-keep class uniffi.** { *; }
-keepclassmembers class uniffi.** { *; }
-keep class com.sun.jna.** { *; }
-keepclassmembers class com.sun.jna.** { *; }
-dontwarn com.sun.jna.**
