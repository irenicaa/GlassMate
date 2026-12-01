package pro.irenica.glass.navigation

import pro.irenica.glass.shared.navigation.NavigationTarget
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

object SharedLocationParser {
    private val coordinatePair = Regex("(-?\\d{1,3}(?:[.,]\\d+)?)[, ]+(-?\\d{1,3}(?:[.,]\\d+)?)")
    private val webLink = Regex("https?://\\S+")
    private val pageCoordinates = Regex("coordinates=\\\"(-?\\d+(?:\\.\\d+)?),(-?\\d+(?:\\.\\d+)?)\\\"")
    private val googlePathCoordinates = Regex("@(-?\\d+(?:\\.\\d+)?),(-?\\d+(?:\\.\\d+)?)")
    private val googleDataCoordinates = Regex("!3d(-?\\d+(?:\\.\\d+)?)!4d(-?\\d+(?:\\.\\d+)?)")

    fun parse(value: String, title: String? = null): NavigationTarget? {
        val linkOrValue = webLink.find(value)?.value?.trimEnd('.', ',', ';') ?: value.trim()
        val uri = runCatching {
            URI(linkOrValue.replace(" ", "%20").replace("[", "%5B").replace("]", "%5D"))
        }.getOrNull()
        if (uri?.scheme == "geo") {
            parsePair(uri.rawSchemeSpecificPart.substringBefore('?'), longitudeFirst = false)?.let {
                val label = queryParameters(uri)["q"]?.substringAfter('(', "")?.substringBefore(')')
                return target(it, label, title)
            }
        }

        if (uri?.scheme == "http" || uri?.scheme == "https") {
            val parameters = queryParameters(uri)
            listOf("ll", "pt", "whatshere[point]").firstNotNullOfOrNull { key ->
                parameters[key]?.let { parsePair(it.substringBefore('~'), longitudeFirst = true) }
            }?.let { return target(it, null, title) }
            parameters["rtext"]?.substringAfterLast('~')?.let { destination ->
                parsePair(destination, longitudeFirst = false)
            }?.let { return target(it, null, title) }
            listOf("query", "destination", "daddr").firstNotNullOfOrNull { key ->
                parameters[key]?.let { parsePair(it, longitudeFirst = false) }
            }?.let { return target(it, null, title) }
            googlePathCoordinates.find(uri.rawPath.orEmpty())?.let { match ->
                parsePair("${match.groupValues[1]},${match.groupValues[2]}", longitudeFirst = false)
            }?.let { return target(it, null, title) }
            googleDataCoordinates.find(uri.rawPath.orEmpty())?.let { match ->
                parsePair("${match.groupValues[1]},${match.groupValues[2]}", longitudeFirst = false)
            }?.let { return target(it, null, title) }
        }

        return coordinatePair.find(value)?.let { match ->
            parsePair(match.value, longitudeFirst = false)?.let { target(it, null, title) }
        }
    }

    fun firstWebLink(value: String): String? = webLink.find(value)?.value?.trimEnd('.', ',', ';')

    fun parseYandexPage(value: String, title: String?): NavigationTarget? {
        val match = pageCoordinates.find(value) ?: return null
        return parse("https://yandex.com/maps/?ll=${match.groupValues[1]},${match.groupValues[2]}", title)
    }

    private fun parsePair(value: String, longitudeFirst: Boolean): Pair<Double, Double>? {
        val match = coordinatePair.find(value) ?: return null
        val first = match.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
        val second = match.groupValues[2].replace(',', '.').toDoubleOrNull() ?: return null
        val (latitude, longitude) = if (longitudeFirst) second to first else first to second
        return if (latitude in -90.0..90.0 && longitude in -180.0..180.0) latitude to longitude else null
    }

    private fun target(point: Pair<Double, Double>, uriLabel: String?, title: String?): NavigationTarget =
        NavigationTarget(point.first, point.second, uriLabel?.takeIf(String::isNotBlank) ?: title.orEmpty())

    private fun queryParameters(uri: URI): Map<String, String> =
        (uri.rawQuery ?: uri.rawSchemeSpecificPart.substringAfter('?', ""))
        .takeIf(String::isNotEmpty)
        ?.split('&')
        ?.mapNotNull { item ->
            val parts = item.split('=', limit = 2)
            if (parts.size != 2) null else decode(parts[0]) to decode(parts[1])
        }
        ?.toMap()
        .orEmpty()

    private fun decode(value: String): String = URLDecoder.decode(value, StandardCharsets.UTF_8.name())
}
