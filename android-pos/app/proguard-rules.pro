-keepattributes *Annotation*
-keepclassmembers class * {
    @androidx.room.Entity <fields>;
}
-keep class com.comerciopos.app.data.backup.** { *; }
-keep class com.comerciopos.app.domain.model.** { *; }
-dontwarn kotlinx.serialization.**
