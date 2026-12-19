package com.turboload.manager.ui

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri

private val URL_RE = Regex("https?://[^\\s<>\"']+", RegexOption.IGNORE_CASE)

fun findUrls(t: CharSequence?): List<String> =
    t?.let { URL_RE.findAll(it).map { m -> m.value.trimEnd('.', ',', ';') }.toList() }.orEmpty()

/** Header kiriman browser -> (header lain, Cookie, User-Agent). Cookie hanya dipakai bila sumbernya memberikannya. */
fun splitHeaders(h: Map<String, String>): Triple<String, String, String> {
    fun get(n: String) = h.entries.firstOrNull { it.key.equals(n, true) }?.value.orEmpty()
    val rest = h.filterKeys { !it.equals("Cookie", true) && !it.equals("User-Agent", true) }
        .entries.joinToString("\n") { "${it.key}: ${it.value}" }
    return Triple(rest, get("Cookie"), get("User-Agent"))
}

/** Satu intent masuk (VIEW, SEND, SEND_MULTIPLE, PROCESS_TEXT) -> daftar link beserta info yang dikirim browser. */
fun Intent.toPrefills(): List<AddPrefill> {
    val urls = when (action) {
        Intent.ACTION_VIEW -> findUrls(dataString)
        Intent.ACTION_SEND -> findUrls(getCharSequenceExtra(Intent.EXTRA_TEXT))
        Intent.ACTION_SEND_MULTIPLE -> getCharSequenceArrayListExtra(Intent.EXTRA_TEXT).orEmpty().flatMap { findUrls(it) }
        Intent.ACTION_PROCESS_TEXT -> findUrls(getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT))
        else -> emptyList()
    }.distinct()
    // "com.android.browser.headers" = Browser.EXTRA_HEADERS, konvensi lama yang masih dipakai sebagian browser.
    val hb = getBundleExtra("com.android.browser.headers")
    val raw = hb?.keySet()?.mapNotNull { k -> hb.getString(k)?.let { k to it } }?.toMap().orEmpty().toMutableMap()
    @Suppress("DEPRECATION")
    val ref = getParcelableExtra<Uri>(Intent.EXTRA_REFERRER)?.toString()?.takeIf { it.startsWith("http", true) }
    if (ref != null && raw.keys.none { it.equals("Referer", true) }) raw["Referer"] = ref
    val (headers, cookie, ua) = splitHeaders(raw)
    val name = if (urls.size == 1) getStringExtra(Intent.EXTRA_TITLE)?.takeIf { it.substringAfterLast('.', "").length in 1..5 }.orEmpty() else ""
    val mime = if (action == Intent.ACTION_VIEW) type.orEmpty() else ""
    return urls.map { AddPrefill(it, name, headers, cookie, ua, mime) }
}

/** Menyalakan/mematikan filter VIEW untuk link file (activity-alias di manifest). Share dan menu teks tetap aktif. */
fun setBrowserIntegration(ctx: Context, on: Boolean) = ctx.packageManager.setComponentEnabledSetting(
    ComponentName(ctx, "com.turboload.manager.BrowserIntegration"),
    if (on) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
    PackageManager.DONT_KILL_APP,
)
