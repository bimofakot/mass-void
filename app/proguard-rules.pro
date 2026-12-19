# Keep Kotlinx Serialization classes and generated serializers
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt

-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}

-keep,includedescriptorclasses class com.massbim.massvoid.**$$serializer { *; }
-keepclassmembers class com.massbim.massvoid.** {
    *** Companion;
}
-keepclasseswithmembers class com.massbim.massvoid.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Keep Room3 database, entities, DAOs, and generated constructors
-keep class * extends androidx.room3.RoomDatabase
-keep class * implements androidx.room3.RoomDatabaseConstructor
-keep @androidx.room3.Entity class * { *; }
-keep @androidx.room3.Dao interface * { *; }
-keep @androidx.room3.ConstructedBy class * { *; }

# Keep Jetpack Glance ActionCallback zero-argument constructors for R8
-keep class * implements androidx.glance.appwidget.action.ActionCallback {
    public <init>();
}
