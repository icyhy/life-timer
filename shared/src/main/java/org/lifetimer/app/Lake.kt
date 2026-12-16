package org.lifetimer.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import kotlin.math.*

private val LakePaper=Color(0xFFFAF9F4)

@Composable
internal fun Lake(past:Boolean,scene:Scene,still:Boolean,harbor:HarborFrame?=null,sail:Sail=Sail.CLAY) {
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val moving=!still && scene!=Scene.STATIC && lifecycle==Lifecycle.State.RESUMED
    val ripple=remember(scene,past) { Animatable(0f) }
    var played by remember(scene,past) { mutableStateOf(false) }
    var animating by remember(scene,past) { mutableStateOf(false) }
    LaunchedEffect(ripple,moving) {
        if(moving && !played && coroutineContext[MotionDurationScale]?.scaleFactor!=0f) {
            played=true; animating=true
            try { ripple.animateTo(1f,tween(850)) } finally { animating=false }
        }
    }
    Canvas(Modifier.fillMaxSize()) {
        val w=size.width; val h=size.height
        val sky=when(scene) {
            Scene.DAWN -> if(past) Color(0xFFF3CEB9) else Color(0xFFD4DAEA)
            Scene.DAY -> if(past) Color(0xFFF4E6C9) else Color(0xFFC9E8F1)
            Scene.DUSK -> if(past) Color(0xFFEFB29E) else Color(0xFFD8BED5)
            Scene.NIGHT -> if(past) Color(0xFF332934) else Color(0xFF16283F)
            else -> if(past) Color(0xFFF2DACE) else Color(0xFFDCECE9)
        }
        val horizon=when(scene) {
            Scene.NIGHT -> if(past) Color(0xFF654A51) else Color(0xFF456277)
            Scene.DUSK -> Color(0xFFFFCD94)
            Scene.DAWN -> Color(0xFFFFE4CF)
            else -> Color(0xFFFFF3DE)
        }
        drawRect(Brush.verticalGradient(listOf(sky,horizon),endY=h*.65f))
        if(scene==Scene.NIGHT) repeat(48) { star ->
            drawCircle(LakePaper.copy(alpha=.4f+(star%4)*.12f),(.7f+(star%3)*.35f).dp.toPx(),Offset(w*((star*73+11)%101)/101f,h*((star*29+3)%59)/110f))
        }
        val sun=if(scene==Scene.NIGHT) Color(0xFFFFEAC8) else if(past) Color(0xFFEE9362) else Color(0xFFFFB277)
        // Keep bright discs out of the central countdown, including at large font scales.
        val sunHeight=when(scene) { Scene.DAY -> .46f; Scene.NIGHT -> .46f; Scene.DAWN -> .57f; else -> .56f }
        if(scene==Scene.NIGHT || scene==Scene.DAY)
            drawCircle(sun,min(w*.052f,h*.035f),Offset(w*.885f,h*sunHeight))
        else drawCircle(sun,min(w*.084f,h*.05f),Offset(w*.72f,h*sunHeight))
        val mountains=if(past) listOf(0xFFE1BE9C,0xFFC19A81,0xFF956D5E,0xFF664C42) else
            listOf(0xFFC5D4C6,0xFF9AB9B0,0xFF5D8981,0xFF2E5D57)
        mountains.forEachIndexed { j,rgb ->
            val shape=Path().apply {
                moveTo(0f,h*.71f)
                for (x in 0..200) {
                    val u=x/200f
                    val y=.61f+j*.032f-.14f*abs(u-.52f)+.017f*sin(8f*u+j*2f)+.004f*sin(57f*u+j)+.003f*sin(x*3.7f)
                    lineTo(w*u,h*y)
                }
                lineTo(w,h*.71f); close()
            }
            drawPath(shape,if(scene==Scene.NIGHT) lerp(Color(rgb),sky,.64f) else Color(rgb))
        }
        val deep=if(past) Color(0xFF48332C) else Color(0xFF153D3A)
        val shore=if(scene==Scene.NIGHT) horizon else if(past) Color(0xFFE4B38C) else Color(0xFF99BCB4)
        drawRect(Brush.verticalGradient(listOf(shore,deep),
            startY=h*.69f,endY=h*.88f),Offset(0f,.69f*h),Size(w,h*.31f))
        repeat(85) { i ->
            val x=w*((i*83)%101)/101f; val y=h*(.694f+((i*31)%87)/760f)
            drawLine(LakePaper.copy(alpha=.26f),Offset(x,y),Offset(x+w*.045f,y),1.dp.toPx())
        }
        val mast=if(harbor!=null) drawHarbor(harbor,sail,scene) else {
            val center=w*.54f
            drawPath(Path().apply { moveTo(center,h*.705f);lineTo(center,h*.768f);lineTo(center-w*.055f,h*.768f);close() },LakePaper)
            drawPath(Path().apply { moveTo(center+w*.008f,h*.72f);lineTo(center+w*.008f,h*.768f);lineTo(center+w*.044f,h*.768f);close() },Color(0xFFF5BD85))
            drawLine(deep,Offset(center-w*.06f,h*.776f),Offset(center+w*.05f,h*.776f),4.dp.toPx(),StrokeCap.Round)
            center
        }
        val wave=ripple.value
        if(moving && animating && wave>0f && wave<1f) {
            val width=w*(.04f+.14f*wave); val height=h*(.004f+.01f*wave)
            drawOval(LakePaper.copy(alpha=.52f*(1f-wave)),Offset(mast-width/2,h*.79f-height/2),Size(width,height),
                style=androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
        }
    }
}
