-keep class com.hyper120.app.IShell { *; }
-keep class com.hyper120.app.IShell$** { *; }
-keep class com.hyper120.app.shizuku.ShellService { *; }
-keep class rikka.shizuku.** { *; }
-keep class moe.shizuku.** { *; }
-keepclassmembers class * implements android.os.Parcelable {
    public static final ** CREATOR;
}
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
-dontwarn android.os.**
-dontwarn rikka.sui.**
