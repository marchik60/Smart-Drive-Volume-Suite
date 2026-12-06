-keep class com.smartvolume.pro.data.** { *; }
-keep class com.smartvolume.pro.service.** { *; }
-keep class com.smartvolume.pro.receiver.** { *; }
-keep class org.vosk.** { *; }
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
