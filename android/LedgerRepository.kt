package dev.tide.link

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import org.json.JSONArray
import org.json.JSONObject

internal data class LedgerCopy(val rows:List<JSONObject>,val receivedAt:Long,val local:Boolean)

// Single current snapshot per installation. All calls run under Session's process lock.
internal object LedgerRepository {
    private const val alias="tide.ledger.v1"
    private const val day=86400L
    private const val limit=16*1024*1024
    private fun file(c:Context)=AtomicFile(File(c.noBackupFilesDir,"ledger-v1.bin"))
    private fun store()=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
    private fun key(create:Boolean):SecretKey {
        val existing=store().getKey(alias,null) as? SecretKey
        if(existing!=null)return existing
        check(create)
        return KeyGenerator.getInstance("AES","AndroidKeyStore").run{
            init(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).build())
            generateKey()
        }
    }
    fun clear(c:Context){
        runCatching{file(c).delete()}
        runCatching{store().deleteEntry(alias)}
    }
    private fun binding(c:Context,url:String,now:Long):ByteArray{
        val prefs=c.getSharedPreferences("session",Context.MODE_PRIVATE)
        val epoch=prefs.getString("epoch",null)?:error("No session")
        val started=prefs.getLong("since",0)
        check(Session.valid(url) && url==Session.origin(c) && prefs.contains("sealed") &&
            epoch.isNotEmpty() && started>0 && now-started in 0 until 30*day)
        return "ledger-v1|$url|$epoch|$started".toByteArray()
    }
    private fun parse(raw:String)=JSONArray(raw).rows().onEach{it.checkRow()}
    fun remote(c:Context,url:String,raw:String):LedgerCopy{
        val now=System.currentTimeMillis()/1000
        val rows=parse(raw)
        try{
            val safe=JSONArray(raw)
            for(i in 0 until safe.length()){
                val row=safe.getJSONObject(i)
                row.remove("daily_advice")
                row.getJSONObject("data").remove("advice")
            }
            val cipher=Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE,key(true))
            cipher.updateAAD(binding(c,url,now))
            val data=cipher.iv+cipher.doFinal(("$now\n$safe").toByteArray())
            check(data.size<=limit)
            val atomic=file(c)
            val output=atomic.startWrite()
            try{output.write(data);atomic.finishWrite(output)}
            catch(e:Exception){atomic.failWrite(output);throw e}
        }catch(_:Exception){clear(c)}
        return LedgerCopy(rows,now,false)
    }
    fun local(c:Context,url:String):LedgerCopy? {
        val atomic=file(c)
        if(!atomic.baseFile.exists())return null
        return try{
            check(atomic.baseFile.length() in 29L..limit.toLong())
            val now=System.currentTimeMillis()/1000
            val data=atomic.readFully()
            val cipher=Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE,key(false),GCMParameterSpec(128,data,0,12))
            cipher.updateAAD(binding(c,url,now))
            val raw=String(cipher.doFinal(data,12,data.size-12),Charsets.UTF_8)
            val stamp=raw.substringBefore('\n').toLong()
            check(now-stamp in 0 until day)
            LedgerCopy(parse(raw.substringAfter('\n')),stamp,true)
        }catch(_:Exception){clear(c);null}
    }
}
