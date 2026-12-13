package org.lifetimer.app

import org.junit.Assert.*
import org.junit.Test

class ModelTest {
    @Test fun noLoops() {
        val one=Moment(kind="相对",value="1",anchor="b",id="a")
        val two=one.copy(id="b",anchor="a")
        assertThrows(IllegalArgumentException::class.java) { Snapshot(events=listOf(one,two)).target(one) }
    }
    @Test fun multiStepCorrection() {
        val exam=Moment(id="exam",title="高考",value="2027-06-08")
        val hundred=Moment(id="a",kind="相对",anchor=exam.id,value="-100")
        val speech=hundred.copy(id="b",anchor="a",value="-1")
        val data=Snapshot(events=listOf(exam,hundred,speech))
        assertEquals("2027-02-27",data.target(speech).label)
    }
    @Test fun invalidProgressRejected() {
        val m=Moment(title="旅行",start="2028-01-01",value="2027-01-01")
        assertThrows(IllegalArgumentException::class.java) { Snapshot().validate(m) }
    }
}
