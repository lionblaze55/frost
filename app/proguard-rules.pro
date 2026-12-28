# Frost has no reflection-based libraries; keep the launcher entry points.
-keep class com.frost.launcher.LauncherActivity
-keep class com.frost.launcher.SettingsActivity
-keep class com.frost.launcher.BadgeService

# Frost is open source, so there's nothing to hide: keep the real class, function and file names, so a crash report from
# the released app can be read as it is (wiki/Dev-Debugging.md). This costs about 9 KB.
-dontobfuscate
-keepattributes SourceFile,LineNumberTable
