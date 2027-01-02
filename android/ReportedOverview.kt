package dev.tide.link

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import org.json.JSONObject

internal data class RecordedAccount(val label:String,val report:JSONObject,val items:List<JSONObject>){
    val firstDay=items.minOf{it.getString("observed_day")}
    val lastDay=items.maxOf{it.getString("observed_day")}
    val observedLabel=if(firstDay==lastDay)firstDay else "$firstDay 至 $lastDay"
    val entries=items.filter{it.recordKind()==RecordKind.ENTRY}
    val included=items.filter{it.getBoolean("included_in_subtotal")}
    val subtotal=included.takeIf{it.isNotEmpty()}?.sumOf{it.getLong("amount_cents")}
    val exceptions=entries.filter{it.getString("status")!="reported"}
}

// A revision replaces the whole report for its day. Absence on another day is not a sale.
internal fun latestAccounts(reports:List<JSONObject>):List<RecordedAccount>{
    val seen=mutableSetOf<String>()
    return reports.sortedWith(compareByDescending<JSONObject>{it.getString("day")}.thenByDescending{it.getInt("revision")})
        .distinctBy{it.getString("day")}.flatMap{report->
            report.positions().groupBy{it.getString("account")}.mapNotNull{(name,items)->
                if(seen.add(name))RecordedAccount(name,report,items) else null
            }
        }
}

internal fun referenceSubtotal(accounts:List<RecordedAccount>):Long?{
    val rows=accounts.flatMap{it.included}
    if(rows.isEmpty() || rows.distinctBy{it.getString("id")}.size!=rows.size)return null
    return rows.sumOf{it.getLong("amount_cents")}
}

// Never add product profits to account profits. An ambiguous or older match stays in the detail sheet.
internal fun scopedProfits(a:RecordedAccount,metrics:List<JSONObject>):List<JSONObject>{
    val matches=metrics.filter{m->
        m.getString("metric_day")<=m.getString("observed_day") &&
        m.optString("account_label")==a.label && m.getString("metric").endsWith("_pnl") &&
        when(m.getString("scope")){
            "account"->a.firstDay==a.lastDay && m.getString("observed_day")==a.firstDay
            "position"->a.entries.singleOrNull{it.getString("observed_day")==m.getString("observed_day") &&
                it.getString("name")==m.optString("instrument_label") &&
                (it.isNull("instrument_ref") || m.isNull("instrument_code") ||
                    it.getString("instrument_ref")==m.getString("instrument_code"))}!=null
            else->false
        }
    }
    return matches.groupBy{listOf(it.getString("scope"),it.optString("instrument_label"),it.getString("metric"))}
        .values.mapNotNull{group->
            val day=group.maxOf{it.getString("metric_day")}
            val current=group.filter{it.getString("metric_day")==day}
            val rev=current.maxOf{it.getInt("revision")}
            current.singleOrNull{it.getInt("revision")==rev}
        }.sortedBy{it.getString("scope")}
}

@Composable internal fun Main.ReportedOverview(){
    val c=colours
    val accounts=remember(historical){latestAccounts(historical)}
    val recent=accounts.firstOrNull()?.report?:return
    val multipleReports=accounts.any{it.report.getString("day")!=recent.getString("day")}
    val first=accounts.minOf{it.firstDay}
    val last=accounts.maxOf{it.lastDay}
    val mixed=multipleReports || first!=last
    val total=remember(accounts){referenceSubtotal(accounts)}
    val masked=MaskAmounts.current
    val headline=when{
        masked->concealed
        !multipleReports->recent.recordedAmount()
        total==null->"未合计"
        else->money(total)
    }
    val stamp=when{
        observationLoading->"正在刷新"
        observationError->"刷新失败 · 上次记录"
        observationLocal->"离线副本"
        else->"已同步"
    }
    val copy=platformCopy
    val metrics=remember(copy){copy?.feed?.getJSONArray("reported_metrics")?.rows().orEmpty()}
    OverviewLayout{
        TideHorizon{
            Column(Modifier.fillMaxWidth().padding(horizontal=4.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                    Column(Modifier.weight(1f).heightIn(min=48.dp).clickable(role=Role.Button){tab=2},
                        verticalArrangement=Arrangement.Center){
                        Label("资产记录",14,c.muted)
                        Label(if(multipleReports)"最近记录合计" else if(recent.isNull("reported_total_cents"))"已列明细小计" else "本次记录金额",16,bold=true)
                    }
                    TextButton(onClick={openTradePanel(2)}){Text("平台盈亏")}
                }
                BoxWithConstraints(Modifier.fillMaxWidth()){
                    val scale=LocalDensity.current.fontScale
                    val size=listOf(38,34,30,26,22,18,14,12).firstOrNull{moneyWidth(headline,it.toFloat(),scale)<=maxWidth.value}?:12
                    if(headline.contains("¥"))HeroAmount(headline,size,c.ink) else Label(headline,25,bold=true)
                }
                Hint(when{
                    multipleReports->"跨日参考 · 仅计已列明细，非当日净值"
                    mixed->"部分账户 · 跨日参考，非当日净值"
                    else->"部分账户 · 按本次记录列示"
                })
                Row(Modifier.fillMaxWidth().padding(top=4.dp),horizontalArrangement=Arrangement.spacedBy(16.dp)){
                    Column(Modifier.weight(1f)){
                        Hint("已记录账户")
                        Label(accounts.size.toString()+" 个",20,bold=true)
                    }
                    Column(Modifier.weight(1f)){
                        Hint("观察日期")
                        Label(if(first==last)last else "$first 至 $last",if(first==last)16 else 14,bold=true)
                    }
                }
            }
        }
        val flags=accounts.flatMap{it.exceptions}
        Block{
            Column(Modifier.fillMaxWidth().clickable(role=Role.Button){openTradePanel(0)}.padding(16.dp),
                verticalArrangement=Arrangement.spacedBy(6.dp)){
                Row(verticalAlignment=Alignment.CenterVertically){
                    Label("今日核对",16,bold=true,modifier=Modifier.weight(1f))
                    Label("交易与盈亏",14,c.accent)
                    Glyph("right",c.accent,16)
                }
                if(flags.isEmpty())Hint("仅有账户记录，暂无可用操作建议")
                else{
                    Label(flags.groupingBy{it.itemStatus()}.eachCount().entries.joinToString("  ·  "){it.key+" "+it.value+" 项"},15,c.warn)
                    Hint("按观察日列示，到账以回执为准 · 暂无操作建议")
                }
            }
        }
        Block{
            Column(Modifier.fillMaxWidth().padding(16.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
                Label("账户明细",17,bold=true)
                Hint(when{
                    platformFailed->"盈亏刷新失败 · 可重试"
                    platformBusy->"盈亏更新中"
                    copy?.local==true->"盈亏为缓存记录"
                    metrics.isEmpty()->"平台盈亏暂缺"
                    else->"平台盈亏按报告范围列示"
                })
            }
            accounts.forEach{a->
                HorizontalDivider(color=c.line)
                val profits=remember(a,metrics){scopedProfits(a,metrics)}
                AccountSummary(a,profits,if(mixed)null else total)
            }
        }
        if(!mixed){
            val portfolio=metrics.filter{it.getString("scope")=="portfolio" && it.getString("observed_day")==last &&
                it.getString("metric").endsWith("_pnl")}
            if(portfolio.isNotEmpty())Block{
                Column(Modifier.padding(16.dp)){
                    Label("平台报告 · 组合",16,bold=true)
                    portfolio.forEach{ReportedProfit(it)}
                }
            }
        }
        Block{
            Option("history","资产记录时间线","查看来源"){tab=2}
            Hint("尚无完整净值序列",Modifier.padding(start=16.dp,bottom=12.dp))
        }
        Hint(stamp+if(observationReceived>0L)"  "+date(observationReceived) else "")
        if(!failedRenewal)TextButton({load()},enabled=!loading&&!observationLoading&&!platformBusy){
            Text(if(observationError)"重试历史报告" else if(platformFailed)"重试盈亏与记录" else "刷新资产记录")
        }
    }
}

@Composable private fun Main.AccountSummary(a:RecordedAccount,profits:List<JSONObject>,denominator:Long?){
    val c=colours
    val subtotal=a.subtotal
    Column(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=8.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
        Row(Modifier.fillMaxWidth().heightIn(min=56.dp).clickable(role=Role.Button){openRecord(a.report)},
            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
            Column(Modifier.weight(1f)){
                Label(a.label,16,bold=true)
                Hint(a.observedLabel+" · "+a.entries.size+" 项")
            }
            Column(Modifier.weight(1.15f),horizontalAlignment=Alignment.End){
                Amount(subtotal?.let{money(it)}?:"金额未提供",17)
                if(denominator!=null && denominator>0 && subtotal!=null)
                    Label("明细占比 "+(if(MaskAmounts.current)concealed else percentText(subtotal,denominator)),12,c.muted)
            }
            Glyph("right",c.muted,16)
        }
        if(a.items.size!=a.included.size)Hint("仅合计已标明计入的明细")
        for(item in a.exceptions)Fact(item.itemStatus()+" · "+item.getString("name")+
            (if(a.firstDay==a.lastDay)"" else " · "+item.getString("observed_day")),
            exactMinor(item,"amount_cents")?.let{money(it)}?:"未提供",c.warn)
        profits.take(3).forEach{ReportedProfit(it)}
        if(profits.size>3)TextButton(onClick={openTradePanel(2)}){Text("更多平台盈亏")}
    }
}

@Composable private fun Main.ReportedProfit(m:JSONObject){
    val v=m.minorOrNull("value_minor")
    val title=when(m.getString("scope")){
        "position"->m.getString("instrument_label")+" · "
        "account"->"账户 · "
        else->""
    }
    Fact(title+metricNames.getValue(m.getString("metric"))+" "+m.getString("metric_day"),v?.let{money(it,true)}?:"未提供",
        when{v==null || v==0L->colours.ink;v>0->colours.gain;else->colours.loss})
}
