# Release shrinking (R8). The app uses no reflection of its own; AndroidX, Material and Media3
# bring their own rules. Keep readable stack traces for crash reports.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
