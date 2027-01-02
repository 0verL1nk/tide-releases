package dev.tide.link

import androidx.compose.runtime.*
import org.json.*
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.abs

internal fun money(v:Long, sign:Boolean=false) =
    (if(v<0)"−" else if(v>0 && sign)"+" else "") + "¥" +
    String.format(Locale.US,"%,.2f",java.math.BigDecimal.valueOf(v,2).abs())
internal fun date(t:Long)=SimpleDateFormat("yyyy-MM-dd HH:mm",Locale.US).apply{
    timeZone=TimeZone.getTimeZone("Asia/Shanghai")
}.format(Date(t*1000))
internal fun JSONArray.rows()=List(length()){getJSONObject(it)}
internal val JSONObject.data get()=getJSONObject("data")
internal val JSONObject.at get()=data.getLong("at")
internal val JSONObject.ok get()=data.optString("quality")=="verified"
internal val JSONObject.quality get()=when(data.optString("quality")){
    "verified"->"已核实"
    "estimated"->"估算"
    "stale"->"已过时"
    else->"无法核实"
}
internal val JSONObject.navText get()=if(!ok || !optDouble("nav").isFinite())"待核实"
    else String.format(Locale.US,"%.5f",getDouble("nav"))
internal fun JSONObject.checkRow(){
    at; getLong("total"); getLong("equity")
    data.getLong("flow")
    data.getJSONArray("positions").rows().forEach{it.getLong("cents")}
    data.getJSONArray("events").rows().forEach{it.getLong("cents")}
}

internal fun actionLine(a:JSONObject,masked:Boolean=false):String?{
    val code=a.optString("code")
    val raw=a.opt("quantity")
    if(a.optString("action")!="hold" && raw !is Int && raw !is Long)return null
    val q=a.optLong("quantity")
    val verb=when(a.optString("action")){
        "hold"->return if(a.isNull("code")&&a.isNull("quantity")&&a.isNull("unit"))"今日不操作" else null
        "buy"->if(a.optString("unit")=="cents"&&q in 1L..100000000000L)"申购" else return null
        "redeem"->if(a.optString("unit")=="bps"&&q in 1L..10000L)"赎回" else return null
        else->return null
    }
    if(!Regex("[0-9]{6}[.]OF").matches(code))return null
    val quantity=if(masked)concealed else if(verb=="申购")money(q) else java.math.BigDecimal.valueOf(q,2).toPlainString()+"%"
    return verb+"｜"+code+"｜"+quantity+"｜"+date(a.optLong("expires_at")).takeLast(5)+" 前"
}
internal fun active(a:JSONObject,now:Long):Boolean{
    val issued=a.optLong("issued_at")
    if(issued !in 946684800L..4102444799L)return false
    val day=(issued+28800)/86400*86400-28800
    val end=a.optLong("expires_at")
    return a.optString("status")=="active" && a.optString("quality")=="confirmed" &&
        issued in (day+52920)..(day+53100) && a.optLong("report_at")==day+53100 &&
        a.optLong("evidence_at") in day..issued && a.optLong("server_at") in issued..now &&
        now<end && end%60L==0L && end<=day+54000 && !a.isNull("source") && a.optString("source").isNotBlank() &&
        !a.isNull("basis") && a.optString("basis").isNotBlank() && actionLine(a)!=null
}
internal fun adviceStatus(a:JSONObject?,now:Long):String=when{
    a==null||a.optString("status")=="empty"->"暂无有效建议"
    a.optString("status")=="revoked"->"建议已撤销"
    a.optString("status")=="stale"->"账本已变更，待复核"
    a.optString("status")=="observation"->"仅供观察"
    a.optString("status")=="expired"->"建议已过期"
    now==Long.MAX_VALUE->"建议待刷新"
    a.optString("status")=="active"&&now>=a.optLong("expires_at")->"建议已过期"
    else->"建议暂不可用"
}
internal fun stamp(t:Long,pattern:String)=SimpleDateFormat(pattern,Locale.US).apply{
    timeZone=TimeZone.getTimeZone("Asia/Shanghai")
}.format(Date(t*1000))
internal fun fullTime(t:Long)=if(t%60L==0L)date(t) else stamp(t,"yyyy-MM-dd HH:mm:ss")
internal fun clockTime(t:Long)=if(t%60L==0L)stamp(t,"HH:mm") else stamp(t,"HH:mm:ss")
internal fun compactTime(t:Long,ref:Long?=null):String{
    val sameMinute=ref!=null&&date(t)==date(ref)
    val sameYear=ref!=null&&stamp(t,"yyyy")==stamp(ref,"yyyy")
    return stamp(t,when{
        !sameYear&&sameMinute->"yyyy-MM-dd HH:mm:ss"
        !sameYear->"yyyy-MM-dd HH:mm"
        sameMinute->"MM-dd HH:mm:ss"
        else->"MM-dd HH:mm"
    })
}
internal fun axisDate(t:Long,first:Long,last:Long):String{
    val sameDay=stamp(first,"yyyy-MM-dd")==stamp(last,"yyyy-MM-dd")
    val sameYear=stamp(first,"yyyy")==stamp(last,"yyyy")
    return when{
        sameDay->clockTime(t)
        sameYear->stamp(t,"MM-dd")
        else->stamp(t,"yyyy-MM-dd")
    }
}
internal fun textWidth(value:String,size:Float,scale:Float):Float{
    var w=0f
    for(ch in value)w+=when{
        ch.code>=0x2E80->size
        ch in '0'..'9'->size*.58f
        ch==' '||ch==':'||ch=='.'||ch==','||ch=='-'->size*.34f
        else->size*.6f
    }
    return w*scale
}
internal fun moneyWidth(text:String,size:Float,scale:Float):Float=
    text.length.toFloat()*.6f*size*scale
internal fun metricWidth(row:JSONObject,key:String,size:Float,scale:Float):Float=
    if(row.isNull(key))textWidth("待核实",14f,scale)
    else moneyWidth(money(row.getLong(key),true),size,scale)
internal fun snapshotStatus(ok:Boolean,quality:String,old:Boolean,failure:Boolean,cached:Boolean,loading:Boolean):String{
    val parts=mutableListOf<String>()
    when{
        loading->parts+="正在刷新"
        failure->parts+="刷新失败"
        cached->parts+="离线副本"
        ok->parts+="已核实"
    }
    if(!ok)parts+=quality
    if(old)parts+="旧快照"
    return parts.joinToString(" · ")
}
private const val CENT_LIMIT=100_000_000_000L
private fun labelOk(s:String)=s.trim().isNotEmpty()&&s.length<=100&&s.none{it.isISOControl()}
internal fun jsonLong(o:JSONObject,key:String):Long?{
    if(!o.has(key)||o.isNull(key))return null
    return when(val v=o.opt(key)){
        is Int->v.toLong()
        is Long->v
        is Short->v.toLong()
        is Byte->v.toLong()
        is Double->if(v.isFinite()&&v==Math.floor(v)&&abs(v)<=9.0E15)v.toLong() else null
        is java.math.BigInteger->runCatching{v.longValueExact()}.getOrNull()
        else->null
    }
}
internal fun snapshotAt(row:JSONObject):Long=jsonLong(row.optJSONObject("data")?:JSONObject(),"at")?:0L
internal fun snapshotKey(row:JSONObject):String{
    val d=row.optJSONObject("data")
    val id=d?.optString("id").orEmpty()
    return if(id.isNotEmpty())id else "@"+snapshotAt(row)
}
internal class PositionSummary(
    val complete:Boolean,
    val verified:Boolean,
    val positionsSum:Long,
    val total:Long?,
    private val cashSum:Long,
    private val pendingSum:Long,
    private val cashCount:Int,
    private val pendingCount:Int
){
    fun category(kind:String):Long?{
        if(!complete)return null
        val count:Int
        val sum:Long
        when(kind){
            "cash"->{count=cashCount;sum=cashSum}
            "pending"->{count=pendingCount;sum=pendingSum}
            else->return null
        }
        if(count==0&&!verified)return null
        return sum
    }
}
internal fun positionSummary(row:JSONObject):PositionSummary{
    fun bad()=PositionSummary(false,false,0L,jsonLong(row,"total"),0L,0L,0,0)
    val d=row.optJSONObject("data")?:return bad()
    val arr=d.optJSONArray("positions")?:return bad()
    val quality=d.optString("quality")
    if(quality !in setOf("verified","estimated","stale","unknown")||arr.length() !in 1..100)return bad()
    var sum=0L
    var cash=0L
    var pending=0L
    var cashCount=0
    var pendingCount=0
    for(i in 0 until arr.length()){
        val p=arr.optJSONObject(i)?:return bad()
        val kind=p.optString("kind")
        val cents=jsonLong(p,"cents")?:return bad()
        if(kind !in setOf("cash","equity","other","pending")||cents !in 0L..CENT_LIMIT)return bad()
        sum+=cents
        when(kind){
            "cash"->{cash+=cents;cashCount++}
            "pending"->{pending+=cents;pendingCount++}
        }
    }
    val total=jsonLong(row,"total")
    val complete=total!=null&&sum==total
    return PositionSummary(complete,complete&&quality=="verified",sum,total,cash,pending,cashCount,pendingCount)
}
internal fun snapshotMetaValid(row:JSONObject):Boolean{
    val d=row.optJSONObject("data")?:return false
    val at=jsonLong(d,"at")?:return false
    val flow=jsonLong(d,"flow")?:return false
    return at>946684800L&&labelOk(d.optString("id"))&&flow in -CENT_LIMIT..CENT_LIMIT&&
        d.optString("quality") in setOf("verified","estimated","stale","unknown")
}
internal fun comparableSnapshots(rows:List<JSONObject>):Pair<JSONObject,JSONObject>?{
    if(rows.size<2)return null
    val prev=rows[rows.size-2]
    val curr=rows[rows.size-1]
    if(!snapshotMetaValid(prev)||!snapshotMetaValid(curr))return null
    val prevAt=snapshotAt(prev)
    val currAt=snapshotAt(curr)
    if(prevAt<=0L||currAt<=0L||prevAt>=currAt)return null
    val a=positionSummary(prev)
    val b=positionSummary(curr)
    if(!a.complete||!a.verified||!b.complete||!b.verified)return null
    return prev to curr
}
internal fun snapshotEvents(row:JSONObject):List<JSONObject>{
    val arr=row.optJSONObject("data")?.optJSONArray("events")?:return emptyList()
    return List(arr.length()){arr.optJSONObject(it)}.filterNotNull()
}
internal data class EventRecord(val row:JSONObject,val event:JSONObject)
internal fun eventHistory(rows:List<JSONObject>,sourceKey:String,eventId:String):List<EventRecord>{
    if(eventId.isEmpty())return emptyList()
    val at=rows.indexOfFirst{snapshotKey(it)==sourceKey}
    if(at<0)return emptyList()
    val sourceEvent=snapshotEvents(rows[at]).firstOrNull{it.optString("id")==eventId}?:return emptyList()
    val out=mutableListOf(EventRecord(rows[at],sourceEvent))
    for(i in at-1 downTo 0){
        val ev=snapshotEvents(rows[i]).firstOrNull{it.optString("id")==eventId}?:break
        out+=EventRecord(rows[i],ev)
    }
    return out
}
internal fun eventShowsReuseHint(records:List<EventRecord>):Boolean{
    var pending=false
    for(r in records.asReversed()){
        when(r.event.optString("status")){
            "pending"->pending=true
            "received"->if(pending)return true
            "cancelled"->pending=false
        }
    }
    return false
}
internal fun snapshotShowsPendingHint(row:JSONObject):Boolean{
    val summary=positionSummary(row)
    if(!summary.complete)return false
    val pendingTotal=summary.category("pending")?:return false
    if(pendingTotal<=0)return false
    var sum=0L
    var count=0
    for(e in snapshotEvents(row)){
        if(e.optString("status")=="pending"){
            val cents=jsonLong(e,"cents")?:return false
            if(cents<=0)return false
            sum+=cents
            count++
        }
    }
    return count>0&&sum==pendingTotal
}
internal fun eventStatusParts(status:String):List<String> =when(status){
    "submitted"->listOf("已提交")
    "pending"->listOf("待赎回","在途未到账")
    "received"->listOf("已到账")
    "settled"->listOf("已确认")
    "cancelled"->listOf("已撤销")
    else->listOf("待核实")
}
internal fun eventPriority(status:String)=when(status){
    "pending","submitted"->0
    "cancelled"->1
    "received","settled"->2
    else->0
}
internal fun filterHistory(all:List<JSONObject>,spanDays:Int):List<JSONObject>{
    if(spanDays==0||all.isEmpty())return all
    val lastAt=snapshotAt(all.last())
    if(lastAt<=0L)return all
    return all.filter{snapshotAt(it)>lastAt-spanDays*86400L}
}
internal fun resolveHistorySelection(rows:List<JSONObject>,pick:String):JSONObject?{
    if(rows.isEmpty())return null
    return rows.firstOrNull{snapshotKey(it)==pick}?:rows.last()
}
internal fun rowNav(row:JSONObject):Double=row.optDouble("nav")
internal fun historyChartReady(rows:List<JSONObject>):Boolean{
    if(rows.size<2)return false
    if(rows.any{!it.ok||!rowNav(it).isFinite()})return false
    val times=rows.map{snapshotAt(it)}
    return times.all{it>0L}&&times.zipWithNext().all{it.first<it.second}
}
internal data class ActionParts(val verb:String,val product:String?,val quantity:String?,val deadline:String?)
internal fun actionParts(a:JSONObject,masked:Boolean=false):ActionParts?{
    if(actionLine(a,masked)==null)return null
    val verb=when(a.optString("action")){"hold"->"今日不操作";"buy"->"申购";"redeem"->"赎回";else->return null}
    val product=if(a.isNull("code"))null else a.optString("code")
    val quantity=when{
        masked&&verb!="今日不操作"->concealed
        verb=="申购"->money(a.optLong("quantity"))
        verb=="赎回"->java.math.BigDecimal.valueOf(a.optLong("quantity"),2).toPlainString()+"%"
        else->null
    }
    val deadline=if(verb!="今日不操作"&&a.has("expires_at")&&!a.isNull("expires_at"))stamp(a.optLong("expires_at"),"HH:mm")+" 前" else null
    return ActionParts(verb,product,quantity,deadline)
}

internal data class AllocationSlice(
    val key:String,
    val name:String,
    val platform:String?,
    val category:String,
    val cents:Long
)
internal data class AllocationView(
    val ok:Boolean,
    val verified:Boolean,
    val total:Long,
    val holdings:List<AllocationSlice>,
    val categories:List<AllocationSlice>,
    val message:String?
)
internal data class CategoryTotal(val name:String,val cents:Long)

internal fun categoryTotals(items:List<JSONObject>):List<CategoryTotal> =
    items.groupBy{category(it)}
        .map{entry->CategoryTotal(entry.key,entry.value.sumOf{jsonLong(it,"cents")?:0L})}
        .sortedByDescending{it.cents}

internal fun percentTenths(cents:Long,total:Long):Long{
    if(cents<=0L||total<=0L)return 0L
    return runCatching{
        java.math.BigDecimal.valueOf(cents).multiply(java.math.BigDecimal.valueOf(1000L))
            .divide(java.math.BigDecimal.valueOf(total),0,java.math.RoundingMode.HALF_UP)
            .longValueExact()
    }.getOrDefault(0L)
}

internal fun percentText(cents:Long,total:Long):String{
    if(cents<=0L||total<=0L)return "0.0%"
    return java.math.BigDecimal.valueOf(cents).multiply(java.math.BigDecimal.valueOf(100L))
        .divide(java.math.BigDecimal.valueOf(total),1,java.math.RoundingMode.HALF_UP)
        .toPlainString()+"%"
}

internal fun allocationView(row:JSONObject):AllocationView{
    val d=row.optJSONObject("data")
    val arr=d?.optJSONArray("positions")
    val rawTotal=jsonLong(row,"total")?:0L
    if(d==null||arr==null||arr.length()==0)
        return AllocationView(false,false,rawTotal,emptyList(),emptyList(),"持仓来源缺失，暂无法展示占比")
    val summary=positionSummary(row)
    val total=summary.total
    if(!summary.complete||total==null)
        return AllocationView(false,false,total?:rawTotal,emptyList(),emptyList(),"持仓数据不完整，暂无法展示占比")
    val positions=arr.rows()
    val holdings=positions.mapIndexed{i,p->
        val platform=if(p.isNull("account"))null else p.optString("account").takeIf{it.isNotBlank()}
        val name=if(p.isNull("name"))"产品待核实" else p.optString("name").ifBlank{"产品待核实"}
        AllocationSlice("p$i",name,platform,category(p),jsonLong(p,"cents")?:0L)
    }.sortedByDescending{it.cents}
    val categories=categoryTotals(positions).map{totalItem->
        AllocationSlice("c:${totalItem.name}",totalItem.name,null,totalItem.name,totalItem.cents)
    }
    if(holdings.isEmpty()||categories.isEmpty()||holdings.sumOf{it.cents}!=total||categories.sumOf{it.cents}!=total)
        return AllocationView(false,false,total,emptyList(),emptyList(),"持仓数据不完整，暂无法展示占比")
    return AllocationView(true,summary.verified,total,holdings,categories,null)
}
