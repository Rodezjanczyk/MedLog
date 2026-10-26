package pl.medlog.sync

import org.junit.Assert.assertEquals
import org.junit.Test
import pl.medlog.sync.backup.PhotoRefs
import pl.medlog.sync.backup.WireEvent

class PhotoRefsTest {
    private val a = "a".repeat(64)
    private val b = "b".repeat(64)

    private fun ev(payload: String) = WireEvent("i$payload".take(20), "d", 1, 1, "X", "placement", "p", payload)

    @Test
    fun collectsHashesFromAnyPayload_skipsJunk() {
        val refs = PhotoRefs.referenced(listOf(
            ev("""{"photoHashes":["$a"]}"""),
            ev("""{"at":1,"photoHashes":["$b","$a","../../etc/passwd",""],"kind":"site"}"""),
            ev("""{"note":"bez zdjęć"}"""),
            ev("""not json"""),
        ))
        assertEquals(setOf(a, b), refs)
    }
}
