package ru.merrcurys.seacard.domain.loyalty.api
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.json.JSONObject

class MagnitCategoryApiTest{
    private val fixture="""{"limit":3,"categories":[{"id":"fixture-a","name":"Чай","value":"10%"},{"id":42,"name":"Хлеб","value":"5%"},{"id":"fixture-b","name":"Молоко","value":"12%"}],"acceptedCategories":[{"categories":[{"id":"fixture-a","status":"manual_accept"}]}]}"""
    @Test fun parseAndSelectionPreservesWireId(){
        val s=MagnitCategoryCodec.decode(fixture,1000L)!!
        assertEquals(2,s.availableCount);assertTrue(s.items.first().selected)
        val b=JSONObject(s.bodyForSelection(listOf("42","fixture-b"),1001L)!!).getJSONArray("categoryIds")
        assertEquals(42,b.getInt(0));assertEquals("fixture-b",b.getString(1))
        assertNull(s.bodyForSelection(listOf("fixture-a"),1001L))
        assertNull(s.bodyForSelection(listOf("unknown"),1001L))
        assertNull(s.bodyForSelection(listOf("42","42"),1001L))
        assertNull(s.bodyForSelection(listOf("42"),301001L))
    }
    @Test fun postExactBodyAndNoRealNetwork()=runBlocking{
        val source=object:AuthorizedTokenSource{
            override suspend fun current()=AccessToken("fixture-only")
            override suspend fun refresh():AccessToken?=null
        }
        val seen=mutableListOf<WireRequest>()
        val api=MagnitCategoryApi(LoyaltyRestEngine(source,syntheticGrant(MagnitApi.categories,MagnitApi.chooseCategories)){r->
            seen.add(r);if(r.operation.method==HttpVerb.GET)WireResponse(200,fixture,"application/json")else WireResponse(200,"{}","application/json")
        })
        val s=api.fetch(1000L).second!!
        val body=s.bodyForSelection(listOf("42"),1001L)!!
        val consent=MutationConsent.fromExplicitConfirmation(MagnitApi.chooseCategories,body)
        assertTrue(api.select(s,listOf("42"),consent,1001L) is ApiResult.Success)
        assertEquals(2,seen.size);assertEquals(body,seen.last().body)
        assertTrue(api.select(s,listOf("42"),consent,1001L) is ApiResult.Failure)
        assertEquals(2,seen.size)
    }
}
