package com.x255.launcher

import java.net.URLDecoder
import java.net.URLEncoder

// URL encoding escapes ',', ';', '=', tabs and newlines, so they are safe as separators.
fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")
// a damaged stored value is kept as written rather than stopping the launcher from starting
fun dec(s: String): String = runCatching { URLDecoder.decode(s, "UTF-8") }.getOrDefault(s)
fun encList(list: Collection<String>): String = list.joinToString(";") { enc(it) }
fun decList(s: String): List<String> = s.split(';').filter { it.isNotEmpty() }.map(::dec)
