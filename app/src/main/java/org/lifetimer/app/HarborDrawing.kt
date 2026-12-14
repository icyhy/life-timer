package org.lifetimer.app

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform

internal fun DrawScope.drawHarbor(frame:HarborFrame,sail:Sail,scene:Scene):Float {
    val width=size.width; val waterline=size.height*.776f
    val unit=minOf(width/320f,size.height/205f)
    val pier=width-96f*unit
    val mast=lerpPosition(width*.17f,pier-17f*unit,frame.progress)
    val night=scene==Scene.NIGHT
    val pine=if(night) Color(0xFF233E41) else Color(0xFF36574E)
    val timber=if(night) Color(0xFF594743) else Color(0xFF805E4C)
    val roof=Color(0xFF443D39); val golden=Color(0xFFFFCF82)
    val cloth=when(sail) {
        Sail.CLAY -> Color(0xFFC77B59); Sail.APRICOT -> Color(0xFFE9BA72); Sail.LAKE -> Color(0xFF78ABBA)
    }
    fun DrawScope.shape(color:Color,vararg points:Float) {
        drawPath(Path().apply {
            moveTo(points[0],points[1]); for(index in 2 until points.size step 2) lineTo(points[index],points[index+1]); close()
        },color)
    }
    withTransform({ translate(pier,waterline); scale(unit,unit,Offset.Zero) }) {
        shape(pine,34f,-9f,58f,-16f,77f,-29f,102f,-38f,102f,0f,49f,-4f)
        for((trunk,height) in listOf(62f to 31f,81f to 53f,92f to 40f)) {
            drawLine(roof,Offset(trunk,-12f),Offset(trunk,-height-12f),1.6f)
            repeat(3) { tier ->
                val peak=-height-19f+tier*height*.20f; val half=height*(.11f+tier*.044f)
                shape(pine,trunk,peak,trunk+half,peak+height*.42f,trunk+1f,peak+height*.36f,trunk-half,peak+height*.43f)
            }
        }
        shape(timber,41f,-27f,52f,-38f,73f,-31f,73f,-12f,41f,-10f)
        shape(roof,68f,-39f,72f,-39f,72f,-29f,68f,-30f)
        shape(roof,37f,-25f,51f,-40f,67f,-39f,79f,-28f,59f,-27f,51f,-35f,43f,-24f)
        for(row in 0..3) drawLine(roof.copy(alpha=.27f),Offset(43f,-23f+row*3f),Offset(71f,-24f+row*3f),.7f)
        shape(roof,47f,-22f,53f,-22f,53f,-11f,47f,-11f)
        shape(if(night || scene==Scene.DUSK) golden else Color(0xFFD1AD85),58f,-24f,68f,-24f,68f,-17f,58f,-17f)
        drawLine(timber,Offset(63f,-24f),Offset(63f,-17f),1.1f)
        drawLine(timber,Offset(58f,-20f),Offset(68f,-20f),.8f)
        for(post in listOf(3f,21f,39f)) drawLine(roof,Offset(post,-6f),Offset(post,2f-post*.06f),2.2f)
        shape(timber,0f,-6f,45f,-12f,49f,-9f,0f,-3f)
        drawLine(roof,Offset(9f,-7f),Offset(9f,-23f),1.5f)
        drawLine(roof,Offset(9f,-23f),Offset(4f,-23f),1.5f)
        val lantern=Offset(4f,-19.5f)
        if(frame.lit) {
            drawCircle(Brush.radialGradient(listOf(golden.copy(alpha=.68f),golden.copy(alpha=0f)),lantern,17f),17f,lantern)
            repeat(8) { row ->
                val center=4f+kotlin.math.sin(row*2f)*1.9f; val half=(9-row)*.78f; val depth=2f+row*2.1f
                drawLine(golden.copy(alpha=.58f-row*.057f),Offset(center-half,depth),Offset(center+half,depth),1.25f,StrokeCap.Round)
            }
        }
        shape(roof,1f,-22f,7f,-22f,6f,-17f,2f,-17f)
        drawCircle(if(frame.lit) golden else timber,1.7f,lantern)
    }
    withTransform({ translate(mast,waterline); scale(unit,unit,Offset.Zero) }) {
        drawLine(roof,Offset(0f,-36f),Offset(0f,-2f),1.05f)
        drawPath(Path().apply { moveTo(-1f,-35f); quadraticBezierTo(-4f,-20f,-17f,-7f); lineTo(-1f,-8f); close() },cloth)
        shape(Color(0xFFF0E7CF),2f,-29f,15f,-8f,2f,-8f)
        shape(roof,-20f,-5f,-7f,-3.8f,18f,-5.5f,12f,-.5f,-13f,0f)
        drawLine(cloth.copy(alpha=.28f),Offset(-11f,3f),Offset(13f,3f),1.3f,StrokeCap.Round)
    }
    return mast
}

private fun lerpPosition(start:Float,end:Float,progress:Float)=start+(end-start)*progress
