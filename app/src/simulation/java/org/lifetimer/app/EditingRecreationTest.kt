package org.lifetimer.app

import android.os.Bundle
import android.os.Parcel
import android.content.res.Configuration
import android.net.Uri
import androidx.lifecycle.ViewModelProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlinx.coroutines.runBlocking

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class EditingRecreationTest {
    private fun edits(activity:MainActivity)=ViewModelProvider(activity)[LifeViewModel::class.java].edits

    @Test fun pickerOnlyAcceptsExternalContentProviders() {
        val context=RuntimeEnvironment.getApplication()
        val own=context.packageName
        for(text in listOf("file:///synthetic/photo", "android.resource://$own/raw/photo", "content:///a",
            "content://$own.posters/a", "content://0@$own.posters/a", "content://$own.androidx-startup/a")) {
            assertThrows(text,IllegalArgumentException::class.java) { context.pickedDocument(Uri.parse(text)) }
        }
        val external=Uri.parse("content://external.documents/document/123")
        assertEquals(external,context.pickedDocument(external))
    }

    @Test fun rotationRetainsAnUnfinishedCorrection() {
        val controller=Robolectric.buildActivity(MainActivity::class.java).setup()
        val first=controller.get()
        val source=Moment(title="考试",value="2027-06-07")
        val expected=EditDraft(source,source.copy(value="2027-",note="待核实"))
        edits(first).open(source)
        edits(first).change(expected)
        val config=Configuration(first.resources.configuration)
        config.orientation=if(config.orientation==Configuration.ORIENTATION_LANDSCAPE)
            Configuration.ORIENTATION_PORTRAIT else Configuration.ORIENTATION_LANDSCAPE
        controller.configurationChange(config)
        assertNotSame(first,controller.get())
        assertEquals(expected,edits(controller.get()).current)
        edits(controller.get()).finish()
        controller.pause().stop().destroy()
    }

    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test fun missingAndUnreadablePhotosCanBeReselectedWithoutPartialImports() = runBlocking {
        val context=RuntimeEnvironment.getApplication()
        val photos=File(context.filesDir,"photos")
        val before=photos.list().orEmpty().toSet()
        val sample=File(context.cacheDir,"${uid()}.png")
        val uri=Uri.fromFile(sample)
        try {
            for(corrupt in listOf(false,true)) {
                if(corrupt) sample.writeText("不是照片")
                val failure=runCatching { importPhoto(context,uri) }.exceptionOrNull()
                assertTrue(failure?.message.orEmpty().contains("重新选择"))
                assertEquals(before,photos.list().orEmpty().toSet())
            }
            sample.writeBytes(java.util.Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAIAAACQd1PeAAAADElEQVR4nGNg+M8AAAICAQB7CYF4AAAAAElFTkSuQmCC"))
            val imported=File(photos,importPhoto(context,uri))
            try { assertArrayEquals(sample.readBytes(),imported.readBytes()) } finally { imported.delete() }
        } finally { sample.delete() }
        Unit
    }

    @Test fun activityBundleRestoresEachDirtyEditorWithoutKeepingTheViewModel() {
        val profile=Profile(name="测试")
        val event=Moment(title="测试")
        val entry=Entry(momentId=event.id,date="2026-01-01",body="")
        val stat=Statistic(personId=profile.id)
        val drafts=listOf(EditDraft(profile,profile.copy(name="新昵称"),school="0200"),
            EditDraft(event,event.copy(note="尚未保存"),restore=true),
            EditDraft(entry,entry.copy(body="文".repeat(300000)),photo="content://test/42"),
            EditDraft(stat,stat.copy(formula="(",variables="未完成=")))
        for(expected in drafts) {
            val first=Robolectric.buildActivity(MainActivity::class.java).setup()
            val original=edits(first.get())
            original.open(expected.original)
            original.change(expected)
            original.requestClose()
            assertTrue(original.discarding)
            val bundle=Bundle()
            first.pause().saveInstanceState(bundle).stop().destroy()
            val parcel=Parcel.obtain()
            val restored=try {
                parcel.writeBundle(bundle)
                assertTrue(parcel.dataSize()<200000)
                parcel.setDataPosition(0)
                parcel.readBundle(MainActivity::class.java.classLoader)!!
            } finally { parcel.recycle() }
            val second=Robolectric.buildActivity(MainActivity::class.java).create(restored).start().restoreInstanceState(restored).resume().visible()
            val fresh=edits(second.get())
            assertNotSame(original,fresh)
            assertEquals(expected,fresh.current)
            fresh.requestClose()
            assertTrue(fresh.discarding)
            fresh.keepEditing()
            assertEquals(expected,fresh.current)
            assertTrue(fresh.beginSave())
            assertFalse(fresh.beginSave())
            fresh.requestClose()
            assertFalse(fresh.discarding)
            fresh.failed("重试")
            fresh.requestClose()
            fresh.finish()
            assertNull(fresh.current)
            second.pause().stop().destroy()
        }
    }
}
