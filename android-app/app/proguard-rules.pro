# Preserve JNI bridge & native methods
-keep class com.guitatuna.app.core.NativeGuitarFxBridge {
    *;
}
-keep class com.guitatuna.app.core.NativeGuitarEngineBridge {
    *;
}
-keepclasseswithmembernames class * {
    native <methods>;
}

# Preserve DSP & Catalog models
-keep class com.guitatuna.app.core.PitchDspEngine** { *; }
-keep class com.guitatuna.app.core.AcousticGuitarSynthesizer** { *; }
-keep class com.guitatuna.app.data.** { *; }
-keep class com.guitatuna.app.learner.** { *; }
