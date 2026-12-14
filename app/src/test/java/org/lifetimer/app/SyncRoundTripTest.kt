package org.lifetimer.app

import org.junit.Assert.*
import org.junit.Test

class SyncRoundTripTest {
    private val path="事件/样本.md"
    private fun event(title:String,body:String)="---\nlt_schema: 1\nlt_type: event\nlt_id: fixed\nlt_title: \"$title\"\nlt_precision: day\nlt_date: \"2026-01-01\"\n---\n\n$body\n"

    @Test fun exportRenameAndImportIndependentChanges() {
        val local=mapOf(path to event("旧名","原文"))
        val first=SyncMerge.plan(emptyMap(),local,emptyMap())
        assertEquals(local,first.notes)
        val renamed="事件/已改名.md"
        val remote=event("旧名","目录 [[链接]]").replace("lt_schema:","# 勿动\ncustom: '保留'\nlt_schema:")
        val next=SyncMerge.plan(first.notes,mapOf(path to event("新名","原文")),mapOf(renamed to remote))
        assertTrue(next.conflicts.isEmpty())
        assertEquals(mapOf(renamed to remote.replace("旧名","新名")),next.notes)
        assertEquals("目录 [[链接]]",BackupMarkdown.scan(next.notes).data.events.single().note)
    }

    @Test fun addingParticipantDoesNotSetOwner() {
        val initial=mapOf(path to event("样本","原文"))
        val changed=mapOf(path to initial.getValue(path).replace("lt_date:","lt_owner: \"\"\nlt_people: [person]\nlt_date:"))
        val parsed=BackupMarkdown.scan(SyncMerge.plan(initial,changed,initial).notes,false).data.events.single()
        assertEquals("person",parsed.others)
        assertEquals("",parsed.owner)
    }

    @Test fun absentFileIsNotATombstoneAndDeletionNeedsChoiceAgainstEdit() {
        val base=mapOf(path to event("旧名","原文")); val local=mapOf(path to event("新名","原文"))
        assertEquals(local,SyncMerge.plan(base,local,emptyMap()).notes)
        val trash=mapOf(path to base.getValue(path).replace("lt_date:","lt_state: deleted\nlt_date:"))
        val conflict=SyncMerge.plan(base,local,trash).conflicts.single()
        assertEquals(local.getValue(path),conflict.local); assertEquals(trash.getValue(path),conflict.remote)
        val keep=SyncMerge.plan(base,local,trash,mapOf(conflict.key to Side.LOCAL))
        assertEquals("active",SyncMerge.scan(keep.notes).data.events.single().state)
        assertEquals(trash,SyncMerge.plan(base,local,trash,mapOf(conflict.key to Side.REMOTE)).notes)
    }

    @Test fun sameFieldConflictPreservesInlineCommentAndUnsupportedYamlBlocks() {
        val base=mapOf(path to event("旧名","原文")); val local=mapOf(path to event("本机","原文"))
        val raw=event("目录","原文").replace("\"目录\"","\"目录\"  # 提示")
        val remote=mapOf(path to raw); val conflict=SyncMerge.plan(base,local,remote).conflicts.single()
        assertEquals(raw.replace("目录","本机"),SyncMerge.plan(base,local,remote,mapOf(conflict.key to Side.LOCAL)).notes[path])
        val unsupported=raw.replace("lt_schema:","foreign: |\n  text\nlt_schema:")
        val second=event("另一个","说明").replace("lt_id: fixed","lt_id: other")
        val skip=SyncMerge.plan(base,local+("事件/other.md" to second),mapOf(path to unsupported))
        assertEquals(mapOf("事件/other.md" to second),skip.notes); assertEquals(base,skip.heldBase)
        assertEquals(local.values.toList(),skip.heldLocal.values.toList())
    }
}
