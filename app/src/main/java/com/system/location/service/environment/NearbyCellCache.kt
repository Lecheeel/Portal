package com.system.location.service.environment

import com.system.location.service.core.environment.NearbyCellArea
import com.system.location.service.core.environment.NearbyCellRecord
import com.system.location.service.data.persistence.AtomicDocumentStore
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

internal class NearbyCellCache(private val directory: File) {
    @Serializable
    data class Entry(val fetchedAt: Long, val records: List<NearbyCellRecord>) {
        init { require(records.size <= OpenCellIdClient.MAX_STORED_PER_RADIO * 2) }

        fun fresh(now: Long): Boolean =
            now - fetchedAt in 0 until if (records.isEmpty()) EMPTY_TTL else RECORD_TTL
    }

    @Synchronized
    fun read(area: NearbyCellArea, now: Long): Entry? = runCatching {
        store(area).read()?.let { Json.decodeFromString(Entry.serializer(), it) }
            ?.takeIf { now - it.fetchedAt in 0 until STALE_TTL }
    }.getOrNull()

    @Synchronized
    fun save(area: NearbyCellArea, now: Long, rows: List<NearbyCellRecord>) {
        val entry = Entry(now, rows)
        check(directory.isDirectory || directory.mkdirs()) { "Cell cache directory unavailable" }
        store(area).writeAtomically(Json.encodeToString(Entry.serializer(), entry))
        directory.listFiles { file -> file.isFile && file.name.matches(AREA_FILE) }
            ?.sortedByDescending { it.lastModified() }?.drop(MAX_AREAS)?.forEach { it.delete() }
    }

    private fun store(area: NearbyCellArea) =
        AtomicDocumentStore(File(directory, "${area.row}-${area.column}.json"))

    companion object {
        const val DIRECTORY_NAME = "nearby-cells-v2"
        private const val MAX_AREAS = 128
        private val AREA_FILE = Regex("[0-9]+-[0-9]+\\.json")
        private val RECORD_TTL = TimeUnit.DAYS.toMillis(7)
        private val EMPTY_TTL = TimeUnit.HOURS.toMillis(6)
        private val STALE_TTL = TimeUnit.DAYS.toMillis(30)
    }
}
