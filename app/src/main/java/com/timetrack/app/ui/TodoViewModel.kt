package com.timetrack.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.timetrack.app.data.Todo
import com.timetrack.app.data.TodoPeriod
import com.timetrack.app.data.TodoRepository
import com.timetrack.app.data.TodoScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

data class TodoList(val scope: TodoScope, val key: String, val items: List<Todo>)

class TodoViewModel(private val repo: TodoRepository) : ViewModel() {
    private val _deleted = MutableStateFlow<Todo?>(null)
    val deleted = _deleted.asStateFlow()
    private val actualToday = MutableStateFlow(repo.today())
    val currentDay = actualToday.asStateFlow()

    fun refreshToday() {
        actualToday.value = repo.today()
        viewModelScope.launch { runCatching { repo.populateRepeating() }.onFailure { _message.value = "无法更新重复待办" } }
    }

    fun restore(todo: Todo) {
        if (_deleted.value != todo) return
        _deleted.value = null
        viewModelScope.launch {
            runCatching { repo.restore(todo) }.onFailure { _message.value = "待办恢复失败" }
        }
    }

    fun expireUndo(todo: Todo) { if (_deleted.value == todo) _deleted.value = null }

    fun moveToNext(todo: Todo) = edit {
        val start = TodoPeriod.parse(todo.scope, todo.periodKey)
        val next = if (todo.scope == TodoScope.DAY) start.plusDays(1) else start.plusWeeks(1)
        repo.moveTo(todo.id, next)
    }
    fun moveBy(todo: Todo, offset: Int) = edit { repo.reorder(todo.id, offset) }
    fun setRepeating(todo: Todo, repeat: Boolean) = edit { repo.setRepeating(todo.id, repeat) }

    private fun edit(block: suspend () -> Unit) {
        viewModelScope.launch {
            runCatching { block() }.onFailure { _message.value = "操作失败：${it.message}" }
        }
    }
    private val _mode = MutableStateFlow(TodoScope.DAY)
    val mode: StateFlow<TodoScope> = _mode.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    val currentList: StateFlow<TodoList?> = combine(actualToday, mode) { day, scope ->
        scope to TodoPeriod.key(scope, day)
    }.flatMapLatest { (scope, key) ->
        repo.observePeriod(scope, key).map { TodoList(scope, key, it) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setMode(scope: TodoScope) {
        _mode.value = scope
    }

    fun add(scope: TodoScope, rawTitle: String) {
        addOn(scope, repo.today(), rawTitle)
    }

    fun addOn(scope: TodoScope, date: LocalDate, rawTitle: String) {
        val title = rawTitle.trim()
        if (title.isEmpty()) return
        viewModelScope.launch {
            runCatching { repo.addOn(scope, date, title) }
                .onFailure { _message.value = "添加失败：${it.message ?: "未知错误"}" }
        }
    }

    fun toggle(todo: Todo, fromReview: Boolean = false) {
        viewModelScope.launch {
            runCatching { repo.toggle(todo.id, fromReview) }
                .onSuccess { if (it == null) _message.value = "这条待办已不存在" }
                .onFailure { _message.value = "操作失败：${it.message ?: "未知错误"}" }
        }
    }

    fun rename(todo: Todo, rawTitle: String) {
        val title = rawTitle.trim()
        if (title.isEmpty() || title == todo.title) return
        viewModelScope.launch {
            runCatching { repo.rename(todo.id, title) }
                .onSuccess { _message.value = "已重命名" }
                .onFailure { _message.value = "重命名失败：${it.message ?: "未知错误"}" }
        }
    }

    fun delete(todo: Todo) {
        viewModelScope.launch {
            runCatching { repo.delete(todo.id) }
                .onSuccess { _deleted.value = it }
                .onFailure { _message.value = "删除失败：${it.message ?: "未知错误"}" }
        }
    }

    fun consumeMessage() {
        _message.value = null
    }

    companion object {
        fun factory(repo: TodoRepository): ViewModelProvider.Factory = viewModelFactory {
            initializer { TodoViewModel(repo) }
        }
    }
}
