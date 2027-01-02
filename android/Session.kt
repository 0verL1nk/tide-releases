package dev.tide.link

import android.content.Context
import android.security.keystore.*
import java.net.URL
import java.security.KeyStore
import java.util.Base64
import javax.crypto.*
import javax.crypto.spec.GCMParameterSpec
import javax.net.ssl.HttpsURLConnection
import org.json.JSONObject

internal class SignedOut:Exception()
internal class RotationUncertain:Exception()
internal class HttpFailure(val status:Int):Exception()

internal fun responseStatus(status:Int){
    if(status==401)throw SignedOut()
    if(status !in 200..299)throw HttpFailure(status)
}

internal fun networkHint(e:Throwable?):String=when(e){
    is RotationUncertain->"未收到登录续期结果。为避免重复使用凭据，请重新验证邮箱。"
    is java.net.SocketTimeoutException->"连接超时，请稍后再试"
    is javax.net.ssl.SSLException->"安全连接失败，请检查证书和系统时间"
    is java.io.IOException->"网络连接中断，请检查网络后重试"
    is HttpFailure->when(e.status){
        429->"请求过于频繁，请稍后再试"
        504->"服务响应超时，请稍后再试"
        502,503->"服务暂不可用，请稍后再试"
        else->"请求未完成，请检查服务状态"
    }
    else->"无法读取数据，请检查服务或稍后再试"
}

internal fun loginHint(verify:Boolean,e:Throwable?):String = when {
    verify && e is SignedOut -> "验证码无效或已过期，请重新获取"
    e is HttpFailure && e.status==429 -> networkHint(e)
    verify -> "未能确认登录，原验证码可能已使用。请重新获取验证码。"
    e is java.io.IOException || (e is HttpFailure && e.status>=500) ->
        "未能确认发送结果。请先检查邮箱，若未收到请稍后重新获取验证码。"
    else -> networkHint(e)
}

internal fun readOnceWithRetry(get:()->String):String{
    // Only authenticated read GETs can be retried. Never retry OTPs or rotation.
    try{return get()}catch(e:Exception){
        if(!(e is HttpFailure && e.status in listOf(502,503,504) ||
             e is java.net.SocketTimeoutException || e is java.net.SocketException ||
             e is java.io.EOFException))throw e
    }
    Thread.sleep(400)
    return get()
}

// One lock per process, including activity recreation. Never refresh in parallel.
internal object Session {
    private const val alias="tide.session.v1"
    private var access=""
    private fun prefs(c:Context)=c.getSharedPreferences("session",Context.MODE_PRIVATE)
    fun origin(c:Context)=prefs(c).getString("origin","").orEmpty()
    private val endpoint=Regex("https://([A-Za-z0-9.-]+)(?::([1-9][0-9]{0,4}))?")
    private val label=Regex("[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?")
    fun valid(url:String):Boolean{
        val parts=endpoint.matchEntire(url)?:return false
        val host=parts.groupValues[1]
        val labels=host.split('.')
        val port=parts.groupValues[2]
        return host.length<=253 && labels.size>1 && labels.all{label.matches(it)&&!it.startsWith("xn--",true)} &&
            labels.last().matches(Regex("[a-zA-Z]{2,63}")) && (port.isEmpty()||port.toInt()<=65535)
    }
    fun bootstrap(c:Context):String{
        val prefs=c.getSharedPreferences("connection",Context.MODE_PRIVATE)
        val asset="tide-owner.origin"
        val baked=if(c.assets.list("")?.contains(asset)==true)
            c.assets.open(asset).bufferedReader(Charsets.US_ASCII).use{it.readText()}.also{require(valid(it))}
        else ""
        // Persist only in the application sandbox, including across later generic updates.
        val stored=prefs.getString("server","").orEmpty().takeIf(::valid).orEmpty()
        val active=origin(c)
        val fallback=baked.ifEmpty{prefs.getString("default","").orEmpty().takeIf(::valid).orEmpty()}
        val chosen=active.takeIf(::valid)?:stored.ifEmpty{fallback}
        if(chosen!=stored || fallback!=prefs.getString("default","").orEmpty()){
            check(prefs.edit().putString("default",fallback).putString("server",chosen).commit())
        }
        if(active.isNotEmpty()&&!valid(active))try{forget(c)}catch(_:SignedOut){}
        return fallback
    }
    private fun key():SecretKey {
        val ks=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
        return ks.getKey(alias,null) as? SecretKey ?: KeyGenerator.getInstance("AES","AndroidKeyStore").run{
            init(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes("GCM").setEncryptionPaddings("NoPadding").setKeySize(256).build())
            generateKey()
        }
    }
    private fun forget(c:Context):Nothing {
        access=""
        LedgerRepository.clear(c)
        ObservationRepository.clear(c)
        LifecycleRepository.clear(c)
        val ok=prefs(c).edit().clear().commit()
        if(!ok) KeyStore.getInstance("AndroidKeyStore").apply{load(null);deleteEntry(alias)}
        throw SignedOut()
    }
    private fun refresh(c:Context,url:String):JSONObject=try{
        check(url.isNotEmpty() && origin(c)==url)
        val bytes=Base64.getDecoder().decode(prefs(c).getString("sealed","").orEmpty())
        val cipher=Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE,key(),GCMParameterSpec(128,bytes,0,12))
        cipher.updateAAD(url.toByteArray())
        JSONObject().put("refresh",String(cipher.doFinal(bytes,12,bytes.size-12),Charsets.UTF_8))
    }catch(_:Exception){forget(c)}
    private fun save(c:Context,url:String,raw:String){
        val pair=JSONObject(raw)
        // A 200 alone is not a completed login. Validate both fields before persisting anything.
        val newAccess=pair.get("access") as String
        val newRefresh=pair.get("refresh") as String
        check(newAccess.isNotBlank() && newRefresh.isNotBlank())
        val cipher=Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE,key())
        cipher.updateAAD(url.toByteArray())
        val sealed=Base64.getEncoder().encodeToString(cipher.iv+cipher.doFinal(newRefresh.toByteArray()))
        val edit=prefs(c).edit().remove("rotating").putString("origin",url).putString("sealed",sealed)
        // Each successful OTP login gets an opaque namespace. No email is written to disk.
        if(origin(c).isEmpty() || !prefs(c).contains("epoch")){
            LedgerRepository.clear(c)
            ObservationRepository.clear(c)
            LifecycleRepository.clear(c)
            edit.putString("epoch",java.util.UUID.randomUUID().toString())
                .putLong("since",System.currentTimeMillis()/1000)
        }
        if(!edit.commit())forget(c)
        access=newAccess
    }
    private fun call(url:String,path:String,body:JSONObject?=null,bearer:String=access,beforeSend:(()->Unit)?=null):String{
        check(valid(url))
        val conn=URL(url+"/v1/"+path).openConnection() as HttpsURLConnection
        try{
            conn.instanceFollowRedirects=false;conn.useCaches=false
            conn.connectTimeout=8000;conn.readTimeout=if(body==null)15000 else 25000
            if(body!=null){
                conn.doOutput=true;conn.requestMethod="POST"
                conn.setRequestProperty("Content-Type","application/json")
                val data=body.toString().toByteArray()
                conn.setFixedLengthStreamingMode(data.size)
                conn.outputStream.use{beforeSend?.invoke();it.write(data)}
            }else conn.setRequestProperty("Authorization","Bearer "+bearer)
            val status=conn.responseCode
            responseStatus(status)
            if(path=="lifecycle" && status!=200)throw HttpFailure(status)
            return conn.inputStream.bufferedReader(Charsets.UTF_8).use{reader->
                val output=StringBuilder()
                val buffer=CharArray(8192)
                while(true){
                    val n=reader.read(buffer)
                    if(n<0)break
                    check(output.length+n<=(if(path=="lifecycle")2 else 8)*1024*1024)
                    output.append(buffer,0,n)
                }
                output.toString()
            }
        }finally{conn.disconnect()}
    }
    fun send(url:String,email:String){call(url,"auth/request",JSONObject().put("email",email))}
    @Synchronized fun login(c:Context,url:String,email:String,code:String){
        check(origin(c).isEmpty())
        save(c,url,call(url,"auth/verify",JSONObject().put("email",email).put("code",code)))
    }
    @Synchronized fun cached(c:Context,url:String):LedgerCopy?{
        if(origin(c)!=url)return null
        if(!prefs(c).contains("epoch"))return null
        refresh(c,url) // Authenticate the local session envelope without network access.
        return LedgerRepository.local(c,url)
    }
    @Synchronized fun ledger(c:Context,url:String):LedgerCopy{
        return LedgerRepository.remote(c,url,fetchRead(c,url,"ledger"))
    }
    @Synchronized fun cachedObservations(c:Context,url:String):ObservationCopy?{
        if(origin(c)!=url || !prefs(c).contains("epoch"))return null
        refresh(c,url)
        return ObservationRepository.local(c,url)
    }
    @Synchronized fun observations(c:Context,url:String):ObservationCopy{
        // A 404 from an older server is unavailable, not an authoritative empty observation list.
        return ObservationRepository.remote(c,url,fetchRead(c,url,"observations"))
    }
    @Synchronized fun cachedLifecycle(c:Context,url:String):LifecycleCopy?{
        if(origin(c)!=url || !prefs(c).contains("epoch"))return null
        refresh(c,url)
        return LifecycleRepository.local(c,url)
    }

    // This optional read cannot rotate credentials or hold up ledger I/O.
    // Invalidate late responses if logout, re-login or renewal overtook the GET.
    fun lifecycleFeed(c:Context,url:String):LifecycleCopy{
        val token=synchronized(this){
            if(url.isBlank() || origin(c)!=url || !prefs(c).contains("epoch"))throw SignedOut()
            if(prefs(c).getBoolean("rotating",false))throw RotationUncertain()
            if(access.isBlank())throw NeedLedgerSync()
            access
        }
        val result=runCatching{call(url,"lifecycle",bearer=token)}
        return synchronized(this){
            if(origin(c)!=url || token!=access)throw NeedLedgerSync()
            if(prefs(c).getBoolean("rotating",false))throw RotationUncertain()
            // Access expiry alone does not prove refresh revocation. Only the existing
            // ledger path may renew, and only its definitive rejection ends the session.
            if(result.exceptionOrNull() is SignedOut){
                LifecycleRepository.clear(c)
                access=""
                throw NeedLedgerSync(true)
            }
            LifecycleRepository.remote(c,url,result.getOrThrow())
        }
    }
    private fun fetchRead(c:Context,url:String,path:String):String{
        check(path=="ledger" || path=="observations")
        if(url!=origin(c))throw SignedOut()
        val state=prefs(c)
        if(state.getBoolean("rotating",false))throw RotationUncertain()
        fun get()=readOnceWithRetry{call(url,path)}
        if(access.isNotEmpty())try{return get()}catch(_:SignedOut){access=""}
        try{
            val pair=call(url,"auth/refresh",refresh(c,url)){
                // Persist before writing a single refresh byte. A lost response must not
                // replay an already rotated credential, including after process death.
                check(state.edit().putBoolean("rotating",true).commit())
            }
            save(c,url,pair)
            return get()
        }catch(_:SignedOut){forget(c)}
        catch(e:Exception){
            if(state.getBoolean("rotating",false))throw RotationUncertain()
            throw e
        }
    }
    @Synchronized fun logout(c:Context,url:String):Boolean{
        if(origin(c)!=url)return false
        val data=if(prefs(c).getBoolean("rotating",false))null else runCatching{refresh(c,url)}.getOrNull()
        try{forget(c)}catch(_:SignedOut){}
        return data!=null && runCatching{call(url,"auth/logout",data)}.isSuccess
    }
}
