package dev.tvlimiter.ui

import dev.tvlimiter.domain.AgeRange
import dev.tvlimiter.domain.FamilyChild
import dev.tvlimiter.ui.NewProfileChildStep.Choice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NewProfileChildStepTest {
    private val ana = FamilyChild("c1", "Ana", "7to9", onThisTv = true)
    private val ben = FamilyChild("c2", "Ben", "13plus", onThisTv = false)

    @Test
    fun `it offers every family child, then a new child, then not linking`() {
        val step = NewProfileChildStep(listOf(ana, ben))
        assertEquals(listOf("Ana", "Ben", "Add a new child", "Don't link"), step.options.map { it.label })
        assertEquals(listOf(Choice.Existing("c1"), Choice.Existing("c2"), Choice.NewChild, Choice.NotLinked), step.options.map { it.choice })
    }

    @Test
    fun `a child not on this TV is still offered`() {
        assertTrue(NewProfileChildStep(listOf(ben)).options.any { it.choice == Choice.Existing("c2") })
    }

    @Test
    fun `with no children only a new child or not linking are offered`() {
        assertEquals(listOf("Add a new child", "Don't link"), NewProfileChildStep(emptyList()).options.map { it.label })
    }

    @Test
    fun `a nameless child still has a label`() {
        assertEquals("Child", NewProfileChildStep(listOf(FamilyChild("c3", "  ", null, false))).options.first().label)
    }

    @Test
    fun `picking a child locks the name to the child's and starts on the child's age range`() {
        val draft = NewProfileChildStep(listOf(ana, ben)).draft(Choice.Existing("c2"))
        assertEquals("Ben", draft.name)
        assertTrue(draft.nameLocked)
        assertEquals(AgeRange.AGE_13_PLUS, draft.ageRange)
        assertEquals(ben, draft.child)
    }

    @Test
    fun `a long child name is cut to 20 characters`() {
        val long = FamilyChild("c3", "Anastasia Maria Josephine Smith", "under7", true)
        assertEquals("Anastasia Maria Jose", NewProfileChildStep(listOf(long)).draft(Choice.Existing("c3")).name)
    }

    @Test
    fun `a child with an unknown age setting starts with no age range`() {
        val odd = FamilyChild("c3", "Cy", "teen", true)
        assertNull(NewProfileChildStep(listOf(odd)).draft(Choice.Existing("c3")).ageRange)
    }

    @Test
    fun `a child with a blank name gets a plain name`() {
        assertEquals("Child", NewProfileChildStep(listOf(FamilyChild("c3", "  ", "under7", true))).draft(Choice.Existing("c3")).name)
    }

    @Test
    fun `a new child and not linking start with a name to type and no age range`() {
        val step = NewProfileChildStep(listOf(ana))
        for (choice in listOf(Choice.NewChild, Choice.NotLinked)) {
            val draft = step.draft(choice)
            assertEquals("", draft.name)
            assertFalse(draft.nameLocked)
            assertNull(draft.ageRange)
            assertNull(draft.child)
        }
    }

    @Test
    fun `a child that is no longer listed falls back to not linking`() {
        assertEquals(Choice.NotLinked, NewProfileChildStep(listOf(ana)).draft(Choice.Existing("gone")).choice)
    }
}
