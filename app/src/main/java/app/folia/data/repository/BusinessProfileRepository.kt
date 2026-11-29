package app.folia.data.repository

import app.folia.core.model.BusinessProfile
import app.folia.core.model.Appearance
import app.folia.core.model.Terminology
import app.folia.core.model.ThemePreset
import app.folia.data.db.BusinessProfileDao
import app.folia.data.db.BusinessProfileEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BusinessProfileRepository @Inject constructor(
    private val dao: BusinessProfileDao,
    private val log: ActivityLogger,
) {
    /** Emits defaults until the business saves its own profile. */
    fun observe(): Flow<BusinessProfile> = dao.observe().map { it?.toModel() ?: BusinessProfile() }

    suspend fun update(transform: (BusinessProfile) -> BusinessProfile) {
        val current = observe().first()
        val updated = transform(current)
        if (updated == current) return
        dao.upsert(
            BusinessProfileEntity(
                name = updated.name.trim(),
                themeId = updated.theme.id,
                terminologyId = updated.terminology.id,
                autoLockMinutes = updated.autoLockMinutes,
                appearanceId = updated.appearance.id,
                updatedAt = System.currentTimeMillis(),
            ),
        )
        log.log(ActivityLogger.Action.UPDATE, ActivityLogger.Entity.BUSINESS_PROFILE, null)
    }
}

private fun BusinessProfileEntity.toModel() = BusinessProfile(
    name = name,
    theme = ThemePreset.fromId(themeId),
    terminology = Terminology.fromId(terminologyId),
    autoLockMinutes = autoLockMinutes,
    appearance = Appearance.fromId(appearanceId),
)
