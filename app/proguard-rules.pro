# PowerGuard ProGuard rules.

# --- Hilt / Dagger (generated code keeps its names) ---
-dontwarn dagger.hilt.**

# --- org.json is part of the Android platform; silence lint on JVM tests ---
-dontwarn org.json.**

# Keep accessibility service config reference (resolved via meta-data, safe with aapt)
-keep class com.pixel.powerguard.service.PowerGuardService { *; }

# Kotlin coroutines
-dontwarn kotlinx.coroutines.**

# Keep enum values used by DataStore preference mappers (reflection-free, safe anyway)
-keepclassmembers enum com.pixel.powerguard.** { *; }
