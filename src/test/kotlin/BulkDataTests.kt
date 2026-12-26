import org.eln2.mc.common.network.serverToClient.loadByteArrays
import org.eln2.mc.common.network.serverToClient.saveByteArrays
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class BulkDataTests {
    @Test
    fun byteArraysSurviveSaving() {
        val arrays = listOf(byteArrayOf(1, 2, 3), byteArrayOf(), byteArrayOf(-1))
        val buffer = saveByteArrays(arrays)

        buffer.flip()

        assertEquals(arrays.map { it.toList() }, loadByteArrays(buffer).map { it.toList() })
    }
}
