package io.github.dansparker.coasthint.ui

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class FormatTest {
    @Test
    fun `small databases keep one decimal`() {
        assertEquals("0,5", megabytes(491_520))
        assertEquals("9,9", megabytes(9_900_000))
        assertEquals("118", megabytes(118_000_000))
    }
}
