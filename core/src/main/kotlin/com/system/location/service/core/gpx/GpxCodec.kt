package com.system.location.service.core.gpx

import com.system.location.service.core.geo.Wgs84
import com.system.location.service.core.scenario.Route
import java.io.StringReader
import java.util.UUID
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.helpers.DefaultHandler

/** GPX is WGS84. Separate tracks/segments remain separate routes, never joined across gaps. */
enum class GpxLabel {
    LIMIT, DTD, DEPTH, FORMAT, TOTAL, ROUTE_LIMIT, LAT, LNG, MANY, DEFAULT_NAME,
    EMPTY, NONE, RANGE, DISTINCT, CHARS, EXPORT_LIMIT,
}

fun interface GpxText {
    fun format(label: GpxLabel, number: Int): String
    operator fun invoke(label: GpxLabel, number: Int = 0) = format(label, number)
}

object GpxCodec {
    private val defaults = GpxText { label, number ->
        if (label == GpxLabel.DEFAULT_NAME) "GPX route $number" else "GPX: $label ($number)"
    }

    const val MAX_CHARS = 20_000_000
    const val MAX_TOTAL_POINTS = 200_000
    const val MAX_ROUTE_POINTS = 100_000
    const val MAX_ROUTES = 10_000
    fun decode(text: String, labels: GpxText = defaults): List<Route> {
        require(text.length <= MAX_CHARS) { labels(GpxLabel.LIMIT) }
        require(!text.contains("<!DOCTYPE", ignoreCase = true) && !text.contains("<!ENTITY", ignoreCase = true)) { labels(GpxLabel.DTD) }
        val routes = mutableListOf<Route>()
        val stack = mutableListOf<String>()
        var points: MutableList<Wgs84>? = null
        var trackName = ""
        var routeName = ""
        var nameText: StringBuilder? = null
        var totalPoints = 0
        var rootSeen = false
        val handler = object : DefaultHandler() {
            override fun resolveEntity(publicId: String?, systemId: String?): InputSource = throw SAXException("External entities disabled")
            override fun startElement(uri: String?, localName: String, qName: String?, attrs: Attributes) {
                require(stack.size < 64) { labels(GpxLabel.DEPTH) }
                if (stack.isEmpty()) { require(localName == "gpx") { labels(GpxLabel.FORMAT) }; rootSeen = true }
                val tag = if (uri.isNullOrEmpty() || uri == "http://www.topografix.com/GPX/1/1" || uri == "http://www.topografix.com/GPX/1/0") localName else "#extension"
                val parent = stack.lastOrNull()
                when {
                    tag == "trk" && stack == listOf("gpx") -> trackName = ""
                    tag == "rte" && stack == listOf("gpx") -> { points = mutableListOf(); routeName = "" }
                    tag == "trkseg" && stack == listOf("gpx", "trk") -> { points = mutableListOf(); routeName = trackName }
                    tag == "name" && stack.size == 2 && parent in listOf("trk", "rte") -> nameText = StringBuilder()
                    (tag == "trkpt" && stack == listOf("gpx", "trk", "trkseg") || tag == "rtept" && stack == listOf("gpx", "rte")) -> {
                        require(++totalPoints <= MAX_TOTAL_POINTS) { labels(GpxLabel.TOTAL, MAX_TOTAL_POINTS) }
                        require(points!!.size < MAX_ROUTE_POINTS) { labels(GpxLabel.ROUTE_LIMIT, MAX_ROUTE_POINTS) }
                        val lat = attrs.getValue("lat")?.toDoubleOrNull() ?: error(labels(GpxLabel.LAT))
                        val lon = attrs.getValue("lon")?.toDoubleOrNull() ?: error(labels(GpxLabel.LNG))
                        points!!.add(Wgs84(lat, lon))
                    }
                }
                stack += tag
            }
            override fun characters(ch: CharArray, start: Int, length: Int) { nameText?.append(ch, start, length) }
            override fun endElement(uri: String?, localName: String, qName: String?) {
                if (stack.lastOrNull() == "name" && stack.size == 3 && nameText != null) {
                    val name = nameText.toString().trim().take(200)
                    if (stack.getOrNull(stack.size - 2) == "trk") trackName = name else routeName = name
                    nameText = null
                }
                if (stack == listOf("gpx", "trk", "trkseg") || stack == listOf("gpx", "rte")) {
                    val valid = points.orEmpty().filterIndexed { i, p -> i == 0 || p != points!![i - 1] }
                    if (valid.size >= 2) {
                        require(routes.size < MAX_ROUTES) { labels(GpxLabel.MANY) }
                        routes += Route(UUID.randomUUID().toString(), routeName.ifBlank { labels(GpxLabel.DEFAULT_NAME, routes.size + 1) }, valid)
                    }
                    points = null
                }
                stack.removeAt(stack.lastIndex)
            }
            override fun error(e: org.xml.sax.SAXParseException) { throw e }
            override fun fatalError(e: org.xml.sax.SAXParseException) { throw e }
        }
        val factory = SAXParserFactory.newInstance().apply { isNamespaceAware = true }
        // Android/JVM parsers differ in supported features; the declaration guard and resolver
        // also reject external content on platforms without these optional switches.
        listOf("http://xml.org/sax/features/external-general-entities", "http://xml.org/sax/features/external-parameter-entities").forEach {
            runCatching { factory.setFeature(it, false) }
        }
        factory.newSAXParser().parse(InputSource(StringReader(text)), handler)
        require(rootSeen && routes.isNotEmpty()) { labels(GpxLabel.EMPTY) }
        return routes
    }
    fun encode(routes: List<Route>, labels: GpxText = defaults): String {
        require(routes.isNotEmpty()) { labels(GpxLabel.NONE) }
        require(routes.size <= MAX_ROUTES) { labels(GpxLabel.MANY) }
        require(routes.all { it.points.size in 2..MAX_ROUTE_POINTS }) { labels(GpxLabel.RANGE, MAX_ROUTE_POINTS) }
        require(routes.all { route -> route.points.any { it != route.points.first() } }) { labels(GpxLabel.DISTINCT) }
        require(routes.sumOf { it.points.size.toLong() } <= MAX_TOTAL_POINTS) { labels(GpxLabel.TOTAL, MAX_TOTAL_POINTS) }
        routes.forEach { route ->
            var index = 0
            while (index < route.name.length) {
                val codePoint = Character.codePointAt(route.name, index)
                require(codePoint == 0x9 || codePoint == 0xa || codePoint == 0xd ||
                    codePoint in 0x20..0xd7ff || codePoint in 0xe000..0xfffd ||
                    codePoint in 0x10000..0x10ffff) { labels(GpxLabel.CHARS) }
                index += Character.charCount(codePoint)
            }
        }
        fun escape(value: String) = value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&apos;")
            .replace("\r", "&#13;") // XML normalizes literal CR to LF; a reference preserves the name.
        return buildString {
            append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<gpx version=\"1.1\" creator=\"LocationService\" xmlns=\"http://www.topografix.com/GPX/1/1\">\n")
            routes.forEach { route ->
                append("<trk><name>${escape(route.name)}</name><trkseg>\n")
                route.points.forEach { append("<trkpt lat=\"${it.latitude}\" lon=\"${it.longitude}\"/>\n") }
                append("</trkseg></trk>\n")
            }
            append("</gpx>\n")
            require(length <= MAX_CHARS) { labels(GpxLabel.EXPORT_LIMIT) }
        }
    }
}
