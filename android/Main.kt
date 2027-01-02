@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class,androidx.compose.material3.ExperimentalMaterial3Api::class)
package dev.tide.link

import android.os.Bundle
import androidx.activity.*
import androidx.activity.compose.*
import androidx.compose.runtime.*
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.*
import androidx.core.view.WindowCompat
import org.json.*
import java.util.*

class Main: ComponentActivity(){
    internal val viewState=PortfolioState()
    internal var tradeCopy by viewState.tradeCopy
    internal var tradeBusy by viewState.tradeBusy
    internal var tradeHint by viewState.tradeHint
    internal var tradeAttempt by viewState.tradeAttempt

    internal var selected=0
    internal var snapshotId by mutableStateOf("")
    internal var eventId by mutableStateOf("")
    internal var eventSnapshotId by mutableStateOf("")
    internal var eventBack by mutableStateOf("")
    internal var historyPick by mutableStateOf("")
    internal var reportDay by viewState.reportDay
    internal var reportItem by viewState.reportItem
    internal var platformCopy by viewState.platformCopy
    internal var platformBusy by mutableStateOf(false)
    internal var platformFailed by mutableStateOf(false)

    // Never join dated product/account labels to verified positions, or add different report days.
    internal var rows by viewState.rows
    internal var historical by viewState.historical
    internal var observationReceived by viewState.observationReceived
    internal var observationLocal by viewState.observationLocal
    internal var observationError by viewState.observationError
    internal var observationLoading by viewState.observationLoading
    internal fun clearObservationUI(){
        historical=emptyList();observationReceived=0L;observationLocal=false
        observationError=false;observationLoading=false
    }
    internal var host by mutableStateOf("")
    internal var authBusy by mutableStateOf(false)
    internal var hidden by mutableStateOf(false)
    internal var loading by viewState.loading
    internal var failure by viewState.failure
    internal var tab by mutableIntStateOf(0)
    internal var request=0
    internal val appearance by lazy{getSharedPreferences("appearance",MODE_PRIVATE)}
    internal val modes=listOf("跟随系统","浅色","深色")
    internal var mode by mutableIntStateOf(0)
    internal var sheet by mutableStateOf("")
    internal var now by mutableLongStateOf(System.currentTimeMillis()/1000)
    internal lateinit var updates:Updates
    internal var defaultOrigin=""
    internal var failedRenewal by viewState.failedRenewal
    internal var syncHint by viewState.syncHint
    internal var cached by viewState.cached
    internal var received by viewState.received
    internal var synced=0L
    internal var lastAttempt=0L
    internal var foreground=false
    internal fun disconnected(){
        reset();hidden=true;tradeCopy=null
        sheet="login"
    }
    internal fun effectiveTime(a:JSONObject?,tick:Long):Long{
        if(failure||cached)return Long.MAX_VALUE
        val t=a?.optLong("server_at")?:0L
        val since=(android.os.SystemClock.elapsedRealtime()-synced)/1000
        return if(t>0&&since in 0..74)t+since else if(t>0)Long.MAX_VALUE else tick
    }
    internal fun reset(){
        request++
        platformBusy=false;platformFailed=false;platformCopy=null;tradeCopy=null;reportDay="";reportItem=""
        tab=0; host=""; failedRenewal=false;syncHint="";rows=emptyList();cached=false;received=0L;clearObservationUI()
        sheet=""; failure=false; loading=false
        snapshotId="";eventId="";eventSnapshotId="";eventBack="";historyPick=""
    }
    internal var loginEditing by mutableStateOf(false)
    internal fun offerUpdate(){
        val critical=authBusy || loginEditing || failedRenewal || sheet !in listOf("","login")
        if(updates.present(critical,sheet=="update"||sheet=="loginUpdate")){
            sheet=if(sheet=="login")"loginUpdate" else "update"
        }
    }
    override fun onStart(){
        super.onStart();foreground=true
        if(host.isNotEmpty())hidden=maskPreference()
        if(host.isNotEmpty()&&!authBusy&&!loading)load()
        updates.enter()
        now=System.currentTimeMillis()/1000
    }
    override fun onResume(){super.onResume();updates.resumed();offerUpdate()}
    override fun onStop(){
        platformBusy=false;platformFailed=false;tradeCopy=null;platformCopy=null;reportDay="";reportItem=""
        updates.leave(!loading&&!observationLoading&&!authBusy&&!loginEditing&&!failedRenewal&&sheet in listOf("","update"))
        foreground=false
        if(host.isNotEmpty()){ if(sheet!="update")sheet=""; request++; loading=false; rows=emptyList();cached=false;received=0L;clearObservationUI() }
        super.onStop()
    }
    override fun onDestroy(){
        updates.clear();request++; super.onDestroy()
    }
    internal fun signOut(){
        if(authBusy)return
        val url=host
        hidden=true;request++;rows=emptyList();clearObservationUI();sheet="";authBusy=true
        Thread{
            val revoked=Session.logout(applicationContext,url)
            runOnUiThread{
                authBusy=false
                if(!isDestroyed){
                    disconnected()
                    if(!revoked)android.widget.Toast.makeText(this,"已清除本机登录，服务端撤销未确认",android.widget.Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }
    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(savedInstanceState)
        if(android.os.Build.VERSION.SDK_INT>=33)setRecentsScreenshotEnabled(false)
        updates=Updates(this){
            if(lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED) && sheet.isEmpty()) sheet="update"
        }
        mode=appearance.getInt("theme",0).coerceIn(0,2)
        enableEdgeToEdge()
        defaultOrigin=Session.bootstrap(this)
        val origin=Session.origin(this)
        if(origin.isNotEmpty()){
            reset();host=origin
            hidden=maskPreference()
            load()
        }
        else disconnected()
        setContent {
            val dark=when(mode){1->false;2->true;else->isSystemInDarkTheme()}
            val c=remember(dark){Palette(dark)}
            SideEffect {
                WindowCompat.getInsetsController(window,window.decorView).apply{
                    isAppearanceLightStatusBars=!dark
                    isAppearanceLightNavigationBars=!dark
                }
            }
            LaunchedEffect(Unit){
                while(true){
                    kotlinx.coroutines.delay(1000)
                    now=System.currentTimeMillis()/1000
                    if(cached && now-received !in 0L until 86400L){
                        cached=false;received=0;rows=emptyList();sheet="";failure=true
                    }
                    if((observationLocal||observationError) && now-observationReceived !in 0L until 86400L){
                        historical=emptyList();observationReceived=0L;observationLocal=false
                    }
                    if(platformCopy?.let{now-it.receivedAt !in 0 until 86400L}==true)platformCopy=null
                    if(tradeCopy?.let{now-it.receivedAt !in 0 until 86400L}==true){tradeCopy=null;tradeHint="记录已过期，请刷新"}
                    val elapsed=android.os.SystemClock.elapsedRealtime()-lastAttempt
                    val seconds=(now+28800)%86400
                    if(foreground&&host.isNotEmpty()&&!loading&&!observationLoading&&!authBusy&&!failure&&sheet in listOf("","advice")&&
                       elapsed>=45000 && (seconds in 52920L..54000L || rows.lastOrNull()?.optJSONObject("daily_advice")?.optString("status")=="active"))load(true)
                }
            }
            LaunchedEffect(host,historical,loading,observationLoading,failedRenewal){readPlatformMetrics()}
            val scheme=(if(dark) darkColorScheme() else lightColorScheme()).copy(
                primary=c.accent,onPrimary=c.canvas,secondaryContainer=c.soft,surfaceContainer=c.surface,
                surface=c.surface,onSurface=c.ink,onSurfaceVariant=c.muted,
                outline=c.control,outlineVariant=c.line,background=c.canvas,onBackground=c.ink)
            CompositionLocalProvider(tones provides c,MaskAmounts provides hidden){
                MaterialTheme(colorScheme=scheme){
                    BoxWithConstraints(Modifier.fillMaxSize().background(c.canvas).drawBehind {
                        if(tab==0 && sheet!="login"&&sheet!="loginUpdate")drawRect(Brush.radialGradient(
                            listOf(c.sky,Color.Transparent),Offset(size.width*.76f,0f),370.dp.toPx()))
                    }){
                        val wide=maxWidth>=600.dp
                        val scrolls=remember(rows.lastOrNull()?.data?.optString("id"),host.isEmpty()){List(4){ScrollState(0)}}
                        Row(Modifier.fillMaxSize().safeDrawingPadding()){
                            if(sheet=="login"||sheet=="loginUpdate") Login()
                            else{
                                if(wide) Nav(true,scrolls)
                                Column(Modifier.weight(1f)){
                                    TopAppBar(
                                        title={
                                            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                                                if(tab==0)Glyph("tide",c.accent,24)
                                                Label(if(tab==2 && rows.isEmpty() && historical.isNotEmpty())"记录历史" else listOf("汐账","我的持仓","净值历史","更多")[tab],21,bold=true)
                                            }
                                        },
                                        actions={
                                            if(tab!=3&&host.isNotEmpty())Action("refresh","刷新账本",!loading&&!observationLoading&&!authBusy&&!failedRenewal){load()}
                                            if(tab!=3)Privacy()
                                        },
                                        expandedHeight=52.dp,windowInsets=WindowInsets(0),
                                        colors=TopAppBarDefaults.topAppBarColors(containerColor=Color.Transparent)
                                    )
                                    Box(Modifier.weight(1f).fillMaxWidth(),contentAlignment=Alignment.TopCenter){
                                        Column(Modifier.widthIn(max=640.dp).fillMaxWidth().verticalScroll(scrolls[tab])
                                            .padding(horizontal=12.dp).padding(top=6.dp,bottom=24.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
                                            if(tab==3) Settings(dark) else{
                                                if(tab==1)Block{Option("history","交易与盈亏","订单 · 在途"){
                                                    sheet="trades"
                                                }}
                                                Ledger()
                                            }
                                        }
                                    }
                                    if(!wide)Nav(false,scrolls)
                                }
                            }
                        }
                    }
                    LaunchedEffect(updates.notice,sheet,loginEditing,authBusy,failedRenewal){offerUpdate()}
                    if(sheet.isNotEmpty()&&sheet!="login")Panel()
                    BackHandler(sheet.isEmpty()&&tab!=0){tab=0}
                }
            }
        }
    }
    internal fun maskPreference()=getSharedPreferences("session",MODE_PRIVATE).getBoolean("mask",false)
    internal fun toggleMask(){
        hidden=!hidden
        if(hidden){if(sheet!="trades")sheet="";snapshotId="";eventId="";eventSnapshotId="";eventBack="";historyPick=""}
        if(host.isNotEmpty())getSharedPreferences("session",MODE_PRIVATE).edit().putBoolean("mask",hidden).apply()
    }
}
