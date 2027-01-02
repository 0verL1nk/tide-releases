@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class,androidx.compose.material3.ExperimentalMaterial3Api::class)
package dev.tide.link

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import org.json.*
import kotlin.math.abs

@Composable internal fun NetWorthSection(all:List<JSONObject>){
    val c=colours
    val masked=MaskAmounts.current
    var span by rememberSaveable{mutableIntStateOf(30)}
    val filtered=filterHistory(all,span)
    val series=buildNavSeries(filtered)
    val firstKey=series.ordered.firstOrNull()?.let{snapshotKey(it)}.orEmpty()
    val lastKey=series.ordered.lastOrNull()?.let{snapshotKey(it)}.orEmpty()
    var selectedPos by remember(span,series.ordered.size,firstKey,lastKey,series.validIndices.size){
        mutableIntStateOf(series.validIndices.lastIndex.coerceAtLeast(0))
    }
    val safePos=selectedPos.coerceIn(0,series.validIndices.lastIndex.coerceAtLeast(0))
    val selectedRow=series.validIndices.getOrNull(safePos)?.let{series.ordered[it]}
    Column(Modifier.fillMaxWidth().padding(horizontal=4.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
            Label("净值走势",18,c.ink,bold=true,modifier=Modifier.weight(1f))
            if(masked){
                Label(concealed,18,c.ink,bold=true)
            }else if(selectedRow!=null){
                if(safePos!=series.validIndices.lastIndex){
                    Label(stamp(selectedRow.at,"MM/dd HH:mm"),12,c.muted)
                    Label(selectedRow.navText,18,c.accent,bold=true)
                }else{
                    Label(selectedRow.navText,18,c.ink,bold=true)
                }
            }
        }
        if(masked){
            Box(Modifier.fillMaxWidth().height(156.dp).background(c.elevated,RoundedCornerShape(12.dp))
                .semantics{contentDescription="净值走势已隐藏"},contentAlignment=Alignment.Center){
                Label(concealed,18,c.muted)
            }
            if(series.monotonic){
                OverviewAxisLabels(series.ordered)
            }
        }else if(series.ordered.size<2){
            Hint(if(all.size<2)"历史不足，至少需要两个时间点" else "当前区间记录不足，可切换更长区间")
        }else if(!series.monotonic||!series.ready){
            Hint("净值记录待核实，暂停连线")
        }else{
            OverviewNavChart(series,safePos,156.dp){selectedPos=it}
            if(series.validIndices.size<series.ordered.size){
                Hint("部分时点待核实，缺口未连线")
            }
        }
        val ranges=listOf(7 to "近一周",30 to "近一月",90 to "近三月",0 to "全部")
        val activeRange=ranges.indexOfFirst{it.first==span}.coerceAtLeast(0)
        SegmentedTabs(ranges.map{it.second},activeRange,{span=ranges[it].first},Modifier.fillMaxWidth())
    }
}

@Composable private fun OverviewAxisLabels(ordered:List<JSONObject>,startPad:Dp=0.dp){
    val c=colours
    val firstAt=snapshotAt(ordered.first())
    val lastAt=snapshotAt(ordered.last())
    val midAt=(firstAt+lastAt)/2L
    val firstLabel=navAxisDate(firstAt,firstAt,lastAt)
    val lastLabel=navAxisDate(lastAt,firstAt,lastAt)
    val midLabel=navAxisDate(midAt,firstAt,lastAt)
    val showMid=ordered.size>=3&&lastAt>firstAt&&midLabel!=firstLabel&&midLabel!=lastLabel
    Row(Modifier.fillMaxWidth().padding(start=startPad),horizontalArrangement=Arrangement.SpaceBetween){
        Label(firstLabel,12,c.muted)
        if(showMid)Label(midLabel,12,c.muted)
        Label(lastLabel,12,c.muted)
    }
}

@Composable private fun OverviewNavChart(series:NavSeries,selectedPos:Int,height:Dp,onSelect:(Int)->Unit){
    val c=colours
    val ordered=series.ordered
    val validIndices=series.validIndices
    val validRows=validIndices.map{ordered[it]}
    val low=validRows.minOf{rowNav(it)}
    val high=validRows.maxOf{rowNav(it)}
    val range=high-low
    val xs=series.xs
    val validXs=validIndices.map{xs[it]}
    val selIdx=validIndices[selectedPos]
    val selRow=ordered[selIdx]
    val topLabel=if(range>0.0)navTickLabel(high,range) else selRow.navText
    val midLabel=if(range>0.0)navTickLabel((high+low)/2.0,range) else null
    val lowLabel=if(range>0.0)navTickLabel(low,range) else null
    val scale=LocalDensity.current.fontScale
    val axisW=(maxOf(
        textWidth(topLabel,12f,scale),
        midLabel?.let{textWidth(it,12f,scale)}?:0f,
        lowLabel?.let{textWidth(it,12f,scale)}?:0f
    )+10f).dp
    Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(6.dp)){
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
            Column(Modifier.width(axisW).height(height),verticalArrangement=if(range==0.0)Arrangement.Center else Arrangement.SpaceBetween){
                Label(topLabel,12,c.muted)
                if(midLabel!=null)Label(midLabel,12,c.muted)
                if(lowLabel!=null)Label(lowLabel,12,c.muted)
            }
            Canvas(Modifier.weight(1f).height(height).padding(horizontal=6.dp)
                .semantics{
                    contentDescription="净值，${fullTime(selRow.at)}，${selRow.navText}"
                    customActions=listOf(
                        CustomAccessibilityAction("上一条"){if(selectedPos>0){onSelect(selectedPos-1);true}else false},
                        CustomAccessibilityAction("下一条"){if(selectedPos<validIndices.lastIndex){onSelect(selectedPos+1);true}else false}
                    )
                }
                .pointerInput(ordered,validIndices){
                    detectTapGestures{p->
                        if(size.width<=0)return@detectTapGestures
                        val frac=(p.x/size.width).coerceIn(0f,1f)
                        onSelect(validXs.indices.minByOrNull{abs(frac-validXs[it])}?:0)
                    }
                }
                .pointerInput(ordered,validIndices){
                    detectHorizontalDragGestures{change,_->
                        if(size.width<=0)return@detectHorizontalDragGestures
                        val frac=(change.position.x/size.width).coerceIn(0f,1f)
                        onSelect(validXs.indices.minByOrNull{abs(frac-validXs[it])}?:0)
                    }
                }){
                val pad=10.dp.toPx()
                val dash=PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(),4.dp.toPx()))
                for(y in listOf(pad,size.height/2f,size.height-pad)){
                    drawLine(c.line.copy(alpha=0.8f),Offset(0f,y),Offset(size.width,y),0.8.dp.toPx(),pathEffect=dash)
                }
                fun pointAt(idx:Int):Offset{
                    val f=if(range==0.0)0.5f else ((rowNav(ordered[idx])-low)/range).toFloat()
                    return Offset(xs[idx]*size.width,pad+(1f-f)*(size.height-2f*pad))
                }
                val fillBrush=Brush.verticalGradient(listOf(c.accent.copy(alpha=0.18f),Color.Transparent),
                    startY=pad,endY=size.height-pad)
                val lineStroke=Stroke(width=2.2.dp.toPx(),cap=StrokeCap.Round,join=StrokeJoin.Round)
                for(seg in series.segments){
                    if(seg.size==1){
                        drawCircle(c.accent,3.2.dp.toPx(),pointAt(seg.first()))
                    }else{
                        val pts=seg.map{pointAt(it)}
                        val line=Path().apply{
                            pts.forEachIndexed{i,p->if(i==0)moveTo(p.x,p.y) else lineTo(p.x,p.y)}
                        }
                        val fill=Path().apply{
                            addPath(line)
                            lineTo(pts.last().x,size.height-pad)
                            lineTo(pts.first().x,size.height-pad)
                            close()
                        }
                        drawPath(fill,fillBrush)
                        drawPath(line,c.accent,style=lineStroke)
                    }
                }
                val selPoint=pointAt(selIdx)
                if(selectedPos!=validIndices.lastIndex){
                    drawLine(c.accent.copy(alpha=0.4f),selPoint,Offset(selPoint.x,size.height-pad),1.dp.toPx(),pathEffect=dash)
                }
                drawCircle(c.accent.copy(alpha=0.22f),9.dp.toPx(),selPoint)
                drawCircle(c.canvas,5.5.dp.toPx(),selPoint)
                drawCircle(c.accent,3.8.dp.toPx(),selPoint)
            }
        }
        OverviewAxisLabels(ordered,startPad=axisW+6.dp)
    }
}
