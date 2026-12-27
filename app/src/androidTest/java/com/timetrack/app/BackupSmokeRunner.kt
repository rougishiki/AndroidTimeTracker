package com.timetrack.app

import android.app.Activity
import android.app.Instrumentation
import android.os.Bundle
import androidx.room.Room
import com.timetrack.app.data.BackupFormat
import com.timetrack.app.data.BackupRepository
import com.timetrack.app.data.MIGRATION_1_2
import com.timetrack.app.data.MIGRATION_2_3
import com.timetrack.app.data.MIGRATION_3_4
import com.timetrack.app.data.MIGRATION_4_5
import com.timetrack.app.data.SeedActivityTags
import com.timetrack.app.data.TagNames
import com.timetrack.app.data.DateSpan
import com.timetrack.app.data.ReviewWindow
import com.timetrack.app.data.TimeTrackDatabase
import com.timetrack.app.data.TimeTrackRepository
import com.timetrack.app.data.Todo
import com.timetrack.app.data.TodoScope
import com.timetrack.app.data.TodoRepository
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import org.json.JSONObject
import java.time.ZoneId
import java.time.LocalDate
import java.time.LocalDateTime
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
        val edits = runCheck(3, "timerCutoffAndHistoricalTodos") { timerCutoffAndHistoricalTodos() }
        val tags = runCheck(4, "activityTagEditsAndReview") { activityTagEditsAndReview() }
        finish(Activity.RESULT_OK, Bundle().apply {
            putString("stream", if (upgrade && backup && edits && tags) "TimeTrack checks passed." else "TimeTrack checks failed.")
        })
    }

    private fun runCheck(index: Int, name: String, check: suspend () -> Unit): Boolean {
        val status = Bundle().apply {
            putInt("numtests", 4)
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
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5).build().useDatabase { migrated ->
                    val snapshot = BackupRepository(migrated).snapshot()
                    check(snapshot.tasks.single().let { it.id == 7L && it.name == "旧任务" && it.tags.isEmpty() })
                    check(snapshot.sessions.single().let { it.id == 19L && it.startTime == 2000L && it.endTime == 3000L })
                    check(snapshot.todos.single().let { it.id == 2L && it.doneAt == 3000L })
                    check(snapshot.ideas == emptyList<com.timetrack.app.data.Idea>())
                    check(snapshot.tagNames == TagNames.defaults)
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
            repository.saveIdea(null, "以后学日语\n每周抽时间练习")
            repository.createTag("语言")
            val source = tasks.snapshot()
            val imported = BackupFormat.decode(BackupFormat.encode(source))
            check(source == imported)
            Room.inMemoryDatabaseBuilder(targetContext, TimeTrackDatabase::class.java).build().useDatabase { other ->
                val restored = BackupRepository(other)
                val counts = restored.restore(imported, replace = true)
                check(counts.sessions == source.sessions.size && counts.ideas == 1)
                val snapshot = restored.snapshot()
                check(snapshot.copy(savedAt = source.savedAt) == source)
                val duplicates = restored.restore(imported, replace = false)
                check(duplicates.tasks == 0 && duplicates.sessions == 0 && duplicates.todos == 0 && duplicates.ideas == 0)
                val oldBackup = BackupFormat.decode(BackupFormat.encode(source.copy(ideas = null, tagNames = null)))
                restored.restore(oldBackup, replace = true)
                check(restored.snapshot().ideas == source.ideas)
                check(restored.snapshot().tagNames == source.tagNames)
            }
        }
    }

    private suspend fun activityTagEditsAndReview() {
        Room.inMemoryDatabaseBuilder(targetContext, TimeTrackDatabase::class.java)
            .addCallback(SeedActivityTags).build().useDatabase { db ->
                val zone = ZoneId.of("Asia/Shanghai")
                val day = LocalDate.of(2026, 12, 15)
                var now = day.atTime(10, 0).atZone(zone).toInstant().toEpochMilli()
                val repo = TimeTrackRepository(db, zone) { now }
                check(repo.observeTags().first().map { it.name } == TagNames.defaults)
                repo.changeTimer("看书", tags = "阅读, 学习")
                now += 60_000L
                repo.changeTimer("散步", tags = "运动")
                now += 120_000L
                repo.endTimer()

                val window = ReviewWindow(DateSpan(day, day.plusDays(1)), DateSpan(day.minusDays(1), day))
                val reading = repo.reviewFrom(db.dao().getAllSessions(), window, now, TagNames.key("阅读"))
                check(reading.current.single().name == "看书" && reading.current.single().millis == 60_000L)
                check(reading.records.size == 1 && reading.allRecords.size == 2)

                val tag = repo.observeTags().first().single { it.name == "阅读" }
                repo.renameTag(tag, "读书")
                check(db.dao().findTaskByName("看书")?.tags == "读书, 学习")
                repo.deleteTag(repo.observeTags().first().single { it.name == "读书" })
                check(db.dao().findTaskByName("看书")?.tags == "学习")
                check(db.dao().getAllSessions().size == 2)
            }
    }

    private suspend fun timerCutoffAndHistoricalTodos() {
        Room.inMemoryDatabaseBuilder(targetContext, TimeTrackDatabase::class.java).build().useDatabase { db ->
            val zone = ZoneId.of("Asia/Shanghai")
            val day = LocalDate.of(2026, 12, 15)
            fun stamp(value: LocalDateTime) = value.atZone(zone).toInstant().toEpochMilli()
            var now = stamp(day.atTime(23, 30))
            val repo = TimeTrackRepository(db, zone) { now }
            val todos = TodoRepository(db, zone) { now }
            val timer = checkNotNull(repo.changeTimer("休息", tags = "生活，生活, 娱乐")).after!!
            now = stamp(day.plusDays(1).atTime(0, 30))
            check(repo.stopRunning(timer.id, onlyIfExpired = true) == null)
            val stop = checkNotNull(repo.endTimer())
            check(stop.ended?.endTime == stop.nextDay?.startTime)
            check(repo.undoTimer(stop))
            check(db.dao().getRawSessions().size == 1)

            now = stamp(day.plusDays(2).atTime(11, 30))
            check(repo.stopRunning(timer.id, onlyIfExpired = true) == 7_200_000L)
            val (first, second) = db.dao().getRawSessions()
            check(first.endTime == stamp(day.plusDays(1).atStartOfDay()) && first.endTime == second.startTime)
            check(second.endTime == stamp(day.plusDays(1).atTime(1, 30)))
            check(db.dao().getTask(timer.taskId)?.tags == "生活, 娱乐")

            val one = todos.addOn(TodoScope.DAY, day, "第一项")
            val two = todos.addOn(TodoScope.DAY, day, "第二项")
            todos.reorder(two, -1)
            val three = todos.addOn(TodoScope.DAY, day, "第三项")
            check(db.todoDao().getPeriod(TodoScope.DAY, day.toString()).map(Todo::id) == listOf(two, one, three))
            check(todos.toggle(two, fromReview = true) == true)
            check(db.todoDao().get(two)?.doneAt == stamp(day.plusDays(1).atStartOfDay()) - 1)
            check(todos.toggle(two, fromReview = true) == false)
        }
    }

    private inline fun TimeTrackDatabase.useDatabase(block: (TimeTrackDatabase) -> Unit) {
        try { block(this) } finally { close() }
    }
}
