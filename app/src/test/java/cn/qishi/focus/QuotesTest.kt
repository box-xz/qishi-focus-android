package cn.qishi.focus

import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class QuotesTest {
    private val app get()=RuntimeEnvironment.getApplication()
    @Test fun libraryAndFiftyQuoteWindow() {
        val book=readQuotes(app)
        assertEquals(504,book.size)
        assertEquals(504,book.map { it.id }.distinct().size)
        assertEquals(504,book.map { it.text }.distinct().size)
        assertEquals(7,book.groupBy { it.category }.size)
        assertTrue(book.all { it.text.isNotBlank() && (it.category=="古诗词")==it.author.isNotBlank() })
        val random=Random(27)
        for(style in QuotePrefs().styles(book)) {
            var p=QuotePrefs(style=style)
            repeat(110) { n ->
                val next=p.draw(book,n.toLong(),n%24,random)
                assertFalse(next.current in p.recent)
                if(style!="全部") assertEquals(style,book.first { it.id==next.current }.category)
                p=next
            }
            assertEquals(50,p.recent.size)
        }
        assertTrue("极简短句" in timeStyles(6))
        assertTrue("学习激励" in timeStyles(9))
        assertTrue("哲学思考" in timeStyles(17))
        assertEquals(timeStyles(22),timeStyles(5))
    }
    @Test fun storeRestoresSessionAndHandlesSmallCollections() {
        val book=readQuotes(app)
        val s=QuoteStore(app,book)
        s.update(QuotePrefs())
        s.select(10)
        val first=s.current!!
        s.star(first.id)
        val resumed=QuoteStore(app,book)
        resumed.select(10)
        assertEquals(s.prefs,resumed.prefs)
        resumed.select(11)
        assertNotEquals(first,resumed.current)
        resumed.add("今天学一点点")
        resumed.add("把此刻留给自己")
        resumed.update(resumed.prefs.copy(style="自定义"))
        resumed.select(12)
        val a=resumed.current!!
        resumed.select(12,true)
        assertNotEquals(a,resumed.current)
        resumed.select(13)
        assertEquals(a,resumed.current)
        resumed.star(a.id)
        resumed.remove(a.id)
        assertFalse(a.id in resumed.prefs.stars)
        resumed.remove(resumed.prefs.custom.single().id)
        assertEquals("全部",resumed.prefs.style)
        resumed.update(resumed.prefs.copy(enabled=false))
        resumed.select(14)
        assertNull(resumed.current)
        assertEquals(resumed.prefs,QuotePrefs.decode(resumed.prefs.encode()))
    }
}
