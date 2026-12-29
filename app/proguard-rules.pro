# Keep readable stack traces for crash diagnostics
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Preserve widget providers & no-arg constructors instantiated via reflection in WidgetUpdater
-keep public class in.xd.batteryHealth.BaseBatteryWidget { *; }
-keep public class * extends in.xd.batteryHealth.BaseBatteryWidget {
    public <init>();
}

# Preserve Android framework PowerProfile reflection target warnings
-dontwarn com.android.internal.os.PowerProfile

# Keep manifest-referenced entry points & their constructors
-keep public class in.xd.batteryHealth.MainActivity { public <init>(); }
-keep public class in.xd.batteryHealth.MonitorService { public <init>(); }
-keep public class in.xd.batteryHealth.MonitorJob { public <init>(); }
-keep public class in.xd.batteryHealth.BootReceiver { public <init>(); }
-keep public class in.xd.batteryHealth.UpdateInstallReceiver { public <init>(); }

# Preserve Shizuku provider, Binder stubs, and UserService instantiated in privileged process
-keep public class in.xd.batteryHealth.ShizukuShellService {
    public <init>();
    *;
}
-keep interface xd.batteryHealth.shizuku.IShizukuShellService { *; }
-keep class xd.batteryHealth.shizuku.IShizukuShellService$** { *; }
-keep class rikka.shizuku.** { *; }
-keep class moe.shizuku.** { *; }

# Ensure androidx.graphics.path native JNI bridge is preserved for Material 3 RoundedPolygon / shapes
-keep class androidx.graphics.path.** { *; }
-keepclassmembers class androidx.graphics.path.** { native <methods>; }

# Keep AndroidX Compose animation & runtime invariants intact (libraries ship consumer rules too)
-keepclassmembers class androidx.compose.runtime.** { *; }

# Keep all widget XML layouts referenced through RemoteViews
-keepclassmembers class in.xd.batteryHealth.R$layout { public static <fields>; }
-keepclassmembers class in.xd.batteryHealth.R$id { public static <fields>; }
-keepclassmembers class in.xd.batteryHealth.R$color { public static <fields>; }
-keepclassmembers class in.xd.batteryHealth.R$drawable { public static <fields>; }
-keepclassmembers class in.xd.batteryHealth.R$font { public static <fields>; }
