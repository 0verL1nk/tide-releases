@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class,androidx.compose.material3.ExperimentalMaterial3Api::class)
package dev.tide.link

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.*
import org.json.*

@Composable internal fun Main.OverviewScreen(latest:JSONObject,confirmed:JSONObject?,status:String,loading:Boolean){
    OverviewLayout{
        AssetSummary(latest,confirmed,status)
        if(loading||failure||cached){
            Column(Modifier.fillMaxWidth().padding(horizontal=4.dp)){
                SyncNotes(received,loading,failure,cached,syncHint,failedRenewal,{signOut()},{load()})
            }
        }
        val offline=failure||cached
        val advice=if(offline)null else latest.optJSONObject("daily_advice")
        val refTime=effectiveTime(advice,now)
        TodaySection(latest,offline,refTime){sheet="advice"}
        NetWorthSection(rows)
    }
}

@Composable private fun Main.AssetSummary(latest:JSONObject,confirmed:JSONObject?,status:String){
    val c=colours
    val total=latest.getLong("total")
    val masked=MaskAmounts.current
    val amountText=if(masked)concealed else money(total)
    val scale=LocalDensity.current.fontScale
    val shortTime=stamp(latest.at,"MM/dd HH:mm")
    val exactTime=fullTime(latest.at)
    val warnings=status.split(" · ").filter{it.isNotEmpty()&&it!="已核实"}
    TideHorizon{
        Column(Modifier.fillMaxWidth().padding(horizontal=4.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.Top,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                Column(Modifier.weight(1f).heightIn(min=48.dp)
                    .semantics{contentDescription="查看资产占比"}
                    .clickable(onClickLabel="查看资产占比",role=Role.Button){sheet="allocation"}
                    .padding(vertical=2.dp),verticalArrangement=Arrangement.spacedBy(2.dp)){
                    FlowRow(horizontalArrangement=Arrangement.spacedBy(6.dp),verticalArrangement=Arrangement.spacedBy(2.dp)){
                        Label("总资产",14,c.muted)
                        Label("CNY",13,c.muted)
                        Box(Modifier.height(18.dp),contentAlignment=Alignment.Center){Glyph("right",c.muted,14)}
                        if(!latest.ok)Label("待核实",13,c.warn)
                    }
                    BoxWithConstraints(Modifier.fillMaxWidth()){
                        val size=listOf(38,36,34,32,30,28,26,24,22,20,18,16,14,12)
                            .firstOrNull{moneyWidth(amountText,it.toFloat(),scale)<=maxWidth.value}?:12
                        if(masked)Label(concealed,size,c.ink,weight=FontWeight.Bold)
                        else HeroAmount(amountText,size,c.ink)
                    }
                }
                Row(Modifier.widthIn(min=48.dp).heightIn(min=48.dp)
                    .clickable(onClickLabel="查看平台盈亏",role=Role.Button){openTradePanel(2)}
                    .padding(start=8.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(2.dp)){
                    Label("平台盈亏",14,c.accent,weight=FontWeight.Medium)
                    Glyph("right",c.accent,16)
                }
            }
            Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(4.dp)){
                FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(5.dp)){
                        Box(Modifier.height(18.dp),contentAlignment=Alignment.Center){Glyph("clock",c.muted,14)}
                        // Keep visible MM/dd HH:mm in unmerged semantics while announcing exact time (verify single TalkBack read on CI/device).
                        Label(shortTime,13,c.muted,modifier=Modifier.semantics{contentDescription="持仓时间，$exactTime，北京时间"})
                    }
                    if(warnings.isNotEmpty()){
                        val warn=warnings.any{it!="正在刷新"}
                        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(4.dp)){
                            Glyph(if(warn)"warn" else "clock",if(warn)c.warn else c.muted,14)
                            warnings.forEach{Label(it,13,if(warn)statusPartColor(it,c) else c.muted,warn)}
                        }
                    }
                }
                if(!latest.ok){
                    val cRow=confirmed
                    if(cRow!=null)FlowRow(horizontalArrangement=Arrangement.spacedBy(6.dp),verticalArrangement=Arrangement.spacedBy(2.dp)){
                        Label("最近确认",13,c.muted)
                        Label(fullTime(cRow.at),13,c.muted)
                    }else Label("尚无已确认记录",13,c.muted)
                }
            }
            BoxWithConstraints(Modifier.fillMaxWidth().padding(top=6.dp)){
                val colW=((maxWidth.value-25f)/2f).coerceAtLeast(60f)
                val pSize=listOf(21,19,17,15,14,13,12).firstOrNull{s->
                    val gw=if(masked)moneyWidth(concealed,s.toFloat(),scale) else metricWidth(latest,"gain",s.toFloat(),scale)
                    val hw=if(masked)moneyWidth(concealed,s.toFloat(),scale) else metricWidth(latest,"holding",s.toFloat(),scale)
                    gw<=colW&&hw<=colW
                }?:12
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                    ProfitColumn("建账以来盈亏","gain",latest,pSize,Modifier.weight(1f))
                    Box(Modifier.width(1.dp).fillMaxHeight(0.76f).background(c.line))
                    ProfitColumn("持有盈亏","holding",latest,pSize,Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable internal fun HeroAmount(text:String,size:Int,color:Color){
    val yenIdx=text.indexOf('¥')
    val dotIdx=text.lastIndexOf('.')
    val styled=buildAnnotatedString{
        if(yenIdx>=0&&dotIdx>yenIdx){
            withStyle(SpanStyle(fontSize=(size*0.62f).sp,fontWeight=FontWeight.Bold)){
                append(text.substring(0,yenIdx+1))
            }
            withStyle(SpanStyle(fontSize=size.sp,fontWeight=FontWeight.Bold)){
                append(text.substring(yenIdx+1,dotIdx))
            }
            withStyle(SpanStyle(fontSize=(size*0.66f).sp,fontWeight=FontWeight.SemiBold)){
                append(text.substring(dotIdx))
            }
        }else{
            append(text)
        }
    }
    Text(styled,color=color,maxLines=1,softWrap=false,
        style=TextStyle(fontSize=size.sp,lineHeight=(size*1.18f).sp,fontWeight=FontWeight.Bold,fontFeatureSettings="tnum"))
}

@Composable private fun ProfitColumn(label:String,key:String,row:JSONObject,size:Int,modifier:Modifier=Modifier){
    Column(modifier,verticalArrangement=Arrangement.spacedBy(4.dp)){
        Label(label,13,colours.muted)
        Profit(row,key,size)
    }
}

@Composable internal fun SnapshotHeader(latest:JSONObject,confirmed:JSONObject?,status:String,loading:Boolean,modifier:Modifier=Modifier){
    val c=colours
    val scale=LocalDensity.current.fontScale
    val parts=status.split(" · ").filter{it.isNotEmpty()}
    val abnormal=parts.any{it!="已核实"&&it!="正在刷新"}
    val statusIcon=when{loading->"clock";abnormal->"warn";else->"done"}
    val iconColor=when{loading->c.muted;abnormal->c.warn;else->c.accent}
    val timeText=fullTime(latest.at)
    val timeW=14f+5f+textWidth("快照时点",13f,scale)+6f+textWidth(timeText,13f,scale)
    val statusW=14f+4f+parts.sumOf{textWidth(it,13f,scale).toDouble()}.toFloat()+6f*(parts.size-1)
    BoxWithConstraints(modifier.fillMaxWidth()){
        val sameLine=timeW+12f+statusW<=maxWidth.value
        Column(verticalArrangement=Arrangement.spacedBy(4.dp)){
            if(sameLine)Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)){
                Box(Modifier.height(18.dp),contentAlignment=Alignment.Center){Glyph("clock",c.muted,14)}
                Label("快照时点",13,c.muted)
                Label(timeText,13,c.muted)
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(4.dp)){
                    Glyph(statusIcon,iconColor,14)
                    parts.forEach{Label(it,13,statusPartColor(it,c),abnormal)}
                }
            }else{
                FlowRow(horizontalArrangement=Arrangement.spacedBy(6.dp),verticalArrangement=Arrangement.spacedBy(2.dp)){
                    Box(Modifier.height(18.dp),contentAlignment=Alignment.Center){Glyph("clock",c.muted,14)}
                    Label("快照时点",13,c.muted)
                    Label(timeText,13,c.muted)
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(4.dp)){
                        Glyph(statusIcon,iconColor,14)
                        parts.forEach{Label(it,13,statusPartColor(it,c),abnormal)}
                    }
                }
            }
            if(!latest.ok){
                val cRow=confirmed
                if(cRow!=null)FlowRow(horizontalArrangement=Arrangement.spacedBy(6.dp),verticalArrangement=Arrangement.spacedBy(2.dp)){
                    Label("最近确认",13,c.muted)
                    Label(fullTime(cRow.at),13,c.muted)
                }
                else Label("尚无已确认记录",13,c.muted)
            }
        }
    }
}

@Composable internal fun SyncNotes(received:Long,loading:Boolean,failure:Boolean,cached:Boolean,syncHint:String,failedRenewal:Boolean,onSignOut:()->Unit,onRetry:()->Unit){
    val c=colours
    if(loading||failure||cached){
        Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(4.dp)){
            if(received>0){
                val tint=if(failure&&!loading)c.warn else c.muted
                FlowRow(horizontalArrangement=Arrangement.spacedBy(6.dp),verticalArrangement=Arrangement.spacedBy(2.dp)){
                    Label("上次同步",13,tint)
                    Label(fullTime(received),13,tint)
                    if(!loading)Label("建议暂停",13,tint)
                }
            }
            if(failure&&!loading){
                if(syncHint.isNotEmpty())Hint(syncHint)
                if(failedRenewal)TextButton({onSignOut()}){Text("退出本机并重新验证")}
                else TextButton({onRetry()}){Text("重试同步")}
            }
        }
    }
}

@Composable internal fun ReceiptRow(event:JSONObject,receiptColor:Color=colours.muted,onClick:()->Unit){
    val c=colours
    val status=event.optString("status")
    val parts=eventStatusParts(status)
    val caution=status !in setOf("received","settled")
    val statusColor=when(status){"pending","submitted"->c.warn;"received","settled"->c.accent;"cancelled"->c.muted;else->c.warn}
    val label=event.optString("label")
    val receipt=event.optString("receipt","回执待核实")
    val amount=money(jsonLong(event,"cents")?:0L)
    val tile=eventTileIcon(status)
    val scale=LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth()){
        val tileW=34f
        val arrowW=14f
        val gap=10.dp
        val fixed=tileW+arrowW+gap.value*3f
        val avail=maxWidth.value-fixed
        val partsW=parts.sumOf{textWidth(it,14f,scale).toDouble()}.toFloat()+6f*(parts.size-1)
        val leftW=maxOf(textWidth(label,16f,scale),partsW)
        val rightW=maxOf(moneyWidth(amount,17f,scale),textWidth(receipt,13f,scale))
        val base=Modifier.fillMaxWidth().clickable(onClickLabel="查看回执详情",role=Role.Button,onClick=onClick).heightIn(min=68.dp).padding(vertical=10.dp)
        if(leftW+12f+rightW<=avail)Row(base,verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(gap)){
            IconTile(tile,caution)
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)){
                Label(label,16,weight=FontWeight.Medium)
                StatusLabels(parts,statusColor,14,status in setOf("pending","submitted"))
            }
            Column(horizontalAlignment=Alignment.End,verticalArrangement=Arrangement.spacedBy(3.dp)){
                Amount(amount,17,c.ink)
                Label(receipt,13,receiptColor)
            }
            ArrowSlot()
        }else Row(base,verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(gap)){
            IconTile(tile,caution)
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)){
                Label(label,16,weight=FontWeight.Medium)
                StatusLabels(parts,statusColor,14,status in setOf("pending","submitted"))
                Box(Modifier.fillMaxWidth(),contentAlignment=Alignment.CenterEnd){Amount(amount,17,c.ink)}
                Box(Modifier.fillMaxWidth(),contentAlignment=Alignment.CenterEnd){Label(receipt,13,receiptColor)}
            }
            ArrowSlot()
        }
    }
}

@Composable internal fun OverviewLayout(content:@Composable ColumnScope.()->Unit){
    Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(14.dp),content=content)
}

@Composable internal fun TideHorizon(content:@Composable BoxScope.()->Unit){
    val c=colours
    Box(Modifier.fillMaxWidth().clipToBounds().drawBehind{
        val w=size.width
        val h=size.height
        val moonR=minOf(h*0.24f,34.dp.toPx())
        val moon=Offset(w*0.87f,h*0.42f)
        val halo=c.pick(0xffcfe2ff,0xff3a66ad)
        val moonFill=c.pick(0xffbdd7ff,0xff78a9f5)
        val moonGlow=c.pick(0xfff4f8ff,0xffbcd7ff)
        val waveTint=c.pick(0xff9ac0fc,0xff4473bf)
        val birdTint=c.pick(0xff5b86cc,0xff9cc0ff)
        drawCircle(halo.copy(alpha=0.22f),moonR*1.75f,moon)
        drawCircle(halo.copy(alpha=0.30f),moonR*1.28f,moon)
        drawCircle(Brush.verticalGradient(listOf(moonGlow.copy(alpha=0.72f),moonFill.copy(alpha=0.48f)),
            startY=moon.y-moonR,endY=moon.y+moonR),moonR,moon)
        val birdStroke=Stroke(width=1.2.dp.toPx(),cap=StrokeCap.Round,join=StrokeJoin.Round)
        fun bird(x:Float,y:Float,s:Float){
            val p=Path().apply{
                moveTo(x-s,y)
                quadraticBezierTo(x-s*0.42f,y-s*0.52f,x,y-s*0.08f)
                quadraticBezierTo(x+s*0.42f,y-s*0.52f,x+s,y)
            }
            drawPath(p,birdTint.copy(alpha=0.42f),style=birdStroke)
        }
        bird(w*0.69f,h*0.33f,5.5.dp.toPx())
        bird(w*0.74f,h*0.26f,3.8.dp.toPx())
        fun wave(y:Float,amp:Float,alpha:Float,startX:Float){
            val p=Path().apply{
                moveTo(w*startX,y)
                cubicTo(w*(startX+0.16f),y-amp,w*(startX+0.30f),y+amp*0.45f,w,y-amp*0.55f)
                lineTo(w,y+amp*0.95f)
                cubicTo(w*(startX+0.26f),y+amp*1.15f,w*(startX+0.12f),y+amp*0.25f,w*startX,y)
                close()
            }
            drawPath(p,waveTint.copy(alpha=alpha))
        }
        wave(h*0.58f,h*0.08f,0.22f,0.58f)
        wave(h*0.67f,h*0.07f,0.15f,0.64f)
    }){
        content()
    }
}
