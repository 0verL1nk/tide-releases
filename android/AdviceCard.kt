@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class,androidx.compose.material3.ExperimentalMaterial3Api::class)
package dev.tide.link

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import org.json.*

@Composable private fun AdviceHeadline(parts:ActionParts,c:Palette){
    val qty=parts.quantity
    if(qty==null){
        Label(parts.verb,20,c.ink,weight=FontWeight.SemiBold)
    }else{
        FlowRow(horizontalArrangement=Arrangement.spacedBy(6.dp),verticalArrangement=Arrangement.spacedBy(2.dp)){
            Label(parts.verb,20,c.ink,weight=FontWeight.SemiBold)
            Amount(qty,20,c.ink)
        }
    }
}

@Composable internal fun TideAdviceCard(parts:ActionParts,onAdvice:()->Unit){
    val c=colours
    val scale=LocalDensity.current.fontScale
    val shape=RoundedCornerShape(18.dp)
    Surface(
        Modifier.fillMaxWidth().clip(shape)
            .clickable(onClickLabel="查看建议依据",role=Role.Button,onClick=onAdvice)
            .heightIn(min=48.dp),
        shape=shape,
        color=c.pick(0xffedf4ff,0xff152339),
        border=BorderStroke(0.75.dp,c.pick(0xffdbe8ff,0xff223654))
    ){
        Column(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=14.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)){
                Glyph("spark",c.accent,16)
                Label("今日建议",14,c.accent,weight=FontWeight.SemiBold)
                Spacer(Modifier.weight(1f))
                if(parts.deadline!=null){
                    Glyph("clock",c.muted,14)
                    Label(parts.deadline,13,c.muted)
                }
            }
            val qty=parts.quantity
            val actionW=if(qty==null)textWidth(parts.verb,20f,scale)
                else textWidth(parts.verb,20f,scale)+6f+(if(qty.startsWith("¥"))moneyWidth(qty,20f,scale) else textWidth(qty,20f,scale))
            val linkW=textWidth("查看依据",14f,scale)+2f+15f
            BoxWithConstraints(Modifier.fillMaxWidth()){
                if(actionW+12f+linkW<=maxWidth.value){
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(2.dp)){
                            AdviceHeadline(parts,c)
                            if(parts.product!=null)Label(parts.product,14,c.muted,weight=FontWeight.Medium)
                        }
                        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(2.dp)){
                            Label("查看依据",14,c.accent,weight=FontWeight.Medium)
                            Glyph("right",c.accent,15)
                        }
                    }
                }else{
                    Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(8.dp)){
                        Column(verticalArrangement=Arrangement.spacedBy(2.dp)){
                            AdviceHeadline(parts,c)
                            if(parts.product!=null)Label(parts.product,14,c.muted,weight=FontWeight.Medium)
                        }
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End,verticalAlignment=Alignment.CenterVertically){
                            Label("查看依据",14,c.accent,weight=FontWeight.Medium)
                            Spacer(Modifier.width(2.dp))
                            Glyph("right",c.accent,15)
                        }
                    }
                }
            }
        }
    }
}

@Composable internal fun TodaySection(latest:JSONObject,offline:Boolean,refTime:Long,onAdvice:()->Unit){
    val c=colours
    val a=if(offline)null else latest.optJSONObject("daily_advice")
    val live=a!=null&&active(a,refTime)
    val parts=if(live)a?.let{actionParts(it,MaskAmounts.current)} else null
    val state=if(offline)"离线，待刷新" else adviceStatus(a,refTime)
    Column(Modifier.fillMaxWidth().padding(horizontal=4.dp)){
        if(live&&parts!=null){
            TideAdviceCard(parts,onAdvice)
        }else{
            val scale=LocalDensity.current.fontScale
            val shape=RoundedCornerShape(18.dp)
            Surface(
                Modifier.fillMaxWidth(),
                shape=shape,
                color=c.pick(0xffedf4ff,0xff152339),
                border=BorderStroke(0.75.dp,c.pick(0xffdbe8ff,0xff223654))
            ){
                BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=14.dp)){
                    val titleW=16f+6f+textWidth("今日建议",14f,scale)
                    if(titleW+12f+textWidth(state,14f,scale)<=maxWidth.value){
                        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)){
                            Glyph("spark",c.muted,16)
                            Label("今日建议",14,c.muted,weight=FontWeight.SemiBold,modifier=Modifier.weight(1f))
                            Label(state,14,c.muted)
                        }
                    }else Column(verticalArrangement=Arrangement.spacedBy(6.dp)){
                        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)){
                            Glyph("spark",c.muted,16)
                            Label("今日建议",14,c.muted,weight=FontWeight.SemiBold)
                        }
                        Label(state,14,c.muted)
                    }
                }
            }
        }
    }
}
