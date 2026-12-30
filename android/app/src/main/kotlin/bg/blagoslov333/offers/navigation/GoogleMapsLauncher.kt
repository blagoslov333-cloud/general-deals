package bg.blagoslov333.offers.navigation

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * Opens Google Maps multi-stop route navigation, official retailer URLs, or native Android share sheet at $0 cost.
 */
object GoogleMapsLauncher {

    fun openUrl(context: Context, url: String): Boolean {
        if (url.isBlank()) return false
        val uri = Uri.parse(url)
        val isMaps = url.contains("google.com/maps")

        if (isMaps) {
            val mapsIntent = Intent(Intent.ACTION_VIEW, uri).apply {
                setPackage("com.google.android.apps.maps")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                context.startActivity(mapsIntent)
                return true
            } catch (_: ActivityNotFoundException) {
                // Fall back to browser / default handler
            }
        }

        val generic = Intent(Intent.ACTION_VIEW, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(generic)
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
    }

    fun shareOfferText(context: Context, title: String, text: String): Boolean {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, text)
        }
        val chooser = Intent.createChooser(send, title).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(chooser)
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
    }
}
