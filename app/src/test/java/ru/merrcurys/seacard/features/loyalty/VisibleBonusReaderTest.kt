package ru.merrcurys.seacard.features.loyalty
import org.junit.Assert.*
import org.junit.Test
class VisibleBonusReaderTest {
    @Test fun onlyNumericBonusCount(){
        assertEquals("12,5",VisibleBonusReader.decode("""{"balance":"12.50"}"""))
        assertEquals("0",VisibleBonusReader.decode("""{"balance":"0"}"""))
        listOf("{}","null","{\"balance\":\"12 ₽\"}","{\"balance\":\"NaN\"}","{\"balance\":\"-3\"}").forEach{assertNull(VisibleBonusReader.decode(it))}
    }
    @Test fun exactMagnitVisiblePages(){
        assertTrue(VisibleBonusReader.magnitPage("https://my.magnit.ru/today"))
        assertTrue(PortalVisibleMagnitQr.allows("https://my.magnit.ru/qr"))
        listOf("https://my.magnit.ru.evil.invalid/today","http://my.magnit.ru/today","https://id.magnit.ru/today","https://my.magnit.ru/profile").forEach{
            assertFalse(VisibleBonusReader.magnitPage(it));assertFalse(PortalVisibleMagnitQr.allows(it))
        }
    }
}
