# Release shrinking rules (R8). Libraries ship their own consumer rules; these cover what is reached by name.

# Tilawa SDK and ONNX Runtime: JNI calls back into Java classes by name.
-keep class dev.tilawa.** { *; }
-keep class ai.onnxruntime.** { *; }
-dontwarn ai.onnxruntime.**

# WorkManager workers are created by class name from the database.
-keep class * extends androidx.work.ListenableWorker { <init>(...); }

# Keep line numbers so crash reports point at the right line after de-obfuscation.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
