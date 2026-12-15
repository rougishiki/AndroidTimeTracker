package com.timetrack.app.data

import androidx.room.withTransaction
import org.json.JSONArray
import org.json.JSONObject

data class BackupData(
    val tasks: List<Task>,
    val sessions: List<Session>,
    val todos: List<Todo>,
    val savedAt: Long,
    val complete: Boolean = true,
)

data class RestoreResult(val tasks: Int, val sessions: Int, val todos: Int)

class BackupRepository(private val db: TimeTrackDatabase) {
    suspend fun snapshot(): BackupData = db.withTransaction {
        BackupData(db.dao().getAllTasks(), db.dao().getRawSessions(), db.todoDao().getAll(), System.currentTimeMillis())
    }

    suspend fun restore(data: BackupData, replace: Boolean): RestoreResult = db.withTransaction {
        val tracker = db.dao()
        val checklist = db.todoDao()
        if (replace) {
            require(data.complete) { "此文件只包含导出的记录，请选择合并" }
            tracker.deleteAllSessions()
            checklist.deleteAll()
            tracker.deleteAllTasks()
            data.tasks.forEach { tracker.insertTask(it) }
            data.todos.forEach { checklist.insert(it) }
            data.sessions.forEach { tracker.insertSession(it) }
            return@withTransaction RestoreResult(data.tasks.size, data.sessions.size, data.todos.size)
        }

        var newTasks = 0
        var newTodos = 0
        var newSessions = 0
        // Names are resolved through the same SQLite lookup as timer tasks.
        val taskIds = mutableMapOf<Long, Long>()
        for (task in data.tasks) {
            val existing = tracker.findTaskByName(task.name)
            taskIds[task.id] = existing?.id ?: tracker.insertTask(task.copy(id = 0)).also { newTasks++ }
        }

        // Multiset matching preserves intentionally repeated rows and makes reimport idempotent.
        val knownTodos = checklist.getAll().groupBy { it.key() }.mapValues { (_, rows) -> ArrayDeque(rows) }
        val todoIds = mutableMapOf<Long, Long>()
        val inserted = mutableListOf<Todo>()
        for (todo in data.todos) {
            val existing = knownTodos[todo.key()]?.removeFirstOrNull()
            if (existing != null) todoIds[todo.id] = existing.id
            else {
                val id = checklist.insert(todo.copy(id = 0, repeatedFrom = null))
                todoIds[todo.id] = id
                inserted += todo
                newTodos++
            }
        }
        for (todo in inserted) {
            val source = todo.repeatedFrom?.let(todoIds::get) ?: continue
            checklist.update(todo.copy(id = todoIds.getValue(todo.id), repeatedFrom = source))
        }

        val known = tracker.getRawSessions()
        val sessionCounts = known.groupingBy { it.key() }.eachCount().toMutableMap()
        val knownStarts = known.map { it.taskId to it.startTime }.toMutableSet()
        for (record in data.sessions) {
            val task = taskIds.getValue(record.taskId)
            val target = record.copy(
                id = 0, taskId = task, todoId = record.todoId?.let(todoIds::get),
                endTime = record.endTime ?: data.savedAt.coerceAtLeast(record.startTime),
            )
            if (record.endTime == null && (task to record.startTime) in knownStarts) continue
            val key = target.key()
            val count = sessionCounts[key] ?: 0
            if (count > 0) {
                sessionCounts[key] = count - 1
            } else {
                tracker.insertSession(target)
                knownStarts += task to record.startTime
                newSessions++
            }
        }
        RestoreResult(newTasks, newSessions, newTodos)
    }
}

private fun Todo.key() = copy(id = 0, position = 0, repeatEvery = 0, repeatedFrom = null, doneAt = null, generatedThrough = "")
private fun Session.key() = copy(id = 0, todoId = null)

object BackupFormat {
    fun encode(data: BackupData): String {
        val tasks = JSONArray()
        data.tasks.forEach { task ->
            tasks.put(JSONObject().put("id", task.id).put("name", task.name)
                .put("color", task.colorArgb).put("createdAt", task.createdAt)
                .put("lastUsedAt", task.lastUsedAt).put("archived", task.archived)
                .put("pinnedAt", task.pinnedAt).put("category", task.category)
                .put("tags", task.tags)
                .put("symbol", task.symbol).put("dailyGoalMinutes", task.dailyGoalMinutes))
        }
        val sessions = JSONArray()
        data.sessions.forEach { row ->
            sessions.put(JSONObject().put("id", row.id).put("taskId", row.taskId)
                .put("startTime", row.startTime).put("endTime", row.endTime ?: JSONObject.NULL)
                .put("todoId", row.todoId ?: JSONObject.NULL))
        }
        val todos = JSONArray()
        data.todos.forEach { row ->
            todos.put(JSONObject().put("id", row.id).put("title", row.title)
                .put("scope", row.scope.name).put("periodKey", row.periodKey)
                .put("createdAt", row.createdAt).put("doneAt", row.doneAt ?: JSONObject.NULL)
                .put("position", row.position).put("repeatEvery", row.repeatEvery)
                .put("repeatedFrom", row.repeatedFrom ?: JSONObject.NULL).put("generatedThrough", row.generatedThrough))
        }
        return JSONObject().put("app", "TimeTrack").put("backupVersion", 2).put("savedAt", data.savedAt)
            .put("tasks", tasks).put("sessions", sessions).put("todos", todos).toString()
    }

    fun decode(content: String): BackupData {
        val json = JSONObject(content.trimStart('\uFEFF'))
        require(json.optString("app") == "TimeTrack") { "文件不是 TimeTrack 备份" }
        val version = json.optInt("backupVersion", 0)
        if (version == 0 && json.optInt("schemaVersion") in 1..2) return validate(legacy(json))
        require(version in 1..2) { "不支持此备份版本" }
        val tasks = json.objects("tasks").map {
            Task(it.getLong("id"), it.getString("name"), it.getInt("color"), it.getLong("createdAt"),
                it.getLong("lastUsedAt"), it.getBoolean("archived"), it.optLong("pinnedAt"),
                it.optString("category"), it.optString("tags"), it.optString("symbol"), it.optInt("dailyGoalMinutes"))
        }
        val sessions = json.objects("sessions").map {
            check(it.has("endTime")) { "计时记录缺少结束时间字段" }
            Session(it.getLong("id"), it.getLong("taskId"), it.getLong("startTime"), it.nullableLong("endTime"), it.nullableLong("todoId"))
        }
        val todos = json.objects("todos").map {
            check(it.has("doneAt")) { "待办记录缺少完成时间字段" }
            Todo(it.getLong("id"), it.getString("title"), TodoScope.valueOf(it.getString("scope")),
                it.getString("periodKey"), it.getLong("createdAt"), it.nullableLong("doneAt"),
                it.optLong("position"), it.optInt("repeatEvery"), it.nullableLong("repeatedFrom"), it.optString("generatedThrough"))
        }
        return validate(BackupData(tasks, sessions, todos, json.optLong("savedAt", System.currentTimeMillis())))
    }

    private fun validate(data: BackupData): BackupData {
        val taskIds = data.tasks.map(Task::id).toSet()
        require(taskIds.size == data.tasks.size && data.tasks.map(Task::name).toSet().size == data.tasks.size &&
            data.tasks.all { it.id in 1 until Long.MAX_VALUE && it.name.isNotBlank() && it.dailyGoalMinutes in 0..1440 }
        ) { "任务数据无效" }
        require(data.sessions.map(Session::id).toSet().size == data.sessions.size &&
            data.sessions.count { it.endTime == null } <= 1 &&
            data.sessions.all { it.id in 1 until Long.MAX_VALUE && it.taskId in taskIds &&
                supportedTime(it.startTime) && (it.endTime == null || (supportedTime(it.endTime) && it.endTime >= it.startTime)) }
        ) { "计时数据无效" }
        require(data.todos.map(Todo::id).toSet().size == data.todos.size && data.todos.all {
            it.id in 1 until Long.MAX_VALUE && it.title.isNotBlank() && it.repeatEvery in 0..1 &&
                TodoPeriod.key(it.scope, TodoPeriod.parse(it.scope, it.periodKey)) == it.periodKey
        }) { "待办数据无效" }
        require(supportedTime(data.savedAt)) { "备份时间无效" }
        return data
    }

    private fun supportedTime(time: Long) = time in -62135596800000L..253402300799999L

    private fun legacy(json: JSONObject): BackupData {
        val tasks = linkedMapOf<String, Task>()
        var latest = 0L
        val records = json.objects("sessions").mapIndexed { index, row ->
            val name = row.getString("task")
            val start = row.getLong("startTime")
            val end = row.nullableLong("endTime") ?: Math.addExact(start, row.getLong("durationMillis"))
            latest = maxOf(latest, end)
            val task = tasks.getOrPut(name) {
                Task(tasks.size + 1L, name, TimeTrackRepository.colorFor(name), start, start)
            }
            Session(index + 1L, task.id, start, end)
        }
        val todos = if (json.has("todos")) json.objects("todos").mapIndexed { index, row ->
            Todo(index + 1L, row.getString("title"), TodoScope.valueOf(row.getString("scope")),
                row.getString("period"), row.getLong("createdTime"), row.nullableLong("doneTime"))
        } else emptyList()
        return BackupData(tasks.values.toList(), records, todos, latest, complete = false)
    }

    private fun JSONObject.objects(key: String): List<JSONObject> {
        val array = getJSONArray(key)
        return List(array.length()) { array.getJSONObject(it) }
    }

    private fun JSONObject.nullableLong(key: String): Long? = if (isNull(key)) null else getLong(key)
}
