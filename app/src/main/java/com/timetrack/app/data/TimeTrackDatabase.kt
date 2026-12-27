package com.timetrack.app.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(
    entities = [Task::class, Session::class, Todo::class, Idea::class, ActivityTag::class],
    version = 5,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class TimeTrackDatabase : RoomDatabase() {

    abstract fun dao(): TimeTrackDao

    abstract fun todoDao(): TodoDao
    abstract fun ideaDao(): IdeaDao
    abstract fun tagDao(): ActivityTagDao

    companion object {
        @Volatile
        private var instance: TimeTrackDatabase? = null

        fun get(context: Context): TimeTrackDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    TimeTrackDatabase::class.java,
                    "timetrack.db",
                )
                    // Never fall back to a destructive migration: the tracking
                    // history only exists on the device, so a dropped table is
                    // unrecoverable data loss rather than an inconvenience.
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
                    .addCallback(SeedActivityTags)
                    .build()
                    .also { instance = it }
            }
    }
}
