package bg.blagoslov333.offers.sync

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import bg.blagoslov333.core.model.SCHEMA_VERSION
import bg.blagoslov333.offers.data.CatalogDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.GZIPInputStream

data class BundleSyncOutcome(
    val updated: Boolean,
    val bundleVersion: String,
    val message: String,
    val timestamp: String,
    val isError: Boolean = false,
)

/**
 * Atomic, SHA-256 verified catalog bundle updater.
 * Works with $0 static CDN (GitHub Pages / Cloudflare R2) or local FastAPI dev server.
 */
class BundleSyncManager(
    private val context: Context,
    private val catalogDb: CatalogDatabase,
) {
    suspend fun syncFromUrl(manifestUrl: String): BundleSyncOutcome = withContext(Dispatchers.IO) {
        val nowTs = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(Date())
        val trimmedUrl = manifestUrl.trim()
        if (trimmedUrl.isEmpty()) {
            return@withContext BundleSyncOutcome(
                updated = false,
                bundleVersion = catalogDb.getInstalledBundleVersion() ?: "",
                message = "Въведете URL към manifest.json за онлайн обновяване.",
                timestamp = nowTs,
                isError = true,
            )
        }

        val tmpGz = File(context.cacheDir, "varna_mobile.sqlite.gz.download")
        val tmpSqlite = File(context.getDatabasePath(CatalogDatabase.DB_FILENAME).parentFile, "${CatalogDatabase.DB_FILENAME}.incoming")

        try {
            val manifestText = httpGetText(trimmedUrl)
            val json = JSONObject(manifestText)
            val schemaVer = json.optInt("schema_version", 1)
            if (schemaVer > SCHEMA_VERSION) {
                return@withContext BundleSyncOutcome(
                    updated = false,
                    bundleVersion = catalogDb.getInstalledBundleVersion() ?: "",
                    message = "По-нова схема (v$schemaVer). Обновете приложението.",
                    timestamp = nowTs,
                    isError = true,
                )
            }

            val remoteVersion = json.optString("bundle_version").ifBlank { "unknown" }
            val installedVersion = catalogDb.getInstalledBundleVersion()
            if (remoteVersion == installedVersion) {
                return@withContext BundleSyncOutcome(
                    updated = false,
                    bundleVersion = remoteVersion,
                    message = "Базата вече е актуална ($remoteVersion).",
                    timestamp = nowTs,
                )
            }

            val sqliteInfo = json.getJSONObject("files").getJSONObject("sqlite_gz")
            val expectedSha = sqliteInfo.getString("sha256").lowercase(Locale.US)
            val fileName = sqliteInfo.optString("filename", "varna_mobile.sqlite.gz")
            val downloadUrl = resolveBundleUrl(trimmedUrl, fileName)

            val actualSha = downloadWithSha256(downloadUrl, tmpGz)
            if (actualSha != expectedSha) {
                return@withContext BundleSyncOutcome(
                    updated = false,
                    bundleVersion = installedVersion ?: "",
                    message = "Невалидна SHA-256 проверка. Старата база е запазена.",
                    timestamp = nowTs,
                    isError = true,
                )
            }

            tmpSqlite.parentFile?.mkdirs()
            if (tmpSqlite.exists()) tmpSqlite.delete()
            FileInputStream(tmpGz).use { fis ->
                GZIPInputStream(fis).use { gz ->
                    FileOutputStream(tmpSqlite).use { out ->
                        gz.copyTo(out, bufferSize = 32 * 1024)
                    }
                }
            }

            // Integrity check before swapping live DB
            val offersCount = validateSqlite(tmpSqlite)
            if (offersCount <= 0) {
                return@withContext BundleSyncOutcome(
                    updated = false,
                    bundleVersion = installedVersion ?: "",
                    message = "Празен каталог след разархивиране. Обновяването е отказано.",
                    timestamp = nowTs,
                    isError = true,
                )
            }

            catalogDb.replaceDatabaseFile(tmpSqlite)
            BundleSyncOutcome(
                updated = true,
                bundleVersion = remoteVersion,
                message = "Обновено успешно: $remoteVersion ($offersCount оферти).",
                timestamp = nowTs,
            )
        } catch (e: Exception) {
            BundleSyncOutcome(
                updated = false,
                bundleVersion = catalogDb.getInstalledBundleVersion() ?: "",
                message = "Грешка при синхронизация: ${e.message ?: e.javaClass.simpleName}",
                timestamp = nowTs,
                isError = true,
            )
        } finally {
            if (tmpGz.exists()) tmpGz.delete()
            if (tmpSqlite.exists()) tmpSqlite.delete()
        }
    }

    private fun resolveBundleUrl(manifestUrl: String, fileName: String): String {
        val base = URL(manifestUrl)
        val path = base.path
        return if (path.endsWith("/manifest") || path.endsWith("/api/mobile/manifest")) {
            val prefix = path.substringBeforeLast("/")
            "${base.protocol}://${base.authority}$prefix/varna.sqlite.gz"
        } else {
            URL(base, fileName).toString()
        }
    }

    private fun httpGetText(urlStr: String): String {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 20_000
            instanceFollowRedirects = true
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code")
            }
            return conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun downloadWithSha256(urlStr: String, outFile: File): String {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 30_000
            instanceFollowRedirects = true
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code при изтегляне на базата")
            }
            val digest = MessageDigest.getInstance("SHA-256")
            val buf = ByteArray(16 * 1024)
            conn.inputStream.use { input ->
                FileOutputStream(outFile).use { output ->
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        digest.update(buf, 0, read)
                        output.write(buf, 0, read)
                    }
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        } finally {
            conn.disconnect()
        }
    }

    private fun validateSqlite(file: File): Int {
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            val ok = db.rawQuery("PRAGMA quick_check", null).use {
                if (it.moveToFirst()) it.getString(0) else ""
            }
            if (ok != "ok") {
                throw IllegalStateException("SQLite quick_check неуспешен: $ok")
            }
            return db.rawQuery("SELECT COUNT(*) FROM offers", null).use {
                if (it.moveToFirst()) it.getInt(0) else 0
            }
        }
    }
}
