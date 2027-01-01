package com.example

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Step5MultiTuitionParentTest {

    @Test
    fun normalizeParentCode_stripsSpacesAndUppercases() {
        assertEquals("ABCD1234", normalizeParentCode("  ab cd-1234  "))
        assertEquals("XY9Z0011", normalizeParentCode("xy9z_0011"))
        assertEquals("", normalizeParentCode(" --- "))
    }

    @Test
    fun validateParentSetup_requiresName8CharCodeAndConsentCheckboxes() {
        assertEquals(
            ParentCodeError.EMPTY_NAME,
            validateParentSetup("   ", "ABCD1234", adultConfirmed = true, consentAccepted = true)
        )
        assertEquals(
            ParentCodeError.INVALID_FORMAT,
            validateParentSetup("Meera", "ABCD123", adultConfirmed = true, consentAccepted = true)
        )
        assertEquals(
            ParentCodeError.CONSENT_NOT_ACCEPTED,
            validateParentSetup("Meera", "ABCD1234", adultConfirmed = false, consentAccepted = true)
        )
        assertEquals(
            ParentCodeError.CONSENT_NOT_ACCEPTED,
            validateParentSetup("Meera", "ABCD1234", adultConfirmed = true, consentAccepted = false)
        )
        assertNull(
            validateParentSetup("Meera", "ab cd 1234", adultConfirmed = true, consentAccepted = true)
        )
    }

    @Test
    fun classifyParentCodeSnapshot_handlesWrongRevokedUsedAlreadyLinkedAndValid() {
        assertEquals(
            ParentCodeCheckResult.Invalid(ParentCodeError.WRONG_CODE),
            classifyParentCodeSnapshot(
                exists = false,
                active = true,
                used = false,
                type = "PARENT",
                tuitionId = "tA",
                studentId = "s1",
                alreadyLinkedInTuition = emptySet()
            )
        )
        assertEquals(
            ParentCodeCheckResult.Invalid(ParentCodeError.ALREADY_USED),
            classifyParentCodeSnapshot(
                exists = true,
                active = true,
                used = true,
                type = "PARENT",
                tuitionId = "tA",
                studentId = "s1",
                alreadyLinkedInTuition = emptySet()
            )
        )
        assertEquals(
            ParentCodeCheckResult.Invalid(ParentCodeError.REVOKED),
            classifyParentCodeSnapshot(
                exists = true,
                active = false,
                used = false,
                type = "PARENT",
                tuitionId = "tA",
                studentId = "s1",
                alreadyLinkedInTuition = emptySet()
            )
        )
        assertEquals(
            ParentCodeCheckResult.Invalid(ParentCodeError.WRONG_CODE),
            classifyParentCodeSnapshot(
                exists = true,
                active = true,
                used = false,
                type = "TEACHER",
                tuitionId = "tA",
                studentId = "s1",
                alreadyLinkedInTuition = emptySet()
            )
        )
        assertEquals(
            ParentCodeCheckResult.Invalid(ParentCodeError.WRONG_CODE),
            classifyParentCodeSnapshot(
                exists = true,
                active = true,
                used = false,
                type = "PARENT",
                tuitionId = "   ",
                studentId = "s1",
                alreadyLinkedInTuition = emptySet()
            )
        )
        assertEquals(
            ParentCodeCheckResult.Invalid(ParentCodeError.ALREADY_USED),
            classifyParentCodeSnapshot(
                exists = true,
                active = true,
                used = false,
                type = "PARENT",
                tuitionId = "tA",
                studentId = "s1",
                alreadyLinkedInTuition = setOf("s1")
            )
        )
        assertEquals(
            ParentCodeCheckResult.Valid(tuitionId = " tA ".trim(), studentId = "s2"),
            classifyParentCodeSnapshot(
                exists = true,
                active = true,
                used = false,
                type = "PARENT",
                tuitionId = " tA ",
                studentId = " s2 ",
                alreadyLinkedInTuition = setOf("s1")
            )
        )
    }

    @Test
    fun mapParentCodeException_andErrorMessageRes_mapDistinctResources() {
        assertEquals(ParentCodeError.REVOKED, mapParentCodeException(isPermissionDenied = true))
        assertEquals(ParentCodeError.WRONG_CODE, mapParentCodeException(isPermissionDenied = false))

        assertEquals(R.string.err_code_not_found, parentCodeErrorMessageRes(ParentCodeError.WRONG_CODE))
        assertEquals(R.string.err_code_revoked, parentCodeErrorMessageRes(ParentCodeError.REVOKED))
        assertEquals(R.string.err_code_already_used, parentCodeErrorMessageRes(ParentCodeError.ALREADY_USED))
        assertEquals(R.string.err_code_tuition_unavailable, parentCodeErrorMessageRes(ParentCodeError.TUITION_UNAVAILABLE))
        assertEquals(R.string.parent_consent_err_required, parentCodeErrorMessageRes(ParentCodeError.CONSENT_NOT_ACCEPTED))
        assertEquals(R.string.err_max_children, parentCodeErrorMessageRes(ParentCodeError.MAX_CHILDREN_IN_TUITION))
        assertEquals(R.string.err_max_children_total, parentCodeErrorMessageRes(ParentCodeError.MAX_CHILDREN_TOTAL))
    }

    @Test
    fun parentAccessPayloads_includeConsentFlagsTimestampAndVersion() {
        val sentinel = "SERVER_TS"
        val created = buildParentAccessCreatePayload(
            studentId = "stuA1",
            code = "CODEA111",
            consentVersion = CONSENT_VERSION_TESTING,
            consentAt = sentinel
        )
        assertEquals(listOf("stuA1"), created["studentIds"])
        assertEquals("CODEA111", created["lastCode"])
        assertEquals(true, created["adultConfirmed"])
        assertEquals(true, created["consentAccepted"])
        assertEquals(sentinel, created["consentAt"])
        assertEquals(CONSENT_VERSION_TESTING, created["consentVersion"])

        val updated = buildParentAccessAddChildPayload(
            nextStudentIds = listOf("stuA1", "stuA2"),
            code = "CODEA222",
            consentVersion = CONSENT_VERSION_TESTING,
            consentAt = sentinel
        )
        assertEquals(listOf("stuA1", "stuA2"), updated["studentIds"])
        assertEquals("CODEA222", updated["lastCode"])
        assertEquals(sentinel, updated["consentAt"])
        assertEquals(CONSENT_VERSION_TESTING, updated["consentVersion"])
        assertEquals(setOf("studentIds", "lastCode", "consentAt", "consentVersion"), updated.keys)
    }

    @Test
    fun buildUnavailableTuitionGroups_flagsRevokedOrDeletedTuitionsOnly() {
        val links = listOf(
            ChildLink(tuitionId = "tActive", studentId = "s1"),
            ChildLink(tuitionId = "tRevoked", studentId = "s2"),
            ChildLink(tuitionId = "tRevoked", studentId = "s3"),
            ChildLink(tuitionId = "  ", studentId = "s4"),
            ChildLink(tuitionId = "tDeleted", studentId = "s5")
        )
        val unavailable = buildUnavailableTuitionGroups(
            profileChildLinks = links,
            loadedTuitionIds = setOf("tActive")
        )
        assertEquals(listOf("tRevoked", "tDeleted"), unavailable.map { it.tuitionId })
        assertTrue(unavailable.all { it.unavailable && it.children.isEmpty() })
    }

    @Test
    fun notificationScheduler_uses60MinuteInterval() {
        assertEquals(60L, NotificationScheduler.INTERVAL_MINUTES)
    }

    @Test
    fun runTuitionChecks_revokedOrDeletedTuitionDoesNotStopOthersOrTriggerRetry() = runBlocking {
        val alertA = AlertItem(key = "tA:1", title = "A", body = "New note", eventTimeMs = 100L)
        val alertC = AlertItem(key = "tC:2", title = "C", body = "Fee recorded", eventTimeMs = 200L)
        val checked = mutableListOf<String>()

        val summary = runTuitionChecks(listOf("tA", "tRevoked", "tDeleted", "tC")) { tid ->
            checked += tid
            when (tid) {
                "tA" -> SingleTuitionOutcome.Ok(listOf(alertA))
                "tRevoked", "tDeleted" -> SingleTuitionOutcome.SkippedUnavailable
                "tC" -> SingleTuitionOutcome.Ok(listOf(alertC))
                else -> error("Unexpected $tid")
            }
        }

        assertEquals(listOf("tA", "tRevoked", "tDeleted", "tC"), checked)
        assertEquals(listOf(alertA, alertC), summary.alerts)
        assertEquals(listOf("tRevoked", "tDeleted"), summary.skippedUnavailableIds)
        assertTrue(summary.transientFailedIds.isEmpty())
        assertFalse(summary.shouldRetry)
    }

    @Test
    fun runTuitionChecks_transientFailureSetsRetryWhileDeliveringHealthyAlerts() = runBlocking {
        val alertB = AlertItem(key = "tB:1", title = "B", body = "HW", eventTimeMs = 300L)

        val summary = runTuitionChecks(listOf("tTransient", "tB")) { tid ->
            when (tid) {
                "tTransient" -> SingleTuitionOutcome.TransientFailure
                "tB" -> SingleTuitionOutcome.Ok(listOf(alertB))
                else -> error("Unexpected $tid")
            }
        }

        assertEquals(listOf(alertB), summary.alerts)
        assertEquals(listOf("tTransient"), summary.transientFailedIds)
        assertTrue(summary.skippedUnavailableIds.isEmpty())
        assertTrue(summary.shouldRetry)
    }
}
