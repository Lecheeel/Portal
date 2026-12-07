package com.system.location.service.environment

import com.system.location.service.core.carrier.CarrierPresetCatalog
import com.system.location.service.core.environment.CellTower
import com.system.location.service.core.environment.CellType
import com.system.location.service.core.environment.EnvironmentReplayPolicy
import com.system.location.service.core.environment.NearbyCellArea
import com.system.location.service.core.environment.NearbyCellRecord
import com.system.location.service.core.environment.nearbyId
import com.system.location.service.core.geo.Wgs84
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLEncoder
import java.util.Locale
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runInterruptible
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

internal enum class NearbyLookupIssue { KEY_REQUIRED, ACCESS_DENIED, QUOTA, NETWORK, BAD_RESPONSE }

internal class NearbyLookupException(val issue: NearbyLookupIssue) : Exception(issue.name)

/** Key and bounds travel only to the documented HTTPS endpoint. */
internal class OpenCellIdClient(
    private val get: (URI) -> String = ::fetchOpenCellId,
) {
    suspend fun cells(area: NearbyCellArea, key: String): List<NearbyCellRecord> {
        if (key.isBlank()) throw NearbyLookupException(NearbyLookupIssue.KEY_REQUIRED)
        val rows = mutableListOf<NearbyCellRecord>()
        for (type in listOf(CellType.LTE, CellType.NR)) {
            for (bounds in area.queryBounds()) {
                currentCoroutineContext().ensureActive()
                val uri = buildRequest(bounds, type, key)
                val body = runInterruptible { get(uri) }
                rows += decode(body, bounds, type)
            }
        }
        return rows.sortedWith(compareBy<NearbyCellRecord> {
            EnvironmentReplayPolicy.distanceMeters(area.center, it.position)
        }.thenByDescending { it.samples }.thenBy { it.cell.nearbyId() })
            .distinctBy { it.cell.nearbyId() }
            .groupBy { it.cell.type }.values.flatMap { it.take(MAX_STORED_PER_RADIO) }
    }

    companion object {
        const val MAX_STORED_PER_RADIO = 96
        private const val PAGE_SIZE = 500

        private fun buildRequest(bounds: NearbyCellArea.Bounds, type: CellType, key: String): URI {
            val box = listOf(bounds.south, bounds.west, bounds.north, bounds.east)
                .joinToString(",") { String.format(Locale.ROOT, "%.5f", it) }
            val encodedKey = URLEncoder.encode(key, Charsets.UTF_8.name())
            return URI("https://opencellid.org/cell/getInArea?BBOX=$box&radio=${type.name}" +
                "&limit=$PAGE_SIZE&format=json&key=$encodedKey")
        }

        internal fun decode(body: String, bounds: NearbyCellArea.Bounds, type: CellType): List<NearbyCellRecord> {
            val root = runCatching { Json.parseToJsonElement(body) as JsonObject }.getOrNull()
                ?: throw NearbyLookupException(NearbyLookupIssue.BAD_RESPONSE)
            val rows = root["cells"] as? JsonArray
            if (rows == null && root["count"].value()?.toIntOrNull() == 0) return emptyList()
            if (rows == null || rows.size > PAGE_SIZE) throw NearbyLookupException(NearbyLookupIssue.BAD_RESPONSE)
            val decoded = rows.mapNotNull { row ->
                runCatching { (row as JsonObject).toRecord(type) }.getOrNull()
            }
            if (rows.isNotEmpty() && decoded.isEmpty()) throw NearbyLookupException(NearbyLookupIssue.BAD_RESPONSE)
            return decoded.filter { it.position in bounds }
        }

        private fun JsonObject.toRecord(type: CellType): NearbyCellRecord {
            val returnedRadio = get("radio").value()
            require(returnedRadio == null || returnedRadio.equals(type.name, ignoreCase = true))
            val mcc = get("mcc").value()!!.toInt()
            val mncText = get("mnc").value()!!
            val mnc = mncText.toInt()
            val carrier = CarrierPresetCatalog.forNetwork(mcc, mnc)
            // Numeric MNC values can lose leading zeroes. Prefer a supplied width or a known PLMN.
            val digits = when {
                mncText.length == 3 -> 3
                mncText.length == 2 && mncText.startsWith('0') -> 2
                carrier != null -> carrier.mncDigits
                mcc in 310..316 || mcc == 302 || mcc == 334 -> 3
                else -> 2
            }
            val cell = CellTower(type = type, mcc = mcc, mnc = mnc,
                areaCode = (get("tac").value()?.toIntOrNull() ?: get("lac").value()!!.toInt()),
                cellId = get("cellid").value()!!.toLong(),
                pci = get("pci").value()?.toIntOrNull()
                    ?.takeIf { it in 0..(if (type == CellType.NR) CellTower.MAX_NR_PCI else CellTower.MAX_LTE_PCI) },
                rsrp = if (type == CellType.NR) -100 else -95,
                mncDigits = digits, operatorName = carrier?.operatorName)
            return NearbyCellRecord(cell, Wgs84(get("lat").value()!!.toDouble(), get("lon").value()!!.toDouble()),
                samples = get("samples").value()?.toIntOrNull()?.coerceAtLeast(0) ?: 0)
        }

        private fun kotlinx.serialization.json.JsonElement?.value() =
            (this as? JsonPrimitive)?.contentOrNull
    }
}

private fun fetchOpenCellId(uri: URI): String {
    val connection = uri.toURL().openConnection() as HttpURLConnection
    try {
        connection.instanceFollowRedirects = false
        connection.connectTimeout = 5_000
        connection.readTimeout = 5_000
        connection.setRequestProperty("Accept", "application/json")
        connection.setRequestProperty("User-Agent", "Portal (https://github.com/Lecheeel/Portal)")
        when (connection.responseCode) {
            200 -> Unit
            400, 422 -> throw NearbyLookupException(NearbyLookupIssue.BAD_RESPONSE)
            401, 403 -> throw NearbyLookupException(NearbyLookupIssue.ACCESS_DENIED)
            429 -> throw NearbyLookupException(NearbyLookupIssue.QUOTA)
            else -> throw NearbyLookupException(NearbyLookupIssue.NETWORK)
        }
        return connection.inputStream.use { input ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(8_192)
            val deadline = System.nanoTime() + 10_000_000_000L
            while (true) {
                if (System.nanoTime() >= deadline) throw NearbyLookupException(NearbyLookupIssue.NETWORK)
                val count = input.read(buffer)
                if (count < 0) break
                if (output.size() + count > 512 * 1024) throw NearbyLookupException(NearbyLookupIssue.BAD_RESPONSE)
                output.write(buffer, 0, count)
            }
            output.toString(Charsets.UTF_8.name())
        }
    } finally {
        connection.disconnect()
    }
}
