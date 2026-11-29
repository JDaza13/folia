package app.folia.data.db

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * v3 → v4: the history entries become sessions with a service catalog.
 * - `notes` → `sessions`: body → observations; a non-blank title becomes a one-off
 *   (custom) service of that session; new nullable `follow_up_on`.
 * - New `services` (catalog) and `session_services`.
 * - `photos.note_id` → `session_id`, new `stage` (NONE for existing photos). Files are untouched.
 * - New `people.pinned_remark`. Activity log entries are relabelled to the new entity name.
 * Row ids are kept, so photo and log references stay valid.
 */
val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `services` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, " +
                "`position` INTEGER NOT NULL, `active` INTEGER NOT NULL, `created_at` INTEGER NOT NULL, `updated_at` INTEGER NOT NULL, " +
                "`created_by` INTEGER, `updated_by` INTEGER)",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_services_position` ON `services` (`position`)")

        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `sessions` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `person_id` INTEGER NOT NULL, " +
                "`occurred_at` INTEGER NOT NULL, `observations` TEXT NOT NULL, `follow_up_on` INTEGER, `status` TEXT NOT NULL, " +
                "`created_at` INTEGER NOT NULL, `updated_at` INTEGER NOT NULL, `created_by` INTEGER, `updated_by` INTEGER, " +
                "`deleted_at` INTEGER, FOREIGN KEY(`person_id`) REFERENCES `people`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
        )
        db.execSQL(
            "INSERT INTO sessions (id, person_id, occurred_at, observations, follow_up_on, status, created_at, updated_at, " +
                "created_by, updated_by, deleted_at) SELECT id, person_id, occurred_at, body, NULL, status, created_at, " +
                "updated_at, created_by, updated_by, deleted_at FROM notes",
        )

        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `session_services` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`session_id` INTEGER NOT NULL, `service_id` INTEGER, `custom_name` TEXT, `position` INTEGER NOT NULL, " +
                "FOREIGN KEY(`session_id`) REFERENCES `sessions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE , " +
                "FOREIGN KEY(`service_id`) REFERENCES `services`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION )",
        )
        db.execSQL(
            "INSERT INTO session_services (session_id, service_id, custom_name, position) " +
                "SELECT id, NULL, TRIM(title), 0 FROM notes WHERE TRIM(title) != ''",
        )

        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `photos_v4` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `session_id` INTEGER NOT NULL, " +
                "`person_id` INTEGER NOT NULL, `file_name` TEXT NOT NULL, `taken_at` INTEGER NOT NULL, `width` INTEGER NOT NULL, " +
                "`height` INTEGER NOT NULL, `taken_by` INTEGER, `stage` TEXT NOT NULL, `created_at` INTEGER NOT NULL, " +
                "`updated_at` INTEGER NOT NULL, `created_by` INTEGER, `updated_by` INTEGER, " +
                "FOREIGN KEY(`session_id`) REFERENCES `sessions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
        )
        db.execSQL(
            "INSERT INTO photos_v4 (id, session_id, person_id, file_name, taken_at, width, height, taken_by, stage, " +
                "created_at, updated_at, created_by, updated_by) SELECT id, note_id, person_id, file_name, taken_at, width, " +
                "height, taken_by, 'NONE', created_at, updated_at, created_by, updated_by FROM photos",
        )
        db.execSQL("DROP TABLE photos")
        db.execSQL("DROP TABLE notes")
        db.execSQL("ALTER TABLE photos_v4 RENAME TO photos")

        db.execSQL("CREATE INDEX IF NOT EXISTS `index_sessions_person_id_occurred_at` ON `sessions` (`person_id`, `occurred_at`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_sessions_created_by` ON `sessions` (`created_by`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_session_services_session_id` ON `session_services` (`session_id`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_session_services_service_id` ON `session_services` (`service_id`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_photos_session_id` ON `photos` (`session_id`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_photos_person_id_taken_at` ON `photos` (`person_id`, `taken_at`)")

        db.execSQL("ALTER TABLE people ADD COLUMN `pinned_remark` TEXT")
        db.execSQL("UPDATE activity_log SET entity_type = 'session' WHERE entity_type = 'note'")
    }
}

/**
 * v5 → v6: the business profile keeps one main color instead of a theme preset, and loses the
 * terminology choice. Each old preset maps to its own main color, so the look doesn't change.
 */
val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `business_profile_v6` (`id` INTEGER NOT NULL, `name` TEXT NOT NULL, " +
                "`brand_color` INTEGER NOT NULL DEFAULT -15763858, `auto_lock_minutes` INTEGER NOT NULL, " +
                "`updated_at` INTEGER NOT NULL, `appearance_id` TEXT NOT NULL DEFAULT 'system', PRIMARY KEY(`id`))",
        )
        // Teal #0F766E, rose #A8435E, slate #334155, forest #3F6B3A as signed ARGB ints.
        db.execSQL(
            "INSERT INTO business_profile_v6 (id, name, brand_color, auto_lock_minutes, updated_at, appearance_id) " +
                "SELECT id, name, CASE theme_id WHEN 'rose' THEN -5749922 WHEN 'slate' THEN -13418155 " +
                "WHEN 'forest' THEN -12620998 ELSE -15763858 END, auto_lock_minutes, updated_at, appearance_id " +
                "FROM business_profile",
        )
        db.execSQL("DROP TABLE business_profile")
        db.execSQL("ALTER TABLE business_profile_v6 RENAME TO business_profile")
    }
}
