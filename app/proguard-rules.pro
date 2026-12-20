# Keep line numbers in stack traces
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Keep AndroidManifest entrypoints
-keep public class ru.tgwave.stats.MainActivity
-keep public class ru.tgwave.stats.service.TelegramMediaListenerService
-keep public class ru.tgwave.stats.service.ServiceRebindReceiver
-keep class ru.tgwave.stats.service.OfflineSyncJobService { *; }
-keep class ru.tgwave.stats.service.ListenerWatchdogJobService { *; }

# Keep ViewModel constructors invoked by AndroidViewModelFactory reflection
-keep class ru.tgwave.stats.ui.MainViewModel {
    public <init>(android.app.Application);
}
-keepclassmembers class * extends androidx.lifecycle.AndroidViewModel {
    public <init>(android.app.Application);
}
-keepclassmembers class * extends androidx.lifecycle.ViewModel {
    public <init>();
}
