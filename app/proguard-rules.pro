# Room, WorkManager and ML Kit ship their own consumer rules.
-keepattributes SourceFile,LineNumberTable

# ML Kit creates its parts by reflection from registrars named in the manifest. AGP 9's R8 full mode
# drops their constructors, and text recognition then fails with a NullPointerException in release builds.
-keep class * implements com.google.firebase.components.ComponentRegistrar { <init>(); }
-keep class com.google.mlkit.** { *; }
