package com.timetrack.app.data

import androidx.room.migration.Migration
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * v1 -> v2: the day and week todo lists.
 *
 * Hand written rather than an `@AutoMigration`, because `exportSchema` was off
 * while v1 was already in the wild, so there is no v1 schema for Room to diff
 * against. The v1 JSON under `app/schemas` was therefore captured from the
 * released code before the todo entity existed, and must not be regenerated
 * from the current entities.
 *
 * Each statement is copied verbatim from `2.json`, the schema Room derives from
 * the current entities, with `${TABLE_NAME}` resolved. On the first open after
 * an update, Room re-validates the migrated database against that schema and
 * throws on any difference in a column's affinity, its nullability or an index
 * name — which the user experiences as the app crashing on launch. So this is
 * not "roughly equivalent" SQL, it has to match exactly.
 *
 * [MIGRATION_1_2_STATEMENTS] is separate from the migration object purely so
 * `MigrationsSchemaTest` can compare it against the generated schema without a
 * device. That test is the thing standing between a careless edit and every
 * installed copy of the app failing to open.
 */
internal val MIGRATION_1_2_STATEMENTS: List<String> = listOf(
    "CREATE TABLE IF NOT EXISTS `todos` (" +
        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
        "`title` TEXT NOT NULL, " +
        "`scope` TEXT NOT NULL, " +
        "`periodKey` TEXT NOT NULL, " +
        "`createdAt` INTEGER NOT NULL, " +
        "`doneAt` INTEGER)",
    "CREATE INDEX IF NOT EXISTS `index_todos_scope_periodKey` " +
        "ON `todos` (`scope`, `periodKey`)",
)

val MIGRATION_1_2: Migration = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        MIGRATION_1_2_STATEMENTS.forEach(db::execSQL)
    }
}

val MIGRATION_2_3: Migration = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE tasks ADD COLUMN pinnedAt INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE tasks ADD COLUMN category TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE tasks ADD COLUMN tags TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE tasks ADD COLUMN symbol TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE tasks ADD COLUMN dailyGoalMinutes INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE sessions ADD COLUMN todoId INTEGER")
        db.execSQL("ALTER TABLE todos ADD COLUMN position INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE todos ADD COLUMN repeatEvery INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE todos ADD COLUMN repeatedFrom INTEGER")
        db.execSQL("ALTER TABLE todos ADD COLUMN generatedThrough TEXT NOT NULL DEFAULT ''")
    }
}

val MIGRATION_3_4: Migration = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `ideas` (" +
                "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `content` TEXT NOT NULL, " +
                "`createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL)",
        )
    }
}

val MIGRATION_4_5: Migration = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS `tags` (`tagKey` TEXT NOT NULL, `name` TEXT NOT NULL, PRIMARY KEY(`tagKey`))")
        val existing = db.query("SELECT tags FROM tasks WHERE tags != ''").use { cursor ->
            buildList { while (cursor.moveToNext()) addAll(TagNames.parse(cursor.getString(0))) }
        }
        seedTags(db, TagNames.defaults + existing)
    }
}

internal object SeedActivityTags : RoomDatabase.Callback() {
    override fun onCreate(db: SupportSQLiteDatabase) = seedTags(db, TagNames.defaults)
}

private fun seedTags(db: SupportSQLiteDatabase, names: List<String>) {
    names.filter(TagNames::valid).distinctBy(TagNames::key).forEach { name ->
        db.execSQL("INSERT OR IGNORE INTO tags (tagKey, name) VALUES (?, ?)", arrayOf(TagNames.key(name), name))
    }
}
