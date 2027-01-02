@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class,androidx.compose.material3.ExperimentalMaterial3Api::class)
package dev.tide.link

import androidx.activity.*
import androidx.activity.compose.*
import androidx.compose.runtime.*
import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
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

// One layer per loading region. No frame-by-frame recomposition of the list or mock data.
@Composable internal fun Waiting(label:String,content:@Composable ColumnScope.()->Unit){
    val animate=android.animation.ValueAnimator.areAnimatorsEnabled()
    val opacity=if(animate){
        val transition=androidx.compose.animation.core.rememberInfiniteTransition(label="sync")
        transition.animateFloat(initialValue=1f,targetValue=.66f,
            animationSpec=infiniteRepeatable(tween(1050),RepeatMode.Reverse),label="pulse")
    }else null
    Column(Modifier.fillMaxWidth().clearAndSetSemantics{
        contentDescription=label
        progressBarRangeInfo=ProgressBarRangeInfo.Indeterminate
        liveRegion=LiveRegionMode.Polite
    }.graphicsLayer{alpha=opacity?.value?:1f},verticalArrangement=Arrangement.spacedBy(12.dp),content=content)
}

@Composable internal fun Slot(width:Float,height:Int=12,strong:Boolean=false){
    val h=with(LocalDensity.current){height.sp.toDp()}
    Spacer(Modifier.fillMaxWidth(width).height(h).background(
        colours.control.copy(alpha=if(strong).22f else .13f),RoundedCornerShape(if(height>20)8.dp else 4.dp)))
}

@Composable internal fun WaitingList(accounts:Boolean){
    Block{
        Row(Modifier.fillMaxWidth().background(colours.elevated).padding(14.dp)){
            Box(Modifier.weight(1f)){Slot(.52f,14,true)}
            Box(Modifier.weight(1f),contentAlignment=Alignment.CenterEnd){Slot(.61f)}
        }
        repeat(3){i->
            if(i!=0)HorizontalDivider(Modifier.padding(horizontal=14.dp),color=colours.line,thickness=.5.dp)
            Row(Modifier.fillMaxWidth().heightIn(min=68.dp).padding(14.dp),
                horizontalArrangement=Arrangement.spacedBy(10.dp),verticalAlignment=Alignment.CenterVertically){
                if(accounts)Spacer(Modifier.size(20.dp).background(colours.line,RoundedCornerShape(6.dp)))
                Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(8.dp)){
                    Slot(if(accounts&&i==1).62f else .81f,15,true);Slot(.47f,10)
                }
                Column(Modifier.weight(1f),horizontalAlignment=Alignment.End,verticalArrangement=Arrangement.spacedBy(8.dp)){
                    Slot(.59f,15,true);Slot(.36f,10)
                }
                Spacer(Modifier.width(14.dp))
            }
        }
    }
}

@Composable internal fun WaitingLedger(page:Int,reportsOnly:Boolean){
    val label=if(reportsOnly)"正在读取历史报告" else when(page){
        1->"正在读取持仓"
        2->"正在读取净值历史"
        else->"正在读取账本"
    }
    Waiting(label){
        if(page==0){
            OverviewLayout{
                TideHorizon{
                    Column(Modifier.fillMaxWidth().padding(4.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
                        Slot(.40f,16,true)
                        Slot(.61f,38,true)
                        Slot(.69f,14)
                        Row(horizontalArrangement=Arrangement.spacedBy(16.dp)){
                            repeat(2){
                                Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(6.dp)){
                                    Slot(.54f);Slot(.78f,21,true)
                                }
                            }
                        }
                    }
                }
                Block{
                    Column(Modifier.fillMaxWidth().padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
                        Slot(.31f,16,true);Slot(.74f,16)
                    }
                }
                if(reportsOnly)WaitingList(true) else WaitingChart(false)
            }
        }else if(reportsOnly){
            WaitingList(page==1)
        }else{
            Slot(.53f)
            if(page==2)WaitingChart(true)
            else Block{
                Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){
                    Slot(.32f,16,true);Slot(.66f);Slot(1f,8)
                }
            }
            WaitingList(page==1)
        }
    }
}

@Composable internal fun WaitingChart(large:Boolean){
    Block{
        Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){
            Label("调整净值",17,bold=true)
            if(large)Slot(1f,40)
            // Empty plot surface only. Never imply direction or performance.
            Spacer(Modifier.fillMaxWidth().height(if(large)156.dp else 100.dp)
                .background(colours.elevated,RoundedCornerShape(8.dp)))
            Slot(.48f,11)
        }
    }
}

@Composable internal fun WaitingDetail(){
    Waiting("正在读取明细"){
        Slot(.5f,19,true);Slot(.62f);Slot(.7f,32,true);Slot(.29f);Slot(.38f,19);Slot(.64f)
    }
}
