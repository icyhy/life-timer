package org.lifetimer.app

import android.os.Looper
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.*
import androidx.core.view.allViews
import java.time.Duration
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28],qualifiers="w412dp-h932dp-port-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RoamNavigationTest {
    private val controller=Robolectric.buildActivity(MainActivity::class.java)
    private fun settle()=Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400))
    private fun labels():Map<String,List<SemanticsNode>> {
        val root=controller.get().window.decorView.allViews.filterIsInstance<ViewRootForTest>().first()
        // Robolectric may leave a newly composed lazy list unmeasured after navigation.
        root.measureAndLayoutForTest()
        return root.semanticsOwner.getAllSemanticsNodes(mergingEnabled=true).flatMap { node ->
            node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text to node }
        }.groupBy({it.first},{it.second})
    }
    private fun see(label:String):SemanticsNode {
        val items=labels()
        assertEquals("$label in ${items.keys}",1,items[label].orEmpty().size)
        return items.getValue(label).single()
    }
    private fun tap(label:String) {
        assertTrue(see(label).config[SemanticsActions.OnClick].action!!.invoke()); settle()
    }
    @Test fun oneTapRiverRoundTrip() {
        controller.setup()
        try {
            for(n in 1..80) { settle(); if("时光漫游" in labels()) break; Thread.sleep(15) }
            tap("时光漫游"); see("我的时光长河"); see("添梦想"); tap("梦想")
            tap("湖边示例"); see("去湖边"); tap("‹ 返回")
            tap("回收站"); see("回收站是空的。"); tap("‹ 返回")
            see("回收站"); tap("日历"); see("日历手札"); tap("‹ 返回")
            see("我的时光长河"); see("回收站"); tap("添梦想"); see("在河边写一笔")
            controller.get().onBackPressedDispatcher.onBackPressed(); settle(); see("回收站")
            tap("‹ 返回"); see("时光漫游")
            // Return home, insert both formats and re-enter through the same control.
            val vm=androidx.lifecycle.ViewModelProvider(controller.get())[LifeViewModel::class.java]
            val original=Dream(title="旧湖岸",date="1990-04-01")
            val recent=RiverScene(kind="梦想",title="新湖岸",era="1990-04-02")
            kotlinx.coroutines.runBlocking {
                vm.saveDream(original)
                vm.riverDrawing.save(null,recent)
            }
            for(n in 1..80) { settle(); if(vm.snapshot.value.river().size==2) break; Thread.sleep(15) }
            tap("时光漫游"); tap("梦想"); see("新湖岸"); tap("旧湖岸")
            tap("查看梦想原稿"); see("去湖边"); tap("编辑原稿"); see("写下梦想")
            tap("‹ 返回"); see("梦想原稿"); tap("‹ 返回"); see("拾起一段时光")
            tap("‹ 返回"); see("回收站"); see("旧湖岸"); tap("新湖岸"); see("画出来")
        } finally { controller.pause().stop().destroy() }
    }
}