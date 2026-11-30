package dev.tvlimiter.ui

import dev.tvlimiter.domain.AgeRange
import dev.tvlimiter.domain.FamilyChild
import dev.tvlimiter.domain.ProfileLinks

/**
 * The first step of adding a profile while the TV is connected to TubeGuard: who the profile is for. A parent picks
 * a child the family already has, adds a new child, or chooses not to link.
 */
class NewProfileChildStep(private val children: List<FamilyChild>) {
    sealed interface Choice {
        data class Existing(val childId: String) : Choice

        data object NewChild : Choice

        data object NotLinked : Choice
    }

    data class Option(val choice: Choice, val label: String)

    /** The family's children in the order TubeGuard lists them, then "Add a new child", then "Don't link". */
    val options: List<Option>
        get() = children.map { Option(Choice.Existing(it.id), it.name.trim().ifEmpty { "Child" }) } +
            Option(Choice.NewChild, ADD_NEW) +
            Option(Choice.NotLinked, DONT_LINK)

    /** What the profile form starts with after [choice]. */
    data class Draft(
        val choice: Choice,
        /** The profile's name: a linked child's name, cut the way TubeGuard cuts it, or empty to type one. */
        val name: String,
        /** True when the name comes from TubeGuard and can't be typed. */
        val nameLocked: Boolean,
        /** The age range to start on: an existing child's, or none for a parent to pick. */
        val ageRange: AgeRange?,
        /** The family child [choice] points at, or null. */
        val child: FamilyChild?,
    )

    fun draft(choice: Choice): Draft = when (choice) {
        is Choice.Existing -> {
            val child = children.firstOrNull { it.id == choice.childId } ?: return draft(Choice.NotLinked)
            Draft(choice, ProfileLinks.nameFor(child.name) ?: "Child", nameLocked = true, ageRange = child.ageRange, child = child)
        }
        Choice.NewChild, Choice.NotLinked -> Draft(choice, name = "", nameLocked = false, ageRange = null, child = null)
    }

    companion object {
        const val ADD_NEW = "Add a new child"
        const val DONT_LINK = "Don't link"
        const val TITLE = "Who is this profile for?"
        const val UNREACHABLE_NOTE = "Couldn't reach TubeGuard. You can link a child later in this profile."
        const val UPGRADE_TEXT = "Adding another child needs TubeGuard's paid plan. Scan to upgrade on your phone, then press Try again."
    }
}
