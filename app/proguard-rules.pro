# NEXORA ProGuard / R8 Keep Rules

# Keep AIDL and Shizuku UserService classes for privileged Binder IPC
-keep class com.example.shizuku.** { *; }
-keep interface com.example.shizuku.** { *; }
-keep class rikka.shizuku.** { *; }
-keep interface rikka.shizuku.** { *; }
-keep class moe.shizuku.** { *; }

# Keep Kotlin Serialization & Moshi models
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
-keepclassmembers class * {
    @kotlinx.serialization.Serializable <fields>;
}
-keep,includedescriptorclasses class com.example.data.model.**$$serializer { *; }
-keepclassmembers class com.example.data.model.** {
    *** Companion;
}

# Keep Room entities & Tink crypto classes
-keep class com.example.data.local.** { *; }
-keep class com.google.crypto.tink.** { *; }
