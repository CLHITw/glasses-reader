package dev.lorenz.glassesreader.core

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ReaderSessionTest {
    class FakeLink : GlassesLink {
        override val connection = MutableStateFlow(LinkState.CONNECTED)
        override val keys = MutableSharedFlow<KeyPress>()
        val shown = mutableListOf<String>()
        var photos = 0
        var screenOffs = 0
        var failCapture = false
        override suspend fun capturePhoto(): ByteArray {
            if (failCapture) throw IllegalStateException("相机失败")
            photos++; return byteArrayOf(1, 2, 3)
        }
        override suspend fun show(text: String, footer: String?) {
            shown += if (footer != null) "$text [$footer]" else text
        }
        override suspend fun screenOff() { screenOffs++ }
    }

    private fun TestScope.session(link: FakeLink, answer: String = "一二三四五六七八九十一二三四五六七八九十") =
        ReaderSession(
            link, { _, _ -> answer }, this,
            paginator = Paginator(columnsPerLine = 10, linesPerPage = 1),
            screenTimeoutMs = 10_000,
        )

    @Test fun longPressCapturesAndShowsFirstPage() = runTest {
        val link = FakeLink()
        val s = session(link)
        s.onKey(KeyPress.LONG); runCurrent()
        assertEquals(1, link.photos)
        val st = assertIs<ReaderSession.State.Showing>(s.state.value)
        assertEquals(4, st.pages.size)
        assertEquals("一二三四五 [1/4]", link.shown.last())
    }

    @Test fun shortPressPagesThenCapturesAgain() = runTest {
        val link = FakeLink()
        val s = session(link)
        s.onKey(KeyPress.SHORT); runCurrent() // nothing shown yet -> capture
        assertEquals(1, link.photos)
        repeat(3) { s.onKey(KeyPress.SHORT); runCurrent() }
        assertEquals("六七八九十 [4/4]", link.shown.last())
        assertEquals(1, link.photos)
        s.onKey(KeyPress.SHORT); runCurrent() // past the last page -> new photo
        assertEquals(2, link.photos)
    }

    @Test fun screenTurnsOffAfterTimeoutAndPressResetsTimer() = runTest {
        val link = FakeLink()
        val s = session(link)
        s.onKey(KeyPress.LONG); runCurrent()
        advanceTimeBy(9_000); runCurrent()
        s.onKey(KeyPress.SHORT); runCurrent()
        advanceTimeBy(9_000); runCurrent()
        assertEquals(0, link.screenOffs)
        advanceTimeBy(1_500); runCurrent()
        assertEquals(1, link.screenOffs)
    }

    @Test fun captureFailureIsShownOnLens() = runTest {
        val link = FakeLink().apply { failCapture = true }
        val s = session(link)
        s.onKey(KeyPress.LONG); runCurrent()
        assertIs<ReaderSession.State.Failed>(s.state.value)
        assertTrue(link.shown.last().contains("相机失败"))
    }
}
