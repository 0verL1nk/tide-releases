package dev.tide.link

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ObservationTest {
    private val d1="2024-02-29"
    private val d2="2024-03-01"
    private fun row(id:String, day:String, cents:Long) = JSONObject()
        .put("id",id).put("account",id).put("name","Test $id").put("status","reported")
        .put("observed_day",day).put("included_in_subtotal",true).put("amount_cents",cents)
    private fun report(day:String, revision:Int, vararg rows:JSONObject) = JSONObject()
        .put("day",day).put("revision",revision).put("positions",JSONArray(rows.toList()))

    @Test fun retainObservationDays() {
        val a=row("A",d1,1200)
        val b=row("B",d2,2300)
        val groups=latestAccounts(listOf(report(d2,1,a,b)))
        assertEquals(listOf(d1,d2),groups.map{it.observedLabel})
        assertEquals(3500L,requireNotNull(referenceSubtotal(groups)))
        val aligned=latestAccounts(listOf(report(d2,1,row("A",d2,1200),b)))
        assertEquals(listOf(d2,d2),aligned.map{it.observedLabel})
        assertEquals(referenceSubtotal(groups),referenceSubtotal(aligned))
    }

    @Test fun revisionsReplaceAndOlderAccountsSurvive() {
        val groups=latestAccounts(listOf(report(d1,1,row("A",d1,400),row("B",d1,900)),
            report(d2,1,row("A",d2,600)),report(d2,2,row("A",d2,700))))
        assertEquals(2,groups.size)
        assertEquals(1600L,requireNotNull(referenceSubtotal(groups)))
        assertNull(referenceSubtotal(groups+groups.first()))
    }

    @Test fun onlyExplicitRoundingIsNotAPosition() {
        val x=row("A",d1,1).put("status","unknown")
        assertEquals(RecordKind.ENTRY,x.recordKind())
        x.put("name","测试舍入差额（非独立产品）")
        val account=latestAccounts(listOf(report(d1,1,x))).single()
        assertTrue(account.entries.isEmpty())
        assertEquals(1L,requireNotNull(account.subtotal))
        for (status in listOf("frozen","pending","reported")) {
            assertEquals(RecordKind.ENTRY,x.put("status",status).recordKind())
        }
    }

    @Test fun rejectStaleProfit() {
        val a=latestAccounts(listOf(report(d2,1,row("A",d1,100)))).single()
        val m=JSONObject().put("metric","daily_pnl").put("scope","account").put("revision",1)
            .put("account_label","A").put("observed_day",d2).put("metric_day",d1)
        assertTrue(scopedProfits(a,listOf(m)).isEmpty())
        assertEquals(1,scopedProfits(a,listOf(m.put("observed_day",d1))).size)
    }
}
