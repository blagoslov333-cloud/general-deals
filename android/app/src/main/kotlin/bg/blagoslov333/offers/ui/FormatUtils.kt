package bg.blagoslov333.offers.ui

import bg.blagoslov333.core.model.EUR_TO_BGN
import java.util.Locale

fun formatEur(value: Double): String = String.format(Locale.US, "%.2f €", value)
fun formatBgn(eurValue: Double): String = String.format(Locale.US, "%.2f лв.", eurValue * EUR_TO_BGN)
fun formatBgnDirect(bgnValue: Double): String = String.format(Locale.US, "%.2f лв.", bgnValue)
fun formatKm(value: Double): String = String.format(Locale.US, "%.1f км", value)
fun formatEurPerKm(value: Double): String = String.format(Locale.US, "%.3f €/км", value)
fun formatDiscount(value: Double): String = String.format(Locale.US, "-%.0f%%", value)

fun humanizeSource(code: String): String = when (code) {
    "kzp_open_data" -> "КЗП"
    "kaufland_direct" -> "Kaufland"
    "lidl_direct" -> "Lidl"
    "lidl_pdf_brochure" -> "Lidl PDF"
    "tmarket_direct" -> "T Market"
    "technopolis_direct" -> "Technopolis"
    "praktiker_direct" -> "Praktiker"
    "technomarket_direct" -> "Technomarket"
    "zora_direct" -> "Zora"
    "dm_direct" -> "dm"
    "user_pdf_upload" -> "Потребителски PDF"
    else -> code
}
