package app.folia.testing

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID

/**
 * A stand-in for the app's context whose files, no-backup files, cache, databases and shared
 * preferences all live in a private folder. Instrumented tests use one per simulated device,
 * so they never read or replace the real data on the emulator.
 *
 * Android Keystore aliases are global to the app, so the Keystore keys themselves are shared
 * with the real install. That is harmless: tests reuse them (or create them, exactly as a first
 * launch would) and never delete them. Everything those keys wrap (the database passphrase,
 * the photo keyset) is generated fresh per sandbox, so two sandboxes behave like two devices.
 */
class SandboxContext private constructor(base: Context, private val root: File) : ContextWrapper(base) {

    private val prefsPrefix = "sandbox-${root.name}-"
    private val prefsUsed = mutableSetOf<String>()

    override fun getApplicationContext(): Context = this
    override fun getFilesDir(): File = dir("files")
    override fun getNoBackupFilesDir(): File = dir("no_backup")
    override fun getCacheDir(): File = dir("cache")
    override fun getDatabasePath(name: String): File = File(dir("databases"), name)

    override fun getSharedPreferences(name: String, mode: Int): SharedPreferences {
        synchronized(prefsUsed) { prefsUsed += name }
        return super.getSharedPreferences(prefsPrefix + name, mode)
    }

    override fun deleteSharedPreferences(name: String): Boolean = super.deleteSharedPreferences(prefsPrefix + name)

    /** True if [file] is inside this sandbox. */
    fun owns(file: File): Boolean = file.canonicalPath.startsWith(root.canonicalPath + File.separator)

    /** Deletes everything this sandbox wrote. Close its databases first. */
    fun destroy() {
        synchronized(prefsUsed) { prefsUsed.forEach(::deleteSharedPreferences) }
        root.deleteRecursively()
        root.parentFile?.delete() // only succeeds once the last sandbox is gone
    }

    private fun dir(name: String) = File(root, name).apply { mkdirs() }

    companion object {
        fun create(): SandboxContext {
            val app = InstrumentationRegistry.getInstrumentation().targetContext
            val root = File(app.cacheDir, "test-sandboxes/${UUID.randomUUID()}").apply { mkdirs() }
            return SandboxContext(app, root)
        }
    }
}
