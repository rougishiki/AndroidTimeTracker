package com.timetrack.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class TagNamesTest {
    @Test
    fun `imports old comma-separated tags and deduplicates case variants`() {
        val names = TagNames.parse(" 生活，运动, , Work, work, 生活")
        assertEquals(listOf("生活", "运动", "Work"), names)
        assertEquals("生活, 运动, Work", TagNames.encode(names + "WORK"))
        assertFalse(TagNames.valid("生活，运动"))
    }
}
