package dev.jsvendsli.doq

import dev.jsvendsli.doq.data.Step
import dev.jsvendsli.doq.ui.appendStep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class StepEditorTest {
    private val steps = listOf(Step("first", "Draft", done = true))

    @Test fun saveIncludesPendingTextAndKeepsExistingProgress() {
        val saved = appendStep(steps, "  send draft  ")
        assertEquals(steps.first(), saved.first())
        assertEquals("Send draft", saved.last().title)
        assertNotEquals(saved.first().id, saved.last().id)
    }

    @Test fun saveAfterEnterDoesNotAppendAnotherStep() {
        val entered = appendStep(steps, "Send draft")
        assertEquals(entered, appendStep(entered, "  "))
    }
}
