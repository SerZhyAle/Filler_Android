# Release shrinking rules (FILLER-0131). Libraries (AndroidX, WorkManager, Wear, Compose) ship their own consumer rules;
# the app reaches its own classes only through the manifest, view binding and direct calls.
# One gap (FILLER-0145): Room creates a database implementation by reflection, and in R8 full mode the consumer rule
# keeps the class without its constructor, so WorkManager's WorkDatabase_Impl failed at startup.
-keep class * extends androidx.room.RoomDatabase { <init>(); }
# Keep file names and line numbers so Play deobfuscates crash reports with the mapping file bundled in the AAB.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
