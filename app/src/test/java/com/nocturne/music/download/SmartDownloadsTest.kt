package com.nocturne.music.download

import org.junit.Assert.assertEquals
import org.junit.Test

class SmartDownloadsTest {

    @Test
    fun `downloads missing top tracks up to limit`() {
        val plan = planSmartDownloadSync(
            rankedIds = listOf("a", "b", "c", "d", "e"),
            limit = 3,
            savedIds = setOf("b"),
            autoManagedIds = emptySet(),
        )
        assertEquals(listOf("a", "c"), plan.toDownload)
        assertEquals(emptyList<String>(), plan.toPrune)
        assertEquals(emptySet<String>(), plan.retainedManaged)
    }

    @Test
    fun `prunes only auto managed tracks that drop out of top N`() {
        val plan = planSmartDownloadSync(
            rankedIds = listOf("d", "e", "f"),
            limit = 2,
            savedIds = setOf("manual_1", "auto_old", "d"),
            autoManagedIds = setOf("auto_old", "d"),
        )
        assertEquals(listOf("e"), plan.toDownload)
        assertEquals(listOf("auto_old"), plan.toPrune)
        assertEquals(setOf("d"), plan.retainedManaged)
    }

    @Test
    fun `shrinking limit prunes excess auto managed tracks while preserving manual downloads`() {
        val plan = planSmartDownloadSync(
            rankedIds = listOf("t1", "t2", "t3", "t4"),
            limit = 2,
            savedIds = setOf("t1", "t2", "t3", "t4"),
            autoManagedIds = setOf("t2", "t3"),
        )
        assertEquals(emptyList<String>(), plan.toDownload)
        assertEquals(listOf("t3"), plan.toPrune)
        assertEquals(setOf("t2"), plan.retainedManaged)
    }

    @Test
    fun `ignores local tracks and duplicates`() {
        val plan = planSmartDownloadSync(
            rankedIds = listOf("local:123", "x", "x", "y", "z"),
            limit = 2,
            savedIds = emptySet(),
            autoManagedIds = emptySet(),
        )
        assertEquals(listOf("x", "y"), plan.toDownload)
        assertEquals(emptyList<String>(), plan.toPrune)
    }
}
