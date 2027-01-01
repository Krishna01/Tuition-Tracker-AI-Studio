package com.example

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Step4MultiTutorUiLogicTest {

    private fun ownerUser() = User(
        id = "u_owner",
        name = "Owner",
        role = "TEACHER",
        tuitionId = "t1",
        tuitionRole = "OWNER"
    )

    private fun supportingUser() = User(
        id = "u_sub",
        name = "Helper",
        role = "TEACHER",
        tuitionId = "t1",
        tuitionRole = "TEACHER"
    )

    private fun parentUser() = User(
        id = "u_parent",
        name = "Parent",
        role = "PARENT",
        tuitionId = "t1",
        tuitionRole = "PARENT"
    )

    @Test
    fun roleExtensions_distinguishOwnerSupportingAndParent() {
        val owner = ownerUser()
        val supporting = supportingUser()
        val parent = parentUser()

        assertTrue(owner.isOwner())
        assertFalse(owner.isSupportingTeacher())
        assertTrue(owner.isStaff())

        assertFalse(supporting.isOwner())
        assertTrue(supporting.isSupportingTeacher())
        assertTrue(supporting.isStaff())

        assertFalse(parent.isOwner())
        assertFalse(parent.isSupportingTeacher())
        assertFalse(parent.isStaff())
    }

    @Test
    fun validateCreateTuition_requiresNameTuitionNameAndResponsibilityCheckbox() {
        assertEquals(
            CreateTuitionError.EMPTY_NAME,
            validateCreateTuition("   ", "Sunrise Tuition", responsibilityAccepted = true)
        )
        assertEquals(
            CreateTuitionError.EMPTY_TUITION_NAME,
            validateCreateTuition("Ravi", "   ", responsibilityAccepted = true)
        )
        assertEquals(
            CreateTuitionError.RESPONSIBILITY_NOT_ACCEPTED,
            validateCreateTuition("Ravi", "Sunrise Tuition", responsibilityAccepted = false)
        )
        assertNull(
            validateCreateTuition("Ravi", "Sunrise Tuition", responsibilityAccepted = true)
        )
    }

    @Test
    fun validateTeacherInviteEmail_normalizesAndRejectsInvalidOrSelfInvite() {
        assertEquals("helper@example.com", normalizeInviteEmail("  Helper@Example.COM  "))
        assertEquals(
            InviteEmailError.EMPTY,
            validateTeacherInviteEmail("   ", "owner@example.com")
        )
        assertEquals(
            InviteEmailError.INVALID_FORMAT,
            validateTeacherInviteEmail("not-an-email", "owner@example.com")
        )
        assertEquals(
            InviteEmailError.SELF_INVITE,
            validateTeacherInviteEmail("  OWNER@Example.com ", "owner@example.com")
        )
        assertNull(
            validateTeacherInviteEmail("  Helper@Example.COM ", "owner@example.com")
        )
    }

    @Test
    fun isNavAllowedForUser_enforcesOwnerOnlyAndPreservesParentFees() {
        val owner = ownerUser()
        val supporting = supportingUser()
        val parent = parentUser()

        // Owner can access all staff/owner routes, not parent-only profile
        for (route in listOf(
            "dashboard", "students", "studentForm", "studentView",
            "attendance", "holidays", "presence", "progress",
            "fees", "homework", "chat", "announcements",
            "team", "payment", "export"
        )) {
            assertTrue("Owner should access $route", isNavAllowedForUser(route, owner))
        }
        assertFalse(isNavAllowedForUser("profile", owner))

        // Supporting teacher blocked from owner-only actions, allowed day-to-day + read-only studentView + team
        for (route in listOf("fees", "payment", "export", "studentForm", "profile")) {
            assertFalse("Supporting teacher must NOT access $route", isNavAllowedForUser(route, supporting))
        }
        for (route in listOf(
            "dashboard", "students", "studentView", "attendance",
            "holidays", "presence", "progress", "homework",
            "chat", "announcements", "team"
        )) {
            assertTrue("Supporting teacher should access $route", isNavAllowedForUser(route, supporting))
        }

        // Parent can still access fees and profile, blocked from staff routes
        assertTrue("Parent MUST still access fees", isNavAllowedForUser("fees", parent))
        assertTrue(isNavAllowedForUser("profile", parent))
        assertTrue(isNavAllowedForUser("dashboard", parent))
        for (route in listOf("students", "studentForm", "studentView", "team", "payment", "export")) {
            assertFalse("Parent must NOT access $route", isNavAllowedForUser(route, parent))
        }
    }

    @Test
    fun declinedInvitePrefKey_isScopedByUidAndTrimmedTuitionId() {
        assertEquals(
            "declined_invite_uid123_tuitionA",
            declinedInvitePrefKey("uid123", "  tuitionA  ")
        )
    }

    @Test
    fun roleLabelRes_mapsEveryRoleToExpectedStringResource() {
        assertEquals(R.string.role_owner, roleLabelRes("OWNER"))
        assertEquals(R.string.role_supporting_teacher, roleLabelRes("TEACHER"))
        assertEquals(R.string.role_parent, roleLabelRes("PARENT"))
        assertEquals(R.string.role_parent, roleLabelRes(""))
    }
}
