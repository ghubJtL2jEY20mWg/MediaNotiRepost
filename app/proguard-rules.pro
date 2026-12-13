# Keep AndroidX Media, MediaSessionCompat, and services for minified builds
-keep class androidx.media.** { *; }
-keep class android.support.v4.media.** { *; }
-keep class com.example.service.MediaRepostService { *; }
-keep class com.example.service.MediaNotificationListenerService { *; }
-dontwarn androidx.media.**
-dontwarn android.support.v4.media.**
