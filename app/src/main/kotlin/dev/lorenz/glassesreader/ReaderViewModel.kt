package dev.lorenz.glassesreader

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.lorenz.glassesreader.core.ReaderSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Holds the test-mode session (phone camera + simulated lens). */
class ReaderViewModel(app: Application) : AndroidViewModel(app) {
    val settings = Settings(app)
    val phoneLink = PhoneGlassesLink()

    val session = ReaderSession(phoneLink, settings.visionClient(), viewModelScope).also {
        settings.applyTo(it)
        it.start()
    }

    /** Call after the settings changed (API key, model, ...). */
    fun reloadSettings() {
        session.vision = settings.visionClient()
        settings.applyTo(session)
    }

    /** Ask about a picture picked from the gallery instead of a fresh camera photo. */
    fun askAboutImage(uri: Uri) {
        viewModelScope.launch {
            val bytes = withContext(Dispatchers.IO) {
                getApplication<Application>().contentResolver.openInputStream(uri)?.use { it.readBytes() }
            } ?: return@launch
            val jpeg = withContext(Dispatchers.Default) { Images.prepare(bytes) }
            session.askAbout(jpeg)
        }
    }
}
