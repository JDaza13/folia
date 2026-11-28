package app.folia.di

import android.content.Context
import androidx.room.Room
import app.folia.core.security.AccessPolicy
import app.folia.core.security.AllowAllPolicy
import app.folia.core.security.EmployeeVerifier
import app.folia.core.security.NoVerification
import app.folia.core.session.SessionManager
import app.folia.data.db.ActivityLogDao
import app.folia.data.db.BusinessProfileDao
import app.folia.data.db.CustomFieldDao
import app.folia.data.db.EmployeeDao
import app.folia.data.db.FoliaDatabase
import app.folia.data.db.ServiceDao
import app.folia.data.db.SessionDao
import app.folia.data.db.PersonDao
import app.folia.data.security.DatabaseKeyProvider
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DataModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): FoliaDatabase {
        System.loadLibrary("sqlcipher")
        val passphrase = DatabaseKeyProvider(context).getOrCreatePassphrase()
        return Room.databaseBuilder(context, FoliaDatabase::class.java, FoliaDatabase.FILE_NAME)
            .openHelperFactory(SupportOpenHelperFactory(passphrase))
            .addMigrations(*FoliaDatabase.MIGRATIONS)
            .build()
    }

    @Provides fun employeeDao(db: FoliaDatabase): EmployeeDao = db.employeeDao()
    @Provides fun businessProfileDao(db: FoliaDatabase): BusinessProfileDao = db.businessProfileDao()
    @Provides fun activityLogDao(db: FoliaDatabase): ActivityLogDao = db.activityLogDao()
    @Provides fun personDao(db: FoliaDatabase): PersonDao = db.personDao()
    @Provides fun customFieldDao(db: FoliaDatabase): CustomFieldDao = db.customFieldDao()
    @Provides fun sessionDao(db: FoliaDatabase): SessionDao = db.sessionDao()
    @Provides fun serviceDao(db: FoliaDatabase): ServiceDao = db.serviceDao()

    @Provides
    @Singleton
    fun provideSessionManager(): SessionManager =
        SessionManager(CoroutineScope(SupervisorJob() + Dispatchers.Default))
}

/**
 * Security seams. Swap these bindings to add PINs or role-based permissions;
 * no screen needs to change.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class SecurityModule {
    @Binds abstract fun employeeVerifier(impl: NoVerification): EmployeeVerifier
    @Binds abstract fun accessPolicy(impl: AllowAllPolicy): AccessPolicy
}
