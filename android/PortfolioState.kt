package dev.tide.link

import androidx.compose.runtime.*
import org.json.*

// Activity-scoped. No account data in SavedState or persistent preferences.
internal class PortfolioState{
    val tradeCopy=mutableStateOf<LifecycleCopy?>(null)
    val tradeBusy=mutableStateOf(false)
    val tradeHint=mutableStateOf("")
    val tradeAttempt=mutableIntStateOf(0)
    val reportDay=mutableStateOf("")
    val reportItem=mutableStateOf("")
    val platformCopy=mutableStateOf<LifecycleCopy?>(null)
    val rows=mutableStateOf(emptyList<JSONObject>())
    val historical=mutableStateOf(emptyList<JSONObject>())
    val observationReceived=mutableLongStateOf(0L)
    val observationLocal=mutableStateOf(false)
    val observationError=mutableStateOf(false)
    val observationLoading=mutableStateOf(false)
    val loading=mutableStateOf(false)
    val failure=mutableStateOf(false)
    val failedRenewal=mutableStateOf(false)
    val syncHint=mutableStateOf("")
    val cached=mutableStateOf(false)
    val received=mutableLongStateOf(0L)
}
