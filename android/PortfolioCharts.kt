@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class,androidx.compose.material3.ExperimentalMaterial3Api::class)
package dev.tide.link

import androidx.activity.*
import androidx.activity.compose.*
import androidx.compose.runtime.*
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material3.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import org.json.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import java.util.*
import kotlin.math.abs

internal data class NavSeries(
    val ordered:List<JSONObject>,
    val validIndices:List<Int>,
    val monotonic:Boolean,
    val ready:Boolean,
    val firstAt:Long,
    val lastAt:Long,
    val xs:List<Float>,
    val segments:List<List<Int>>
)

internal fun buildNavSeries(rows:List<JSONObject>):NavSeries{
    val ordered=rows.filter{snapshotAt(it)>0L}
    val monotonic=ordered.size>=2&&ordered.zipWithNext().all{snapshotAt(it.first)<snapshotAt(it.second)}
    val validIndices=if(monotonic)ordered.indices.filter{ordered[it].ok&&rowNav(ordered[it]).isFinite()} else emptyList()
    val firstAt=ordered.firstOrNull()?.let{snapshotAt(it)}?:0L
    val lastAt=ordered.lastOrNull()?.let{snapshotAt(it)}?:0L
    val span=(lastAt-firstAt).toFloat()
    val xs=ordered.map{if(span<=0f).5f else (snapshotAt(it)-firstAt).toFloat()/span}
    val segments=mutableListOf<List<Int>>()
    if(monotonic){
        var cur=mutableListOf<Int>()
        for(i in ordered.indices){
            if(ordered[i].ok&&rowNav(ordered[i]).isFinite()){
                cur.add(i)
            }else if(cur.isNotEmpty()){
                segments.add(cur)
                cur=mutableListOf()
            }
        }
        if(cur.isNotEmpty())segments.add(cur)
    }
    return NavSeries(ordered,validIndices,monotonic,validIndices.size>=2,firstAt,lastAt,xs,segments)
}

internal fun navAxisDate(t:Long,first:Long,last:Long):String{
    val sameDay=stamp(first,"yyyy-MM-dd")==stamp(last,"yyyy-MM-dd")
    val sameYear=stamp(first,"yyyy")==stamp(last,"yyyy")
    return when{
        sameDay->clockTime(t)
        sameYear->stamp(t,"MM/dd")
        else->stamp(t,"yyyy/MM/dd")
    }
}

internal fun navTickLabel(v:Double,range:Double):String=when{
    range<=0.0||range<0.002->String.format(Locale.US,"%.5f",v)
    range<0.02->String.format(Locale.US,"%.4f",v)
    range<0.1->String.format(Locale.US,"%.3f",v)
    else->String.format(Locale.US,"%.2f",v)
}

@Composable internal fun SegmentedTabs(
    options:List<String>,
    selected:Int,
    onSelect:(Int)->Unit,
    modifier:Modifier=Modifier,
    compact:Boolean=false
){
    val c=colours
    if(compact){
        val track=c.elevated
        val activeBg=c.pick(0xffffffff,0xff2b3c58)
        val activeBorder=c.pick(0xffe2e8f2,0xff3b4f70)
        Row(modifier.drawBehind{
            val inset=minOf(4.dp.toPx(),size.height/4f)
            drawRoundRect(color=track,topLeft=Offset(0f,inset),
                size=androidx.compose.ui.geometry.Size(size.width,size.height-inset*2f),
                cornerRadius=androidx.compose.ui.geometry.CornerRadius(10.dp.toPx()))
        }.padding(horizontal=3.dp).selectableGroup(),verticalAlignment=Alignment.CenterVertically){
            options.forEachIndexed{i,name->
                val chosen=selected==i
                Box(Modifier.weight(1f).heightIn(min=48.dp)
                    .selectable(chosen,role=Role.Tab){onSelect(i)}
                    .padding(horizontal=1.dp,vertical=6.dp),contentAlignment=Alignment.Center){
                    Box(Modifier.fillMaxWidth().heightIn(min=34.dp)
                        .then(if(chosen)Modifier.background(activeBg,RoundedCornerShape(8.dp))
                            .border(0.5.dp,activeBorder,RoundedCornerShape(8.dp)) else Modifier)
                        .padding(horizontal=10.dp,vertical=5.dp),contentAlignment=Alignment.Center){
                        Label(name,13,if(chosen)c.accent else c.muted,true)
                    }
                }
            }
        }
    }else{
        Row(modifier.selectableGroup(),horizontalArrangement=Arrangement.spacedBy(4.dp)){
            options.forEachIndexed{i,label->
                val active=selected==i
                Box(Modifier.weight(1f).heightIn(min=48.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(if(active)c.soft else Color.Transparent)
                    .selectable(active,role=Role.Tab){onSelect(i)},
                    contentAlignment=Alignment.Center){
                    Label(label,14,if(active)c.accent else c.muted,bold=active)
                }
            }
        }
    }
}

@Composable internal fun Spark(rows:List<JSONObject>){
    val c=colours
    val low=rows.minOf{it.getDouble("nav")}
    val range=rows.maxOf{it.getDouble("nav")}-low
    Canvas(Modifier.width(54.dp).height(24.dp).semantics{contentDescription="调整净值趋势，详见历史"}){
        val path=Path()
        rows.forEachIndexed{i,r->
            val x=size.width*(r.at-rows.first().at).toFloat()/(rows.last().at-rows.first().at)
            val y=size.height*(if(range==0.0).5f else (1-(r.getDouble("nav")-low)/range).toFloat())
            if(i==0)path.moveTo(x,y)else path.lineTo(x,y)
        }
        drawPath(path,c.accent,style=androidx.compose.ui.graphics.drawscope.Stroke(1.6.dp.toPx(),join=StrokeJoin.Round))
    }
}

@Composable internal fun Mix(items:List<JSONObject>,total:Long){
    val c=colours
    val groups=categoryTotals(items)
    if(MaskAmounts.current){
        FlowRow(horizontalArrangement=Arrangement.spacedBy(14.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
            groups.forEach{group->
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(5.dp)){
                    Box(Modifier.size(6.dp).background(c.control,RoundedCornerShape(2.dp)))
                    Label(group.name,13,c.muted)
                }
            }
            Label(concealed,13,c.muted)
        }
        return
    }
    if(total<=0 || groups.any{it.cents<0} || groups.sumOf{it.cents}!=total){Hint("资产结构待核实");return}
    val colors=groups.map{allocationColor(it.name,c)}
    Row(Modifier.fillMaxWidth().height(6.dp)){
        groups.forEachIndexed{i,group->if(group.cents>0)Box(Modifier.weight(group.cents.toFloat()).fillMaxHeight().background(colors[i]))}
    }
    FlowRow(horizontalArrangement=Arrangement.spacedBy(14.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
        groups.forEachIndexed{i,group->
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(5.dp)){
                Box(Modifier.size(6.dp).background(colors[i],RoundedCornerShape(2.dp)))
                Label(group.name+" "+percentText(group.cents,total),13,c.muted)
            }
        }
    }
}

internal fun allocationColor(name:String,c:Palette)=when(name){
    "权益"->c.accent
    "现金"->c.pick(0xff10a37f,0xff3dd6b2)
    "在途"->c.pick(0xffe69528,0xffffbf6e)
    else->c.pick(0xff8b72df,0xffb29ef7)
}

internal fun allocationSliceColor(index:Int,count:Int,slice:AllocationSlice,holding:Boolean,c:Palette):Color{
    if(!holding)return allocationColor(slice.category,c)
    val palette=listOf(
        c.accent,
        c.pick(0xff8b72df,0xffb29ef7),
        c.pick(0xff2aa9d4,0xff5fd1ee),
        c.pick(0xff10a37f,0xff3dd6b2),
        c.pick(0xffdc6b9c,0xfff38ab6),
        c.pick(0xffe69528,0xffffbf6e),
        c.pick(0xff5267c9,0xff8fa0f0),
        c.pick(0xff3e8398,0xff72b9ce)
    )
    // Avoid giving the last wrapped segment the same hue as the 12 o'clock segment.
    val pick=if(count>1&&index==count-1&&index%palette.size==0)4 else index%palette.size
    return palette[pick]
}

@Composable internal fun CenterLabel(value:String,size:Int,color:Color,bold:Boolean=false,modifier:Modifier=Modifier){
    Text(value,modifier=modifier,color=color,style=TextStyle(fontSize=size.sp,lineHeight=(size*1.28f).sp,
        fontWeight=if(bold)FontWeight.SemiBold else FontWeight.Normal,fontFeatureSettings="tnum",textAlign=TextAlign.Center))
}

@Composable internal fun AllocationDonut(slices:List<AllocationSlice>,total:Long,snapshotTime:String,selected:AllocationSlice?,holding:Boolean,masked:Boolean,onToggle:(String)->Unit){
    val c=colours
    val active=if(masked)null else selected
    val scale=LocalDensity.current.fontScale
    Box(Modifier.size(208.dp).pointerInput(masked,slices,total,active?.key){
        if(!masked&&total>0L&&slices.any{it.cents>0L}){
            val inner=82.dp.toPx();val outer=104.dp.toPx()
            val cx=size.width/2f;val cy=size.height/2f
            val lastPositiveIdx=slices.indexOfLast{it.cents>0L}
            detectTapGestures{p->
                val dx=p.x-cx;val dy=p.y-cy
                val dist=Math.sqrt((dx*dx+dy*dy).toDouble()).toFloat()
                if(dist in inner..outer){
                    val turn=((Math.toDegrees(kotlin.math.atan2(dy.toDouble(),dx.toDouble()))+450.0)%360.0)
                    var start=0.0
                    for(i in slices.indices){
                        val s=slices[i]
                        val sweep=360.0*s.cents/total
                        if(s.cents>0L&&turn>=start&&(turn<start+sweep||i==lastPositiveIdx)){onToggle(s.key);break}
                        start+=sweep
                    }
                }
            }
        }
    },contentAlignment=Alignment.Center){
        Canvas(Modifier.fillMaxSize().semantics{contentDescription=if(masked)"资产占比环图，金额已隐藏" else "资产占比环图"}){
            val base=13.dp.toPx()
            val thick=16.dp.toPx()
            val side=minOf(size.width,size.height)-thick
            val topLeft=Offset((size.width-side)/2f,(size.height-side)/2f)
            val arcSize=androidx.compose.ui.geometry.Size(side,side)
            if(masked||total<=0L||slices.none{it.cents>0L}){
                drawArc(c.line,-90f,360f,false,topLeft,arcSize,style=androidx.compose.ui.graphics.drawscope.Stroke(width=base,cap=StrokeCap.Butt))
            }else{
                val count=slices.count{it.cents>0L}
                val gap=if(count>1)1.2 else 0.0
                val dim=active?.let{mark->slices.any{it.key==mark.key&&it.cents>0L}}==true
                var start=0.0
                for(i in slices.indices){
                    val s=slices[i]
                    val sweep=360.0*s.cents/total
                    if(s.cents>0L){
                        val drawGap=gap>0.0&&sweep>gap*2.0
                        val offset=if(drawGap)gap/2.0 else 0.0
                        val length=if(drawGap)sweep-gap else sweep
                        val color=allocationSliceColor(i,slices.size,s,holding,c)
                        val tint=if(dim&&s.key!=active?.key)color.copy(alpha=.28f) else color
                        val stroke=if(s.key==active?.key)thick else base
                        if(length>0.0)drawArc(tint,(start+offset-90.0).toFloat(),length.toFloat(),false,topLeft,arcSize,style=androidx.compose.ui.graphics.drawscope.Stroke(width=stroke,cap=StrokeCap.Butt))
                    }
                    start+=sweep
                }
            }
        }
        Column(Modifier.width(154.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(2.dp)){
            if(active==null){
                CenterLabel("总资产",12,c.muted)
                val text=if(masked)concealed else money(total)
                val size=listOf(23,21,19,17,15,13,12).firstOrNull{moneyWidth(text,it.toFloat(),scale)<=150f}?:12
                CenterLabel(text,size,c.ink,bold=true)
                val timeSize=listOf(12,11,10).firstOrNull{textWidth(snapshotTime,it.toFloat(),scale)<=150f}?:10
                CenterLabel(snapshotTime,timeSize,c.muted,
                    modifier=Modifier.semantics{contentDescription="持仓时间，$snapshotTime，北京时间"})
            }else{
                val nameSize=listOf(15,14,13,12).firstOrNull{textWidth(active.name,it.toFloat(),scale)<=148f}?:12
                CenterLabel(active.name,nameSize,c.ink,bold=true)
                val sub=active.platform?:if(active.key.startsWith("c:"))"分类合计" else "平台待核实"
                val subSize=listOf(12,11,10).firstOrNull{textWidth(sub,it.toFloat(),scale)<=148f}?:10
                CenterLabel(sub,subSize,c.muted)
                CenterLabel(percentText(active.cents,total),21,c.ink,bold=true)
                val amount=money(active.cents)
                val amtSize=listOf(14,13,12,11).firstOrNull{moneyWidth(amount,it.toFloat(),scale)<=148f}?:11
                CenterLabel(amount,amtSize,c.muted)
            }
        }
    }
}

@Composable internal fun Exposure(r:JSONObject,inset:Boolean=true){
    val c=colours
    if(MaskAmounts.current){
        Column((if(inset)Modifier.fillMaxWidth().padding(14.dp) else Modifier.fillMaxWidth()),verticalArrangement=Arrangement.spacedBy(10.dp)){
            Row(verticalAlignment=Alignment.CenterVertically){
                Label("权益占比",16,bold=true);Spacer(Modifier.weight(1f))
                Label(concealed,18,c.accent,true)
            }
            Label("目标  "+concealed,14,c.muted)
        }
        return
    }
    val total=r.getLong("total")
    val ratio=if(total>0)r.getLong("equity")*100.0/total else null
    val target=r.data.optJSONArray("target")
    val lo=(target?.optDouble(0)?:Double.NaN)/100
    val hi=(target?.optDouble(1)?:Double.NaN)/100
    Column(if(inset)Modifier.fillMaxWidth().padding(14.dp) else Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(10.dp)){
        Row(verticalAlignment=Alignment.CenterVertically){
            Label("权益占比",16,bold=true);Spacer(Modifier.weight(1f))
            Label(ratio?.let{String.format(Locale.US,"%.2f%%",it)}?:"待核实",18,c.accent,true)
        }
        if(r.ok&&ratio!=null&&lo in 0.0..100.0&&hi in lo..100.0){
            Canvas(Modifier.fillMaxWidth().height(6.dp)){
                val end=size.width*(ratio/100).toFloat()
                drawRoundRect(c.line,cornerRadius=androidx.compose.ui.geometry.CornerRadius(size.height/2))
                drawRoundRect(c.accent,size=androidx.compose.ui.geometry.Size(end,size.height),cornerRadius=androidx.compose.ui.geometry.CornerRadius(size.height/2))
                for(v in listOf(lo,hi)){
                    val x=size.width*(v/100).toFloat()
                    drawLine(c.ink,Offset(x,-3.dp.toPx()),Offset(x,size.height+3.dp.toPx()),2.dp.toPx())
                }
            }
            val risk=ratio !in lo..hi
            FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalArrangement=Arrangement.spacedBy(2.dp)){
                Label("目标 $lo% 至 $hi%",14,c.muted)
                Label(if(risk)"超出区间" else "区间内",14,if(risk)c.warn else c.muted)
            }
        }else Hint("数据待核实，暂不判断区间")
    }
}

@Composable internal fun NavChart(rows:List<JSONObject>,at:Int,height:Dp,onSelect:(Int)->Unit){
    val c=colours
    if(MaskAmounts.current){
        Box(Modifier.fillMaxWidth().height(height).background(c.elevated,RoundedCornerShape(8.dp)),contentAlignment=Alignment.Center){
            Label(concealed,18,c.muted)
        }
        return
    }
    val low=rows.minOf{rowNav(it)}
    val range=rows.maxOf{rowNav(it)}-low
    val series=buildNavSeries(rows)
    val xs=if(series.monotonic&&series.ordered.size==rows.size)series.xs else {
        val times=rows.map{snapshotAt(it)}
        val span=(times.last()-times.first()).toFloat()
        times.map{if(span<=0f).5f else (it-times.first()).toFloat()/span}
    }
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
        Column(Modifier.height(height),verticalArrangement=if(range==0.0)Arrangement.Center else Arrangement.SpaceBetween){
            Label(rows.maxByOrNull{rowNav(it)}?.navText ?: "待核实",13,c.muted)
            if(range>0.0)Label(rows.minByOrNull{rowNav(it)}?.navText ?: "待核实",13,c.muted)
        }
        Canvas(Modifier.weight(1f).height(height).padding(horizontal=8.dp)
            .semantics{
                contentDescription="净值，"+fullTime(rows[at].at)+"，"+rows[at].navText
                customActions=listOf(CustomAccessibilityAction("上一条"){if(at>0){onSelect(at-1);true}else false},
                    CustomAccessibilityAction("下一条"){if(at<rows.lastIndex){onSelect(at+1);true}else false})
            }.pointerInput(rows){detectTapGestures{p->onSelect(xs.indices.minByOrNull{abs(p.x/size.width-xs[it])}?:0)}}
            .pointerInput(rows){detectHorizontalDragGestures{change,_->onSelect(xs.indices.minByOrNull{abs(change.position.x/size.width-xs[it])}?:0)}}){
            val pad=10.dp.toPx()
            for(y in listOf(pad,size.height/2,size.height-pad))drawLine(c.line,Offset(0f,y),Offset(size.width,y),.6.dp.toPx())
            val points=rows.mapIndexed{i,r->
                val f=if(range==0.0).5f else ((rowNav(r)-low)/range).toFloat()
                Offset(xs[i]*size.width,pad+(1-f)*(size.height-2*pad))
            }
            val line=Path().apply{points.forEachIndexed{i,p->if(i==0)moveTo(p.x,p.y)else lineTo(p.x,p.y)}}
            drawPath(line,c.accent,style=androidx.compose.ui.graphics.drawscope.Stroke(width=2.5.dp.toPx(),join=StrokeJoin.Round))
            line.lineTo(size.width,size.height);line.lineTo(0f,size.height);line.close()
            drawPath(line,Brush.verticalGradient(listOf(c.accent.copy(alpha=.14f),Color.Transparent)))
            if(points.size<24)points.forEach{drawCircle(c.accent,3.dp.toPx(),it)}
            val p=points[at]
            drawLine(c.accent.copy(alpha=.45f),p,Offset(p.x,size.height),1.dp.toPx())
            drawCircle(c.accent,7.dp.toPx(),p)
            drawCircle(c.surface,3.dp.toPx(),p)
        }
    }
}

@Composable internal fun Trend(all:List<JSONObject>,large:Boolean){
    val c=colours
    var span by rememberSaveable{mutableIntStateOf(0)}
    val rows=if(span==0)all else all.filter{it.at>all.last().at-span*86400L}
    Surface(shape=RoundedCornerShape(10.dp),color=c.surface){
        Column(Modifier.fillMaxWidth().padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
            Row(verticalAlignment=Alignment.CenterVertically){
                Label("调整净值",17,bold=true)
                Spacer(Modifier.weight(1f))
                if(!large)Label("全部 · 按快照",12,c.muted)
            }
            if(large){
                Row(Modifier.fillMaxWidth().background(c.canvas,RoundedCornerShape(10.dp))){
                    for(days in listOf(7,30,90,0)){
                        Box(Modifier.weight(1f).heightIn(min=48.dp).background(if(span==days)c.soft else Color.Transparent,RoundedCornerShape(10.dp))
                            .selectable(span==days,role=Role.Tab){span=days},contentAlignment=Alignment.Center){
                            Label(if(days==0)"全部" else "${days}日",14,if(span==days)c.accent else c.muted,true)
                        }
                    }
                }
            }
            if(MaskAmounts.current){
                Box(Modifier.fillMaxWidth().height(if(large)148.dp else 94.dp).background(c.elevated,RoundedCornerShape(8.dp)),contentAlignment=Alignment.Center){Label(concealed,18,c.muted)}
                Hint(date(rows.first().at)+" 至 "+date(rows.last().at));return@Column
            }
            if(rows.size<2){Hint("历史不足 · 至少需要两个时间点");return@Column}
            if(rows.any{!it.ok||!it.optDouble("nav").isFinite()}||rows.zipWithNext().any{it.first.at>=it.second.at}){
                Hint("净值记录待核实，暂停连线");return@Column
            }
            var at by remember(rows){mutableIntStateOf(rows.lastIndex)}
            val low=rows.minOf{it.getDouble("nav")}
            val range=rows.maxOf{it.getDouble("nav")}-low
            val xs=rows.map{(it.at-rows.first().at).toFloat()/(rows.last().at-rows.first().at)}
            Row(verticalAlignment=Alignment.CenterVertically){
                Label(rows[at].navText,22,c.accent,true);Spacer(Modifier.weight(1f))
                Label(date(rows[at].at).drop(5),13,c.muted)
            }
            Row(verticalAlignment=Alignment.CenterVertically){
                Column(Modifier.height(if(large)148.dp else 94.dp),verticalArrangement=if(range==0.0)Arrangement.Center else Arrangement.SpaceBetween){
                    Label(rows.maxBy{it.getDouble("nav")}.navText,11,c.muted)
                    if(range>0.0)Label(rows.minBy{it.getDouble("nav")}.navText,11,c.muted)
                }
            Canvas(Modifier.weight(1f).height(if(large)148.dp else 94.dp).padding(horizontal=8.dp)
                .semantics{
                    contentDescription="净值，"+date(rows[at].at)+"，"+rows[at].navText
                    customActions=listOf(CustomAccessibilityAction("上一条"){if(at>0){at--;true}else false},
                        CustomAccessibilityAction("下一条"){if(at<rows.lastIndex){at++;true}else false})
                }.pointerInput(rows){detectTapGestures{p->at=xs.indices.minBy{abs(p.x/size.width-xs[it])}}}
                .pointerInput(rows){detectHorizontalDragGestures{change,_->at=xs.indices.minBy{abs(change.position.x/size.width-xs[it])}}}){
                val pad=10.dp.toPx()
                for(y in listOf(pad,size.height/2,size.height-pad))drawLine(c.line,Offset(0f,y),Offset(size.width,y),.6.dp.toPx())
                val points=rows.mapIndexed{i,r->
                    val f=if(range==0.0).5f else ((r.getDouble("nav")-low)/range).toFloat()
                    Offset(xs[i]*size.width,pad+(1-f)*(size.height-2*pad))
                }
                val line=Path().apply{points.forEachIndexed{i,p->if(i==0)moveTo(p.x,p.y)else lineTo(p.x,p.y)}}
                drawPath(line,c.accent,style=androidx.compose.ui.graphics.drawscope.Stroke(width=2.5.dp.toPx(),join=StrokeJoin.Round))
                line.lineTo(size.width,size.height);line.lineTo(0f,size.height);line.close()
                drawPath(line,Brush.verticalGradient(listOf(c.accent.copy(alpha=.16f),Color.Transparent)))
                if(points.size<24)points.forEach{drawCircle(c.accent,3.dp.toPx(),it)}
                val p=points[at]
                drawLine(c.accent.copy(alpha=.4f),p,Offset(p.x,size.height),1.dp.toPx())
                drawCircle(c.accent,7.dp.toPx(),p);drawCircle(c.surface,3.dp.toPx(),p)
            }
            }
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
                val same=date(rows.first().at).take(10)==date(rows.last().at).take(10)
                for(r in listOf(rows.first(),rows.last()))Label(if(same)date(r.at).takeLast(5) else date(r.at).take(10),11,c.muted)
            }
            Hint("外部净流入 "+money(rows[at].data.getLong("flow"),true)+" · 不计入收益")
            if(large)Hint("期初入金法 · 区间截至最新快照")
        }
    }
}
