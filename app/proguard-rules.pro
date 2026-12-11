# =============================================================================
# R8 obfuscation rules for Calma Launcher (release)
#
# Philosophy: conservative. This is a launcher/dialer that relies on the system
# resolving components by name from the manifest and on callbacks invoked by
# Android itself. Renaming or hiding any of those breaks the app in release in
# ways that are hard to diagnose. When in doubt, keep it.
# =============================================================================

# --- Readable diagnostics for a crash in release -----------------------------
# Without this, a production stack trace would be unreadable. mapping.txt makes
# it possible to rebuild it; archive it with every published version.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# --- Components declared in the manifest -------------------------------------
# Android instantiates them by class name: if R8 renames them, they cannot be
# found. AGP already keeps most of them, but they are declared explicitly
# because a failure here is a component that "simply does not start".
-keep class org.calmaphone.app.CalmaLauncherApp { *; }
-keep class org.calmaphone.app.MainActivity { *; }

# InCallService: the system calls its callbacks (onCallAdded, onCallRemoved...)
# and the Compose UI invokes the static methods of its companion object.
-keep class org.calmaphone.app.core.telephony.CalmaInCallService { *; }

# DeviceAdminReceiver: referenced by device_admin.xml and invoked by the DPM.
# onProfileProvisioningComplete is the entry point of QR provisioning.
-keep class org.calmaphone.app.core.admin.LauncherDeviceAdminReceiver { *; }

# Activities of the managed provisioning OOBE.
-keep class org.calmaphone.app.core.admin.GetProvisioningActivity { *; }
-keep class org.calmaphone.app.core.admin.PolicyComplianceActivity { *; }

# BroadcastReceivers: registered in the manifest and by action.
-keep class org.calmaphone.app.core.telephony.CallReceiver { *; }
-keep class org.calmaphone.app.core.update.PackageInstallReceiver { *; }
-keep class org.calmaphone.app.features.sms.SmsBroadcastReceiver { *; }

# --- FileProvider ------------------------------------------------------------
# Declared in the manifest by the fully qualified androidx class name.
-keep class androidx.core.content.FileProvider { *; }

# --- Enums -------------------------------------------------------------------
# values()/valueOf may be invoked through reflection (Compose, framework).
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# --- Parcelable / Serializable (in case any are added) -----------------------
-keepclassmembers class * implements android.os.Parcelable {
    public static final ** CREATOR;
}

# --- Native methods (future NDK/Qt layer) ------------------------------------
-keepclasseswithmembernames class * {
    native <methods>;
}

# --- androidx @Keep annotation -----------------------------------------------
-keep,allowobfuscation @interface androidx.annotation.Keep
-keep @androidx.annotation.Keep class * { *; }
-keepclassmembers class * {
    @androidx.annotation.Keep *;
}

# --- Silence warnings from dependencies that do not affect the runtime -------
-dontwarn org.slf4j.**
-dontwarn okhttp3.internal.**

# --- Privacy: no verbose/debug/info logging in release ----------------------
# Call handling and the contacts repository log operational detail at these levels. Even with
# identities removed from the messages, nothing below warning has a reader in production, and
# a bug report or a READ_LOGS-privileged app must not find a trace of the senior's activity.
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}
