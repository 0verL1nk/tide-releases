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

internal data class LifecycleCopy(val feed:JSONObject,val receivedAt:Long,val local:Boolean)

// Separate encrypted transaction facts cache per installation; never mixed with verified ledger. All calls run under Session's process lock.
internal object LifecycleRepository {
    private const val alias="tide.lifecycle.v1"
    private const val day=86400L
    private const val limit=4*1024*1024
    private fun file(c:Context)=AtomicFile(File(c.noBackupFilesDir,"lifecycle-v1.bin"))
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
        return "lifecycle-v1|$url|$epoch|$started".toByteArray()
    }
    private fun parse(raw:String)=parseLifecycle(raw)
    fun remote(c:Context,url:String,raw:String):LifecycleCopy{
        val now=System.currentTimeMillis()/1000
        val rows=parse(raw)
        try{
            // Strict schema parser rejects non-lifecycle rows and actionable advice.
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
        return LifecycleCopy(rows,now,false)
    }
    fun local(c:Context,url:String):LifecycleCopy? {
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
            LifecycleCopy(parse(raw.substringAfter('\n')),stamp,true)
        }catch(_:Exception){clear(c);null}
    }
}

internal class NeedLedgerSync(val rejected:Boolean=false):Exception()

// Schema 1. Reject coercions (including JSON doubles), unknown fields and incomplete records.
internal val orderNames=mapOf("submitted" to "已提交","frozen" to "已冻结","confirmed" to "已确认",
    "awaiting_settlement" to "待结算","settled" to "已结算","cancelled" to "已撤销")
internal val metricNames=mapOf("holding_pnl" to "持有盈亏","daily_pnl" to "当日盈亏","cumulative_pnl" to "累计盈亏",
    "pending_reported" to "平台在途","frozen_reported" to "平台冻结")
internal fun JSONObject.minorOrNull(key:String):Long?{
    val n=get(key)
    if(n===JSONObject.NULL)return null
    require(n is Int || n is Long)
    return (n as Number).toLong()
}
private fun JSONObject.num(k:String)=checkNotNull(minorOrNull(k))
private fun JSONObject.stringOrNull(k:String)=if(isNull(k))null else get(k) as String
private fun JSONObject.schema(names:String){
    require(keys().asSequence().toSet()==names.split(" ").toSet())
    for(k in names.split(" ")){
        val v=get(k)
        if(v===JSONObject.NULL)continue
        when{
            k.endsWith("_minor")->{
                val min=if(k in listOf("value_minor","signed_minor"))-100000000000L else 0L
                require(num(k) in min..(if(k.contains("subtotal"))Long.MAX_VALUE else 100000000000L))
            }
            k.endsWith("_day")->require(v is String && v.length==10 && java.time.LocalDate.parse(v).year>=2000)
            k.endsWith("_units") || k=="deal_nav"->require(v is String && v.matches(Regex("[0-9]{1,18}([.][0-9]{1,12})?")))
            k.endsWith("_at")->require(num(k) in 946684800L..253402214399L)
            k.endsWith("_count") || k in listOf("seq","order_seq","version","revision")->require(num(k)>=0)
            k.endsWith("_more") || k=="open"->require(v is Boolean)
            k in listOf("events","orders","cash_bookings","pending_accounts","reported_metrics")->require(v is org.json.JSONArray)
            k.endsWith("_id") || k=="id"->require(v is String && java.util.UUID.fromString(v).toString()==v)
            else->require(v is String && v.isNotBlank() && v.length<=200 && v.none{it.isISOControl()})
        }
    }
}
private fun JSONObject.present(keys:String)=require(keys.split(" ").none{isNull(it)})
private fun JSONObject.provenance(day:String,time:String?,server:Long){
    val stamp=num("recorded_at")
    fun china(t:Long)=java.time.Instant.ofEpochSecond(t).atZone(java.time.ZoneId.of("Asia/Shanghai")).toLocalDate().toString()
    require(stamp<=server && !isNull("source") && !isNull(day) && getString(day)<=china(stamp))
    if(time!=null)minorOrNull(time)?.let{require(it<=stamp && china(it)==getString(day))}
}
internal fun parseLifecycle(raw:String):JSONObject{
    require(raw.toByteArray().size<=2097152)
    val root=JSONObject(raw)
    root.schema("version currency server_at orders orders_more reported_metrics reported_metrics_more pending_accounts pending_accounts_more")
    require(root.num("version")==1L && root.get("currency")=="CNY")
    val server=root.num("server_at")
    fun list(name:String,max:Int):List<JSONObject>{
        val items=root.getJSONArray(name).rows()
        require(items.size<=max && (!root.getBoolean(name+"_more") || items.size==max))
        return items
    }
    val account="account_id account_ref account_name"
    val instrument="instrument_id instrument_namespace instrument_code share_class"
    val ids=mutableSetOf<String>()
    for(p in list("pending_accounts",64)){
        p.schema("$account pending_redemption_count unknown_receivable_count known_receivable_subtotal_minor known_frozen_cash_subtotal_minor unknown_frozen_cash_count")
        p.present(account)
        require(ids.add(p.getString("account_id")) && p.num("unknown_receivable_count")<=p.num("pending_redemption_count"))
        p.num("unknown_frozen_cash_count")
    }
    for(m in list("reported_metrics",128)){
        m.schema("scope $account account_label $instrument instrument_label metric metric_day observed_day value_minor quality revision recorded_at source")
        m.provenance("observed_day",null,server)
        m.present("metric_day metric scope")
        require(m.get("quality")=="reported" && m.num("revision") in 1L..64L && m.getString("metric_day")<=m.getString("observed_day"))
        require(m.getString("metric") in metricNames && m.getString("scope") in setOf("portfolio","account","position"))
        if(m.getString("metric").endsWith("_reported"))require((m.minorOrNull("value_minor")?:0)>=0)
        for(group in listOf(account,instrument)){
            val keys=group.split(" ")
            require(keys.all{m.isNull(it)} || keys.none{m.isNull(it)})
        }
        require(m.isNull("account_label")==(m.get("scope")=="portfolio") && m.isNull("instrument_label")==(m.get("scope")!="position"))
        if(m.isNull("account_label"))require(m.isNull("account_id"))
        if(m.isNull("instrument_label"))require(m.isNull("instrument_id"))
    }
    ids.clear()
    val movements=mutableSetOf<String>()
    for(o in list("orders",32)){
        val amounts="frozen_cash_minor frozen_units confirmed_units deal_nav gross_minor actual_fee_minor net_minor settled_cash_minor"
        o.schema("id $account $instrument order_ref side state seq open quality state_day submitted_day confirmation_day settlement_day $amounts redemption_receivable_minor actual_buy_debit_minor actual_refund_minor events cash_bookings")
        o.present("id $account $instrument order_ref side state seq open state_day submitted_day")
        require(ids.add(o.getString("id")) && o.get("quality")=="executed" && o.getString("side") in listOf("buy","sell"))
        val events=o.getJSONArray("events").rows()
        require(events.size in 1..32 && o.num("seq")==events.size.toLong())
        var settled=false
        for((i,e) in events.withIndex()){
            e.schema("seq state event_kind occurred_day occurred_at recorded_at source requested_cash_minor requested_units $amounts")
            e.provenance("occurred_day","occurred_at",server)
            require(!e.isNull("state") && e.getString("state") in orderNames && e.num("seq")==i+1L)
            require(e.get("event_kind")==if(settled)"settlement_detail" else "state")
            if(settled)require(e.get("state")=="settled")
            settled=e.get("state")=="settled"
        }
        val last=events.last()
        require(events.first().get("state")=="submitted" && events.first().get("occurred_day")==o.get("submitted_day"))
        require(last.get("state")==o.get("state") && last.get("occurred_day")==o.get("state_day"))
        require(last.minorOrNull("settled_cash_minor")==o.minorOrNull("settled_cash_minor"))
        for((day,state) in mapOf("confirmation_day" to "confirmed","settlement_day" to "settled"))
            require(o.stringOrNull(day)==events.firstOrNull{it.get("state")==state}?.getString("occurred_day"))
        for(k in listOf("gross_minor","actual_fee_minor","net_minor","confirmed_units","deal_nav"))
            require(o.get(k)==(events.lastOrNull{!it.isNull(k)}?.get(k)?:JSONObject.NULL))
        val sell=o.get("side")=="sell"
        val state=o.getString("state")
        val postings=o.getJSONArray("cash_bookings").rows()
        require(postings.size<=2)
        val kinds=mutableSetOf<String>()
        var debit:Long?=null
        var refund:Long?=null
        for(b in postings){
            b.schema("id kind order_seq signed_minor effective_day effective_at recorded_at source")
            b.present("id kind")
            b.provenance("effective_day","effective_at",server)
            require(movements.add(b.getString("id")) && kinds.add(b.getString("kind")) && b.num("order_seq") in 1L..o.num("seq"))
            val link=events[b.num("order_seq").toInt()-1]
            val cash=b.num("signed_minor")
            when{
                !sell && b.get("kind")=="trade_refund"->{require(cash>0 && link.get("state")=="cancelled");refund=cash}
                b.get("kind")!="trade_settlement"->error("Unsupported posting")
                sell->require(cash>0 && link.get("state")=="settled" && link.num("settled_cash_minor")==cash)
                else->{require(cash<0);debit=-cash}
            }
        }
        require(o.minorOrNull("actual_buy_debit_minor")==debit && o.minorOrNull("actual_refund_minor")==refund)
        require(o.getBoolean("open")== (state !in setOf("settled","cancelled") || (state=="cancelled" && debit!=null && refund==null)))
        require(o.minorOrNull("redemption_receivable_minor")==if(sell && state in listOf("confirmed","awaiting_settlement"))o.minorOrNull("net_minor") else null)
        require(o.minorOrNull("frozen_cash_minor")==if(!sell && state=="frozen" && debit==null)last.minorOrNull("frozen_cash_minor") else null)
        require(o.stringOrNull("frozen_units")==if(sell && state=="frozen")last.stringOrNull("frozen_units") else null)
    }
    return root
}
