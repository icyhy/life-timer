package org.lifetimer.app

import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Test

class AnniversaryPhotoTest {
    private val owner="local-owner"
    private val event=Moment(id=owner,value="2024-02-29")
    private val entry=Entry(id="local-journal",momentId=owner,date="2026-12-01",body="private prose",
        album=listOf(AlbumImage("aa","private caption"),AlbumImage("bb","not selected")).encoded())
    private val data=Snapshot(events=listOf(event),entries=listOf(entry,entry.copy(id="trash",deleted=true),entry.copy(id="other",momentId="elsewhere")))
    private val pool=data.anniversaryPhotos(owner)
    private val selected=pool.first().ref
    private val saved=HomePrefs().replacePhotos(owner,true,setOf(selected),pool)

    @Test fun onlyCurrentApprovedPhotoIsReadableAndTextPermissionIsIndependent() {
        assertEquals(listOf("aa","bb"),pool.map { it.image.id })
        assertTrue(HomePrefs(enabled=true).readablePhotos(owner,pool).isEmpty())
        assertEquals(listOf(pool.first()),saved.readablePhotos(owner,pool))
        assertFalse(saved.enabled)
        assertTrue(saved.replacePhotos(owner,false,setOf(selected),pool).readablePhotos(owner,pool).isEmpty())
        assertTrue(saved.replacePhotos(owner,true,emptySet(),pool).readablePhotos(owner,pool).isEmpty())
        assertTrue(saved.readablePhotos("other",pool).isEmpty())
        val edited=data.copy(entries=listOf(entry.copy(body="changed"))).anniversaryPhotos(owner)
        assertTrue(saved.readablePhotos(owner,edited).isEmpty())
        assertThrows(IllegalStateException::class.java) { saved.replacePhotos(owner,true,setOf(selected),edited) }
        for(state in listOf("cancelled","deleted")) assertTrue(data.copy(events=listOf(event.copy(state=state))).anniversaryPhotos(owner).isEmpty())
    }

    @Test fun noContentInLocalGrantAndRestoreDoesNotReauthorize() {
        val directory=Files.createTempDirectory("photos-test").toFile()
        try {
            val file=directory.resolve("home"); val home=HomeFile(file)
            for(watch in listOf(token("photo-event",owner),token("entry",entry.id))) {
                home.update { saved }; assertEquals(saved,HomeFile(file).state.value)
                for(secret in listOf(owner,entry.id,entry.date,entry.body,"private caption","not selected")) assertFalse(file.readText().contains(secret))
                home.update { it.invalidate(watch) }
                assertTrue(HomeFile(file).state.value.readablePhotos(owner,pool).isEmpty())
            }
        } finally { directory.deleteRecursively() }
    }
}
