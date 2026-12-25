-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod

# Entry Activity, ViewModel reflective constructors & WorkManager Workers
-keep class com.indiematrix.swipepurge.MainActivity { *; }
-keepclassmembers class * extends androidx.lifecycle.ViewModel {
    public <init>(android.app.Application, androidx.lifecycle.SavedStateHandle);
    public <init>(androidx.lifecycle.SavedStateHandle);
}
-keep class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}

# Room Database, Entities, Patch POJOs & DAOs
-keep class * extends androidx.room.RoomDatabase { *; }
-keep class com.indiematrix.swipepurge.data.** { *; }

# LiteRT / TensorFlow Lite JNI native handles
-keep class org.tensorflow.lite.** { *; }
-keep class com.google.ai.edge.litert.** { *; }
-dontwarn org.tensorflow.lite.**
-dontwarn com.google.ai.edge.litert.**

# Bundled offline ML Kit Face & Chinese OCR JNI models
-keep class com.google.mlkit.** { *; }
-keep class com.google.android.gms.** { *; }
-dontwarn com.google.mlkit.**
