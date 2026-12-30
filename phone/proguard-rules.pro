# Release shrinking rules (FILLER-0131). Libraries (AndroidX, WorkManager, Wear, Compose) ship their own consumer rules;
# the app reaches its own classes only through the manifest, view binding and direct calls, so no extra keep is needed.
# Keep file names and line numbers so Play deobfuscates crash reports with the mapping file bundled in the AAB.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
