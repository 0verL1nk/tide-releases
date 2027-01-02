@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class,androidx.compose.material3.ExperimentalMaterial3Api::class)
package dev.tide.link

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.activity.*
import androidx.activity.compose.*
import androidx.compose.runtime.*
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.*
import org.json.*
import java.util.*

@Composable internal fun Main.Ledger(){
    val c=colours
    val latest=rows.lastOrNull()
    val confirmed=rows.lastOrNull{it.ok}
    val hasContent=latest!=null||historical.isNotEmpty()
    val busy=loading||observationLoading
    val cold=!hasContent&&busy&&!failure&&!failedRenewal
    if(authBusy&&!hasContent){
        Hint("正在退出登录")
        return
    }
    if(cold){
        WaitingLedger(tab,!loading)
        return
    }
    if(latest==null){
        if(received>0 && (cached || failure || loading)){
            val status=when{
                loading->"正在刷新"
                failure->"刷新失败 · 建议暂停"
                else->"离线副本 · 建议暂停"
            }
            Label("上次同步 "+date(received)+" · "+status,14,if(failure)c.warn else c.muted)
        }else if(loading && hasContent)Hint("正在刷新账本")
        if(failure&&!loading){
            Label(syncHint.ifEmpty{"无法读取，请检查网络与服务地址"},15,c.warn)
            if(failedRenewal)TextButton({signOut()}){Text("退出本机并重新验证")}
            else TextButton({load()},enabled=!busy){Text(if(received>0)"重试同步" else "重试")}
        }
        if(!hasContent&&failure){
            if(observationLoading)WaitingLedger(tab,true)
            else if(observationError&&!failedRenewal)Hint("历史报告暂不可用")
            return
        }
        when{
            historical.isNotEmpty() && tab==0->ReportedOverview()
            historical.isNotEmpty()->HistoricalReports()
            observationError->{
                Title("warn","历史报告暂不可用")
                Hint("尚无已核实快照，历史记录未能加载")
                TextButton({load()},enabled=!busy){Text("重试同步")}
            }
            else->{
                val short=LocalConfiguration.current.screenHeightDp<480
                val empty=!cached&&!failure&&!loading
                Column(Modifier.fillMaxWidth().padding(top=if(short)12.dp else 68.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(12.dp)){
                    if(empty)Image(painterResource(R.drawable.tide_empty),null,Modifier.size(114.dp,76.dp).clearAndSetSemantics{},contentScale=ContentScale.Fit)
                    else Glyph("portfolio",c.muted,42)
                    Label("暂无快照",21,bold=true)
                    Hint("首笔资产核实后，这里会显示金额和净值")
                    TextButton({load()},enabled=!busy){Text("刷新账本")}
                }
            }
        }
        return
    }
    if(loading)LinearProgressIndicator(Modifier.fillMaxWidth())
    val total=latest.getLong("total")
    val status=ledgerStatus(latest)
    if(tab!=0)Column(Modifier.fillMaxWidth().padding(horizontal=4.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
        SnapshotHeader(latest,confirmed,status,loading)
        SyncNotes(received,loading,failure,cached,syncHint,failedRenewal,{signOut()},{load()})
    }
    when(tab){
        0->OverviewScreen(latest,confirmed,status,loading)
        1->HoldingsScreen(latest)
        2->HistoryScreen()
    }
}

internal fun Main.ledgerStatus(latest:JSONObject):String{
    val at=snapshotAt(latest)
    if(at<=0L)return when{
        loading->"正在刷新"
        failure->"刷新失败"
        cached->"离线副本"
        else->latest.quality
    }
    val serverTime=effectiveTime(latest.optJSONObject("daily_advice"),now)
    val old=date(if(serverTime==Long.MAX_VALUE)now else serverTime).take(10)!=date(at).take(10)
    return snapshotStatus(latest.ok,latest.quality,old,failure,cached,loading)
}