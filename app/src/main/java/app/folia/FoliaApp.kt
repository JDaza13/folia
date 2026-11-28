package app.folia

import android.app.Application
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import app.folia.core.session.SessionManager
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class FoliaApp : Application() {

    @Inject lateinit var session: SessionManager

    override fun onCreate() {
        super.onCreate()
        // Lock whenever the whole app leaves the foreground. Unlike Activity.onStop this
        // does not fire on rotation or on the recreation caused by switching language.
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStop(owner: LifecycleOwner) = session.onAppBackgrounded()
        })
    }
}
