package com.x255.launcher

import android.content.Context
import android.content.Intent
import android.content.res.Resources
import android.graphics.drawable.Drawable
import android.util.Xml
import org.xmlpull.v1.XmlPullParser

private val themeActions = listOf("org.adw.launcher.THEMES", "com.novalauncher.THEME",
    "com.anddoes.launcher.THEME", "com.gau.go.launcherex.theme")

/** Package name and label of installed packs. */
fun iconPacks(context: Context): List<Pair<String, String>> {
    val pm = context.packageManager
    return themeActions.flatMap { pm.queryIntentActivities(Intent(it), 0) }
        .map { it.activityInfo.packageName to it.activityInfo.applicationInfo.loadLabel(pm).toString() }
        .distinctBy { it.first }.sortedBy { it.second.lowercase() }
}

/** Resources of one installed pack. Create through IconRenderer.pack so updates are noticed. */
class IconPack(context: Context, val pkg: String, val updated: Long) {
    private val res: Resources? = runCatching { context.packageManager.getResourcesForApplication(pkg) }.getOrNull()
    val filter: AppFilter by lazy { parseFilter() }
    val map get() = filter.map

    /** Every icon the pack offers, from drawable.xml and the mappings. */
    val names: List<String> by lazy {
        val listed = mutableListOf<String>()
        read("drawable") { name, attributes ->
            if (name == "item") resourceName(attributes["drawable"])?.let(listed::add)
        }
        (listed + map.values).distinct().filter { id(it) != 0 }.sorted()
    }

    private fun parseFilter(): AppFilter {
        val builder = AppFilterBuilder()
        read("appfilter", builder::tag)
        return builder.build()
    }

    /** Looks in res/xml, then assets. Entries read before a syntax error are kept. */
    private fun read(file: String, tag: (String, Map<String, String>) -> Unit) {
        val r = res ?: return
        runCatching {
            val id = r.getIdentifier(file, "xml", pkg)
            val stream = if (id == 0) r.assets.open("$file.xml") else null
            stream.use {
                val parser: XmlPullParser =
                    if (stream != null) Xml.newPullParser().apply { setInput(stream, null) } else r.getXml(id)
                while (parser.next() != XmlPullParser.END_DOCUMENT) {
                    if (parser.eventType != XmlPullParser.START_TAG) continue
                    tag(parser.name, (0 until parser.attributeCount)
                        .associate { i -> parser.getAttributeName(i) to parser.getAttributeValue(i) })
                }
            }
        }
    }

    private fun id(name: String): Int {
        val r = res ?: return 0
        val drawable = r.getIdentifier(name, "drawable", pkg)
        return if (drawable != 0) drawable else r.getIdentifier(name, "mipmap", pkg)
    }

    /** A new instance each call, or null when the resource is missing or broken. */
    fun drawable(name: String): Drawable? = runCatching {
        res!!.getDrawable(id(name), null).mutate()
    }.getOrNull()
}
