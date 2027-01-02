package dev.tide.link

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.app.PendingIntent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.*
import org.json.JSONObject
import java.io.*
import java.net.URL
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection

internal const val APK_MIME="application/vnd.android.package-archive"
private const val LIMIT=33554432L
internal data class Release(val code:Long,val name:String,val size:Long,val hash:String,val notes:String)
internal class Rejected(val reason:String):IOException()
private fun ensure(ok:Boolean,msg:String="更新文件格式或大小异常"){
    if(!ok) throw Rejected(msg)
}

internal fun metadata(raw:String):Release {
    val j=JSONObject(raw)
    ensure(j.length()==6 && j.get("packageName")=="dev.tide.link")
    fun number(k:String):Long {
        val v=j.get(k)
        ensure(v is Int || v is Long)
        return (v as Number).toLong()
    }
    val r=Release(number("versionCode"),j.get("versionName") as String,number("size"),
        j.get("sha256") as String,j.get("notes") as String)
    ensure(r.code in 1..2100000000L && r.size in 1..LIMIT &&
        Regex("[0-9]+([.][0-9]+){1,2}").matches(r.name) && r.name.length<=32 &&
        Regex("[0-9a-f]{64}").matches(r.hash) && r.notes.length in 1..1500)
    return r
}

private fun ByteArray.hex()=joinToString(""){"%02x".format(it)}
internal fun transfer(input:InputStream,out:OutputStream,r:Release,progress:(Int)->Unit){
    val digest=MessageDigest.getInstance("SHA-256")
    var n=0L
    var last=-1
    val buffer=ByteArray(65536)
    ensure(r.size in 1..LIMIT)
    while(true){
        val count=input.read(buffer)
        if(count<0) break
        n+=count
        ensure(n<=r.size)
        digest.update(buffer,0,count)
        out.write(buffer,0,count)
        val pct=(n*100/r.size).toInt()
        if(pct!=last){progress(pct);last=pct}
    }
    ensure(n==r.size && digest.digest().hex()==r.hash,"文件校验失败，请重新检查更新")
}

@Suppress("DEPRECATION")
private fun PackageInfo.code()=if(Build.VERSION.SDK_INT>=28) longVersionCode else versionCode.toLong()
@Suppress("DEPRECATION")
private fun PackageInfo.signer():ByteArray {
    val signers=if(Build.VERSION.SDK_INT>=28) signingInfo?.apkContentsSigners else signatures
    return signers?.singleOrNull()?.toByteArray() ?: throw Rejected("无法验证应用签名")
}
@Suppress("DEPRECATION")
internal fun verifyArchive(context:Context,file:File,r:Release){
    val pm=context.packageManager
    val flags=if(Build.VERSION.SDK_INT>=28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
    val installed=pm.getPackageInfo(context.packageName,flags)
    val apk=pm.getPackageArchiveInfo(file.path,flags) ?: throw Rejected("无效或未签名的 APK")
    verifyIdentity(installed,apk,r)
}
internal fun verifyIdentity(installed:PackageInfo,apk:PackageInfo,r:Release){
    ensure(apk.packageName==installed.packageName,"更新包不属于当前应用")
    ensure(apk.code()==r.code && apk.code()>installed.code() && apk.versionName==r.name,"版本不匹配或尝试降级")
    ensure(MessageDigest.isEqual(installed.signer(),apk.signer()),"签名不一致，已拒绝更新")
}

private const val REPO="https://updates.invalid/releases"
private const val LATEST="$REPO/latest/download/latest.json"
internal fun tagFrom(location:String):Long {
    val code=Regex(Regex.escape(REPO)+"/download/android-([1-9][0-9]{0,9})/latest[.]json")
        .matchEntire(location)?.groupValues?.get(1)?.toLongOrNull()
    return code?.takeIf{it<=2100000000L} ?: throw Rejected("已拒绝不可信的版本跳转")
}
internal fun assetUrl(location:String):URL {
    val uri=java.net.URI(location)
    ensure(uri.scheme=="https" && uri.rawAuthority=="release-assets.githubusercontent.com" &&
        uri.rawFragment==null && Regex("/github-production-release-asset/[0-9]+/[a-fA-F0-9-]{32,40}")
            .matches(uri.rawPath),"已拒绝不可信的下载来源")
    return uri.toURL()
}

// The update client has no access to ledger configuration, tokens or financial data.
private fun <T> fetch(release:Release?,read:(InputStream,Long)->T):T{
    var code=release?.code ?: 0L
    var url=URL(if(release==null) LATEST else "$REPO/download/android-$code/app.apk")
    var cdn=false
    while(true){
        val c=url.openConnection() as HttpsURLConnection
        try{
            c.instanceFollowRedirects=false
            c.connectTimeout=8000
            c.readTimeout=20000
            c.useCaches=false
            c.setRequestProperty("Accept-Encoding","identity")
            c.setRequestProperty("User-Agent","Tide-Android")
            when(c.responseCode){
                301,302,303,307,308->{
                    ensure(!cdn,"已拒绝重复跳转")
                    val dest=c.getHeaderField("Location") ?: throw Rejected("未找到下载地址")
                    if(code==0L){
                        code=tagFrom(dest)
                        url=URL("$REPO/download/android-$code/latest.json")
                    }else{
                        url=assetUrl(dest)
                        cdn=true
                    }
                    continue
                }
                200->ensure(code>0)
                404->throw Rejected("尚无公开版本，请稍后再试")
                403,429->throw Rejected("GitHub 暂时限流，请稍后再试")
                else->throw Rejected("更新服务暂不可用")
            }
            val type=c.contentType?.substringBefore(';')
            ensure(type=="application/octet-stream" || type==if(release==null)"application/json" else APK_MIME)
            val length=c.contentLengthLong
            ensure(if(release!=null) length==release.size else length in 1..16384L)
            return c.inputStream.use{read(it,code)}
        }finally{c.disconnect()}
    }
}


// Explicit, app-private callback. Android supplies the status via a mutable PendingIntent.
class InstallResult : android.content.BroadcastReceiver() {
    override fun onReceive(context:Context, intent:Intent){
        if(intent.action!=context.packageName+".INSTALL_STATUS")return
        listener?.get()?.status(intent)
    }
    companion object { internal var listener:java.lang.ref.WeakReference<Updates>?=null }
}

// Main-thread state. Use elapsed time so changing wall clocks cannot suppress checks.
internal class UpdateCadence(private val now:()->Long){
    companion object {const val PERIOD=15L*60*1000}
    var visible=false
        private set
    private var due=0L
    fun enter():Boolean{
        if(visible)return false
        visible=true
        due=now()+PERIOD
        return true
    }
    fun leave(){visible=false}
    fun remaining()=(due-now()).coerceAtLeast(1L)
    fun tick():Boolean{
        if(!visible || now()<due)return false
        due=now()+PERIOD
        return true
    }
}

internal fun checkAllowed(manual:Boolean,visible:Boolean,blocked:Boolean)=!blocked && (manual || visible)

internal fun offerAllowed(code:Long,installed:Long,dismissed:Long,presented:Long,visible:Boolean,critical:Boolean)=
    visible && !critical && code>maxOf(installed,dismissed,presented)

internal fun canStageAuto(sdk:Int,enabled:Boolean,self:Boolean,allowed:Boolean,background:Boolean,safe:Boolean)=
    sdk>=31 && enabled && self && allowed && background && safe

internal fun promptNow(automatic:Boolean,foreground:Boolean,hasPrompt:Boolean)=
    !automatic && foreground && hasPrompt

internal fun installParams(pkg:String,size:Long,automatic:Boolean=false):PackageInstaller.SessionParams {
    if(automatic)ensure(pkg=="dev.tide.link" && Build.VERSION.SDK_INT>=31)
    val params=PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
    params.setAppPackageName(pkg)
    params.setSize(size)
    if(Build.VERSION.SDK_INT>=31)params.setRequireUserAction(
        if(automatic)PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED else PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
    return params
}

internal fun sourceSettings(context:Context)=Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
    Uri.fromParts("package",context.packageName,null))

internal class Updates(private val owner:ComponentActivity,private val announce:()->Unit){
    private val installed=owner.packageManager.getPackageInfo(owner.packageName,0)
    val version=installed.versionName+" ("+installed.code()+")"
    val preview=owner.packageName!="dev.tide.link"
    var message by mutableStateOf("")
        private set
    var busy by mutableStateOf(false)
        private set
    var progress by mutableIntStateOf(-1)
        private set
    var release by mutableStateOf<Release?>(null)
        private set
    var ready by mutableStateOf(false)
        private set
    private var session=0
    private var job:Job?=null
    private val folder=File(owner.cacheDir,"updates").apply{mkdirs()}
    private var verified:File?=null
    private var pending by mutableStateOf<File?>(null)
    private val installer=owner.packageManager.packageInstaller
    var installing by mutableStateOf(-1)
        private set
    private var settings by mutableStateOf(false)
    private var resumeInstall=false
    val blocked get()=busy || installing>=0 || settings || pending!=null
    private fun foreground()=owner.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
    private fun allowed()=runCatching{owner.packageManager.canRequestPackageInstalls()}.getOrDefault(false)
    private val prefs=owner.getSharedPreferences("release-notices",Context.MODE_PRIVATE)
    private val cadence=UpdateCadence{android.os.SystemClock.elapsedRealtime()}
    private var periodic:Job?=null
    private var idle:Job?=null
    private var safeExit=false
    private var automaticSession=false
    private var preparedForAuto by mutableStateOf(false)
    val staged get()=automatic && ready && preparedForAuto
    private var autoDownloadAttempt=0L
    private var presented=0L
    private var manualReview=false
    val supportsAuto=Build.VERSION.SDK_INT>=31 && !preview
    var automatic by mutableStateOf(supportsAuto && prefs.getBoolean("opt-in",false))
        private set
    var notice by mutableLongStateOf(0)
        private set
    private fun deferred()=prefs.getLong("later",0L)
    fun changeOptIn(enabled:Boolean){
        if(!supportsAuto || blocked)return
        automatic=enabled
        prefs.edit().putBoolean("opt-in",enabled).apply()
        if(!enabled){idle?.cancel();preparedForAuto=false}
    }
    fun later(){
        release?.let{prefs.edit().putLong("later",maxOf(deferred(),it.code)).apply()}
        notice=0;manualReview=false
        clear()
    }
    fun present(critical:Boolean,alreadyOpen:Boolean):Boolean{
        val code=notice
        if(code<=0L || !foreground())return false
        if(alreadyOpen){
            presented=maxOf(presented,code);notice=0L
            return false
        }
        if(!offerAllowed(code,installed.code(),deferred(),presented,cadence.visible,critical))return false
        notice=0L;presented=code
        return true
    }
    fun enter(){
        safeExit=false;idle?.cancel()
        if(!cadence.enter())return
        if(preview || owner.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)return
        check(auto=true)
        periodic=owner.lifecycleScope.launch{
            while(isActive && cadence.visible){
                delay(cadence.remaining())
                if(cadence.tick())check(auto=true)
            }
        }
    }
    fun leave(safe:Boolean){
        cadence.leave()
        periodic?.cancel();periodic=null
        safeExit=safe && !owner.isChangingConfigurations && !owner.isFinishing
        scheduleInstall()
    }
    private fun maySubmit()=canStageAuto(Build.VERSION.SDK_INT,automatic,owner.packageName=="dev.tide.link",allowed(),
        !cadence.visible && owner.lifecycle.currentState==androidx.lifecycle.Lifecycle.State.CREATED,
        safeExit && preparedForAuto && !owner.isFinishing && !owner.isDestroyed && !owner.isChangingConfigurations)
    private fun scheduleInstall(){
        idle?.cancel()
        if(!safeExit || !preparedForAuto || !automatic || !ready || cadence.visible)return
        idle=owner.lifecycleScope.launch{
            delay(30000L)
            if(!blocked && maySubmit())work{handoff(true)}
        }
    }

    private val permission=owner.registerForActivityResult(ActivityResultContracts.StartActivityForResult()){
        settings=false
        if(!ready)return@registerForActivityResult
        if(allowed()){
            resumeInstall=true
            if(foreground())resumed()
        }else{
            message="未允许此来源。可重新授权，或选择导出安装包。"
            announce()
        }
    }

    init {
        folder.listFiles()?.forEach{it.delete()}
        // A fresh process never resumes a previous installation without a new tap.
        runCatching { installer.mySessions.filter{it.appPackageName==owner.packageName}.forEach {
            runCatching{installer.abandonSession(it.sessionId)}
        }}
    }
    fun resumed(){
        if(resumeInstall){
            resumeInstall=false
            if(ready && !blocked && allowed())install()
        }
        if(ready && verified?.isFile!=true && !blocked){
            verified=null;ready=false;message="缓存已清理，请重新下载"
        }
    }
    private fun abandon(){
        val old=installing
        installing=-1;automaticSession=false
        if(old>=0)runCatching{installer.abandonSession(old)}
        if(InstallResult.listener?.get()===this)InstallResult.listener=null
    }
    fun cancelInstall(){
        abandon()
        message="已取消本次更新"
    }
    @Suppress("DEPRECATION")
    internal fun status(intent:Intent){
        if(installing<0 || installing!=intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID,-1))return
        when(intent.getIntExtra(PackageInstaller.EXTRA_STATUS,PackageInstaller.STATUS_FAILURE)){
            PackageInstaller.STATUS_PENDING_USER_ACTION->{
                val prompt=intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                if(promptNow(automaticSession,foreground(),prompt!=null) && prompt!=null && runCatching{owner.startActivity(prompt)}.isSuccess){
                    message="请在系统中确认更新"
                    return
                }
                message="请回到汐账，点继续安装"
            }
            PackageInstaller.STATUS_SUCCESS->{clear();message="更新完成";return}
            PackageInstaller.STATUS_FAILURE_ABORTED->message="已取消安装，可继续安装或关闭"
            PackageInstaller.STATUS_FAILURE_STORAGE->message="存储空间不足，请清理后重试"
            PackageInstaller.STATUS_FAILURE_BLOCKED->message="系统阻止了安装，请检查此来源的安装权限"
            else->message="系统未完成安装，请重试或选择导出安装包"
        }
        val deferredPrompt=automaticSession
        abandon()
        if(deferredPrompt)release?.let{notice=it.code} else announce()
    }
    fun install(){
        if(preview || blocked || !ready || !foreground())return
        preparedForAuto=false;idle?.cancel()
        work{handoff()}
    }
    private suspend fun handoff(unattended:Boolean=false){
        val file=verified ?: return
        val r=release ?: return
        if(preview || (if(unattended)!maySubmit() else !foreground())){
            message="校验通过，返回后点继续安装"
            return
        }
        if(!allowed()){
            if(unattended){preparedForAuto=false;message="请点继续安装以确认权限";return}
            message="请在系统设置中允许来自汐账的应用更新，返回后确认安装。"
            settings=true
            try{permission.launch(sourceSettings(owner))}
            catch(_:Exception){settings=false;message="无法打开安装权限设置，可手动授权或选择导出"}
            return
        }
        var sid=-1
        var submitted=false
        try{
            message="正在准备系统安装"
            withContext(Dispatchers.IO){
                verifyArchive(owner,file,r)
                val ctx=currentCoroutineContext()
                ctx.ensureActive()
                sid=installer.createSession(installParams(owner.packageName,r.size,unattended))
                installer.openSession(sid).use{target->
                    target.openWrite("base.apk",0,r.size).use{out->
                        file.inputStream().use{input->transfer(input,out,r){ctx.ensureActive()}}
                        target.fsync(out)
                    }
                }
            }
            if((if(unattended)!maySubmit() else !foreground()) || !allowed()){
                message="请点继续安装"
                return
            }
            val result=Intent(owner,InstallResult::class.java).setAction(owner.packageName+".INSTALL_STATUS")
            val flags=PendingIntent.FLAG_CANCEL_CURRENT or (if(Build.VERSION.SDK_INT>=31) PendingIntent.FLAG_MUTABLE else 0)
            val callback=PendingIntent.getBroadcast(owner,sid,result,flags)
            automaticSession=unattended
            installing=sid
            InstallResult.listener=java.lang.ref.WeakReference(this)
            installer.openSession(sid).use{it.commit(callback.intentSender)}
            submitted=true
            if(unattended){
                prefs.edit().putLong("submitted",r.code).apply()
                preparedForAuto=false
            }
            message="等待系统确认"
        }finally{
            if(!submitted && sid>=0){
                if(installing==sid)abandon() else runCatching{installer.abandonSession(sid)}
            }
        }
    }


    fun clear(){
        idle?.cancel();preparedForAuto=false;manualReview=false;notice=0L
        abandon();settings=false;resumeInstall=false
        session++
        job?.cancel()
        verified?.delete()
        pending=null;verified=null;ready=false
        busy=false;message="";release=null;progress=-1
    }

    private fun work(block:suspend ()->Unit){
        if(busy)return
        val id=session
        busy=true
        job=owner.lifecycleScope.launch {
            try{block()}
            catch(e:CancellationException){throw e}
            catch(e:Exception){
                if(id==session)preparedForAuto=false
                if(id==session)message=when(e){
                    is Rejected->e.reason
                    is org.json.JSONException, is ClassCastException->"版本清单格式异常"
                    else->"更新失败，请检查网络、证书或存储空间"
                }
            }finally{if(id==session){busy=false;progress=-1}}
        }
    }
    fun check(auto:Boolean=false){
        if(preview){message="构建检查版本不提供更新";return}
        if(!checkAllowed(!auto,cadence.visible,blocked))return
        if(!auto)manualReview=true
        message="正在检查版本"
        work{
            val r=withContext(Dispatchers.IO){
                fetch(null){input,code->
                    val out=ByteArrayOutputStream()
                    val buffer=ByteArray(2048)
                    while(true){
                        val n=input.read(buffer)
                        if(n<0)break
                        ensure(out.size()+n<=16384);out.write(buffer,0,n)
                    }
                    metadata(out.toString("UTF-8")).also{ensure(it.code==code,"标签与版本不匹配")}
                }
            }
            val previous=release
            ensure(previous==null || r.code>previous.code || previous==r,"已拒绝回退或同版本替换")
            if(previous!=r){
                verified?.delete();verified=null;ready=false;preparedForAuto=false
                manualReview=!auto
                release=null
            }
            when{
                preview->{release=r;message="正式版需单独安装，预览版无法覆盖升级"}
                r.code<installed.code()->message="已拒绝旧版本"
                r.code==installed.code()->message="当前已是最新版本"
                else->{
                    release=r
                    message=when{
                        preparedForAuto && ready->"安装包已验证，将在离开应用后尝试安装"
                        ready->"安装包已验证，可继续安装"
                        else->"发现新版本"
                    }
                    if(auto && r.code>deferred() && !manualReview){
                        if(r.code>presented)notice=r.code
                        if(automatic && !ready && autoDownloadAttempt!=r.code && prefs.getLong("submitted",0L)!=r.code){
                            autoDownloadAttempt=r.code
                            stage(r,true)
                        }
                    }
                }
            }
        }
    }
    fun download(){
        val r=release ?: return
        if(preview || blocked || ready || r.code<=installed.code() || !foreground())return
        work{stage(r,false)}
    }
    private suspend fun stage(r:Release,background:Boolean){
        ensure(!preview && r.code>installed.code() && release==r)
        val file=File.createTempFile("tide-",".apk",folder)
        val id=session
        message="正在下载并验证"
        progress=0
        try{
            withContext(Dispatchers.IO){
                val ctx=currentCoroutineContext()
                fetch(r){input,_->
                    file.outputStream().use{out->
                        transfer(input,out,r){p->
                            ctx.ensureActive()
                            owner.runOnUiThread{if(session==id && busy)progress=p}
                        }
                    }
                }
                verifyArchive(owner,file,r)
            }
            currentCoroutineContext().ensureActive()
            verified=file;ready=true
            if(!background)handoff()
            else{
                preparedForAuto=automatic && allowed() && r.code>deferred()
                message=if(preparedForAuto)"安装包已验证，将在离开应用后尝试安装"
                    else "安装包已验证，点继续安装以确认系统权限"
                scheduleInstall()
            }
        }finally{if(verified!=file)file.delete()}
    }

    // Optional export requires a separate tap and revalidation.
    private val save=owner.registerForActivityResult(ActivityResultContracts.CreateDocument(APK_MIME)){uri:Uri?->
        val file=pending
        pending=null
        val r=release
        if(uri==null){message="已取消导出";return@registerForActivityResult}
        if(uri.scheme=="content" && file!=null && file==verified && r!=null){
            work{
                withContext(Dispatchers.IO){
                    verifyArchive(owner,file,r)
                    file.inputStream().use{input->
                        val output=owner.contentResolver.openOutputStream(uri,"wt") ?: throw IOException()
                        output.use{transfer(input,it,r){}}
                    }
                }
                file.delete();verified=null;ready=false
                message="已保存。请用系统文件管理器打开 APK，核对应用名称并确认更新。"
                announce()
            }
        }
    }
    fun export(){
        if(!ready || blocked)return
        pending=verified
        try{save.launch("Tide-"+release?.name+".apk")}
        catch(_:Exception){pending=null;message="系统文件选择器不可用"}
    }
}
