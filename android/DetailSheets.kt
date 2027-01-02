@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class,androidx.compose.material3.ExperimentalMaterial3Api::class)
package dev.tide.link

import androidx.compose.foundation.selection.selectableGroup
import androidx.activity.*
import androidx.activity.compose.*
import androidx.compose.runtime.*
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.*
import org.json.*
import java.util.*

@Composable internal fun Main.Panel(){
    DisposableEffect(sheet){
        if(sheet!="trades")clearTradeEntryPage()
        onDispose{if(sheet!="trades"){clearTradeEntryPage();tradeCopy=null;tradeHint="";tradeBusy=false}}
    }
    fun dismiss(){
        if(sheet=="update"||sheet=="loginUpdate")updates.later()
        if(sheet=="event"){eventId="";eventSnapshotId="";eventBack=""}
        sheet=if(sheet=="loginUpdate")"login" else ""
    }
    fun goBack(){
        when(sheet){
            "event"->if(eventBack=="snapshot"){eventId="";eventBack="";sheet="snapshot"}
                else{eventId="";eventSnapshotId="";eventBack="";sheet=""}
            "snapshot"->{snapshotId="";sheet=""}
            else->sheet=""
        }
    }
    ModalBottomSheet(onDismissRequest={dismiss()},containerColor=colours.surface,
        sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true)){
        val sheetPad=if(sheet=="allocation")Modifier.padding(start=20.dp,end=20.dp,top=0.dp,bottom=24.dp) else Modifier.padding(24.dp)
        Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).then(sheetPad),
            verticalArrangement=Arrangement.spacedBy(12.dp)){
            if(sheet in listOf("details","snapshot","advice","record","event"))Action("back","返回"){goBack()}
            if(sheet=="update"||sheet=="loginUpdate"){
                val next=updates.release
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                    IconTile("refresh")
                    Column(Modifier.weight(1f)){
                        Label(if(next==null)"应用更新" else "发现新版本 "+next.name,21,bold=true)
                        Hint("汐账"+(if(updates.preview)"预览" else "")+"  "+updates.version)
                    }
                }
                if(next!=null){
                    HorizontalDivider(color=colours.line)
                    Label("更新内容  ·  "+String.format(Locale.US,"%.1f MB",next.size/1048576.0),14,colours.muted,true)
                    Label(next.notes,16)
                }else Hint(if(updates.preview)"构建检查版本不提供更新。" else "每次进入及前台每 15 分钟从 GitHub 检查，无需连接账本。")
                if(updates.progress>=0){
                    LinearProgressIndicator(progress={updates.progress/100f},modifier=Modifier.fillMaxWidth())
                    Hint("下载 "+updates.progress+"%")
                }
                if(updates.message.isNotEmpty())Label(updates.message,15)
                if(updates.release!=null && !updates.preview){
                    Button({if(updates.ready)updates.install() else updates.download()},
                        Modifier.fillMaxWidth().heightIn(min=52.dp),enabled=!updates.blocked){
                        Text(if(updates.ready)"继续安装" else "下载并安装")
                    }
                }
                if(updates.installing>=0)TextButton({updates.cancelInstall()},Modifier.fillMaxWidth()){Text("取消安装")}
                if(updates.ready && !updates.blocked)TextButton({updates.export()},Modifier.fillMaxWidth()){Text("另存安装包")}
                TextButton({updates.check()},
                    Modifier.fillMaxWidth(),enabled=!updates.blocked){Text("检查更新")}
                if(updates.supportsAuto){
                    HorizontalDivider(color=colours.line)
                    Row(Modifier.fillMaxWidth().heightIn(min=56.dp),verticalAlignment=Alignment.CenterVertically){
                        Column(Modifier.weight(1f).padding(end=10.dp)){
                            Label("自动更新汐账",16,bold=true)
                            Hint("自动下载后续版本，离开应用后尝试安装。需允许此来源，系统仍可能要求确认。")
                        }
                        Switch(checked=updates.automatic,onCheckedChange={updates.changeOptIn(it)},
                            enabled=!updates.blocked,modifier=Modifier.semantics{contentDescription="自动更新汐账"})
                    }
                }
                if(updates.staged && sheet=="update")TextButton({sheet=""},Modifier.fillMaxWidth()){
                    Text("离开应用后更新")
                }
                TextButton({dismiss()},Modifier.fillMaxWidth()){Text(if(next==null)"关闭" else "稍后再说")}
            }else if(sheet=="trades"){
                TradePanel()
            }else if(sheet=="record"){
                RecordPanel()
            }else if(sheet=="theme"){
                Label("主题外观",20,bold=true)
                Column(Modifier.fillMaxWidth().selectableGroup()){
                    modes.forEachIndexed{i,name->
                        Row(Modifier.fillMaxWidth().selectable(i==mode,role=Role.RadioButton){
                            appearance.edit().putInt("theme",i).apply()
                            mode=i;sheet=""
                        }.heightIn(min=56.dp),verticalAlignment=Alignment.CenterVertically){
                            Label(name,17,if(i==mode)colours.accent else colours.ink,i==mode)
                            Spacer(Modifier.weight(1f))
                            if(i==mode)Glyph("done",colours.accent)
                        }
                    }
                }
            }else if(sheet in listOf("details","snapshot","advice","event","allocation")&&rows.isEmpty()){
                if(loading)WaitingDetail() else Hint("当前记录已不可用")
            }else if(sheet=="allocation"){
                val target=rows.last()
                val state=ledgerStatus(target)
                AllocationSheet(target,if(state=="已核实")null else state,onClose={dismiss()})
            }else if(sheet=="snapshot"){
                val target=rows.firstOrNull{snapshotKey(it)==snapshotId}?:rows.getOrNull(selected)
                if(target!=null)SnapshotDetailContent(target,onEvent={ev->
                    eventId=ev.optString("id")
                    eventSnapshotId=snapshotKey(target)
                    eventBack="snapshot"
                    sheet="event"
                })else Hint("当前记录已不可用")
            }else if(sheet=="event"){
                val records=eventHistory(rows,eventSnapshotId,eventId)
                if(records.isNotEmpty())EventDetailContent(records) else Hint("当前记录已不可用")
            }else if(sheet=="advice"){
                val a=rows.lastOrNull()?.optJSONObject("daily_advice")
                if(a!=null&&active(a,effectiveTime(a,now))){
                    Title("note","行动依据")
                    actionParts(a,hidden)?.let{ActionBlock(it)}
                    Column(verticalArrangement=Arrangement.spacedBy(4.dp)){
                        Label("原文依据",13,colours.muted)
                        Label(if(hidden)concealed else a.optString("basis"),16)
                    }
                    FlowRow(horizontalArrangement=Arrangement.spacedBy(6.dp),verticalArrangement=Arrangement.spacedBy(2.dp)){
                        Label("来源",13,colours.muted)
                        Label(a.optString("source"),13,colours.muted)
                    }
                    Column(verticalArrangement=Arrangement.spacedBy(6.dp)){
                        MetaRow("资料截至",fullTime(a.getLong("evidence_at")))
                        MetaRow("建议出具",fullTime(a.getLong("issued_at")))
                        MetaRow("产品截止",fullTime(a.getLong("expires_at")))
                    }
                    Label("以上时间均为北京时间",13,colours.muted)
                    Label("建议不代表成交",13,colours.muted)
                }else Hint(adviceStatus(a,effectiveTime(a,now)))
            }else if(sheet=="details"){
                val item=rows.lastOrNull()?.data?.getJSONArray("positions")?.rows()?.getOrNull(selected)
                if(item!=null){
                    Title("portfolio",item.optString("name"))
                    FlowRow(horizontalArrangement=Arrangement.spacedBy(6.dp),verticalArrangement=Arrangement.spacedBy(2.dp)){
                        Label(item.optString("account"),14,colours.muted)
                        Label(category(item),14,colours.muted)
                    }
                    Hint("产品代码 · "+item.optString("instrument_ref","").ifBlank{"待绑定"})
                    Amount(money(item.getLong("cents")),34)
                    Hint("持有盈亏");Profit(item,"pnl",21)
                    FlowRow(horizontalArrangement=Arrangement.spacedBy(6.dp),verticalArrangement=Arrangement.spacedBy(2.dp)){
                        Label(fullTime(rows.last().at),14,colours.muted)
                        Label(rows.last().quality,14,colours.muted)
                        Label("北京时间",13,colours.muted)
                    }
                }else Hint("当前记录已不可用")
            }
        }
    }
}

@Composable private fun SheetTitle(title:String){
    Label(title,20,bold=true)
}

@Composable private fun MetaRow(label:String,value:String){
    val c=colours
    val scale=LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth()){
        val lw=textWidth(label,14f,scale)
        val vw=textWidth(value,14f,scale)
        if(lw+12f+vw<=maxWidth.value){
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                Label(label,14,c.muted,modifier=Modifier.weight(1f))
                Label(value,14,c.ink)
            }
        }else Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(4.dp)){
            Label(label,14,c.muted)
            Box(Modifier.fillMaxWidth(),contentAlignment=Alignment.CenterEnd){Label(value,14,c.ink)}
        }
    }
}

@Composable internal fun ReadingRow(label:String,value:String,moneyValue:Boolean,size:Int){
    val c=colours
    val scale=LocalDensity.current.fontScale
    val shown=if(!moneyValue&&MaskAmounts.current)concealed else value
    val lw=textWidth(label,15f,scale)
    val vw=if(moneyValue)moneyWidth(value,size.toFloat(),scale) else textWidth(shown,size.toFloat(),scale)
    BoxWithConstraints(Modifier.fillMaxWidth()){
        if(lw+12f+vw<=maxWidth.value){
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                Label(label,15,c.muted,modifier=Modifier.weight(1f))
                if(moneyValue)Amount(value,size,c.ink)
                else Label(shown,size,c.ink,bold=true)
            }
        }else Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(4.dp)){
            Label(label,15,c.muted)
            Box(Modifier.fillMaxWidth(),contentAlignment=Alignment.CenterEnd){
                if(moneyValue)Amount(value,size,c.ink)
                else Label(shown,size,c.ink,bold=true)
            }
        }
    }
}

@Composable private fun NoticeBox(text:String,second:String?=null){
    val c=colours
    Row(Modifier.fillMaxWidth().background(c.elevated,RoundedCornerShape(12.dp)).padding(horizontal=14.dp,vertical=12.dp),
        verticalAlignment=Alignment.Top,horizontalArrangement=Arrangement.spacedBy(10.dp)){
        Glyph("note",c.accent,18)
        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)){
            Label(text,14,c.ink)
            if(second!=null)Label(second,14,c.ink)
        }
    }
}

@Composable internal fun SnapshotDetailContent(r:JSONObject,onEvent:(JSONObject)->Unit){
    val c=colours
    val d=r.data
    val scale=LocalDensity.current.fontScale
    val masked=MaskAmounts.current
    val time=fullTime(r.at)
    Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(14.dp)){
        SheetTitle("快照详情")
        BoxWithConstraints(Modifier.fillMaxWidth()){
            val timeW=14f+6f+textWidth(time,14f,scale)+6f+textWidth("北京时间",13f,scale)
            val qualW=14f+4f+textWidth(r.quality,14f,scale)
            if(timeW+12f+qualW<=maxWidth.value)Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                Row(Modifier.weight(1f),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)){
                    Glyph("clock",c.muted,14)
                    Label(time,14,c.muted)
                    Label("北京时间",13,c.muted)
                }
                QualityBadge(r)
            }else Column(verticalArrangement=Arrangement.spacedBy(4.dp)){
                FlowRow(horizontalArrangement=Arrangement.spacedBy(6.dp),verticalArrangement=Arrangement.spacedBy(2.dp)){
                    Box(Modifier.height(18.dp),contentAlignment=Alignment.Center){Glyph("clock",c.muted,14)}
                    Label(time,14,c.muted)
                    Label("北京时间",13,c.muted)
                }
                QualityBadge(r)
            }
        }
        Column(verticalArrangement=Arrangement.spacedBy(4.dp)){
            FlowRow(horizontalArrangement=Arrangement.spacedBy(6.dp)){
                Label("当时总资产",14,c.muted)
                Label("CNY",13,c.muted)
            }
            Amount(money(r.getLong("total")),32)
        }
        Column(verticalArrangement=Arrangement.spacedBy(10.dp)){
            ReadingRow("调整净值",r.navText,moneyValue=false,size=18)
            ReadingRow("本期外部净流入",money(jsonLong(d,"flow")?:0L,true),moneyValue=true,size=18)
            Label("外部入金不计入收益，与赎回分开记录。",13,c.muted)
        }
        val events=snapshotEvents(r)
        if(events.isNotEmpty()){
            HorizontalDivider(color=c.line,thickness=.5.dp)
            Label("当时的回执",18,bold=true)
            val ordered=events.sortedBy{eventPriority(it.optString("status"))}
            Column(Modifier.fillMaxWidth()){
                ordered.forEachIndexed{i,ev->
                    if(i>0)HorizontalDivider(color=c.line,thickness=.5.dp)
                    ReceiptRow(ev,receiptColor=c.muted,onClick={onEvent(ev)})
                }
            }
            if(snapshotShowsPendingHint(r))NoticeBox("在途金额已包含在这次快照的总资产里。")
        }
        HorizontalDivider(color=c.line,thickness=.5.dp)
        Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
            MetaRow("记录来源",d.optString("source"))
            MetaRow("记录编号",d.optString("id"))
            val legacy=d.optString("advice")
            if(legacy.isNotBlank()){
                Column(verticalArrangement=Arrangement.spacedBy(4.dp)){
                    Label("历史备注",13,c.muted)
                    Label(if(masked)concealed else legacy,15,c.ink)
                }
            }
        }
    }
}

@Composable private fun TimelineRow(rec:EventRecord,isLast:Boolean){
    val c=colours
    val event=rec.event
    val row=rec.row
    val status=event.optString("status")
    val parts=eventStatusParts(status)
    val color=when(status){"received","settled"->c.accent;"pending","submitted"->c.warn;"cancelled"->c.muted;else->c.warn}
    val icon=eventStatusIcon(status)
    val cents=jsonLong(event,"cents")?:0L
    val total=jsonLong(row,"total")?:0L
    val receipt=event.optString("receipt","回执待核实")
    val bg=if(status in setOf("pending","submitted","cancelled"))c.attention else c.soft
    val scale=LocalDensity.current.fontScale
    val masked=MaskAmounts.current
    val line=c.line
    Row(Modifier.fillMaxWidth().drawBehind{
        if(!isLast)drawLine(color=line,start=Offset(12.dp.toPx(),24.dp.toPx()),end=Offset(12.dp.toPx(),size.height),strokeWidth=1.5.dp.toPx())
    },horizontalArrangement=Arrangement.spacedBy(12.dp)){
        Box(Modifier.width(24.dp),contentAlignment=Alignment.TopCenter){
            Box(Modifier.size(24.dp).background(bg,RoundedCornerShape(12.dp)),contentAlignment=Alignment.Center){
                Glyph(icon,color,14)
            }
        }
        Column(Modifier.weight(1f).padding(bottom=if(isLast)0.dp else 18.dp),verticalArrangement=Arrangement.spacedBy(5.dp)){
            BoxWithConstraints(Modifier.fillMaxWidth()){
                val partsW=parts.sumOf{textWidth(it,15f,scale).toDouble()}.toFloat()+6f*(parts.size-1)
                val dateW=textWidth(fullTime(row.at),13f,scale)
                if(partsW+8f+dateW<=maxWidth.value){
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.Top,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                        Box(Modifier.weight(1f)){StatusLabels(parts,color,15,true)}
                        Label(fullTime(row.at),13,c.muted)
                    }
                }else Column(verticalArrangement=Arrangement.spacedBy(2.dp)){
                    StatusLabels(parts,color,15,true)
                    Label(fullTime(row.at),13,c.muted)
                }
            }
            BoxWithConstraints(Modifier.fillMaxWidth()){
                val receiptW=textWidth(receipt,15f,scale)
                val amountW=moneyWidth(money(cents),16f,scale)
                if(receiptW+10f+amountW<=maxWidth.value)Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
                    Label(receipt,15,c.ink,bold=true,modifier=Modifier.weight(1f))
                    Amount(money(cents),16,c.ink)
                }else Column(verticalArrangement=Arrangement.spacedBy(3.dp)){
                    Label(receipt,15,c.ink,bold=true)
                    Box(Modifier.fillMaxWidth(),contentAlignment=Alignment.CenterEnd){Amount(money(cents),16,c.ink)}
                }
            }
            BoxWithConstraints(Modifier.fillMaxWidth()){
                val totalText=if(masked)concealed else money(total)
                val labelW=textWidth("当时总资产",13f,scale)
                if(labelW+10f+moneyWidth(totalText,13f,scale)<=maxWidth.value)Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
                    Label("当时总资产",13,c.muted,modifier=Modifier.weight(1f))
                    Label(totalText,13,c.muted)
                }else Column(verticalArrangement=Arrangement.spacedBy(2.dp)){
                    Label("当时总资产",13,c.muted)
                    Label(totalText,13,c.muted)
                }
            }
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)){
                Label("快照核实",13,c.muted)
                QualityBadge(row,true)
            }
        }
    }
}

@Composable internal fun EventDetailContent(records:List<EventRecord>){
    val c=colours
    val newest=records.first()
    val event=newest.event
    val status=event.optString("status")
    val parts=eventStatusParts(status)
    val color=when(status){"received","settled"->c.accent;"pending","submitted"->c.warn;"cancelled"->c.muted;else->c.warn}
    val icon=eventStatusIcon(status)
    val cents=jsonLong(event,"cents")?:0L
    val amount=money(cents)
    val scale=LocalDensity.current.fontScale
    Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(14.dp)){
        SheetTitle("回执详情")
        Label(event.optString("label"),20,bold=true)
        BoxWithConstraints(Modifier.fillMaxWidth()){
            val amountW=moneyWidth(amount,28f,scale)
            val partsW=parts.sumOf{textWidth(it,15f,scale).toDouble()}.toFloat()+6f*(parts.size-1)
            val statusW=14f+5f+partsW
            if(amountW+12f+statusW<=maxWidth.value){
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                    Amount(amount,28,c.ink,Modifier.weight(1f))
                    StatusPartsRow(parts,icon,color,15,true)
                }
            }else Column(verticalArrangement=Arrangement.spacedBy(6.dp)){
                Amount(amount,28,c.ink)
                StatusPartsRow(parts,icon,color,15,true)
            }
        }
        FlowRow(horizontalArrangement=Arrangement.spacedBy(6.dp),verticalArrangement=Arrangement.spacedBy(2.dp)){
            Label("按快照时点排列",13,c.muted)
            Label("北京时间",13,c.muted)
        }
        HorizontalDivider(color=c.line,thickness=.5.dp)
        Column(Modifier.fillMaxWidth()){
            records.forEachIndexed{i,rec->TimelineRow(rec,i==records.lastIndex)}
        }
        if(eventShowsReuseHint(records))NoticeBox("在途金额已计入当时的总资产。","到账时，这笔钱不会重复计入。")
    }
}