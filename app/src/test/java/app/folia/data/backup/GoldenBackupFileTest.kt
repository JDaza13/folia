package app.folia.data.backup

import app.folia.core.backup.BackupManifest
import app.folia.data.db.FoliaDatabase
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.io.File

/**
 * The CI half of the golden backup rule. `GoldenBackupTest` (androidTest) restores every golden
 * backup and also checks that one exists for the current schema and format, but CI doesn't run
 * instrumented tests. So this checks the file is committed: a schema or format bump fails here,
 * on every PR, until it adds the golden backup of its new version. `GoldenBackupTest`'s KDoc says
 * how to make one.
 */
class GoldenBackupFileTest {

    @Test
    fun theCurrentSchemaAndFormatHaveAGoldenBackup() {
        val name = "schema${FoliaDatabase.VERSION}-format${BackupManifest.FORMAT_VERSION}.folia"
        val file = GOLDEN_DIRS.map { File(it, name) }.firstOrNull(File::isFile)
        assertNotNull(
            "No golden backup $name in app/$MODULE_DIR: make it with GoldenBackupTest#writeGoldenBackup (see its KDoc)",
            file,
        )
        val head = file!!.readBytes().copyOf(ZIP_MAGIC.size)
        assertArrayEquals("$file is a ZIP, byte for byte (not a pointer or a text-converted copy)", ZIP_MAGIC, head)
    }

    private companion object {
        const val MODULE_DIR = "src/androidTest/assets/backups"

        /** Gradle runs unit tests in the module folder; the repo root covers other runners. */
        val GOLDEN_DIRS = listOf(MODULE_DIR, "app/$MODULE_DIR")

        val ZIP_MAGIC = byteArrayOf(0x50, 0x4B, 0x03, 0x04)
    }
}
