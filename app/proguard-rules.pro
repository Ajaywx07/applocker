# ProGuard / R8 Rules for RubiVault

# Keep Room database entities and generated implementations
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class * { *; }
-dontwarn androidx.room.paging.**

# Keep AndroidX Biometric and Credential Manager classes
-keep class androidx.biometric.** { *; }
-keep class androidx.credentials.** { *; }
-keep class com.google.android.libraries.identity.googleid.** { *; }

# Keep Kotlin Coroutines metadata
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}

# Keep line numbers for crash debugging without leaking local paths
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
