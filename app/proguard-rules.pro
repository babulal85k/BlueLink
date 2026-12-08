# BlueLink Proguard / R8 Optimization & Keep Rules

# Keep Concentus Opus Audio Codec classes and public methods
-keep class io.github.jaredmdobson.** { *; }

# Keep Kotlinx Serialization for Navigation3 destinations
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class * {
    *** Companion;
}
-keepclasseswithmembers class * {
    kotlinx.serialization.KSerializer serializer(...);
}

# Keep cryptographic primitives and Keystore entities
-keep class com.bluelink.voice.security.** { *; }
-keep class com.bluelink.voice.protocol.** { *; }
-keep class com.bluelink.voice.common.** { *; }
-keep class com.bluelink.voice.calling.** { *; }

# Keep foreground service
-keep class com.bluelink.voice.service.VoiceCallService { *; }

# MapLibre Native (OpenGL ES)
-dontwarn org.maplibre.**
-keep class org.maplibre.android.** { *; }
-keep class org.maplibre.geojson.** { *; }
