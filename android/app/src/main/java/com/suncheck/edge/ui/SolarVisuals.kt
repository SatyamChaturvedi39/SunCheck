package com.suncheck.edge.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.suncheck.edge.display
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.ln1p

/** An editorial illustration of solar collectors, drawn in the available space. */
@Composable
internal fun SolarField() {
    Canvas(Modifier.fillMaxWidth().height(92.dp)) {
        val w=size.width
        val h=size.height
        fun p(x:Float,y:Float)=Offset(w*x,h*y)
        val sun=p(.77f,.51f)
        drawRect(Brush.linearGradient(listOf(Color(0xff13383e),Color(0xff44776a),Color(0xffe1aa69)),p(0f,0f),p(1f,1f)))
        drawCircle(Brush.radialGradient(listOf(Color(0x99ffd481),Color.Transparent),sun,h*.94f),h*.94f,sun)
        drawCircle(Color(0xffffdc93),h*.23f,sun)
        fun hill(c:Color, y:Float, crest:Float) {
            val path=Path().apply {
                moveTo(0f,h*y)
                cubicTo(w*.18f,h*crest,w*.29f,h*(y+.28f),w*.49f,h*y)
                cubicTo(w*.69f,h*(y-.26f),w*.79f,h*crest,w,h*(y-.05f))
                lineTo(w,h);lineTo(0f,h);close()
            }
            drawPath(path,c)
        }
        hill(Color(0xff638477),.77f,.40f)
        hill(Color(0xff335e58),.90f,.59f)
        for (i in -1..4) {
            val x=i*.25f
            val panel=Path().apply {
                moveTo(w*x,h*.77f);lineTo(w*(x+.226f),h*.77f)
                lineTo(w*(x+.159f),h*1.08f);lineTo(w*(x-.085f),h*1.08f);close()
            }
            drawPath(panel,Color(0xff143b42))
            drawPath(panel,Color(0xff91b6a0),style=Stroke(1.dp.toPx()))
            for (j in 1..3) drawLine(Color(0xff60877e),p(x+.056f*j,.77f),p(x-.081f+.061f*j,1.08f),.5.dp.toPx())
            drawLine(Color(0xff60877e),p(x-.04f,.92f),p(x+.193f,.92f),.5.dp.toPx())
        }
    }
}

@Composable
internal fun LightDial(lux: Double?, bright: Boolean, source: String) {
    val ink=Color(0xff102f36)
    val accent=if(bright) Color(0xffffcc73) else Color(0xffa6dec9)
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(ink).padding(18.dp),
        horizontalAlignment=Alignment.CenterHorizontally) {
        Text(source,color=Color(0xffc8ded4),fontSize=14.sp)
        Box(Modifier.fillMaxWidth().heightIn(min=168.dp),contentAlignment=Alignment.Center) {
            Canvas(Modifier.size(163.dp)) {
                val r=size.minDimension*.42f
                val fraction=(ln1p(lux ?: 0.0)/ln1p(120000.0)).coerceIn(0.0,1.0).toFloat()
                val start=135f
                val origin=center-Offset(r,r)
                val bounds=Size(2*r,2*r)
                val stroke=Stroke(5.dp.toPx(),cap=StrokeCap.Round)
                drawArc(Color(0xff39575c),start,270f,false,origin,bounds,style=stroke)
                if(fraction>0) drawArc(accent,start,270f*fraction,false,origin,bounds,style=stroke)
                for(i in 0..24) {
                    val angle=Math.toRadians((start+270.0*i/24))
                    val direction=Offset(cos(angle).toFloat(),sin(angle).toFloat())
                    drawLine(if(i/24f<=fraction) accent else Color(0xff78918e),center+direction*(r+5.dp.toPx()),
                        center+direction*(r+(if(i%4==0) 11 else 8).dp.toPx()),1.dp.toPx())
                }
            }
            Column(horizontalAlignment=Alignment.CenterHorizontally) {
                Text(if(lux==null) "Waiting" else if(bright) "Bright" else "Dark",color=accent,fontWeight=FontWeight.Bold,fontSize=24.sp)
                Text(if(lux==null) "Awaiting light" else "${display(lux)} lx",color=Color.White,fontSize=14.sp)
            }
        }
        Text("ESP32 indicator  ·  ${if(bright) "On" else "Off"}",color=accent,fontWeight=FontWeight.SemiBold)
    }
}
