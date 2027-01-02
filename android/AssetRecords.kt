@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class,androidx.compose.material3.ExperimentalMaterial3Api::class)
package dev.tide.link

import androidx.activity.*
import androidx.activity.compose.*
import androidx.compose.runtime.*
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.*
import org.json.*
import java.util.*

internal fun JSONObject.positions()=getJSONArray("positions").rows()
// v1 has no item kind. Only the explicit non-product rounding marker qualifies.
internal enum class RecordKind { ENTRY, ROUNDING }
internal fun JSONObject.recordKind():RecordKind =
    if (getString("status")=="unknown" && getString("name").endsWith("舍入差额（非独立产品）")
        && isNull("instrument_ref") && isNull("reported_units") && !isNull("amount_cents")
        && getBoolean("included_in_subtotal")) RecordKind.ROUNDING else RecordKind.ENTRY

@Composable internal fun Main.ReconciliationLine(item:JSONObject){
    Row(Modifier.fillMaxWidth().padding(14.dp),verticalAlignment=Alignment.CenterVertically,
        horizontalArrangement=Arrangement.spacedBy(8.dp)){
        Column(Modifier.weight(1f)){
            Label("对账调整 · 舍入差额",14,bold=true)
            Hint("已计入明细小计，非持仓")
        }
        Amount(money(checkNotNull(exactMinor(item,"amount_cents"))),15)
    }
}
internal fun JSONObject.recordedAmount():String{
    val explicit=exactMinor(this,"reported_total_cents")
    if(explicit!=null)return money(explicit)
    if(positions().none{it.getBoolean("included_in_subtotal") && !it.isNull("amount_cents")})return "金额未提供"
    return money(checkNotNull(exactMinor(this,"known_subtotal_cents")))
}
internal fun JSONObject.itemStatus()=when(getString("status")){
    "reported"->"已记录"
    "pending"->"在途"
    "frozen"->"冻结"
    else->"状态待确认"
}
internal fun Main.openRecord(report:JSONObject,item:JSONObject?=null){
    reportDay=report.getString("day")
    reportItem=item?.getString("id").orEmpty()
    sheet="record"
}
@Composable internal fun Main.RecordedItem(item:JSONObject,report:JSONObject,canOpen:Boolean){
    val c=colours
    Row(Modifier.fillMaxWidth().then(if(canOpen)Modifier.clickable{openRecord(report,item)} else Modifier)
        .heightIn(min=70.dp).padding(14.dp),verticalAlignment=Alignment.CenterVertically,
        horizontalArrangement=Arrangement.spacedBy(8.dp)){
        Column(Modifier.weight(1.25f),verticalArrangement=Arrangement.spacedBy(4.dp)){
            Label(item.getString("name"),16,bold=true)
            Hint(item.getString("observed_day"))
        }
        Column(Modifier.weight(1f),horizontalAlignment=Alignment.End,verticalArrangement=Arrangement.spacedBy(4.dp)){
            Amount(exactMinor(item,"amount_cents")?.let{money(it)}?:"金额未提供",17)
            Label(item.itemStatus(),13,if(item.get("status")=="reported")c.muted else c.warn)
        }
        if(canOpen)Glyph("right",c.muted,16)
    }
}
@Composable internal fun Main.RecordPanel(){
    val report=historical.find{it.get("day")==reportDay}
    if(report==null){Hint("这条记录已更新，请重新打开");return}
    val items=report.positions()
    val item=items.find{it.get("id")==reportItem}
    if(reportItem.isNotEmpty() && item==null){Hint("产品记录已更新");return}
    Title("history",item?.getString("name")?:"资产记录")
    Hint(reportDay+"  ·  修订 "+report.getInt("revision")+"  ·  "+report.getString("source"))
    if(item?.recordKind()==RecordKind.ROUNDING){
        ReconciliationLine(item)
    }else if(item!=null){
        Hint(item.getString("account")+" · "+item.itemStatus()+" · "+item.getString("observed_day"))
        Amount(exactMinor(item,"amount_cents")?.let{money(it)}?:"金额未提供",32)
        Hint("产品代码 · "+if(item.isNull("instrument_ref"))"待绑定" else item.getString("instrument_ref"))
        Fact("记录份额",if(item.isNull("reported_units"))"未提供" else item.getString("reported_units")+" 份")
        Hint(if(item.getBoolean("included_in_subtotal"))"计入当次明细小计" else "未计入当次明细小计")
    }else{
        Hint(if(report.isNull("reported_total_cents"))"已列明细小计" else "本次记录金额")
        Amount(report.recordedAmount(),32)
        for((account,group) in items.groupBy{it.getString("account")}){
            Label(account,16,bold=true)
            val (adjustments,entries)=group.partition{it.recordKind()==RecordKind.ROUNDING}
            for(position in entries)RecordedItem(position,report,false)
            for(adjustment in adjustments)ReconciliationLine(adjustment)
        }
    }
}
@Composable internal fun Main.HistoricalReports(){
    val c=colours
    val stamp=when{
        observationLoading->"正在刷新"
        observationError->"刷新失败 · 上次记录"
        observationLocal->"离线副本"
        else->"已同步"
    }
    if(observationReceived>0L)Hint(stamp+"  "+date(observationReceived))
    when(tab){
        1->{
            Label("各账户最近记录",18,bold=true)
            Hint("各自按记录日期列示，不跨日期汇总。")
            val groups=remember(historical){latestAccounts(historical)}
            for(group in groups){
                    val account=group.label
                    val report=group.report
                    val entries=group.entries
                    if(entries.isEmpty())continue
                    Block{
                        Column(Modifier.fillMaxWidth().background(c.elevated).padding(14.dp)){
                            Label(account,16,bold=true)
                            Hint("观察日期 · "+group.observedLabel)
                            Hint("报告 "+report.getString("day")+" · "+report.getString("source"))
                        }
                        entries.forEachIndexed{i,item->
                            if(i>0)HorizontalDivider(color=c.line)
                            RecordedItem(item,report,true)
                        }
                    }
            }
            if(groups.none{it.entries.isNotEmpty()})Hint("这些记录未提供产品明细")
        }
        else->{
            Label("资产记录时间线",18,bold=true)
            Hint("按每次记录的账户范围列示，金额变化不代表收益。")
            Block{
                for(report in historical.asReversed()){
                    Column(Modifier.fillMaxWidth().clickable{openRecord(report)}.padding(16.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
                        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                            Label(report.getString("day"),17,bold=true)
                            Spacer(Modifier.weight(1f))
                            Hint("修订 "+report.getInt("revision"))
                            Glyph("right",c.muted,16)
                        }
                        val accounts=report.positions().map{it.getString("account")}.distinct()
                        Hint((accounts.take(2).joinToString("、")+if(accounts.size>2)" 等" else "")+" · "+report.getString("source"))
                        Fact(if(report.isNull("reported_total_cents"))"已列明细小计" else "本次记录金额",report.recordedAmount())
                    }
                    if(report!==historical.first())HorizontalDivider(color=c.line)
                }
            }
        }
    }
    if(!failedRenewal)TextButton({load()},enabled=!loading&&!observationLoading){Text(if(observationError)"重试历史报告" else "刷新资产记录")}
}
