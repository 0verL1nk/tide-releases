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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.*
import org.json.*
import java.util.*

@Composable internal fun Main.HoldingsScreen(latest:JSONObject){
    val c=colours
    val d=latest.data
    val positions=d.getJSONArray("positions").rows()
    if(positions.isEmpty()) Hint("暂无持仓")
    else{
        Block{Exposure(latest)}
        positions.groupBy{it.optString("account")}.forEach{(account,group)->
            Block{
                AccountHeader(account,group.sumOf{it.getLong("cents")})
                group.forEachIndexed{i,item->
                    if(i>0)HorizontalDivider(Modifier.padding(start=48.dp),color=c.line,thickness=.5.dp)
                    FundRow(item){selected=positions.indexOf(item);sheet="details"}
                }
            }
        }
        Label("金额下方为持有盈亏",13,c.muted)
    }
}

@Composable internal fun AccountHeader(account:String,total:Long){
    val c=colours
    val scale=LocalDensity.current.fontScale
    val amount=money(total)
    val nameW=textWidth(account,15f,scale)
    val rightW=maxOf(textWidth("账户合计",13f,scale),moneyWidth(amount,16f,scale))
    BoxWithConstraints(Modifier.fillMaxWidth().background(c.elevated)){
        val avail=maxWidth.value-50f
        val horizontal=nameW+12f+rightW<=avail
        if(horizontal)Row(Modifier.fillMaxWidth().padding(horizontal=14.dp,vertical=10.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
            Label(account,15,c.ink,bold=true,modifier=Modifier.weight(1f))
            Column(horizontalAlignment=Alignment.End,verticalArrangement=Arrangement.spacedBy(2.dp)){
                Label("账户合计",13,c.muted)
                Amount(amount,16)
            }
            Spacer(Modifier.width(14.dp))
        }else Column(Modifier.fillMaxWidth().padding(horizontal=14.dp,vertical=10.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
            Label(account,15,c.ink,bold=true)
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                Box(Modifier.weight(1f)){Label("账户合计",13,c.muted)}
                Amount(amount,16)
                Spacer(Modifier.width(14.dp))
            }
        }
    }
}

@Composable internal fun FundRow(item:JSONObject,onClick:()->Unit){
    val c=colours
    val kind=item.optString("kind")
    val name=item.optString("name")
    val cat=category(item)
    val amount=money(item.getLong("cents"))
    val scale=LocalDensity.current.fontScale
    val iconName=when(kind){"cash"->"cash";"equity"->"chart";"pending"->"clock";else->"portfolio"}
    val iconTint=if(kind=="pending")c.warn else c.muted
    BoxWithConstraints(Modifier.fillMaxWidth()){
        val avail=maxWidth.value-86f
        val leftW=maxOf(textWidth(name,16f,scale),textWidth(cat,13f,scale))
        val rightW=maxOf(moneyWidth(amount,17f,scale),metricWidth(item,"pnl",14f,scale))
        if(leftW+12f+rightW<=avail)Row(Modifier.fillMaxWidth().clickable(onClickLabel="查看持仓明细",role=Role.Button,onClick=onClick).heightIn(min=68.dp).padding(horizontal=14.dp,vertical=10.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
            Glyph(iconName,iconTint,20)
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(2.dp)){
                Label(name,16,weight=FontWeight.Medium)
                Label(cat,13,c.muted)
            }
            Column(horizontalAlignment=Alignment.End,verticalArrangement=Arrangement.spacedBy(2.dp)){
                Amount(amount,17)
                Profit(item,"pnl",14)
            }
            ArrowSlot()
        }else Row(Modifier.fillMaxWidth().clickable(onClickLabel="查看持仓明细",role=Role.Button,onClick=onClick).heightIn(min=68.dp).padding(horizontal=14.dp,vertical=10.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
            Glyph(iconName,iconTint,20)
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)){
                Label(name,16,weight=FontWeight.Medium)
                Label(cat,13,c.muted)
                Spacer(Modifier.height(2.dp))
                Box(Modifier.fillMaxWidth(),contentAlignment=Alignment.CenterEnd){Amount(amount,17)}
                Box(Modifier.fillMaxWidth(),contentAlignment=Alignment.CenterEnd){Profit(item,"pnl",14)}
            }
            ArrowSlot()
        }
    }
}