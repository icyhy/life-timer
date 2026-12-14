package org.lifetimer.app

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class EditSessionTest {
    @get:Rule val files=TemporaryFolder()

    @Test fun recoversTaggedCheckpointsWithAndWithoutAlbumFields() {
        val moment=Moment(id="event",title="original",zone="UTC",value="2020-03-04")
        val entry=Entry("entry","event","2020-03-04","original","abcd")
        for((name,expected) in mapOf("moment-021" to EditDraft(moment,moment.copy(title="edited")),
            "entry-021" to EditDraft(entry,entry.copy(body="edited")),
            "moment-025" to EditDraft(moment,moment.copy(title="edited",cover="abcd")),
            "entry-025" to EditDraft(entry,entry.copy(body="edited",picture="",album="abcd:",deleted=true)))) {
            val token=uid()
            javaClass.getResourceAsStream("/checkpoints/$name.ser")!!.use { input ->
                files.newFile(token).outputStream().use { input.copyTo(it) }
            }
            val session=EditSession(files.root) {}
            session.recover(token)
            assertEquals(expected,session.current)
            assertTrue(session.discarding)
            session.draft<Entry>()?.let { assertEquals(listOf(AlbumImage("abcd")),it.value.images()) }
        }
    }

    @Test fun privatePhotoSurvivesCheckpointAndIsDeletedOnReplacementOrDiscard() {
        val first=EditSession(files.root) { fail("new photos need no gallery permission") }
        val entry=Entry(momentId="demo",date="2000-01-01",body="草稿")
        first.open(entry)
        val image=first.newPhoto().apply { writeBytes(byteArrayOf(1,2,3)) }
        first.change(EditDraft(entry,photo=image.name))
        val token=first.checkpoint()
        val abandoned=EditSession(files.root) {}.newPhoto().apply { writeBytes(byteArrayOf(4)) }
        EditSession.cleanUncheckpointedPhotos(files.root)
        assertFalse(abandoned.exists()); assertTrue(image.exists())
        val reopened=EditSession(files.root) { fail("no gallery permission to release") }
        reopened.recover(token)
        assertArrayEquals(byteArrayOf(1,2,3),reopened.photoFile(reopened.current!!.photo).readBytes())
        val replacement=reopened.newPhoto(); reopened.change(EditDraft(entry,photo=replacement.name))
        assertFalse(image.exists()); reopened.finish(); assertFalse(replacement.exists())
        assertTrue(files.root.list().orEmpty().isEmpty())
    }

    @Test fun consecutiveFieldCallbacksKeepTheLatestDraftBeforeRecomposition() {
        val session=EditSession(files.root) {}
        val profile=Profile(name="测试")
        session.open(profile)
        val initial=session.draft<Profile>()!!
        var person by session.binding(initial)
        session.change(initial.copy(school="0200"))
        person=person.copy(name="小林")
        person=person.copy(birth="2010-05-12")
        assertEquals("0200",session.draft<Profile>()!!.school)
        assertEquals(profile.copy(name="小林",birth="2010-05-12"),session.current?.value)
    }

    @Test fun checkpointRestoresLargeJournalAndUriAndDiscardReleasesBoth() {
        val released=mutableListOf<String>()
        val first=EditSession(files.root,released::add)
        val entry=Entry(momentId="event",date="2026-01-01",body="")
        val draft=EditDraft(entry,entry.copy(body="测".repeat(300000)),photo="content://test/photo")
        first.open(entry)
        first.change(draft)
        first.requestClose()
        val token=first.checkpoint()!!
        assertEquals(36,token.length)
        val second=EditSession(files.root,released::add)
        second.recover(token)
        assertEquals(draft,second.current)
        assertTrue(second.discarding)
        second.keepEditing()
        assertTrue(second.beginSave())
        assertFalse(second.beginSave())
        second.requestClose()
        assertFalse(second.discarding)
        second.failed("重试")
        assertEquals(draft,second.current)
        second.change(draft.copy(photo="content://test/new"))
        second.finish()
        assertEquals(listOf("content://test/photo","content://test/new"),released)
        assertTrue(files.root.list().orEmpty().isEmpty())
        second.recover(token)
        assertNull(second.current)
    }
}
