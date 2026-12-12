-optimizationpasses 3
-dontusemixedcaseclassnames
-dontskipnonpubliclibraryclasses
-verbose

# Атрибуты и аннотации (нужны для Compose, JNI, JSON/Gson)
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,Exceptions,SourceFile,LineNumberTable

# Enum values / valueOf
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# 1. Vosk Offline Speech Recognition & JNA
-keep class org.vosk.** { *; }
-keep interface org.vosk.** { *; }
-keep class com.sun.jna.** { *; }
-keep interface com.sun.jna.** { *; }
-keepclassmembers class * extends com.sun.jna.Structure {
    public <fields>;
    public <init>(...);
}
-keepclassmembers class * extends com.sun.jna.Union {
    public <fields>;
    public <init>(...);
}
-keepclassmembers class * implements com.sun.jna.Callback {
    <methods>;
}
-dontwarn java.awt.**
-dontwarn java.beans.**
-dontwarn com.sun.jna.**

# 2. Модели данных, сервисы и ресиверы
-keep class com.smartvolume.pro.data.** { *; }
-keepclassmembers class com.smartvolume.pro.data.** { *; }
-keep class com.smartvolume.pro.service.** { *; }
-keep class com.smartvolume.pro.receiver.** { *; }

# 3. Системные компоненты Android
-keep public class * extends android.app.Service
-keep public class * extends android.content.BroadcastReceiver
-keep public class * extends android.accessibilityservice.AccessibilityService
-keep public class * extends android.service.notification.NotificationListenerService

# 4. Рефлексия для MCU-мостов автомагнитол и модулей приложения
-keepclassmembers class com.smartvolume.pro.audio.** { *; }
-keepclassmembers class com.smartvolume.pro.network.** { *; }
-keepclassmembers class com.smartvolume.pro.pro.** { *; }
-keepclassmembers class com.smartvolume.pro.voice.** { *; }

# 5. Kotlin Coroutines & Compose
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-dontwarn kotlinx.coroutines.**
