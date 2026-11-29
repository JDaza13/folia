package app.folia.testing

import app.folia.core.session.SessionManager
import app.folia.data.backup.BackupManager
import app.folia.data.db.FoliaDatabase
import app.folia.data.photos.PhotoStore
import app.folia.data.repository.ActivityLogger
import app.folia.di.DataModule
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * One simulated device: its own [SandboxContext], database, photo store and keys, wired like the
 * app's Hilt graph. Call [destroy] when the test is done.
 */
class TestDevice(val context: SandboxContext = SandboxContext.create()) {
    private val signIn = SessionManager(CoroutineScope(SupervisorJob() + Dispatchers.Default))
    var db: FoliaDatabase = openDatabase()
        private set
    var photos = PhotoStore(context)
        private set

    fun backups() = BackupManager(context, db, photos, signIn, ActivityLogger(db.activityLogDao(), signIn))

    /** What relaunching the app after a restore does: a fresh database (migrated if older) and photo store. */
    fun restart() {
        db.close()
        db = openDatabase()
        photos = PhotoStore(context)
    }

    /** Every file and folder this device has, with sizes (databases excluded: SQLite touches them). */
    fun fileTree(): Map<String, Long> = listOf(context.filesDir, context.noBackupFilesDir)
        .flatMap { root -> root.walkTopDown().map { "${root.name}/${it.relativeTo(root).path}" to if (it.isFile) it.length() else -1L } }
        .toMap()

    fun destroy() {
        db.close()
        context.destroy()
    }

    private fun openDatabase(): FoliaDatabase = DataModule.provideDatabase(context).also {
        it.openHelper.writableDatabase // opens now (running any migrations), so the check below sees the file
        check(context.owns(context.getDatabasePath(FoliaDatabase.FILE_NAME)) && context.getDatabasePath(FoliaDatabase.FILE_NAME).exists()) {
            "The test database is not inside the sandbox"
        }
    }
}
