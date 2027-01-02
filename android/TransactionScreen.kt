@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class,androidx.compose.material3.ExperimentalMaterial3Api::class)
package dev.tide.link

import androidx.compose.foundation.selection.selectableGroup
import androidx.activity.*
import androidx.activity.compose.*
import androidx.compose.runtime.*
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.*
import org.json.*
import java.util.*

private val tradeEntryPages=java.util.WeakHashMap<Main,Int>()
internal fun Main.openTradePanel(page:Int){
    tradeEntryPages[this]=page
    sheet="trades"
}
internal fun Main.clearTradeEntryPage(){tradeEntryPages.remove(this)}
private fun Main.consumeTradeEntryPage():Int=tradeEntryPages.remove(this)?:0

@Composable internal fun Main.TradePanel(){
    val c=colours
    val copy=tradeCopy
    val current=host
    var page by remember{mutableIntStateOf(consumeTradeEntryPage())}
    var limit by remember(page){mutableIntStateOf(8)}
    LaunchedEffect(current,tradeAttempt){readTradePanel(current)}
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
        Box(Modifier.weight(1f)){Label("交易与盈亏",21,bold=true)}
        Action("refresh","刷新交易记录",!tradeBusy&&!failedRenewal){tradeAttempt++}
        Action(if(hidden)"closed" else "eye",if(hidden)"显示交易金额" else "隐藏交易金额"){toggleMask()}
    }
    if(copy!=null){
        val stamp=when{
            tradeBusy->"正在刷新"
            copy.local || tradeHint.isNotEmpty()->"历史副本 · 非实时"
            else->"已同步"
        }
        Hint(date(copy.receivedAt)+" · "+stamp)
    }
    if(tradeHint.isNotEmpty())Label(tradeHint,14,c.warn)
    if(copy==null){
        if(tradeBusy)Waiting("正在读取交易记录"){WaitingList(true)}
        else if(!failedRenewal)TextButton({tradeAttempt++}){Text("重试读取")}
        return
    }
    val feed=copy.feed
    if(listOf("orders_more","pending_accounts_more","reported_metrics_more").any{feed.getBoolean(it)})
        Label("仅展示部分记录，不能据此推算全部资产",14,c.warn)
    Row(Modifier.fillMaxWidth().selectableGroup().background(c.elevated,RoundedCornerShape(12.dp)).padding(4.dp)){
        listOf("订单","在途汇总","平台盈亏").forEachIndexed{i,title->
            Box(Modifier.weight(1f).background(if(page==i)c.surface else Color.Transparent,RoundedCornerShape(9.dp))
                .selectable(page==i,role=Role.Tab){page=i}.heightIn(min=48.dp),contentAlignment=Alignment.Center){
                Label(title,14,if(page==i)c.accent else c.muted,page==i)
            }
        }
    }
    val items=remember(feed,page){feed.getJSONArray(listOf("orders","pending_accounts","reported_metrics")[page]).rows()}
    Hint(listOf("按回执跟踪进度，结算与账户记账分开显示。","仅汇总已知金额，不计入核实总资产。冻结份额按产品查看。",
        "按报告日和范围列示，不跨账户相加，不作为核实收益。")[page])
    if(items.isEmpty())Label(listOf("暂无订单记录","暂无在途汇总","暂无平台盈亏记录")[page],17)
    for(o in items.take(limit)){
        HorizontalDivider(color=c.line)
        when(page){
            0->key(o.getString("id")){TradeOrder(o)}
            1->{
                Label(o.getString("account_name")+" · "+o.getString("account_ref"),17,bold=true)
                val unknown=o.getLong("unknown_receivable_count")
                val frozen=o.getLong("unknown_frozen_cash_count")
                Hint("赎回待到账 "+o.getLong("pending_redemption_count")+" 笔 · 未核实 "+unknown+" 笔")
                Fact("已知应收"+if(unknown>0)"（部分）" else "",o.cash("known_receivable_subtotal_minor"))
                Fact("已知冻结"+if(frozen>0)"（部分）" else "",o.cash("known_frozen_cash_subtotal_minor"))
                if(frozen>0)Label("另有 "+frozen+" 笔冻结金额未核实",14,c.warn)
            }
            else->{
                val name=when(o.getString("scope")){
                    "portfolio"->"组合"
                    "account"->"账户 · "+o.getString("account_label")
                    else->"持仓 · "+o.getString("account_label")+" / "+o.getString("instrument_label")
                }
                Hint(o.getString("metric_day")+"  "+name)
                if(o.get("scope")=="position")Hint(if(o.isNull("instrument_code"))"产品代码 · 待绑定" else o.product())
                val n=o.minorOrNull("value_minor")
                val kind=o.getString("metric")
                val pnl=kind.endsWith("_pnl")
                Fact(metricNames.getValue(kind),n?.let{money(it,pnl)}?:"未核实",
                    when{!pnl||n==null||n==0L->c.ink;n>0->c.gain;else->c.loss})
                Hint(o.getString("source")+" · 采集 "+o.getString("observed_day")+" · 修订 "+o.getInt("revision"))
            }
        }
    }
    if(limit<items.size)TextButton({limit+=8},Modifier.fillMaxWidth()){Text("显示更多记录")}
}
internal fun JSONObject.product()=getString("instrument_namespace")+" · "+getString("instrument_code")+" "+getString("share_class")
internal fun JSONObject.cash(k:String)=minorOrNull(k)?.let{money(it)}?:"未核实"
internal fun JSONObject.units(k:String)=if(isNull(k))"未核实" else getString(k)+" 份"
@Composable internal fun Main.TradeOrder(o:JSONObject){
    val c=colours
    var expanded by remember{mutableStateOf(false)}
    val sell=o.get("side")=="sell"
    val state=o.getString("state")
    val events=o.getJSONArray("events").rows()
    val postings=o.getJSONArray("cash_bookings").rows()
    val first=events.first()
    val status=orderNames.getValue(state)
    val headline=(if(sell)"赎回" else "申购")+" · "+o.product()
    Column(Modifier.fillMaxWidth().clickable(role=Role.Button){expanded=!expanded}.heightIn(min=64.dp),
        verticalArrangement=Arrangement.spacedBy(6.dp)){
        Label(headline,17,bold=true)
        Hint(o.getString("account_name")+" · "+o.getString("state_day"))
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
            Label(status,15,if(o.getBoolean("open"))c.warn else c.ink,true)
            Label(if(expanded)"收起明细" else "查看明细",14,c.accent)
        }
    }
    when{
        state=="frozen" && sell->Fact("冻结份额",o.units("frozen_units"))
        state=="frozen" && o.isNull("actual_buy_debit_minor")->Fact("冻结金额",o.cash("frozen_cash_minor"))
        sell && state in listOf("confirmed","awaiting_settlement")->Fact("赎回应收",o.cash("redemption_receivable_minor"))
        state=="settled"->Fact("结算金额",o.cash("settled_cash_minor"))
        state=="cancelled" && o.getBoolean("open")->Label("已扣款，退款待核实",14,c.warn)
        else->Fact(if(sell)"申请份额" else "申请金额",if(sell)first.units("requested_units") else first.cash("requested_cash_minor"))
    }
    if(state in listOf("confirmed","awaiting_settlement","settled") || !o.isNull("actual_fee_minor"))
        Fact(if(sell)"实际赎回费" else "实际申购费",o.cash("actual_fee_minor"))
    if(expanded){
        Hint(o.getString("account_ref")+" · "+o.getString("order_ref"))
        if(!first.isNull("requested_units"))Fact("申请份额",first.units("requested_units"))
        if(!first.isNull("requested_cash_minor"))Fact("申请金额",first.cash("requested_cash_minor"))
        if(!o.isNull("confirmation_day"))Hint("确认日期  "+o.getString("confirmation_day"))
        Fact("确认份额",o.units("confirmed_units"))
        Fact("成交净值",if(o.isNull("deal_nav"))"未核实" else o.getString("deal_nav"))
        Fact("总额",o.cash("gross_minor"));Fact("净额",o.cash("net_minor"))
    }
    if(postings.isEmpty() && state=="settled")Hint("账户记账待核实")
    for(b in postings){
        Fact(when{b.get("kind")=="trade_refund"->"实际退款";sell->"实际到账";else->"实际扣款"},money(b.getLong("signed_minor"),true))
        Hint(b.getString("effective_day")+" · "+b.getString("source"))
    }
    if(expanded){
        Label("回执进度",15,bold=true)
        events.forEach{e->
            val label=if(e.get("event_kind")=="settlement_detail")"补录结算明细" else orderNames.getValue(e.getString("state"))
            Hint(e.getString("occurred_day")+"  "+label+" · "+e.getString("source"))
            if(e.get("state")=="frozen" && e!=events.last())
                Hint(if(hidden)concealed else if(sell)e.units("frozen_units") else e.cash("frozen_cash_minor"))
        }
    }
}
