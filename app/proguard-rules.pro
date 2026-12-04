# Keep WallpaperService and WorkManager entry points
-keep class com.zenithsky.wallpaper.wallpaper.SkyLiveWallpaperService { *; }
-keep class com.zenithsky.wallpaper.wallpaper.SkyWallpaperWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
