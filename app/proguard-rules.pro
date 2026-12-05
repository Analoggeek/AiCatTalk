# Kotlinx serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class com.aicattalk.** {
    *** Companion;
}
-keepclasseswithmembers class com.aicattalk.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.aicattalk.**$$serializer { *; }

# Room
-keep class * extends androidx.room.RoomDatabase
-dontwarn androidx.room.paging.**

# TensorFlow Lite
-keep class org.tensorflow.lite.** { *; }

# OkHttp / Retrofit
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn retrofit2.**
-keepattributes Signature, Exceptions

# Google Play Billing
-keep class com.android.vending.billing.** { *; }

# Media3
-dontwarn androidx.media3.**

# Keep data model classes used by serializers
-keep class com.aicattalk.core.model.** { *; }
