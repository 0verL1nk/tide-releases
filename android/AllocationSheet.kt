@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class,androidx.compose.material3.ExperimentalMaterial3Api::class)
package dev.tide.link

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import org.json.*

@Composable private fun AllocationCloseButton(onClose:()->Unit){
    val c=colours
    val xPath=remember{PathParser().parsePathString("M5.5 5.5 L18.5 18.5 M18.5 5.5 L5.5 18.5").toPath()}
    IconButton(onClick=onClose){
        Canvas(Modifier.size(20.dp).semantics{contentDescription="关闭"}){
            val factor=size.width/24f
            drawContext.canvas.save()
            drawContext.canvas.scale(factor,factor)
            drawPath(xPath,c.muted,style=androidx.compose.ui.graphics.drawscope.Stroke(
                width=1.9f,cap=StrokeCap.Round,join=StrokeJoin.Round))
            drawContext.canvas.restore()
        }
    }
}

@Composable private fun AllocationMarker(color:Color,selected:Boolean){
    val c=colours
    val checkColor=c.pick(0xffffffff,0xff0d1829)
    val checkPath=remember{PathParser().parsePathString("M4.8 12.2 L9.5 16.9 L19.2 7.2").toPath()}
    Box(Modifier.size(18.dp),contentAlignment=Alignment.Center){
        if(selected){
            Box(Modifier.size(18.dp).background(c.accent,CircleShape),contentAlignment=Alignment.Center){
                Canvas(Modifier.size(13.dp)){
                    val factor=size.width/24f
                    drawContext.canvas.save()
                    drawContext.canvas.scale(factor,factor)
                    drawPath(checkPath,checkColor,style=androidx.compose.ui.graphics.drawscope.Stroke(
                        width=2.8f,cap=StrokeCap.Round,join=StrokeJoin.Round))
                    drawContext.canvas.restore()
                }
            }
        }else{
            Box(Modifier.size(10.dp).background(color,CircleShape))
        }
    }
}

@Composable private fun AllocationRow(slice:AllocationSlice,color:Color,pct:String,amount:String,selected:Boolean,holding:Boolean,useThreeColumns:Boolean,pctCol:Float,amtCol:Float,onClick:()->Unit){
    val c=colours
    val scale=LocalDensity.current.fontScale
    val detail=if(holding)slice.platform?:"平台待核实" else null
    val shape=RoundedCornerShape(12.dp)
    val base=Modifier.fillMaxWidth().heightIn(min=56.dp)
        .clip(shape)
        .background(if(selected)c.soft else Color.Transparent,shape)
        .selectable(selected=selected,role=Role.Button,onClick=onClick)
        .padding(horizontal=10.dp,vertical=9.dp)
    if(useThreeColumns){
        Row(base,verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
            AllocationMarker(color,selected)
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(2.dp)){
                Label(slice.name,15,c.ink,weight=FontWeight.Medium)
                if(detail!=null)Label(detail,12,c.muted)
            }
            Box(Modifier.width(pctCol.dp),contentAlignment=Alignment.CenterEnd){
                Label(pct,14,if(selected)c.accent else c.muted,selected)
            }
            Box(Modifier.width(amtCol.dp),contentAlignment=Alignment.CenterEnd){
                Amount(amount,15,c.ink)
            }
        }
    }else{
        BoxWithConstraints(Modifier.fillMaxWidth()){
            val avail=maxWidth.value-20f
            val leftW=18f+10f+maxOf(textWidth(slice.name,15f,scale),detail?.let{textWidth(it,12f,scale)}?:0f)
            val rightW=maxOf(textWidth(pct,14f,scale),moneyWidth(amount,15f,scale))
            if(leftW+10f+rightW<=avail){
                Row(base,verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
                    AllocationMarker(color,selected)
                    Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(2.dp)){
                        Label(slice.name,15,c.ink,weight=FontWeight.Medium)
                        if(detail!=null)Label(detail,12,c.muted)
                    }
                    Column(horizontalAlignment=Alignment.End,verticalArrangement=Arrangement.spacedBy(2.dp)){
                        Label(pct,14,if(selected)c.accent else c.muted,selected)
                        Amount(amount,15,c.ink)
                    }
                }
            }else{
                Column(base,verticalArrangement=Arrangement.spacedBy(4.dp)){
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
                        AllocationMarker(color,selected)
                        Label(slice.name,15,c.ink,weight=FontWeight.Medium,modifier=Modifier.weight(1f))
                    }
                    if(detail!=null)Label(detail,12,c.muted,modifier=Modifier.padding(start=28.dp))
                    FlowRow(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End,verticalArrangement=Arrangement.spacedBy(2.dp)){
                        Label(pct,14,if(selected)c.accent else c.muted,selected)
                        Spacer(Modifier.width(8.dp))
                        Amount(amount,15,c.ink)
                    }
                }
            }
        }
    }
}

@Composable internal fun AllocationSheet(latest:JSONObject,warning:String?,onClose:()->Unit={}){
    val c=colours
    val masked=MaskAmounts.current
    val scale=LocalDensity.current.fontScale
    val model=allocationView(latest)
    val snapAt=snapshotAt(latest)
    val snapshotTime=if(snapAt>0L)fullTime(snapAt) else "时点待核实"
    val snapKey=snapshotKey(latest)
    val snapQuality=latest.optJSONObject("data")?.optString("quality")
    var mode by remember{mutableIntStateOf(0)}
    var selected by remember(latest,snapKey,snapAt,snapQuality,model,mode){mutableStateOf<String?>(null)}
    LaunchedEffect(masked){if(masked)selected=null}
    val list=if(mode==0)model.holdings else model.categories
    val active=if(masked)null else selected?.let{key->list.firstOrNull{it.key==key}}
    val toggle:(String)->Unit={key->if(!masked)selected=if(selected==key)null else key}
    val tabs=listOf("按持仓","按类别")
    Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(12.dp)){
        BoxWithConstraints(Modifier.fillMaxWidth()){
            val titleW=textWidth("资产占比",20f,scale)
            val toggleW=maxOf(textWidth("按持仓",13f,scale),textWidth("按类别",13f,scale))*2f+56f
            val inlineToggle=model.ok&&titleW+toggleW+80f<=maxWidth.value
            Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(8.dp)){
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    Label("资产占比",20,bold=true,modifier=Modifier.semantics{heading()})
                    Spacer(Modifier.weight(1f))
                    if(inlineToggle)SegmentedTabs(tabs,mode,{mode=it},Modifier.width(toggleW.dp),compact=true)
                    AllocationCloseButton(onClose)
                }
                if(model.ok&&!inlineToggle)SegmentedTabs(tabs,mode,{mode=it},Modifier.fillMaxWidth(),compact=true)
            }
        }
        if(!warning.isNullOrEmpty()){
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(5.dp)){
                Glyph("warn",c.warn,14)
                Label(warning,13,c.warn,bold=true)
            }
        }
        if(!model.ok){
            FlowRow(horizontalArrangement=Arrangement.spacedBy(6.dp),verticalArrangement=Arrangement.spacedBy(2.dp)){
                Label(snapshotTime,14,c.muted)
                Label("北京时间",13,c.muted)
            }
            Hint(model.message?:"持仓数据待核实")
        }else{
            Box(Modifier.fillMaxWidth(),contentAlignment=Alignment.Center){
                AllocationDonut(list,model.total,snapshotTime,active,holding=mode==0,masked=masked,onToggle=toggle)
            }
            if(!masked&&model.total==0L)Hint("总资产为零，暂不计算占比")
            val pctTexts=list.map{if(masked)concealed else percentText(it.cents,model.total)}
            val amtTexts=list.map{if(masked)concealed else money(it.cents)}
            val headerTitle=if(mode==0)"持仓与平台" else "资产类别"
            BoxWithConstraints(Modifier.fillMaxWidth()){
                val inner=maxWidth.value-20f
                val pctCol=maxOf(textWidth("占比",12f,scale),pctTexts.maxOfOrNull{textWidth(it,14f,scale)}?:0f)+4f
                val amtCol=maxOf(textWidth("金额",12f,scale),amtTexts.maxOfOrNull{moneyWidth(it,15f,scale)}?:0f)+4f
                val minNameW=maxOf(textWidth(headerTitle,12f,scale),104f)
                val useThreeColumns=28f+minNameW+20f+pctCol+amtCol<=inner
                Column(Modifier.fillMaxWidth()){
                    if(useThreeColumns){
                        Row(Modifier.fillMaxWidth().padding(horizontal=10.dp,vertical=4.dp),
                            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
                            Box(Modifier.weight(1f)){Label(headerTitle,12,c.muted)}
                            Box(Modifier.width(pctCol.dp),contentAlignment=Alignment.CenterEnd){Label("占比",12,c.muted)}
                            Box(Modifier.width(amtCol.dp),contentAlignment=Alignment.CenterEnd){Label("金额",12,c.muted)}
                        }
                    }else{
                        Row(Modifier.fillMaxWidth().padding(horizontal=10.dp,vertical=4.dp),
                            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                            Box(Modifier.weight(1f)){Label(headerTitle,12,c.muted)}
                            Label("占比 / 金额",12,c.muted)
                        }
                    }
                    HorizontalDivider(color=c.line,thickness=.5.dp)
                    Column(Modifier.fillMaxWidth().selectableGroup()){
                        list.forEachIndexed{i,slice->
                            val isSelected=active?.key==slice.key
                            val nextSelected=i+1<list.size&&active?.key==list[i+1].key
                            val dotColor=if(masked)c.control else allocationSliceColor(i,list.size,slice,mode==0,c)
                            AllocationRow(slice,dotColor,pctTexts[i],amtTexts[i],isSelected,holding=mode==0,useThreeColumns=useThreeColumns,pctCol=pctCol,amtCol=amtCol){toggle(slice.key)}
                            if(i<list.lastIndex&&!isSelected&&!nextSelected){
                                HorizontalDivider(Modifier.padding(start=38.dp,end=10.dp),color=c.line,thickness=.5.dp)
                            }
                        }
                    }
                }
            }
            if(!masked&&model.total>0L){
                val hasTiny=list.any{it.cents>0L&&percentTenths(it.cents,model.total)==0L}
                val roundedSum=list.sumOf{percentTenths(it.cents,model.total)}
                if(hasTiny)Hint("占比极小时环图弧段较细，可直接点选列表行查看")
                if(list.size>1&&roundedSum!=1000L){
                    Hint("占比按原始金额计算，逐行舍入后合计为 "+java.math.BigDecimal.valueOf(roundedSum,1).toPlainString()+"%")
                }
            }
        }
    }
}
