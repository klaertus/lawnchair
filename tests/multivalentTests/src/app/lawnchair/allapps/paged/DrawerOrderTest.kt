package app.lawnchair.allapps.paged

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@SmallTest
@RunWith(AndroidJUnit4::class)
class DrawerOrderTest {

    private val natural = Comparator.naturalOrder<String>()

    private fun Map<String, Int>.byRank() = entries.sortedBy { it.value }.map { it.key }

    @Test
    fun resolve_fallbackWhenNothingStored() {
        assertEquals(listOf("a", "b", "c"), DrawerOrder.resolve(listOf("c", "a", "b"), emptyMap(), natural))
    }

    @Test
    fun resolve_storedThenUnknownByFallback() {
        assertEquals(
            listOf("b", "a", "y", "z"),
            DrawerOrder.resolve(listOf("a", "b", "z", "y"), mapOf("b" to 0, "a" to 1), natural),
        )
    }

    @Test
    fun resolve_skipsNonVisibleStoredKeys() {
        assertEquals(listOf("a", "c"), DrawerOrder.resolve(listOf("a", "c"), mapOf("a" to 0, "b" to 1, "c" to 2), natural))
    }

    @Test
    fun withMove_keepsHiddenKeyBetweenNeighbours() {
        val stored = mapOf("a" to 0, "b" to 1, "c" to 2, "d" to 3)
        assertEquals(listOf("d", "a", "b", "c"), DrawerOrder.withMove(listOf("a", "c", "d"), stored, "d", 0).byRank())
    }

    @Test
    fun withMove_firstToLast() {
        val stored = mapOf("a" to 0, "b" to 1, "c" to 2)
        assertEquals(listOf("b", "c", "a"), DrawerOrder.withMove(listOf("a", "b", "c"), stored, "a", 2).byRank())
    }

    @Test
    fun withoutPackage_removesOnlyThatPackage() {
        val stored = mapOf("app:com.x/com.x.Main#0" to 0, "app:com.xy/com.xy.A#0" to 1, "folder:3" to 2)
        assertEquals(setOf("app:com.xy/com.xy.A#0", "folder:3"), DrawerOrder.withoutPackage(stored, "com.x").keys)
    }
}
