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
import org.json.JSONObject

internal data class ObservationCopy(val rows:List<JSONObject>,val receivedAt:Long,val local:Boolean)

// Separate encrypted historical report cache per installation; never mixed with verified ledger. All calls run under Session's process lock.
internal object ObservationRepository {
    private const val alias="tide.observations.v1"
    private const val day=86400L
    private const val limit=4*1024*1024
    private fun file(c:Context)=AtomicFile(File(c.noBackupFilesDir,"observations-v1.bin"))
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
        return "observations-v1|$url|$epoch|$started".toByteArray()
    }
    private fun parse(raw:String)=parseObservations(raw)
    fun remote(c:Context,url:String,raw:String):ObservationCopy{
        val now=System.currentTimeMillis()/1000
        val rows=parse(raw)
        try{
            // Strict schema parser rejects non-observation rows and actionable advice.
            val safe=JSONObject(raw)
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
        return ObservationCopy(rows,now,false)
    }
    fun local(c:Context,url:String):ObservationCopy? {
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
            ObservationCopy(parse(raw.substringAfter('\n')),stamp,true)
        }catch(_:Exception){clear(c);null}
    }
}

internal fun exactMinor(o:JSONObject,key:String):Long?{
    check(o.has(key))
    if(o.isNull(key))return null
    val v=o.get(key)
    check(v is Long || v is Int)
    return (v as Number).toLong().also{check(it>=0)}
}

private fun fields(o:JSONObject,vararg names:String){
    check(o.keys().asSequence().toSet()==names.toSet())
}
private fun label(o:JSONObject,key:String):String{
    val v=o.get(key)
    check(v is String && v.isNotBlank() && v.count{!Character.isLowSurrogate(it)}<=100 && v.none{Character.isISOControl(it)})
    return v
}
private fun localDate(o:JSONObject,key:String):java.time.LocalDate{
    val v=o.getString(key)
    check(v.matches(Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}")))
    return java.time.LocalDate.parse(v).also{check(it.year>=2000)}
}
internal fun parseObservations(raw:String):List<JSONObject>{
    check(raw.toByteArray(Charsets.UTF_8).size<=2*1024*1024)
    val root=JSONObject(raw)
    fields(root,"version","observations")
    check(exactMinor(root,"version")==1L)
    val items=root.getJSONArray("observations").rows()
    check(items.size<=64)
    var previous:java.time.LocalDate?=null
    for(o in items){
        fields(o,"quality","day","revision","recorded_at","source","positions","known_subtotal_cents","reported_total_cents",
            "baseline_at","gain","nav","holding","flow","equity")
        check(o.getString("quality")=="partial")
        check(listOf("baseline_at","gain","nav","holding","flow","equity").all{o.isNull(it)})
        val reported=exactMinor(o,"reported_total_cents")
        check(reported==null || reported<=100_000_000_000L)
        check(checkNotNull(exactMinor(o,"revision")) in 1L..64L)
        val stamp=checkNotNull(exactMinor(o,"recorded_at"))
        check(stamp in 946684800L..253402214399L)
        val recordDate=java.time.Instant.ofEpochSecond(stamp).atZone(java.time.ZoneId.of("Asia/Shanghai")).toLocalDate()
        val reportDate=localDate(o,"day")
        check(reportDate<=recordDate && (previous?.let{reportDate>it}?:true))
        previous=reportDate
        label(o,"source")
        val positions=o.getJSONArray("positions").rows()
        check(positions.size in 1..100)
        val ids=mutableSetOf<String>()
        var subtotal=0L
        for(p in positions){
            fields(p,"id","account","name","observed_day","status","amount_cents","reported_units","instrument_ref","included_in_subtotal")
            check(ids.add(label(p,"id")))
            label(p,"account");label(p,"name")
            check(localDate(p,"observed_day")<=recordDate)
            check(p.getString("status") in listOf("reported","frozen","pending","unknown"))
            val amount=exactMinor(p,"amount_cents")
            check(amount==null || amount<=100_000_000_000L)
            val included=p.get("included_in_subtotal")
            check(included is Boolean)
            if(included)subtotal=Math.addExact(subtotal,checkNotNull(amount))
            if(!p.isNull("instrument_ref"))label(p,"instrument_ref")
            if(!p.isNull("reported_units")){
                val units=p.get("reported_units")
                check(units is String && units.matches(Regex("[0-9]{1,18}(\\.[0-9]{1,12})?")))
            }
        }
        check(exactMinor(o,"known_subtotal_cents")==subtotal)
    }
    return items
}
