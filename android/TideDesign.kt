@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class,androidx.compose.material3.ExperimentalMaterial3Api::class)
package dev.tide.link

import androidx.activity.*
import androidx.activity.compose.*
import androidx.compose.runtime.*
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.*
import org.json.*
import java.util.*

internal val paths = mapOf(
    "more" to "M4 4 H10 V10 H4 Z M14 4 H20 V10 H14 Z M4 14 H10 V20 H4 Z M14 14 H20 V20 H14 Z",
    "cash" to "M20 9 H3 V20 H21 V9 H20 V5 H4 L3 9 M16 14 H17",
    "right" to "M9 5 L16 12 L9 19",
    "back" to "M20 12 H4 M11 5 L4 12 L11 19",
    "tide" to "M2 10 C6 10 8 4 12 7 S18 11 22 6 M2 16 C6 16 8 10 12 13 S18 17 22 12",
    "sun" to "M16 12 A4 4 0 1 1 8 12 A4 4 0 1 1 16 12 M12 2 V4 M12 20 V22 M2 12 H4 M20 12 H22 M5 5 L6.5 6.5 M17.5 17.5 L19 19 M19 5 L17.5 6.5 M6.5 17.5 L5 19",
    "moon" to "M20.8 14.1 A9 9 0 0 1 9.9 3.2 A9 9 0 1 0 20.8 14.1 Z",
    "lock" to "M6 10 H18 Q20 10 20 12 V19 Q20 21 18 21 H6 Q4 21 4 19 V12 Q4 10 6 10 Z M7 10 V8 A5 5 0 0 1 17 8 V10 M12 14 V17",
    "refresh" to "M21 4 V10 H15 M3 20 V14 H9 M21 10 A9 9 0 0 0 4 8 M3 14 A9 9 0 0 0 20 16",
    "clock" to "M21 12 A9 9 0 1 0 3 12 A9 9 0 0 0 21 12 M12 7 V12 L15 14",
    "done" to "M21 12 A9 9 0 1 0 3 12 A9 9 0 0 0 21 12 M8 12 L11 15 L16 9",
    "warn" to "M10.3 4 Q12 1.5 13.7 4 L22 18 Q23 20 20 20 H4 Q1 20 2 18 Z M12 9 V13 M12 16 V16.3",
    "note" to "M6 3 H18 Q20 3 20 5 V19 Q20 21 18 21 H6 Q4 21 4 19 V5 Q4 3 6 3 Z M8 8 H16 M8 12 H16 M8 16 H12",
    "portfolio" to "M3 8 H21 V20 H3 Z M8 8 V5 Q8 4 9 4 H15 Q16 4 16 5 V8 M3 13 H21 M12 12 V15",
    "history" to "M3 4 V10 H9 M3.5 10 A9 9 0 1 1 4 16 M12 7 V12 L15 14",
    "today" to "M3 10 L12 3 L21 10 V20 H15 V14 H9 V20 H3 Z",
    "expand" to "M6 9 L12 15 L18 9",
    "exit" to "M10 4 H4 V20 H10 M8 12 H21 M16 7 L21 12 L16 17",
    "chart" to "M3 4 V20 H21 M7 14 L11 9 L15 12 L21 5",
    "target" to "M21 12 A9 9 0 1 0 3 12 A9 9 0 0 0 21 12 M16 12 A4 4 0 1 0 8 12 A4 4 0 0 0 16 12",
    "spark" to "M12 3 L14 8.6 L19.6 10.6 L14 12.6 L12 18.2 L10 12.6 L4.4 10.6 L10 8.6 Z M18.8 15.2 L19.6 17.2 L21.6 18 L19.6 18.8 L18.8 20.8 L18 18.8 L16 18 L18 17.2 Z M5.2 15.2 L5.8 16.6 L7.2 17.2 L5.8 17.8 L5.2 19.2 L4.6 17.8 L3.2 17.2 L4.6 16.6 Z",
    "eye" to "M2 12 Q12 -3 22 12 Q12 27 2 12 Z M15 12 A3 3 0 1 0 9 12 A3 3 0 1 0 15 12",
    "closed" to "M3 3 L21 21 M3 10 Q2 11 2 12 Q9 22 16 18 M8 6 Q16 3 22 12 L20 15"
)
internal class Palette(private val night:Boolean) {
    fun pick(day:Long,dark:Long) = Color(if(night) dark else day)
    val canvas=pick(0xfff3f5f9,0xff090b0f)
    val surface=pick(0xffffffff,0xff16191f)
    val sky=pick(0xffdbe7ff,0xff192e51)
    val elevated=pick(0xfff2f6fc,0xff1e2634)
    val ink=pick(0xff151c2a,0xfff4f6fb)
    val muted=pick(0xff566378,0xffa5adbc)
    val line=pick(0xffe0e5ec,0xff2b3039)
    val control=pick(0xff657386,0xff9aa5b7)
    val accent=pick(0xff2057c8,0xff78aaff)
    val soft=pick(0xffe7efff,0xff1c2b45)
    val gain=pick(0xffb82439,0xffff7579)
    val loss=pick(0xff00725a,0xff30d2ad)
    val warn=pick(0xff8b5104,0xffffbf6e)
    val attention=pick(0xfffff0d9,0xff422e1b)
}
internal const val concealed="••••••"
internal val MaskAmounts=compositionLocalOf{false}
internal val tones = staticCompositionLocalOf { Palette(false) }
internal val colours @Composable get() = tones.current
@Composable internal fun Glyph(name:String,color:Color,size:Int=22,desc:String?=null){
    val path=remember(name){PathParser().parsePathString(paths.getValue(name)).toPath()}
    Canvas(Modifier.size(size.dp).semantics{if(desc!=null) contentDescription=desc}){
        val factor=this.size.width/24f
        drawContext.canvas.save()
        drawContext.canvas.scale(factor,factor)
        drawPath(path,color,style=androidx.compose.ui.graphics.drawscope.Stroke(
            width=if(name=="tide")2.5f else 1.8f,cap=StrokeCap.Round,join=StrokeJoin.Round))
        drawContext.canvas.restore()
    }
}
@Composable internal fun Action(name:String,desc:String,enabled:Boolean=true,action:()->Unit){
    IconButton(action,enabled=enabled){ Glyph(name,if(enabled)colours.ink else colours.control,desc=desc) }
}
@Composable internal fun Label(value:String,size:Int,color:Color=colours.ink,bold:Boolean=false,modifier:Modifier=Modifier,weight:FontWeight?=null){
    Text(value,modifier=modifier,color=color,style=TextStyle(fontSize=size.sp,lineHeight=(size*1.32f).sp,
        fontWeight=weight ?: if(bold)FontWeight.SemiBold else FontWeight.Normal,fontFeatureSettings="tnum"))
}
@Composable internal fun Hint(value:String,modifier:Modifier=Modifier)=Label(value,14,colours.muted,modifier=modifier)
@Composable internal fun Title(icon:String,value:String){
    Row(Modifier.semantics(mergeDescendants=true){heading()},verticalAlignment=Alignment.CenterVertically,
        horizontalArrangement=Arrangement.spacedBy(8.dp)){
        Glyph(icon,colours.accent,20); Label(value,18,bold=true)
    }
}
@Composable internal fun Profit(row:JSONObject,key:String,size:Int){
    if(row.isNull(key)){ Hint("待核实"); return }
    val v=row.getLong(key)
    Amount(money(v,true),size,when{v>0->colours.gain;v<0->colours.loss;else->colours.ink})
}

internal fun category(p:JSONObject)=when(p.optString("kind")){
    "cash"->"现金";"equity"->"权益";"pending"->"在途";else->"其他"
}
@Composable internal fun IconTile(icon:String,caution:Boolean=false){
    val c=colours
    Surface(color=if(caution)c.attention else c.soft,shape=RoundedCornerShape(9.dp)){
        Box(Modifier.size(34.dp),contentAlignment=Alignment.Center){Glyph(icon,if(caution)c.warn else c.accent,21)}
    }
}
@Composable internal fun Option(icon:String,name:String,note:String,tap:()->Unit){
    val c=colours
    Row(Modifier.fillMaxWidth().clickable(onClick=tap).heightIn(min=58.dp).padding(horizontal=16.dp,vertical=8.dp),
        horizontalArrangement=Arrangement.spacedBy(12.dp),verticalAlignment=Alignment.CenterVertically){
        Glyph(icon,c.ink,21);Box(Modifier.weight(1f)){Label(name,16)}
        Label(note,13,c.muted);Glyph("right",c.muted,16)
    }
}
@Composable internal fun Amount(text:String,size:Int,color:Color=colours.ink,modifier:Modifier=Modifier){
    if(MaskAmounts.current && text.contains("¥")){Label(concealed,size,colours.ink,true,modifier);return}
    Text(text,modifier=modifier,color=color,style=TextStyle(fontSize=size.sp,lineHeight=(size*1.32f).sp,
        fontWeight=if(size>=30)FontWeight.SemiBold else FontWeight.Medium,fontFeatureSettings="tnum",
        letterSpacing=0.sp))
}
@Composable internal fun Main.Fact(label:String,value:String,tint:Color=colours.ink){
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
        Box(Modifier.weight(1f)){Label(label,14,colours.muted)}
        Box(Modifier.weight(1.4f),contentAlignment=Alignment.CenterEnd){Label(if(hidden && value !in listOf("未核实","未提供","金额未提供"))concealed else value,16,if(hidden)colours.ink else tint,true)}
    }
}
@Composable internal fun Block(hero:Boolean=false,body:@Composable ColumnScope.()->Unit){
    val c=colours
    val shape=RoundedCornerShape(if(hero)16.dp else 12.dp)
    Surface(shape=shape,color=c.surface,border=if(hero)BorderStroke(1.dp,c.control.copy(alpha=.19f)) else null){
        Column(Modifier.fillMaxWidth().then(if(hero)Modifier.background(Brush.linearGradient(listOf(c.pick(0xffffffff,0xff1e2634),c.pick(0xfff9fbff,0xff16191f)))) else Modifier),content=body)
    }
}
@Composable internal fun QualityBadge(row:JSONObject,compact:Boolean=false){
    val c=colours
    val color=if(row.ok)c.accent else c.warn
    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(4.dp)){
        Glyph(if(row.ok)"done" else "warn",color,if(compact)13 else 14)
        Label(row.quality,if(compact)13 else 14,color)
    }
}
@Composable internal fun StatusLabels(parts:List<String>,color:Color,size:Int,bold:Boolean=false){
    FlowRow(horizontalArrangement=Arrangement.spacedBy(6.dp),verticalArrangement=Arrangement.spacedBy(2.dp)){
        parts.forEach{Label(it,size,color,bold)}
    }
}
@Composable internal fun StatusPartsRow(parts:List<String>,icon:String,color:Color,size:Int,bold:Boolean=false){
    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(5.dp)){
        Glyph(icon,color,size)
        StatusLabels(parts,color,size,bold)
    }
}
internal fun statusPartColor(part:String,c:Palette)=when(part){"已核实"->c.accent;"正在刷新"->c.muted;else->c.warn}
@Composable internal fun ArrowSlot(){
    Box(Modifier.width(14.dp),contentAlignment=Alignment.Center){Glyph("right",colours.muted,14)}
}
internal fun eventTileIcon(status:String)=when(status){
    "pending","submitted"->"clock"
    "received","settled"->"note"
    else->"warn"
}
internal fun eventStatusIcon(status:String)=when(status){
    "pending","submitted"->"clock"
    "received","settled"->"done"
    "cancelled"->"warn"
    else->"warn"
}
@Composable internal fun ActionSummary(parts:ActionParts,color:Color,secondary:Color,modifier:Modifier=Modifier){
    val scale=LocalDensity.current.fontScale
    val qty=parts.quantity
    Column(modifier,verticalArrangement=Arrangement.spacedBy(4.dp)){
        if(qty==null){
            Label(parts.verb,26,color,modifier=Modifier,weight=FontWeight.SemiBold)
        }else BoxWithConstraints(Modifier.fillMaxWidth()){
            val verbW=textWidth(parts.verb,26f,scale)
            val qtyW=if(qty.startsWith("¥"))moneyWidth(qty,34f,scale) else textWidth(qty,34f,scale)
            if(verbW+8f+qtyW<=maxWidth.value){
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    Label(parts.verb,26,color,weight=FontWeight.SemiBold,modifier=Modifier.alignByBaseline())
                    Amount(qty,34,color,Modifier.alignByBaseline())
                }
            }else Column(verticalArrangement=Arrangement.spacedBy(2.dp)){
                Label(parts.verb,26,color,weight=FontWeight.SemiBold)
                Amount(qty,34,color)
            }
        }
        if(parts.product!=null){
            // Advice payload only carries the instrument code; no unverified product name is invented.
            Label(parts.product,17,secondary,weight=FontWeight.Medium)
        }
    }
}
@Composable internal fun ActionBlock(parts:ActionParts,modifier:Modifier=Modifier){
    val c=colours
    Column(modifier,verticalArrangement=Arrangement.spacedBy(6.dp)){
        ActionSummary(parts,c.ink,c.muted)
        if(parts.deadline!=null)Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)){
            Glyph("clock",c.muted,14)
            Label(parts.deadline,14,c.muted)
        }
    }
}
