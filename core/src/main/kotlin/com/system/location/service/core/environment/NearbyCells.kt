package com.system.location.service.core.environment

import com.system.location.service.core.geo.Wgs84
import kotlin.math.floor
import kotlinx.serialization.Serializable

/** A cache area and the area in which a published cell selection can be used. */
@Serializable
data class NearbyCellArea(val row: Int, val column: Int) {
    init {
        require(row in 0 until ROWS && column in 0 until COLUMNS)
    }

    val center: Wgs84 get() = Wgs84((row + 0.5) / TILES_PER_DEGREE - 90.0,
        (column + 0.5) / TILES_PER_DEGREE - 180.0)

    /** Include adjacent tiles so a user near a boundary can still choose nearby candidates. */
    fun queryBounds(): List<Bounds> {
        val south = (row - 1).coerceAtLeast(0).toDouble() / TILES_PER_DEGREE - 90.0
        val north = (row + 2).coerceAtMost(ROWS).toDouble() / TILES_PER_DEGREE - 90.0
        fun bounds(west: Int, east: Int) = Bounds(south,
            west.toDouble() / TILES_PER_DEGREE - 180.0, north,
            east.toDouble() / TILES_PER_DEGREE - 180.0)
        return when (column) {
            0 -> listOf(bounds(COLUMNS - 1, COLUMNS), bounds(0, 2))
            COLUMNS - 1 -> listOf(bounds(COLUMNS - 2, COLUMNS), bounds(0, 1))
            else -> listOf(bounds(column - 1, column + 2))
        }
    }

    data class Bounds(val south: Double, val west: Double, val north: Double, val east: Double) {
        operator fun contains(point: Wgs84): Boolean =
            point.latitude in south..north && point.longitude in west..east
    }

    companion object {
        private const val TILES_PER_DEGREE = 50
        private const val ROWS = 180 * TILES_PER_DEGREE
        private const val COLUMNS = 360 * TILES_PER_DEGREE

        fun at(point: Wgs84) = NearbyCellArea(
            floor((point.latitude + 90) * TILES_PER_DEGREE).toInt().coerceAtMost(ROWS - 1),
            if (point.longitude == 180.0) 0 else
                floor((point.longitude + 180) * TILES_PER_DEGREE).toInt().coerceAtMost(COLUMNS - 1),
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

    fun cellsAt(point: Wgs84): List<CellTower>? = cells.takeIf { NearbyCellArea.at(point) == area }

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
