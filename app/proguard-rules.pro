# Yonimda R8 rules. Most libraries (Retrofit, OkHttp, kotlinx.serialization, MapLibre, CameraX,
# ML Kit) ship their own consumer rules; these cover the gaps.

# kotlinx.serialization: keep generated serializers of our DTOs.
-keepclassmembers @kotlinx.serialization.Serializable class com.nauka.yonimda.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.nauka.yonimda.**$$serializer { *; }

# Navigation type-safe routes are looked up by serializer.
-keep @kotlinx.serialization.Serializable class com.nauka.yonimda.ui.navigation.** { *; }

# Retrofit service interface (generic signatures needed for suspend + Response<T>).
-keep,allowobfuscation interface com.nauka.yonimda.data.api.YonimdaApi
-keepattributes Signature, InnerClasses, EnclosingMethod, *Annotation*
-keep,allowobfuscation,allowshrinking class kotlin.coroutines.Continuation
-keep,allowobfuscation,allowshrinking class retrofit2.Response

# MapLibre uses JNI callbacks.
-keep class org.maplibre.android.** { *; }
-dontwarn org.maplibre.**

# ML Kit / Firebase components are created by reflection from manifest metadata
# (ComponentDiscovery). R8 full mode strips their no-arg constructors -> scanner crash.
-keep class * implements com.google.firebase.components.ComponentRegistrar { <init>(); }
-keep class com.google.mlkit.**.*Registrar { <init>(); }
-keepnames class * implements com.google.firebase.components.ComponentRegistrar
