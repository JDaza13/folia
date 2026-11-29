package app.folia.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Process
import android.util.Log
import app.folia.data.backup.BackupManager
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File

/**
 * DEBUG BUILDS ONLY (lives in src/debug): export or restore a backup from adb, for test
 * fixtures. Files live in the app's external files dir so adb can push/pull them:
 *   /sdcard/Android/data/app.folia/files/backups/<file>
 *
 *   adb shell am broadcast -a app.folia.debug.BACKUP_EXPORT -n app.folia/.debug.BackupDebugReceiver \
 *       --es file mai-demo.folia --es password folia-test
 *   adb shell am broadcast -a app.folia.debug.BACKUP_IMPORT -n app.folia/.debug.BackupDebugReceiver \
 *       --es file mai-demo.folia --es password folia-test
 *
 * The result is in the broadcast's result data and in logcat (tag FoliaBackup). A restore
 * ends the app process; launch the app again to see the restored data. Only senders holding
 * android.permission.DUMP (the adb shell) can reach this receiver.
 */
class BackupDebugReceiver : BroadcastReceiver() {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Deps {
        fun backups(): BackupManager
    }

    override fun onReceive(context: Context, intent: Intent) {
        val backups = EntryPointAccessors.fromApplication(context.applicationContext, Deps::class.java).backups()
        val action = intent.action ?: return
        val name = File(intent.getStringExtra("file") ?: DEFAULT_FILE).name
        val password = (intent.getStringExtra("password") ?: DEFAULT_PASSWORD).toCharArray()
        val dir = checkNotNull(context.getExternalFilesDir(DIR)) { "No external files dir" }
        val file = File(dir, name)
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            var restored = false
            try {
                val message = when (action) {
                    EXPORT -> {
                        val tmp = File(dir, "$name.tmp")
                        val summary = tmp.outputStream().use { backups.export(it, password) }
                        check(tmp.renameTo(file) || run { file.delete(); tmp.renameTo(file) }) { "Could not save $name" }
                        "OK exported ${file.path} (schema ${summary.schemaVersion}, ${summary.photoCount} photos, ${file.length()} bytes)"
                    }
                    IMPORT -> {
                        val summary = file.inputStream().use { backups.restore(it, password) }
                        restored = true
                        "OK restored ${file.name} (made ${summary.createdAt}, schema ${summary.schemaVersion}, ${summary.photoCount} photos); app process restarting"
                    }
                    else -> "ERROR unknown action $action"
                }
                Log.i(TAG, message)
                pending.resultCode = 1
                pending.resultData = message
            } catch (e: Exception) {
                val message = "ERROR ${e.javaClass.simpleName}: ${e.message}"
                Log.w(TAG, message, e)
                pending.resultCode = 0
                pending.resultData = message
            } finally {
                password.fill(' ')
                pending.finish()
                // The database is closed after a restore; start clean on the restored data.
                if (restored) Process.killProcess(Process.myPid())
            }
        }
    }

    private companion object {
        const val TAG = "FoliaBackup"
        const val EXPORT = "app.folia.debug.BACKUP_EXPORT"
        const val IMPORT = "app.folia.debug.BACKUP_IMPORT"
        const val DIR = "backups"
        const val DEFAULT_FILE = "folia-test.folia"
        const val DEFAULT_PASSWORD = "folia-test"
    }
}
