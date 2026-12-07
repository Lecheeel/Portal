package com.system.location.service.core.environment

import com.system.location.service.core.geo.Wgs84
import kotlin.math.floor
import kotlinx.serialization.Serializable

/** A cache area and the area in which a published cell selection can be used. */
@Serializable
data class NearbyCellArea(
    val row: Int,
    val column: Int,
    private val tilesPerDegree: Int = LEGACY_TILES_PER_DEGREE,
) {
    init {
        require(tilesPerDegree == TILES_PER_DEGREE || tilesPerDegree == LEGACY_TILES_PER_DEGREE)
        require(row in 0 until 180 * tilesPerDegree && column in 0 until 360 * tilesPerDegree)
    }

    val center: Wgs84 get() = Wgs84((row + 0.5) / tilesPerDegree - 90.0,
        (column + 0.5) / tilesPerDegree - 180.0)

    operator fun contains(point: Wgs84): Boolean = at(point, tilesPerDegree) == this

    /** Keep a margin around the tile while staying below OpenCelliD's 4 km² limit at the equator. */
    fun queryBounds(): List<Bounds> {
        require(tilesPerDegree == TILES_PER_DEGREE) { "Recompute the lookup area for a legacy tile" }
        val halfWidth = 0.5 / TILES_PER_DEGREE + QUERY_MARGIN_DEGREES
        val south = (center.latitude - halfWidth).coerceAtLeast(-90.0)
        val north = (center.latitude + halfWidth).coerceAtMost(90.0)
        val west = center.longitude - halfWidth
        val east = center.longitude + halfWidth
        fun bounds(west: Double, east: Double) = Bounds(south, west, north, east)
        return when {
            west < -180 -> listOf(bounds(west + 360.0, 180.0), bounds(-180.0, east))
            east > 180 -> listOf(bounds(west, 180.0), bounds(-180.0, east - 360.0))
            else -> listOf(bounds(west, east))
        }
    }

    data class Bounds(val south: Double, val west: Double, val north: Double, val east: Double) {
        operator fun contains(point: Wgs84): Boolean =
            point.latitude in south..north && point.longitude in west..east
    }

    companion object {
        private const val LEGACY_TILES_PER_DEGREE = 50
        private const val TILES_PER_DEGREE = 100
        private const val QUERY_MARGIN_DEGREES = 0.003

        fun at(point: Wgs84): NearbyCellArea = at(point, TILES_PER_DEGREE)

        private fun at(point: Wgs84, scale: Int) = NearbyCellArea(
            floor((point.latitude + 90) * scale).toInt().coerceAtMost(180 * scale - 1),
            if (point.longitude == 180.0) 0 else
                floor((point.longitude + 180) * scale).toInt().coerceAtMost(360 * scale - 1),
            scale,
        )
    }
}

/** Provider data before selecting a serving cell. The location is a provider estimate. */
@Serializable
data class NearbyCellRecord(val cell: CellTower, val position: Wgs84, val samples: Int = 0) {
    init {
        require(!cell.registered && cell.type in setOf(CellType.LTE, CellType.NR))
        require(samples >= 0)
    }
}

fun CellTower.nearbyId(): String = "${type.name}:$mcc:$mnc:$areaCode:$cellId"

/** A dedicated cellular snapshot; Wi-Fi, BLE and captured environment replay are independent. */
@Serializable
data class NearbyCellSnapshot(val area: NearbyCellArea, val cells: List<CellTower>) {
    init {
        require(cells.isNotEmpty() && cells.size <= MAX_CELLS)
        require(cells.first().registered && cells.drop(1).none { it.registered })
        require(cells.map { it.nearbyId() }.distinct().size == cells.size)
        val serving = cells.first()
        require(serving.type in setOf(CellType.LTE, CellType.NR) && serving.mncDigits != null)
        require(cells.all {
            it.type == serving.type && it.mcc == serving.mcc && it.mnc == serving.mnc &&
                it.mncDigits == serving.mncDigits
        })
    }

    fun cellsAt(point: Wgs84): List<CellTower>? = cells.takeIf { point in area }

    companion object {
        const val MAX_CELLS = 16

        fun select(area: NearbyCellArea, serving: CellTower, candidates: List<CellTower>): NearbyCellSnapshot {
            val neighbors = candidates.asSequence().filter {
                it.type == serving.type && it.mcc == serving.mcc && it.mnc == serving.mnc &&
                    it.mncDigits == serving.mncDigits && it.nearbyId() != serving.nearbyId()
            }.distinctBy { it.nearbyId() }.take(MAX_CELLS - 1).map { it.copy(registered = false) }.toList()
            return NearbyCellSnapshot(area, listOf(serving.copy(registered = true)) + neighbors)
        }
    }
}
