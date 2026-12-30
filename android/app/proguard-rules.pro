# ProGuard / R8 rules for Благослов 333 (bg.blagoslov333.offers)
# Keep WorkManager worker constructors invoked via reflection
-keep class bg.blagoslov333.offers.sync.CatalogSyncWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}

# Keep pure domain models readable in crash diagnostics
-keep class bg.blagoslov333.core.model.** { *; }
-keep class bg.blagoslov333.core.routing.** { *; }

# Keep Android JSON parsing safe
-dontwarn org.json.**
