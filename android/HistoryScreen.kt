@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class,androidx.compose.material3.ExperimentalMaterial3Api::class)
package dev.tide.link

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
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.*
import org.json.*
import java.util.*

@Composable internal fun Main.HistoryScreen(){
    val c=colours
    val all=rows
    var span by remember{mutableIntStateOf(0)}
    val filtered=filterHistory(all,span)
    val masked=MaskAmounts.current
    Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(14.dp)){
        Column(Modifier.fillMaxWidth().padding(horizontal=4.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                Label("调整净值",18,bold=true,modifier=Modifier.weight(1f))
                Label("全部时点均为北京时间",13,c.muted)
            }
            Row(Modifier.fillMaxWidth().background(c.elevated,RoundedCornerShape(10.dp))){
                for(days in listOf(7,30,90,0)){
                    Box(Modifier.weight(1f).heightIn(min=48.dp).background(if(span==days)c.soft else Color.Transparent,RoundedCornerShape(10.dp))
                        .selectable(span==days,role=Role.Tab){span=days},contentAlignment=Alignment.Center){
                        Label(if(days==0)"全部" else "${days}日",14,if(span==days)c.accent else c.muted,span==days)
                    }
                }
            }
            val ready=historyChartReady(filtered)
            if(filtered.size<2){Hint("历史不足，至少需要两个时间点")}
            else if(!ready){Hint("净值记录待核实，暂停连线")}
            else{
                val active=resolveHistorySelection(filtered,historyPick) ?: filtered.last()
                val activeKey=snapshotKey(active)
                val activeIndex=filtered.indexOfFirst{snapshotKey(it)==activeKey}.coerceAtLeast(0)
                LaunchedEffect(span,historyPick,snapshotKey(all.lastOrNull()?:active),all.size){
                    if(historyPick!=activeKey)historyPick=activeKey
                }
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    Label(if(masked)concealed else active.navText,28,c.accent,bold=true)
                    Spacer(Modifier.weight(1f))
                    Label(fullTime(active.at),14,c.muted)
                }
                NavChart(filtered,activeIndex,148.dp){idx->if(idx in filtered.indices)historyPick=snapshotKey(filtered[idx])}
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
                    for(r in listOf(filtered.first(),filtered.last())){
                        Label(axisDate(snapshotAt(r),snapshotAt(filtered.first()),snapshotAt(filtered.last())),13,c.muted)
                    }
                }
                Surface(Modifier.fillMaxWidth(),shape=RoundedCornerShape(12.dp),color=c.elevated){
                    Column(Modifier.fillMaxWidth().padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                            Label("所选快照",18,bold=true,modifier=Modifier.weight(1f))
                            QualityBadge(active)
                        }
                        FlowRow(horizontalArrangement=Arrangement.spacedBy(6.dp),verticalArrangement=Arrangement.spacedBy(2.dp)){
                            Box(Modifier.height(18.dp),contentAlignment=Alignment.Center){Glyph("clock",c.muted,14)}
                            Label(fullTime(active.at),13,c.muted)
                            Label("北京时间",13,c.muted)
                        }
                        ReadingRow("当时总资产",money(active.getLong("total")),moneyValue=true,size=18)
                        ReadingRow("调整净值",if(masked)concealed else active.navText,moneyValue=false,size=18)
                        ReadingRow("本期外部净流入",money(jsonLong(active.data,"flow")?:0L,true),moneyValue=true,size=18)
                        HorizontalDivider(color=c.line,thickness=.5.dp)
                        val actionText=if(snapshotEvents(active).isNotEmpty())"查看这次快照的回执" else "查看这次快照"
                        Row(Modifier.fillMaxWidth().clickable(onClickLabel=actionText,role=Role.Button,onClick={
                            snapshotId=snapshotKey(active)
                            sheet="snapshot"
                        }).heightIn(min=48.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                            Label(actionText,16,c.accent,bold=true,modifier=Modifier.weight(1f))
                            Glyph("right",c.accent,16)
                        }
                    }
                }
            }
        }
        Column(Modifier.fillMaxWidth()){
            Row(Modifier.fillMaxWidth().padding(horizontal=20.dp,vertical=8.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                Label("快照记录",18,bold=true,modifier=Modifier.weight(1f))
                Label("期初入金法",13,c.muted)
            }
            all.asReversed().forEachIndexed{i,r->
                if(i>0)HorizontalDivider(Modifier.padding(horizontal=20.dp),color=c.line,thickness=.5.dp)
                SnapshotRow(r,r===all.first()&&r.ok){
                    snapshotId=snapshotKey(r)
                    sheet="snapshot"
                }
            }
        }
        if(historical.isNotEmpty())HistoricalReports()
        else if(observationLoading)Waiting("正在读取历史报告"){WaitingList(true)}
        else if(observationError&&!failedRenewal){
            Hint("历史报告暂不可用")
            if(!failure)TextButton({load()},enabled=!loading){Text("重试历史报告")}
        }
    }
}

@Composable private fun SnapshotRow(r:JSONObject,baseline:Boolean,onClick:()->Unit){
    val c=colours
    val scale=LocalDensity.current.fontScale
    val masked=MaskAmounts.current
    val day=date(r.at).take(10)
    val time=clockTime(r.at)
    val qualityText=if(baseline)"基准" else r.quality
    val subColor=if(!r.ok)c.warn else c.muted
    val totalText=money(r.getLong("total"))
    val navText=if(masked)concealed else r.navText
    val subW=textWidth(time,13f,scale)+6f+textWidth(qualityText,13f,scale)
    val leftW=maxOf(textWidth(day,16f,scale),subW)
    val rightW=maxOf(moneyWidth(totalText,17f,scale),textWidth("净值",13f,scale)+5f+textWidth(navText,13f,scale))
    BoxWithConstraints(Modifier.fillMaxWidth()){
        val avail=maxWidth.value-62f
        val base=Modifier.fillMaxWidth().clickable(onClickLabel="查看快照详情",role=Role.Button,onClick=onClick).heightIn(min=68.dp).padding(horizontal=16.dp,vertical=10.dp)
        if(leftW+12f+rightW<=avail)Row(base,verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(2.dp)){
                Label(day,16,weight=FontWeight.Medium)
                FlowRow(horizontalArrangement=Arrangement.spacedBy(6.dp),verticalArrangement=Arrangement.spacedBy(2.dp)){
                    Label(time,13,c.muted)
                    Label(qualityText,13,subColor)
                }
            }
            Column(horizontalAlignment=Alignment.End,verticalArrangement=Arrangement.spacedBy(2.dp)){
                Amount(totalText,17)
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(5.dp)){
                    Label("净值",13,c.muted)
                    Label(navText,13,c.muted)
                }
            }
            ArrowSlot()
        }else Row(base,verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)){
                Label(day,16,weight=FontWeight.Medium)
                FlowRow(horizontalArrangement=Arrangement.spacedBy(6.dp),verticalArrangement=Arrangement.spacedBy(2.dp)){
                    Label(time,13,c.muted)
                    Label(qualityText,13,subColor)
                }
                Box(Modifier.fillMaxWidth(),contentAlignment=Alignment.CenterEnd){Amount(totalText,17)}
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End,verticalAlignment=Alignment.CenterVertically){
                    Label("净值",13,c.muted)
                    Spacer(Modifier.width(5.dp))
                    Label(navText,13,c.muted)
                }
            }
            ArrowSlot()
        }
    }
}