package org.lifetimer.app

import android.content.Intent
import android.graphics.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import java.io.File
import java.time.*
import kotlinx.coroutines.*
import kotlin.math.*

private fun poster(name:String,d:Dated,instant:Instant):Bitmap {
    val result=Bitmap.createBitmap(900,1350,Bitmap.Config.ARGB_8888)
    val canvas=Canvas(result)
    val p=Paint(Paint.ANTI_ALIAS_FLAG)
    val ink=Color.rgb(25,63,59)
    val cream=Color.rgb(255,248,228)
    p.shader=LinearGradient(0f,0f,0f,870f,0xFFDCEBE6.toInt(),cream,Shader.TileMode.CLAMP)
    canvas.drawRect(0f,0f,900f,1350f,p);p.shader=null
    p.textAlign=Paint.Align.CENTER
    fun centered(value:String,size:Float,y:Float,c:Int=ink) {
        p.color=c;p.textSize=size
        if(p.measureText(value)>810f) p.textSize*=810f/p.measureText(value)
        canvas.drawText(value,450f,y,p)
    }
    val count=d.target.count(instant,d.moment.unit)
    val phase=d.target.phase(instant)
    val label=when(phase) {
        CalendarEngine.Phase.PAST -> "已经过去"
        CalendarEngine.Phase.FUTURE -> if (d.target.estimate) "预计" else "还有"
        else -> if (d.target.estimate) "预估日期" else "就在"
    }
    centered(name,56f,185f)
    centered(label,36f,280f)
    p.typeface=Typeface.SERIF
    centered(count,162f,500f)
    p.typeface=Typeface.DEFAULT
    p.color=Color.rgb(255,176,111);canvas.drawCircle(625f,741f,78f,p)
    listOf(0xFFCAD7C9,0xFF93B3A9,0xFF5C8B82,0xFF295B53).forEachIndexed { i,c ->
        p.color=c.toInt()
        val ridge=Path()
        ridge.moveTo(0f,1350f)
        for(x in 0..900 step 3) {
            val y=808f+64f*i-.30f*abs(x-460)+30f*sin(i+x/101f)+6f*cos(x/15f)
            ridge.lineTo(x.toFloat(),y)
        }
        ridge.lineTo(900f,1350f);ridge.close();canvas.drawPath(ridge,p)
    }
    p.shader=LinearGradient(0f,1000f,0f,1300f,0xFF84AFA4.toInt(),ink,Shader.TileMode.CLAMP)
    canvas.drawRect(0f,1000f,900f,1350f,p);p.shader=null
    centered("人 生 计 时 器",30f,1210f,cream)
    centered(instant.atZone(d.target.zone).toLocalDate().toString(),26f,1268f,cream)
    return result
}

@Composable
fun PosterButton(d:Dated,vm:LifeViewModel) {
    var preview by remember { mutableStateOf(false) }
    val context=LocalContext.current
    OutlinedButton(onClick={preview=true}) { Text("预览分享海报") }
    if(!preview) return
    val instant=remember { Instant.now() }
    var title by remember { mutableStateOf(d.moment.title.take(36)) }
    var image by remember(title,d.moment.id) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(title,d.moment.id) {
        delay(180)
        image=withContext(Dispatchers.Default) { poster(title,d,instant) }
    }
    AlertDialog(onDismissRequest={preview=false},title={Text("分享前请核对标题")},text={
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Field("海报标题",title) { title=it.take(36).replace("\n"," ") }
            Text("不包含手记和照片。修改海报标题不影响原事件。",color=Quiet)
            image?.let { Image(it.asImageBitmap(),"海报预览",Modifier.fillMaxWidth().height(300.dp)) }
        }
    },confirmButton={
        Button(enabled=image!=null && title.isNotBlank(),onClick={
            val current=image?:return@Button
            vm.write {
                val uri=withContext(Dispatchers.IO) {
                    val dir=File(context.cacheDir,"posters").apply { mkdirs() }
                    dir.listFiles()?.filter { it.lastModified()<System.currentTimeMillis()-86400000L }?.forEach { it.delete() }
                    val file=File(dir,uid()+".png")
                    file.outputStream().use { check(current.compress(Bitmap.CompressFormat.PNG,100,it)) }
                    FileProvider.getUriForFile(context,context.packageName+".posters",file)
                }
                val send=Intent(Intent.ACTION_SEND).apply {
                    type="image/png"
                    putExtra(Intent.EXTRA_STREAM,uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(send,"分享人生计时器"))
                preview=false
            }
        }) { Text("选择分享应用") }
    },dismissButton={TextButton(onClick={preview=false}) { Text("取消") }})
}
