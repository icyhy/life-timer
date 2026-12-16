package org.lifetimer.app

import org.junit.Assert.*
import org.junit.Test

class FamilyBehaviorTest {
    private val painting=FamilyWork("opaque","渡口","dream","1998 年夏天",1998,1998,"1".repeat(64))
    private val paired=FamilyState("paired","old-link","小岚","",emptyList(),listOf(painting))

    @Test fun scenePrecisionIsNotCreationDate() {
        for(label in listOf("1998 年夏天","1998-07","1998-07-12")) assertEquals(1998 to 1998,familyYears(label))
        assertEquals(1995 to 2001,familyYears("1995–2001")); assertEquals(1 to 9,familyYears("1 至 9 年"))
        assertEquals(0 to 0,familyYears("小学时")); assertEquals(0 to 0,familyYears("某年夏天"))
        assertTrue(painting.copy(start=1996,end=1998).visible(1997,false)); assertFalse(painting.visible(1997,false))
        assertTrue(painting.copy(start=0,end=0).visible(1997,true)); assertFalse(painting.visible(1998,true))
    }

    @Test fun onlyExactWorkInCurrentLaneAndLinkCanBeDisplayedBeforeRequestDeadline() {
        val grant=FamilyGrant(paired,familyDeadline(1_000L))
        assertTrue(grant.permits("old-link",painting,false,30_999L)); assertFalse(grant.permits("old-link",painting,false,31_000L))
        assertFalse(grant.permits("other-link",painting,false,1_001L)); assertFalse(grant.permits("old-link",painting,true,1_001L))
        assertFalse(grant.permits("old-link",painting.copy(sha256="2".repeat(64)),false,1_001L))
        assertFalse(grant.copy(state=paired.copy(received=emptyList())).permits("old-link",painting,false,1_001L))
    }

    @Test fun retryRequiresSameLinkAndUnchangedActiveReceipt() {
        val draft=FamilyDraft("old-link",painting,"AQ==","version",2,"0".repeat(64))
        assertEquals(PendingStatus.RETRY,draft.status(paired)); assertEquals(PendingStatus.CONFIRMED,draft.status(paired.copy(sent=listOf(painting))))
        assertEquals(PendingStatus.OBSOLETE,draft.status(paired.copy(link="new-link"))); assertEquals(PendingStatus.OBSOLETE,draft.status(paired.copy(status="none")))
        assertThrows(IllegalArgumentException::class.java) { draft.status(paired.copy(sent=listOf(painting.copy(title="不是原来的标题")))) }
    }

    @Test fun chineseAndSupplementaryCharactersAreCountedAsCharacters() {
        assertTrue(familyText("🚢".repeat(24),24)); assertFalse(familyText("🚢".repeat(25),24)); assertFalse(familyText("  ",24))
        assertEquals("梦想 · AI 画作",painting.label); assertEquals("回忆 · AI 画作",painting.copy(kind="memory").label)
    }
}
