# Keep names readable so the in-app crash log stays useful; shrinking and optimization still run.
-dontobfuscate

# NewPipeExtractor: Rhino runs YouTube's player JavaScript and relies on reflection.
-keep class org.mozilla.javascript.** { *; }
-keep class org.mozilla.classfile.ClassFileWriter
-keep class org.schabi.newpipe.extractor.timeago.patterns.** { *; }
-keep class * extends com.google.protobuf.GeneratedMessageLite { *; }
-dontwarn org.mozilla.javascript.**
-dontwarn java.beans.**
-dontwarn javax.script.**
-dontwarn jdk.dynalink.**
-dontwarn com.google.re2j.**

# Kuromoji loads its dictionary with resource paths relative to its classes.
-keep class com.atilika.kuromoji.** { *; }

# TagLib: the native code looks up these classes by name.
-keep class com.kyant.taglib.** { *; }

# Glance creates widget action callbacks reflectively.
-keep class * implements androidx.glance.appwidget.action.ActionCallback { <init>(); }

# WorkManager (used by Glance widgets): Room creates WorkDatabase_Impl reflectively.
-keep class * extends androidx.room.RoomDatabase { <init>(); }

# WorkManager creates input mergers reflectively; without this Glance widgets never update.
-keep class * extends androidx.work.InputMerger { <init>(); }

# Glance tells widgets apart by class name; R8 must not merge them, or one widget draws another's layout.
-keep class * extends androidx.glance.appwidget.GlanceAppWidget { <init>(); }
-keep class * extends androidx.glance.appwidget.GlanceAppWidgetReceiver { <init>(); }
