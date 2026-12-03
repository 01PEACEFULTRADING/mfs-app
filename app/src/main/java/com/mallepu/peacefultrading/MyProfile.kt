package com.mallepu.peacefultrading

import android.content.Context
import android.net.Uri
import android.webkit.CookieManager
import org.jsoup.Jsoup
import java.net.HttpURLConnection
import java.net.URL

/** The logged-in client's name, email and mobile (read from their own profile page), used to fill forms for them. */
object MyProfile {
    data class Me(val name: String, val email: String, val mobile: String)

    fun fetch(): Me? = try {
        val cookie = CookieManager.getInstance().getCookie(MainActivity.BASE)
        if (cookie.isNullOrBlank()) null else {
            val c = (URL(MainActivity.BASE + "/profile").openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false; connectTimeout = 15_000; readTimeout = 20_000
                setRequestProperty("Cookie", cookie)
                setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android) MFSApp/1.0")
            }
            val ok = c.responseCode == 200
            val body = if (ok) c.inputStream.bufferedReader().use { it.readText() } else ""
            c.disconnect()
            if (!ok) null else {
                val d = Jsoup.parse(body)
                val name = d.selectFirst("input[name=name]")?.attr("value").orEmpty().trim()
                val email = d.selectFirst("input[name=email]")?.attr("value").orEmpty().trim()
                val mobile = d.selectFirst("input[name=mobile]")?.attr("value").orEmpty().trim()
                if (name.isBlank() && email.isBlank()) null else Me(name, email, mobile)
            }
        }
    } catch (_: Exception) { null }

    /** My Strategies page with the client's saved details filled in. */
    fun myStrategiesUrl(c: Context): String {
        val p = c.getSharedPreferences("mfs_prefs", Context.MODE_PRIVATE)
        val b = Uri.parse(MainActivity.CONSENT_URL).buildUpon().appendQueryParameter("page", "builder").appendQueryParameter("tab", "my")
        p.getString("builder_name", "")?.takeIf { it.isNotBlank() }?.let { b.appendQueryParameter("name", it) }
        p.getString("builder_phone", "")?.takeIf { it.isNotBlank() }?.let { b.appendQueryParameter("phone", it) }
        (p.getString("builder_email", "")?.takeIf { it.isNotBlank() } ?: Prefs.consentEmail(c).takeIf { it.isNotBlank() })?.let { b.appendQueryParameter("email", it) }
        return b.build().toString()
    }
}
