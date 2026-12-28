import io.github.stslex.workeeper.wearVersionCode
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class WearVersionCodeTest {
    @Test
    fun rejectsPhoneCodesAtTheWearOffset() {
        assertEquals(1_999_999, wearVersionCode(999_999))
        assertThrows(IllegalStateException::class.java) { wearVersionCode(1_000_000) }
    }
}
