package dev.tvlimiter.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProfileLinksTest {
    private val ana = TubeGuardChild("c1", "Ana")
    private val ben = TubeGuardChild("c2", "Ben")
    private val kids = Profiles.defaultProfile()
    private val sam = Profile("a1", "Sam", AgeBand.OLDER, tubeGuardChildId = "c2", linkChosen = true)

    @Test
    fun `a profile reports for the child it is linked to`() {
        assertEquals(ben, ProfileLinks.linkedChild(sam, listOf(ana, ben)))
        assertEquals("c2", ProfileLinks.childIdFor("a1", listOf(kids, sam), listOf(ana, ben)))
    }

    @Test
    fun `a profile with no link reports for no child`() {
        assertNull(ProfileLinks.childIdFor(Profiles.DEFAULT_ID, listOf(kids, sam), listOf(ana, ben)))
    }

    @Test
    fun `no profile active reports for no child`() {
        assertNull(ProfileLinks.childIdFor(null, listOf(kids, sam), listOf(ana, ben)))
        assertNull(ProfileLinks.childIdFor("gone", listOf(kids, sam), listOf(ana, ben)))
    }

    @Test
    fun `a child removed from the TV leaves the profile not linked`() {
        assertNull(ProfileLinks.linkedChild(sam, listOf(ana)))
        assertNull(ProfileLinks.childIdFor("a1", listOf(kids, sam), listOf(ana)))
    }

    @Test
    fun `the only profile links to the only child`() {
        assertEquals(kids.copy(tubeGuardChildId = "c1"), ProfileLinks.autoLinked(listOf(kids), listOf(ana)))
    }

    @Test
    fun `no automatic link with several profiles, several children, or a choice already made`() {
        assertNull(ProfileLinks.autoLinked(listOf(kids, sam), listOf(ana)))
        assertNull(ProfileLinks.autoLinked(listOf(kids), listOf(ana, ben)))
        assertNull(ProfileLinks.autoLinked(listOf(kids), emptyList()))
        assertNull(ProfileLinks.autoLinked(listOf(kids.copy(linkChosen = true)), listOf(ana)))
        assertNull(ProfileLinks.autoLinked(listOf(kids.copy(tubeGuardChildId = "c1")), listOf(ana)))
    }

    @Test
    fun `the only profile links again to the only child when its earlier child was removed`() {
        val relinked = ProfileLinks.autoLinked(listOf(kids.copy(tubeGuardChildId = "gone")), listOf(ben))
        assertEquals("c2", relinked?.tubeGuardChildId)
    }

    @Test
    fun `a child's name becomes the profile name, trimmed`() {
        assertEquals("Mia", ProfileLinks.nameFor("  Mia "))
    }

    @Test
    fun `the profile name stops at 20 characters`() {
        assertEquals("a".repeat(20), ProfileLinks.nameFor("a".repeat(20)))
        assertEquals("a".repeat(20), ProfileLinks.nameFor("a".repeat(30)))
        assertEquals("Anastasia Maria Jose", ProfileLinks.nameFor("Anastasia Maria Josephine Smith"))
    }

    @Test
    fun `the profile name is trimmed again after the cut`() {
        assertEquals("a".repeat(19), ProfileLinks.nameFor("a".repeat(19) + " bbb"))
    }

    @Test
    fun `the profile name never ends in half of a surrogate pair`() {
        assertEquals("a".repeat(19), ProfileLinks.nameFor("a".repeat(19) + "\uD83D\uDE00"))
        assertEquals("a".repeat(18) + "\uD83D\uDE00", ProfileLinks.nameFor("a".repeat(18) + "\uD83D\uDE00"))
    }

    @Test
    fun `a blank child name gives no profile name`() {
        assertNull(ProfileLinks.nameFor(""))
        assertNull(ProfileLinks.nameFor("   "))
    }

    @Test
    fun `linked profiles are renamed to their child`() {
        val renamed = ProfileLinks.withChildNames(listOf(kids, sam), listOf(ana, ben))
        assertEquals(listOf(sam.copy(name = "Ben")), renamed)
    }

    @Test
    fun `an unlinked profile keeps its name`() {
        assertEquals(emptyList<Profile>(), ProfileLinks.withChildNames(listOf(kids), listOf(ana, ben)))
    }

    @Test
    fun `a profile whose child is not listed keeps its name`() {
        assertEquals(emptyList<Profile>(), ProfileLinks.withChildNames(listOf(sam), listOf(ana)))
    }

    @Test
    fun `a profile that already has its child's name is left out`() {
        assertEquals(emptyList<Profile>(), ProfileLinks.withChildNames(listOf(sam.copy(name = "Ben")), listOf(ben)))
    }

    @Test
    fun `a long child name gives a 20 character profile name`() {
        val long = TubeGuardChild("c3", "Anastasia Maria Josephine Smith")
        val renamed = ProfileLinks.withChildNames(listOf(sam.copy(tubeGuardChildId = "c3")), listOf(long))
        assertEquals("Anastasia Maria Jose", renamed.single().name)
    }

    @Test
    fun `a blank child name leaves the profile name alone`() {
        val blank = TubeGuardChild("c3", "   ")
        assertEquals(emptyList<Profile>(), ProfileLinks.withChildNames(listOf(sam.copy(tubeGuardChildId = "c3")), listOf(blank)))
    }
}
