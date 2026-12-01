package pro.irenica.glass.navigation

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import pro.irenica.glass.shared.navigation.NavigationTarget

object SharedLocationResolver {
    private val client = OkHttpClient.Builder()
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    suspend fun resolve(value: String, title: String?): NavigationTarget? = withContext(Dispatchers.IO) {
        val placeTitle = value.lineSequence()
            .map(String::trim)
            .firstOrNull { it.isNotEmpty() && SharedLocationParser.firstWebLink(it) == null }
            ?: title
        SharedLocationParser.parse(value, placeTitle) ?: resolveShortLink(value, placeTitle)
    }

    private fun resolveShortLink(value: String, title: String?): NavigationTarget? {
        val link = SharedLocationParser.firstWebLink(value) ?: return null
        val request = Request.Builder().url(link).get().build()
        return runCatching {
            client.newCall(request).execute().use { response ->
                SharedLocationParser.parse(response.request.url.toString(), title)
                    ?: response.body?.string()?.let { SharedLocationParser.parseYandexPage(it, title) }
            }
        }.getOrNull()
    }
}
