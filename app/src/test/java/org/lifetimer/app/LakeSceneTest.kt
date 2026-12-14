package org.lifetimer.app

import org.junit.Assert.*
import org.junit.Test
import java.time.*

class LakeSceneTest {
    @Test fun deviceHoursAndOverrides() {
        val midnight=ZonedDateTime.parse("2026-12-14T00:00Z")
        val expected=List(5){Scene.NIGHT}+List(3){Scene.DAWN}+List(9){Scene.DAY}+List(3){Scene.DUSK}+List(4){Scene.NIGHT}
        assertEquals(expected,(0..23).map { Scene.AUTO.at(midnight.plusHours(it.toLong())) })
        assertEquals(Scene.DAY,Scene.AUTO.at(midnight.withZoneSameInstant(ZoneId.of("Asia/Shanghai"))))
        Scene.entries.filterNot { it==Scene.AUTO }.forEach { assertEquals(it,it.at(midnight)) }
    }
}
