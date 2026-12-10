package io.github.vijaykumar1e.flightloop.data

import android.content.Context
import io.github.vijaykumar1e.flightloop.model.AppState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.Executors

/** The app's whole state in one private JSON file. Small enough that a database would be overkill. */
object Store {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val lock = Any()
    private val writer = Executors.newSingleThreadExecutor()
    private val _state = MutableStateFlow(AppState())
    private var file: File? = null

    val state: StateFlow<AppState> = _state.asStateFlow()

    fun init(context: Context) {
        synchronized(lock) {
            if (file != null) return
            val target = File(context.applicationContext.filesDir, "state.json")
            file = target
            if (target.exists()) {
                // An unreadable file leaves the default empty state rather than crashing every launch.
                runCatching { json.decodeFromString<AppState>(target.readText()) }
                    .onSuccess { _state.value = it }
            }
        }
    }

    fun update(transform: (AppState) -> AppState): AppState {
        synchronized(lock) {
            val next = transform(_state.value)
            if (next != _state.value) {
                _state.value = next
                persist(next)
            }
            return next
        }
    }

    private fun persist(snapshot: AppState) {
        val target = file ?: return
        writer.execute {
            // Skip writes already overtaken by a newer state.
            if (_state.value !== snapshot) return@execute
            try {
                val temp = File(target.parentFile, target.name + ".tmp")
                temp.writeText(json.encodeToString(AppState.serializer(), snapshot))
                if (!temp.renameTo(target)) {
                    target.delete()
                    temp.renameTo(target)
                }
            } catch (e: Exception) {
                // A failed write (disk full, say) must not take the app down; the next change retries.
            }
        }
    }
}
