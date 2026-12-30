package bg.blagoslov333.offers.sync

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import bg.blagoslov333.offers.data.CatalogDatabase
import bg.blagoslov333.offers.data.UserStateStore
import java.util.concurrent.TimeUnit

/**
 * Daily background sync worker (WorkManager) keeping Varna offers fresh over Wi-Fi / mobile data.
 * Only schedules network work when the user configures a sync manifest URL ($0 static CDN or LAN).
 */
class CatalogSyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val prefs = UserStateStore(applicationContext)
        val url = prefs.loadSyncUrl()
        if (url.isBlank()) return Result.success()

        val db = CatalogDatabase(applicationContext)
        val outcome = BundleSyncManager(applicationContext, db).syncFromUrl(url)
        prefs.saveSyncResult(outcome.timestamp, outcome.message)
        return if (outcome.isError) Result.retry() else Result.success()
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "blagoslov333_daily_sync"

        fun scheduleIfConfigured(context: Context, manifestUrl: String) {
            val wm = WorkManager.getInstance(context)
            if (manifestUrl.isBlank()) {
                wm.cancelUniqueWork(UNIQUE_WORK_NAME)
                return
            }
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .setRequiresBatteryNotLow(true)
                .build()
            val req = PeriodicWorkRequestBuilder<CatalogSyncWorker>(24, TimeUnit.HOURS)
                .setConstraints(constraints)
                .build()
            wm.enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                req,
            )
        }
    }
}
