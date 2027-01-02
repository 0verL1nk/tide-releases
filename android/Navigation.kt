@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class,androidx.compose.material3.ExperimentalMaterial3Api::class)
package dev.tide.link

import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import kotlinx.coroutines.launch
import androidx.activity.*
import androidx.activity.compose.*
import androidx.compose.runtime.*
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.*
import org.json.*
import java.util.*

@Composable internal fun Main.Privacy(){
    Action(if(hidden)"closed" else "eye",if(hidden)"显示金额" else "隐藏金额"){
        toggleMask()
    }
}
private class NavGlyph(val strokes:List<Pair<String,Float>>,val fills:List<String> = emptyList(),
    val solidStrokes:List<Pair<String,Float>> = emptyList(),val cutFills:List<String> = emptyList(),
    val cutStrokes:List<Pair<String,Float>> = emptyList())
private class NavInk(g:NavGlyph){
    private fun p(d:String)=PathParser().parsePathString(d).toPath()
    val strokes=g.strokes.map{p(it.first) to it.second}
    val fills=g.fills.map{p(it)}
    val solidStrokes=g.solidStrokes.map{p(it.first) to it.second}
    val cutFills=g.cutFills.map{p(it)}
    val cutStrokes=g.cutStrokes.map{p(it.first) to it.second}
}
private const val navWave="M 6.5 15.8 C 8 15.8 9 14.45 10.5 14.45 C 11.9 14.45 13.2 15.88 14.6 15.88 C 16.1 15.88 17 14.45 17.5 14.45"
private const val navFlap="M 2.15 12 C 4.2 12.95 8.3 13.76 12 13.85 C 15.7 13.76 19.8 12.95 21.85 12"
private const val navClasp="M 12 12.7 V 15.7"
private const val navArrow="M 2.25 5.45 V 10.25 H 7"
private const val navHands="M 12.1 6.9 V 12.3 L 16.05 14.76"
// 底栏专用矢量：24 单位画布；strokes 为灰蓝线框，fills/solidStrokes 为选中实心，cut* 用底栏底色留白。
private val navGlyphs=mapOf(
    "today" to NavGlyph(
        strokes=listOf(
            "M 2.4 10.525 L 2.4 18.6 A 3 3 0 0 0 5.4 21.6 L 18.6 21.6 A 3 3 0 0 0 21.6 18.6 L 21.6 10.525 A 3.4 3.4 0 0 0 20.24 7.805 L 13.56 2.795 A 2.6 2.6 0 0 0 10.44 2.795 L 3.76 7.805 A 3.4 3.4 0 0 0 2.4 10.525 Z" to 1.8f,
            navWave to 2f),
        fills=listOf("M 1.5 10.525 L 1.5 18.6 A 3.9 3.9 0 0 0 5.4 22.5 L 18.6 22.5 A 3.9 3.9 0 0 0 22.5 18.6 L 22.5 10.525 A 4.3 4.3 0 0 0 20.78 7.085 L 14.1 2.075 A 3.5 3.5 0 0 0 9.9 2.075 L 3.22 7.085 A 4.3 4.3 0 0 0 1.5 10.525 Z"),
        cutStrokes=listOf(navWave to 2f)),
    "portfolio" to NavGlyph(
        strokes=listOf(
            "M 1.65 9.35 L 1.65 18.5 A 3.1 3.1 0 0 0 4.75 21.6 L 19.25 21.6 A 3.1 3.1 0 0 0 22.35 18.5 L 22.35 9.35 A 2.7 2.7 0 0 0 19.65 6.65 L 4.35 6.65 A 2.7 2.7 0 0 0 1.65 9.35 Z" to 1.8f,
            "M 7.875 6.65 V 4.5 A 1.8 1.8 0 0 1 9.675 2.7 H 14.325 A 1.8 1.8 0 0 1 16.125 4.5 V 6.65" to 1.8f,
            navFlap to 1.8f,
            navClasp to 2f),
        fills=listOf(
            "M 0.75 9.35 L 0.75 18.5 A 4 4 0 0 0 4.75 22.5 L 19.25 22.5 A 4 4 0 0 0 23.25 18.5 L 23.25 9.35 A 3.6 3.6 0 0 0 19.65 5.75 L 4.35 5.75 A 3.6 3.6 0 0 0 0.75 9.35 Z",
            "M 7 6.5 V 4.5 A 2.7 2.7 0 0 1 9.7 1.8 H 14.3 A 2.7 2.7 0 0 1 17 4.5 V 6.5 Z"),
        cutFills=listOf("M 8.75 5.75 V 4.6 A 1 1 0 0 1 9.75 3.6 H 14.25 A 1 1 0 0 1 15.25 4.6 V 5.75 Z"),
        cutStrokes=listOf(navFlap to 1.8f,navClasp to 2f)),
    "history" to NavGlyph(
        strokes=listOf(
            "M 2.282 10.311 A 9.9 9.9 0 1 1 3.259 16.848" to 1.8f,
            navArrow to 1.8f,
            navHands to 1.8f),
        fills=listOf("M 3.4 12.2 A 8.6 8.6 0 1 0 20.6 12.2 A 8.6 8.6 0 1 0 3.4 12.2 Z"),
        solidStrokes=listOf(navArrow to 2f),
        cutStrokes=listOf(navHands to 2f)),
    "more" to NavGlyph(
        strokes=listOf(
            "M 5 2.4 H 7.75 A 2.6 2.6 0 0 1 10.35 5 V 7.75 A 2.6 2.6 0 0 1 7.75 10.35 H 5 A 2.6 2.6 0 0 1 2.4 7.75 V 5 A 2.6 2.6 0 0 1 5 2.4 Z" to 1.8f,
            "M 16.25 2.4 H 19 A 2.6 2.6 0 0 1 21.6 5 V 7.75 A 2.6 2.6 0 0 1 19 10.35 H 16.25 A 2.6 2.6 0 0 1 13.65 7.75 V 5 A 2.6 2.6 0 0 1 16.25 2.4 Z" to 1.8f,
            "M 5 13.65 H 7.75 A 2.6 2.6 0 0 1 10.35 16.25 V 19 A 2.6 2.6 0 0 1 7.75 21.6 H 5 A 2.6 2.6 0 0 1 2.4 19 V 16.25 A 2.6 2.6 0 0 1 5 13.65 Z" to 1.8f,
            "M 16.25 13.65 H 19 A 2.6 2.6 0 0 1 21.6 16.25 V 19 A 2.6 2.6 0 0 1 19 21.6 H 16.25 A 2.6 2.6 0 0 1 13.65 19 V 16.25 A 2.6 2.6 0 0 1 16.25 13.65 Z" to 1.8f),
        fills=listOf(
            "M 5 1.5 H 7.75 A 3.5 3.5 0 0 1 11.25 5 V 7.75 A 3.5 3.5 0 0 1 7.75 11.25 H 5 A 3.5 3.5 0 0 1 1.5 7.75 V 5 A 3.5 3.5 0 0 1 5 1.5 Z",
            "M 16.25 1.5 H 19 A 3.5 3.5 0 0 1 22.5 5 V 7.75 A 3.5 3.5 0 0 1 19 11.25 H 16.25 A 3.5 3.5 0 0 1 12.75 7.75 V 5 A 3.5 3.5 0 0 1 16.25 1.5 Z",
            "M 5 12.75 H 7.75 A 3.5 3.5 0 0 1 11.25 16.25 V 19 A 3.5 3.5 0 0 1 7.75 22.5 H 5 A 3.5 3.5 0 0 1 1.5 19 V 16.25 A 3.5 3.5 0 0 1 5 12.75 Z",
            "M 16.25 12.75 H 19 A 3.5 3.5 0 0 1 22.5 16.25 V 19 A 3.5 3.5 0 0 1 19 22.5 H 16.25 A 3.5 3.5 0 0 1 12.75 19 V 16.25 A 3.5 3.5 0 0 1 16.25 12.75 Z"))
)
@Composable private fun NavIcon(name:String,tint:Color,active:Boolean,bar:Color){
    val ink=remember(name){NavInk(navGlyphs.getValue(name))}
    Canvas(Modifier.size(24.dp)){
        val factor=size.width/24f
        fun mark(path:Path,width:Float,color:Color)=drawPath(path,color,
            style=androidx.compose.ui.graphics.drawscope.Stroke(width=width,cap=StrokeCap.Round,join=StrokeJoin.Round))
        drawContext.canvas.save()
        drawContext.canvas.scale(factor,factor)
        if(active){
            ink.fills.forEach{drawPath(it,tint)}
            ink.solidStrokes.forEach{(path,width)->mark(path,width,tint)}
            ink.cutFills.forEach{drawPath(it,bar)}
            ink.cutStrokes.forEach{(path,width)->mark(path,width,bar)}
        }else ink.strokes.forEach{(path,width)->mark(path,width,tint)}
        drawContext.canvas.restore()
    }
}
@Composable internal fun Main.Nav(rail:Boolean,scrolls:List<ScrollState>){
    val scope=rememberCoroutineScope()
    fun open(i:Int){if(tab==i)scope.launch{scrolls[i].animateScrollTo(0)} else tab=i}
    val items=listOf("概览" to "today","持仓" to "portfolio","历史" to "history","更多" to "more")
    val c=colours
    if(rail)NavigationRail(containerColor=Color.Transparent,windowInsets=WindowInsets(0)){
        items.forEachIndexed{i,(name,path)->
            NavigationRailItem(tab==i,{open(i)},{Glyph(path,if(tab==i)c.accent else c.muted)},label={Label(name,13,bold=tab==i)})
        }
    }else{
        val compact=LocalConfiguration.current.screenHeightDp<600
        val bar=c.pick(0xffffffff,0xff182c48)
        Surface(Modifier.fillMaxWidth().padding(horizontal=14.dp).padding(top=if(compact)4.dp else 6.dp,bottom=if(compact)4.dp else 8.dp),
            shape=RoundedCornerShape(30.dp),color=bar,border=BorderStroke(0.75.dp,c.pick(0xffe5edf9,0xff2a4160)),shadowElevation=6.dp){
            Row(Modifier.fillMaxWidth().padding(horizontal=7.dp).selectableGroup()){
                items.forEachIndexed{i,(name,path)->
                    val active=tab==i
                    val tint by animateColorAsState(if(active)c.accent else c.muted,label="目的地")
                    Column(Modifier.weight(1f).selectable(active,role=Role.Tab){open(i)}.heightIn(min=66.dp).padding(vertical=9.dp),
                        horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){
                        NavIcon(path,tint,active,bar)
                        Spacer(Modifier.height(8.dp))
                        Label(name,12,tint,active)
                    }
                }
            }
        }
    }
}
@Composable internal fun Main.Settings(dark:Boolean){
    val c=colours
    Block{
        Row(Modifier.fillMaxWidth().clickable(enabled=!authBusy){if(host.isEmpty())sheet="login" else signOut()}.padding(16.dp),
            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
            Glyph(if(host.isEmpty())"lock" else "exit",c.accent,24)
            Column(Modifier.weight(1f)){
                Label(if(host.isEmpty())"连接账本" else "退出连接",18,bold=true)
                Hint(if(host.isEmpty())"未连接" else host)
            }
            Glyph("right",c.muted,16)
        }
    }
    Block{
        Option(if(dark)"moon" else "sun","外观",modes[mode]){sheet="theme"}
        Option(if(hidden)"closed" else "eye",if(hidden)"显示金额" else "隐藏金额","所有页面"){toggleMask()}
        Option("refresh","应用更新",updates.release?.let{"可更新至 "+it.name}?:updates.version){sheet="update"}
    }
    Text("只读连接，切至后台自动隐藏私人记录。",Modifier.padding(horizontal=12.dp),color=c.muted,fontSize=13.sp)
}
