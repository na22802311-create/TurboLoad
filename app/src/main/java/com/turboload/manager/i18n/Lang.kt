package com.turboload.manager.i18n

import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.content.res.Resources
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale

/** Hanya bahasa yang terjemahannya ada di res/values-*. [tag] adalah tag BCP-47 ("" = ikuti bahasa sistem). [native] ditulis dalam bahasa itu sendiri. */
data class Language(val tag: String, val native: String, val english: String)

/**
 * Bahasa aplikasi. Pilihan disimpan permanen di SharedPreferences (dibaca sinkron saat start; DataStore butuh baca async
 * dan akan membuat frame pertama tampil dalam bahasa yang salah). Ganti bahasa langsung berlaku tanpa restart:
 * [WithLanguage] memasang Context ber-locale ke seluruh Compose, sedangkan kode non-Compose memakai [ctx].
 */
object Lang {
    val all = listOf(
        Language("en", "English", "English"),
        Language("id", "Bahasa Indonesia", "Indonesian"),
        Language("ar", "العربية", "Arabic"),
        Language("zh-CN", "中文（简体）", "Chinese (Simplified)"),
        Language("zh-TW", "中文（繁體）", "Chinese (Traditional)"),
        Language("ja", "日本語", "Japanese"),
        Language("ko", "한국어", "Korean"),
        Language("es", "Español", "Spanish"),
        Language("fr", "Français", "French"),
        Language("ru", "Русский", "Russian"),
        Language("hi", "हिन्दी", "Hindi"),
        Language("th", "ไทย", "Thai"),
        Language("vi", "Tiếng Việt", "Vietnamese"),
        Language("tr", "Türkçe", "Turkish"),
        Language("ur", "اردو", "Urdu"),
    )

    private const val PREF = "turboload_lang"
    private val _tag = MutableStateFlow("")
    val tag: StateFlow<String> = _tag

    fun init(app: Context) {
        val t = app.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString("tag", "").orEmpty()
        _tag.value = if (all.any { it.tag == t }) t else "" // pilihan tak dikenal -> ikuti sistem
    }

    fun set(app: Context, t: String) {
        app.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putString("tag", t).apply()
        _tag.value = t
    }

    /** Context dengan bahasa terpilih, untuk ViewModel, service, notifikasi. Tanpa pilihan: [base] apa adanya (bahasa sistem). */
    fun ctx(base: Context): Context {
        val t = _tag.value
        if (t.isEmpty()) return base
        val loc = Locale.forLanguageTag(t)
        Locale.setDefault(loc) // format angka/tanggal ikut bahasa
        val cfg = Configuration(base.resources.configuration).apply { setLocale(loc); setLayoutDirection(loc) }
        return Localized(base, base.createConfigurationContext(cfg).resources)
    }

    /** Nama bahasa aktif untuk ditampilkan di Pengaturan; null = ikuti sistem. */
    fun current(tag: String): Language? = all.firstOrNull { it.tag == tag }

    private class Localized(base: Context, private val res: Resources) : ContextWrapper(base) {
        override fun getResources(): Resources = res
    }
}

/** Pasang bahasa pilihan (dan arah tata letak RTL untuk Arab/Urdu) ke seluruh isi Compose; berubah langsung saat pilihan diganti. */
@Composable
fun WithLanguage(content: @Composable () -> Unit) {
    val tag by Lang.tag.collectAsStateWithLifecycle()
    val base = LocalContext.current
    val ctx = remember(base, tag) { Lang.ctx(base) }
    val cfg = ctx.resources.configuration
    val dir = if (cfg.layoutDirection == View.LAYOUT_DIRECTION_RTL) LayoutDirection.Rtl else LayoutDirection.Ltr
    CompositionLocalProvider(LocalContext provides ctx, LocalConfiguration provides cfg, LocalLayoutDirection provides dir, content = content)
}
