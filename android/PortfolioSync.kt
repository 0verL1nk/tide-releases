package dev.tide.link


internal fun Main.load(silent:Boolean=false){
    if(host.isEmpty()||loading||observationLoading||authBusy)return
    lastAttempt=android.os.SystemClock.elapsedRealtime()
    val id=++request; val url=host
    loading=true;observationLoading=true
    if(!silent && sheet!="update")sheet=""
    val restore=received==0L && rows.isEmpty()
    val restoreObservation=observationReceived==0L && historical.isEmpty()
    Thread{
        val result=runCatching{
            if(restore)Session.cached(applicationContext,url)?.let{copy->
                runOnUiThread{
                    if(request==id && !isDestroyed && host==url){
                        rows=copy.rows;received=copy.receivedAt;cached=copy.local
                    }
                }
            }
            if(restoreObservation)Session.cachedObservations(applicationContext,url)?.let{copy->
                runOnUiThread{
                    if(request==id && !isDestroyed && host==url){
                        historical=copy.rows;observationReceived=copy.receivedAt;observationLocal=copy.local
                    }
                }
            }
            Session.ledger(applicationContext,url)
        }
        runOnUiThread{
            if(request==id&&!isDestroyed&&host==url){
                if(result.exceptionOrNull() is SignedOut){
                    disconnected();sheet="login"
                    android.widget.Toast.makeText(this,"登录已失效，请重新验证邮箱",android.widget.Toast.LENGTH_LONG).show()
                    return@runOnUiThread
                }
                result.onSuccess { synced=lastAttempt;rows=it.rows;received=it.receivedAt;cached=false }
                if(result.isFailure && sheet=="advice")sheet=""
                failedRenewal=result.exceptionOrNull() is RotationUncertain
                syncHint=if(result.isFailure)networkHint(result.exceptionOrNull()) else ""
                failure=result.isFailure; loading=false
                now=System.currentTimeMillis()/1000
            }
        }
        val error=result.exceptionOrNull()
        if(error is SignedOut || error is RotationUncertain){
            runOnUiThread{
                if(request==id&&!isDestroyed&&host==url){observationLoading=false;observationError=true}
            }
        }else{
            val reports=runCatching{Session.observations(applicationContext,url)}
            runOnUiThread{
                if(request==id&&!isDestroyed&&host==url){
                    if(reports.exceptionOrNull() is SignedOut){disconnected();sheet="login";return@runOnUiThread}
                    reports.onSuccess{
                        historical=it.rows;observationReceived=it.receivedAt;observationLocal=false
                    }
                    observationError=reports.isFailure
                    observationLoading=false
                    if(reports.exceptionOrNull() is RotationUncertain){
                        // Credentials in uncertain rotation: never retain an actionable official advice.
                        failedRenewal=true;failure=true;syncHint=networkHint(reports.exceptionOrNull())
                        if(sheet=="advice")sheet=""
                    }
                    now=System.currentTimeMillis()/1000
                }
            }
        }
    }.start()
}

internal suspend fun Main.readTradePanel(current:String){
    if(current.isEmpty())return
    tradeBusy=true;tradeHint=""
    try{
        val local=kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO){
            Session.cachedLifecycle(applicationContext,current)
        }
        if(current!=host)return
        if(local!=null)tradeCopy=local
        if(failedRenewal)throw RotationUncertain()
        val fresh=kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO){
            Session.lifecycleFeed(applicationContext,current)
        }
        if(current==host){tradeCopy=fresh;platformCopy=fresh;platformFailed=false}
    }catch(e:kotlinx.coroutines.CancellationException){throw e}
    catch(e:Exception){
        if(current==host)tradeHint=when(e){
            is SignedOut->{disconnected();""}
            is RotationUncertain->"登录续期未确认，请重新验证邮箱"
            is NeedLedgerSync->{
                if(e.rejected){tradeCopy=null;platformCopy=null}
                "请先刷新账本以验证登录"
            }
            is HttpFailure->if(e.status==404 || e.status==503)"交易记录服务暂不可用" else networkHint(e)
            is java.io.IOException->networkHint(e)
            else->"记录校验未通过，请稍后重试"
        }
    }finally{tradeBusy=false}
}

internal suspend fun Main.readPlatformMetrics(){
    val originForRead=host
    if(originForRead.isEmpty() || historical.isEmpty() || loading || observationLoading || failedRenewal)return
    platformBusy=true
    platformFailed=false
    try{
        val local=kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO){
            Session.cachedLifecycle(applicationContext,originForRead)
        }
        if(host!=originForRead || !foreground)return
        if(local!=null && platformCopy==null)platformCopy=local
        if(!failure && sheet!="trades"){
            val fresh=kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO){
                Session.lifecycleFeed(applicationContext,originForRead)
            }
            if(host==originForRead && foreground)platformCopy=fresh
        }
    }catch(e:kotlinx.coroutines.CancellationException){throw e}
    catch(e:Exception){
        if(host==originForRead && foreground){
            platformFailed=true
            if(e is SignedOut)disconnected()
            if(e is NeedLedgerSync && e.rejected)platformCopy=null
        }
    }finally{
        if(host==originForRead)platformBusy=false
    }
}
