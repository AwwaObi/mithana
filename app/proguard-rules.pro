# Release shrinking (R8). The app uses no reflection of its own; AndroidX, Material and Media3
# bring their own rules. Keep readable stack traces for crash reports.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Named by class from res/drawable/popup_cut.xml (inflated by reflection).
-keep class com.adhan.widget.CutPopupBackground { public <init>(); }
# Named by class from res/drawable/row_ripple.xml.
-keep class com.adhan.widget.CutRowMask { public <init>(); }
# Named by class from res/drawable/pill_bg.xml, soft_banner.xml, chip_cut.xml.
-keep class com.adhan.widget.CutShapeDrawable { public <init>(); }
