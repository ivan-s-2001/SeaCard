package ru.merrcurys.seacard.features.scan
import org.junit.Assert.*
import org.junit.Test
class ManualPreviewBatchTest {
    @Test fun previousInputCannotSelectOldPreview(){
        val batch=ManualPreviewBatch("5901234123457",emptyMap())
        assertTrue(batch.isCurrent("5901234123457"))
        assertFalse(batch.isCurrent("5901234123458"))
        assertFalse(batch.isCurrent(""))
    }
}
