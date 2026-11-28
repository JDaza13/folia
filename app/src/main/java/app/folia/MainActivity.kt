package app.folia

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import app.folia.core.session.SessionManager
import app.folia.data.photos.PhotoStore
import app.folia.ui.FoliaRoot
import app.folia.ui.photos.ProvideAppServices
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * AppCompatActivity (not plain ComponentActivity) so AppCompatDelegate can switch the
 * app language at runtime on every Android version we support.
 */
@AndroidEntryPoint
class MainActivity : AppCompatActivity() {

    @Inject lateinit var session: SessionManager
    @Inject lateinit var photos: PhotoStore

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // No screenshots, screen recording or previews in the recent-apps list.
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        enableEdgeToEdge()
        setContent { ProvideAppServices(photos, session) { FoliaRoot() } }
    }

    /** Every touch or key press counts as activity for the auto-lock timer. */
    override fun onUserInteraction() {
        super.onUserInteraction()
        session.touch()
    }
}
