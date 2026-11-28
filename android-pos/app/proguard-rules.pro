-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
-keepclassmembers class * {
    @androidx.room.Entity <fields>;
}
-keep class com.comerciopos.app.backup.** { *; }
-keep class com.comerciopos.app.sync.** { *; }
-keep class com.comerciopos.app.database.entity.** { *; }
-keep class com.comerciopos.app.domain.model.** { *; }
-keepclassmembers class * {
    @kotlinx.serialization.SerialName <fields>;
}
-dontwarn kotlinx.serialization.**
