package dev.lorenz.glassesreader.core

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * The reading loop:
 *
 *  - long press   -> take a new photo, ask Claude, show page 1
 *  - short press  -> next page; after the last page (or with nothing shown) it takes a new photo,
 *                    so a single button still does everything. With the lens off, it first just
 *                    turns the current page back on.
 *  - double press -> lens off (or back on, if it is already off)
 *  - after [screenTimeoutMs] without a press the lens is turned off (0 = never)
 *
 * A short press waits [doubleTapMs] before it acts, to tell it apart from a double press.
 */
class ReaderSession(
    private val link: GlassesLink,
    var vision: VisionClient,
    private val scope: CoroutineScope,
    var paginator: Paginator = Paginator(),
    var request: AskRequest = AskRequest(),
    var screenTimeoutMs: Long = 30_000,
    var doubleTapMs: Long = 400,
) {
    sealed interface State {
        data object Idle : State
        data object Capturing : State
        data object Thinking : State
        data class Showing(val answer: String, val pages: List<String>, val index: Int) : State
        data class Failed(val message: String) : State
    }

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state

    /** Last photo taken, for the phone UI. */
    private val _lastPhoto = MutableStateFlow<ByteArray?>(null)
    val lastPhoto: StateFlow<ByteArray?> = _lastPhoto

    private var work: Job? = null
    private var screenOffJob: Job? = null
    private var pendingShort: Job? = null

    /** Whether the lens is currently showing something. */
    var screenOn = false
        private set

    fun start(): Job = scope.launch { link.keys.collect { onKey(it) } }

    fun onKey(key: KeyPress) {
        val s = _state.value
        if (s is State.Capturing || s is State.Thinking) return // busy: ignore presses
        when (key) {
            KeyPress.LONG -> {
                pendingShort?.cancel(); pendingShort = null
                captureAndAsk()
            }
            KeyPress.SHORT -> {
                val first = pendingShort
                if (first != null && first.isActive) {
                    first.cancel(); pendingShort = null
                    onDoublePress()
                } else {
                    pendingShort = scope.launch {
                        delay(doubleTapMs)
                        pendingShort = null
                        onShortPress()
                    }
                }
            }
        }
    }

    private fun onShortPress() {
        val s = _state.value
        when {
            s is State.Capturing || s is State.Thinking -> return
            !screenOn && s is State.Showing -> showPage(s) // wake: show the same page again
            s is State.Showing && s.index + 1 < s.pages.size -> showPage(s.copy(index = s.index + 1))
            else -> captureAndAsk()
        }
    }

    private fun onDoublePress() {
        val s = _state.value
        if (screenOn) {
            turnScreenOff()
        } else if (s is State.Showing) {
            showPage(s)
        }
    }

    private fun turnScreenOff() {
        screenOffJob?.cancel()
        screenOn = false
        scope.launch { runCatching { link.screenOff() } }
    }

    /** Ask about a photo that did not come from the glasses (e.g. picked on the phone). */
    fun askAbout(jpeg: ByteArray) = runQuery { jpeg }

    fun captureAndAsk() = runQuery { link.capturePhoto() }

    private fun runQuery(getPhoto: suspend () -> ByteArray) {
        work?.cancel()
        screenOffJob?.cancel()
        work = scope.launch {
            try {
                _state.value = State.Capturing
                screenOn = true
                link.show("拍照中…")
                val jpeg = getPhoto()
                _lastPhoto.value = jpeg
                _state.value = State.Thinking
                link.show("思考中…")
                val answer = vision.ask(jpeg, request)
                val pages = paginator.paginate(answer).ifEmpty { listOf(answer) }
                showPage(State.Showing(answer, pages, 0))
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = e.message ?: e.javaClass.simpleName
                _state.value = State.Failed(msg)
                runCatching { link.show(msg) }
                scheduleScreenOff()
            }
        }
    }

    private fun showPage(s: State.Showing) {
        _state.value = s
        screenOn = true
        scope.launch {
            val footer = if (s.pages.size > 1) "${s.index + 1}/${s.pages.size}" else null
            runCatching { link.show(s.pages[s.index], footer) }
        }
        scheduleScreenOff()
    }

    private fun scheduleScreenOff() {
        screenOffJob?.cancel()
        if (screenTimeoutMs <= 0) return
        screenOffJob = scope.launch {
            delay(screenTimeoutMs)
            screenOn = false
            runCatching { link.screenOff() }
        }
    }
}
