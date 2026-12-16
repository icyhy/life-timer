package org.lifetimer.app

import android.accessibilityservice.AccessibilityServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.room.Room
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

class RiverAcceptanceTest {
    private val instrumentation=InstrumentationRegistry.getInstrumentation()
    private val context=instrumentation.targetContext
    private val args=InstrumentationRegistry.getArguments()
    private val ui get()=instrumentation.uiAutomation
    private fun safeDevice() {
        assumeTrue(BuildConfig.LOCAL_PROBE && context.packageName.endsWith(".probe") &&
            (Build.HARDWARE in setOf("ranchu","goldfish") || Build.FINGERPRINT.startsWith("generic")))
        ui.serviceInfo=ui.serviceInfo.apply { flags=flags or AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS }
    }
    private fun nodes():List<AccessibilityNodeInfo> = buildList {
        fun visit(node:AccessibilityNodeInfo) { add(node); for(index in 0 until node.childCount) node.getChild(index)?.let(::visit) }
        ui.rootInActiveWindow?.let(::visit)
    }
    private fun find(label:String,field:Boolean=false,contains:Boolean=false):AccessibilityNodeInfo {
        val deadline=SystemClock.uptimeMillis()+18000; var forward=true
        while(SystemClock.uptimeMillis()<deadline) {
            val tree=nodes(); val match=tree.firstOrNull { node -> node.isVisibleToUser && if(field) node.viewIdResourceName==label && node.isEditable else
                listOf(node.text,node.contentDescription).any { text -> if(contains) text?.contains(label)==true else text?.toString()==label } }
            if(match!=null) return match
            val action=if(forward) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
            if(tree.filter { it.isScrollable && it.className!="android.widget.HorizontalScrollView" }.none { it.performAction(action) }) forward=!forward
            SystemClock.sleep(180)
        }; error("未找到控件：$label")
    }
    private fun tap(label:String) {
        var node:AccessibilityNodeInfo?=find(label); while(node!=null) { if(node.isEnabled && node.isClickable && node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) { SystemClock.sleep(240); return }; node=node.parent }; error("不能点击：$label")
    }
    private fun fill(label:String,value:String) { val field=find(label,field=true); assertTrue(field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,Bundle().apply {
        putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,value) })); SystemClock.sleep(160) }
    private fun openRiver() { tap("时光漫游"); find("我的时光长河") }

    @Test fun oneTapRiverCalendarAndBack() {
        safeDevice()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            openRiver()
            assertEquals(1,nodes().count { it.isVisibleToUser && it.text?.toString()=="梦想" })
            tap("梦想"); tap("日历"); find("日历手札")
            scenario.recreate(); find("日历手札")
            tap("‹ 返回"); find("我的时光长河"); find("回收站")
            tap("‹ 返回"); find("我的")
        }
    }
    private fun create(kind:String,name:String) {
        tap(if(kind=="梦想") "添梦想" else "写回忆"); fill("标题",name); fill("这段时光","虚构渡口，船尾分半个橘子。"); fill("年代或阶段（选填）","1998 年夏"); tap("保存到长河"); find(name)
    }

    @Test fun fictionalFamilyRiversUseOneWindowAndAnUndatedShelf() {
        safeDevice(); ActivityScenario.launch(MainActivity::class.java).use {
            openRiver(); tap("那时的我们"); tap("离线看虚构双河"); find("阿禾 的河 · 1998 年"); find("小岚 的河 · 1998 年")
            tap("上一年"); find("阿禾 的河 · 1997 年"); find("小岚 的河 · 1997 年"); find("这里还没有展示的画")
            tap("时间未定"); find("未寄出的雨景",contains=true)
        }
    }

    @Test fun privateRiverSurvivesRecreationAndZipRestore() {
        safeDevice(); val name="合成渡口-${uid().take(8)}"; val dream="$name-梦想"
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            openRiver(); create("回忆",name); tap("编辑场景"); fill("这段时光","只在河边留下这段合成文字。"); tap("保存到长河"); find("只在河边留下这段合成文字。")
            scenario.recreate(); find(name); tap("‹ 返回"); create("梦想",dream); tap("从长河移除"); tap("确认移除"); find(name)
        }
        val disk=Room.databaseBuilder(context,LifeDb::class.java,"life-timer.db").build()
        try { runBlocking {
            val scenes=disk.dao().backupScenes().filter { it.title==name || it.title==dream }; assertEquals(2,scenes.size); assertTrue(scenes.single { it.title==dream }.hidden)
            val data=Snapshot(scenes=scenes); val photos=File(context.filesDir,"photos"); val bytes=ByteArrayOutputStream(); Archive.write(data,photos,bytes)
            disk.openHelper.writableDatabase.execSQL("DELETE FROM RiverScene WHERE id IN (?,?)",scenes.map { it.id }.toTypedArray())
            BackupZip.read(bytes.toByteArray().inputStream(),context.cacheDir).use { backup ->
                val preview=BackupPreview.compare(RestoreRoom.snapshot(disk.dao()),backup,photos); assertTrue(preview.errors.isEmpty()); RestoreRoom.confirm(disk,backup,preview,photos)
            }
        } } finally { disk.close() }
        ActivityScenario.launch(MainActivity::class.java).use { openRiver(); tap(name); find("只在河边留下这段合成文字。") }
    }

    @Test fun manualGatewayForBothKinds() {
        safeDevice(); val mode=args.getString("riverMode"); assumeTrue(mode in listOf("fixture","real"))
        val fixture=mode=="fixture"; val approvedCost=if(fixture) "0" else requireNotNull(args.getString("approvedCost")); val approvedPolicy=if(fixture) "fixture-v1" else requireNotNull(args.getString("approvedPolicy"))
        val disk=Room.databaseBuilder(context,LifeDb::class.java,"life-timer.db").build(); val engine=RiverDrawing(context,disk)
        try { runBlocking {
            if(fixture) engine.configure("http://10.0.2.2:18765","synthetic-probe-only")
            else {
                require(args.getString("approveTwoDrawings")=="yes")
                val privateProbe=File(context.cacheDir,"emulator-access")
                if(privateProbe.exists() && args.getString("approvedBase")=="http://10.0.2.2:18761") {
                    try { engine.configure("http://10.0.2.2:18761",privateProbe.readText().trim()) } finally { privateProbe.delete() }
                }
                require(engine.currentBase()==args.getString("approvedBase") && engine.currentBase().isNotEmpty())
            }
        }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            openRiver(); for(kind in listOf("回忆","梦想")) {
                val name="合成$kind-${uid().take(8)}"; create(kind,name); tap("画出来"); tap("使用本场景原文"); tap("核对服务与发送内容")
                val terms=find("费用：",contains=true).text.toString().lines(); assertTrue("费用：$approvedCost" in terms && "政策：$approvedPolicy" in terms)
                find("虚构渡口，船尾分半个橘子。"); tap("确认发送并生成一张"); find("查询原任务并取回画面"); scenario.recreate(); find("查询原任务并取回画面")
                val until=SystemClock.uptimeMillis()+300000
                do { tap("查询原任务并取回画面"); SystemClock.sleep(1500)
                    if(runBlocking { disk.dao().backupScenes().single { it.title==name }.art().isNotEmpty() }) break
                    check(SystemClock.uptimeMillis()<until) { "原任务未完成，不再提交" }
                } while(true)
                tap("‹ 返回"); tap("画面版本（1）"); tap("留下这幅 · 设为封面"); find("AI 生成 · 场景封面")
                runBlocking {
                    val scene=disk.dao().backupScenes().single { it.title==name }; val work=scene.art().single(); assertEquals(work.version,scene.cover)
                    val photos=File(context.filesDir,"photos"); checkDrawing(File(photos,work.hash),work.bytes,work.hash); assertNull(engine.pending(scene.id))
                    val zip=ByteArrayOutputStream(); Archive.write(Snapshot(scenes=listOf(scene)),photos,zip)
                    val fresh=Room.inMemoryDatabaseBuilder(context,LifeDb::class.java).build(); val restored=File(context.cacheDir,"accept-${uid()}")
                    try { BackupZip.read(zip.toByteArray().inputStream(),context.cacheDir).use { backup ->
                        RestoreRoom.confirm(fresh,backup,BackupPreview.compare(Snapshot(),backup,restored),restored)
                        assertEquals(scene,fresh.dao().backupScenes().single()); checkDrawing(File(restored,work.hash),work.bytes,work.hash)
                    } } finally { fresh.close(); restored.deleteRecursively() }
                }; tap("‹ 返回")
            }
        } } finally { disk.close() }
    }
}
