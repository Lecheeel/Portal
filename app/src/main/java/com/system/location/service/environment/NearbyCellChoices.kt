package com.system.location.service.environment

import com.system.location.service.core.carrier.CarrierNrCellSource
import com.system.location.service.core.environment.CellTower
import com.system.location.service.core.environment.CellType
import com.system.location.service.core.environment.EnvironmentReplayPolicy
import com.system.location.service.core.environment.NearbyCellArea
import com.system.location.service.core.environment.NearbyCellRecord
import com.system.location.service.core.environment.NearbyCellSnapshot
import com.system.location.service.core.environment.nearbyId
import com.system.location.service.core.geo.Wgs84

internal data class NearbyCellChoice(val cell: CellTower, val distanceMeters: Int? = null) {
    val modeled get() = distanceMeters == null
    val id get() = if (modeled) "modeled:${cell.nearbyId()}" else cell.nearbyId()
}

internal object NearbyCellChoices {
    fun list(area: NearbyCellArea, point: Wgs84, records: List<NearbyCellRecord>,
        supplementNr: Boolean): List<NearbyCellChoice> {
        val distanceSorted = records.map {
            NearbyCellChoice(it.cell, EnvironmentReplayPolicy.distanceMeters(point, it.position).toInt())
        }.filter { requireNotNull(it.distanceMeters) <= 3_000 }.sortedBy { it.distanceMeters }
        val realNr = distanceSorted.filter { it.cell.type == CellType.NR }
        val lte = distanceSorted.filter { it.cell.type == CellType.LTE }
        val visible = (lte.take(24) + realNr.take(24)).sortedBy { it.distanceMeters }
        val anchor = lte.firstOrNull()?.cell
        if (!supplementNr || realNr.size >= 2 || anchor == null) return visible

        // Simulation defaults only. The cell database does not identify deployed NR bands.
        val band = when {
            anchor.mcc in 310..316 || anchor.mcc in 440..441 -> 77
            anchor.mcc == 460 && anchor.mnc in setOf(0, 2, 7) -> 41
            else -> 78
        }
        val synthesized = CarrierNrCellSource.fromNearbyLte(area.center,
            0x4E525F5341L, anchor, lte.map { it.cell }, band)
            .map { NearbyCellChoice(it) }
        return visible + synthesized
    }

    fun auto(choices: List<NearbyCellChoice>, supplementNr: Boolean, previous: String?): NearbyCellChoice? {
        val real = choices.filterNot { it.modeled }
        val preferred = if (supplementNr) real.filter { it.cell.type == CellType.NR }
            .ifEmpty { choices.filter { it.modeled } }.ifEmpty { real } else real
        return preferred.firstOrNull { it.id == previous } ?: preferred.firstOrNull()
    }

    fun snapshot(area: NearbyCellArea, selected: NearbyCellChoice, choices: List<NearbyCellChoice>) =
        NearbyCellSnapshot.select(area, selected.cell, choices.filter { it.modeled == selected.modeled }.map { it.cell })
}
