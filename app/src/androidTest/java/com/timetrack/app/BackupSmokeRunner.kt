package com.timetrack.app

import android.app.Activity
import android.app.Instrumentation
import android.os.Bundle
import androidx.room.Room
import com.timetrack.app.data.BackupFormat
import com.timetrack.app.data.BackupRepository
import com.timetrack.app.data.MIGRATION_1_2
import com.timetrack.app.data.MIGRATION_2_3
import com.timetrack.app.data.TimeTrackDatabase
import com.timetrack.app.data.TimeTrackRepository
import com.timetrack.app.data.Todo
import com.timetrack.app.data.TodoScope
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import java.time.ZoneId
import java.util.UUID

/** Exercise Room and Android's JSON implementation using isolated databases. */
class BackupSmokeRunner : Instrumentation() {
    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        start()
    }

    override fun onStart() {
        val upgrade = runCheck(1, "migrationKeepsRows") { migrationKeepsRows() }
        val backup = runCheck(2, "backupRoundTripAndUndo") { backupRoundTripAndUndo() }
        finish(Activity.RESULT_OK, Bundle().apply {
            putString("stream", if (upgrade && backup) "TimeTrack checks passed." else "TimeTrack checks failed.")
        })
    }

    private fun runCheck(index: Int, name: String, check: suspend () -> Unit): Boolean {
        val status = Bundle().apply {
            putInt("numtests", 2)
            putInt("current", index)
            putString("class", BackupSmokeRunner::class.java.name)
            putString("test", name)
        }
        sendStatus(1, status)
        return try {
            runBlocking { check() }
            sendStatus(0, status)
            true
        } catch (e: Throwable) {
            status.putString("stack", e.stackTraceToString())
            sendStatus(-2, status)
            false
        }
    }

    private suspend fun migrationKeepsRows() {
        val name = "test-upgrade-${UUID.randomUUID()}"
        val schema = context.assets.open("com.timetrack.app.data.TimeTrackDatabase/2.json")
            .bufferedReader().use { JSONObject(it.readText()).getJSONObject("database") }
        targetContext.openOrCreateDatabase(name, 0, null).use { db ->
            val entities = schema.getJSONArray("entities")
            for (i in 0 until entities.length()) {
                val entity = entities.getJSONObject(i)
                val table = entity.getString("tableName")
                db.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", table))
                val indices = entity.optJSONArray("indices") ?: continue
                for (j in 0 until indices.length()) {
                    db.execSQL(indices.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", table))
                }
            }
            db.execSQL("INSERT INTO tasks (id,name,colorArgb,createdAt,lastUsedAt,archived) VALUES (7,'旧任务',0,2000,3000,0)")
            db.execSQL("INSERT INTO sessions (id,taskId,startTime,endTime) VALUES (19,7,2000,3000)")
            db.execSQL("INSERT INTO todos (id,title,scope,periodKey,createdAt,doneAt) VALUES (2,'旧待办','DAY','2026-12-14',2000,3000)")
            db.version = 2
        }
        try {
            Room.databaseBuilder(targetContext, TimeTrackDatabase::class.java, name)
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3).build().useDatabase { migrated ->
                    val snapshot = BackupRepository(migrated).snapshot()
                    check(snapshot.tasks.single().let { it.id == 7L && it.name == "旧任务" && it.tags.isEmpty() })
                    check(snapshot.sessions.single().let { it.id == 19L && it.startTime == 2000L && it.endTime == 3000L })
                    check(snapshot.todos.single().let { it.id == 2L && it.doneAt == 3000L })
                }
        } finally { targetContext.deleteDatabase(name) }
    }

    private suspend fun backupRoundTripAndUndo() {
        Room.inMemoryDatabaseBuilder(targetContext, TimeTrackDatabase::class.java).build().useDatabase { db ->
            var now = 1_797_317_000_000L
            val zone = ZoneId.of("Asia/Shanghai")
            val repository = TimeTrackRepository(db, zone) { now }
            val tasks = BackupRepository(db)
            val todo = db.todoDao().insert(Todo(title = "读书", scope = TodoScope.DAY, periodKey = "2026-12-15", createdAt = now))
            repository.changeTimer("读书", todoId = todo)
            now += 20_000
            val stop = checkNotNull(repository.endTimer(completeTodo = true))
            check(db.todoDao().get(todo)?.doneAt == now)
            check(repository.undoTimer(stop))
            check(db.todoDao().get(todo)?.doneAt == null)
            check(db.dao().getRunningSession()?.todoId == todo)
            now += 1_000
            val switched = checkNotNull(repository.changeTimer("午休"))
            check(repository.undoTimer(switched))
            check(repository.endTimer() != null)
            val source = tasks.snapshot()
            val imported = BackupFormat.decode(BackupFormat.encode(source))
            check(source == imported)
            Room.inMemoryDatabaseBuilder(targetContext, TimeTrackDatabase::class.java).build().useDatabase { other ->
                val restored = BackupRepository(other)
                val counts = restored.restore(imported, replace = true)
                check(counts.sessions == source.sessions.size)
                val snapshot = restored.snapshot()
                check(snapshot.copy(savedAt = source.savedAt) == source)
                val duplicates = restored.restore(imported, replace = false)
                check(duplicates.tasks == 0 && duplicates.sessions == 0 && duplicates.todos == 0)
            }
        }
    }

    private inline fun TimeTrackDatabase.useDatabase(block: (TimeTrackDatabase) -> Unit) {
        try { block(this) } finally { close() }
    }
}
