# My Music App ProGuard Rules

# Keep annotations
-keepattributes *Annotation*

# Keep model classes for serialization
-keep class com.mymusicapp.data.model.** { *; }

# Keep Room entities and DAOs
-keep class com.mymusicapp.data.database.** { *; }

# Keep API models for serialization
-keep class com.mymusicapp.data.api.** { *; }

# Keep ViewModels
-keep class com.mymusicapp.ui.**ViewModel { *; }

# Keep Repository
-keep class com.mymusicapp.data.repository.** { *; }

# Keep Media3 classes
-keep class androidx.media3.** { *; }
-dontwarn androidx.media3.**

# Keep Coil
-keep class coil3.** { *; }
-dontwarn coil3.**

# Keep Retrofit/OkHttp
-keep class retrofit2.** { *; }
-keep class okhttp3.** { *; }
-dontwarn okhttp3.**

# Keep Kotlinx Serialization
-keep class kotlinx.serialization.** { *; }
-keepclassmembers class * {
    @kotlinx.serialization.Serializable *;
}

# Keep Coroutines
-keep class kotlinx.coroutines.** { *; }

# Keep WorkManager
-keep class androidx.work.** { *; }

# Keep Navigation Compose
-keep class androidx.navigation.** { *; }

# Keep Material3
-keep class androidx.compose.material3.** { *; }

# Keep Paging
-keep class androidx.paging.** { *; }

# Keep Palette API
-keep class androidx.palette.graphics.** { *; }

# Keep LRCLib/Lyrics
-keep class com.mymusicapp.data.model.LyricLine { *; }

# Keep Application class
-keep class com.mymusicapp.MyMusicApplication { *; }

# Keep PlayerService
-keep class com.mymusicapp.ui.player.MediaPlaybackService { *; }

# Keep Compose generated code
-keep class androidx.compose.runtime.** { *; }
-keep class androidx.compose.ui.** { *; }

# Prevent optimization issues with sealed classes
-keepclassmembers class * {
    @kotlin.Metadata *;
}

# Keep Room migrations
-keep class * extends androidx.room.migration.Migration { *; }

# Keep generated database implementation
-keep class * extends androidx.room.RoomDatabase { *; }

# Suppress warnings
-dontwarn java.nio.file.**
-dontwarn org.codehaus.mojo.animal_sniffer.IgnoreJRERequirement
-dontnote **

# Keep source file and line number attributes for debugging
-keepattributes SourceFile,LineNumberTable

# Keep Parcelable
-keep class * implements android.os.Parcelable {
    public static final ** CREATOR;
}

# Keep enum values
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}