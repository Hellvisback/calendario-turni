package com.turni.calendario.repository

import android.content.Context
import android.util.AtomicFile
import android.util.Log
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.turni.calendario.sync.DatabaseRestore
import com.turni.calendario.sync.GoogleDriveBackupHelper
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.io.File

/** Atomic local storage independent of optional exported/cloud backups. */
object LocalDatabaseStore {
    data class AutoRestoreEvent(val shiftCount: Int, val timestampMillis: Long)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var started = false
    @Volatile private var persistenceBlocked = false
    @Volatile private var saveGeneration = 0L
    @Volatile private var lastSaved: DatabaseSnapshot? = null
    private val _autoRestoreEvent = MutableStateFlow<AutoRestoreEvent?>(null)
    val autoRestoreEvent: StateFlow<AutoRestoreEvent?> = _autoRestoreEvent
    var loadError by mutableStateOf<String?>(null)
        private set

    fun consumeAutoRestoreEvent() {
        _autoRestoreEvent.value = null
    }

    @OptIn(FlowPreview::class)
    fun start(context: Context) {
        if (started) return
        started = true
        val appContext = context.applicationContext
        val atomic = AtomicFile(File(appContext.filesDir, "turnisync-database-v3.json"))
        val designPreferences=appContext.getSharedPreferences("turnisync_theme",Context.MODE_PRIVATE)
        // Startup is intentionally synchronous before any screen/widget can read defaults.
        // Subsequent writes and encoding run exclusively on the IO dispatcher.
        try {
            val hasPrimaryDb = atomic.baseFile.exists() || File(atomic.baseFile.path + ".bak").exists()
            if (hasPrimaryDb) {
                val text = atomic.openRead().bufferedReader().use { it.readText() }
                DatabaseRestore.apply(DatabaseRestore.parse(text))
            } else {
                val backupFile = GoogleDriveBackupHelper.findLatestLocalBackupFile(appContext)
                if (backupFile != null) {
                    val backupText = backupFile.readText(Charsets.UTF_8)
                    val parsed = DatabaseRestore.parse(backupText)
                    DatabaseRestore.apply(parsed)
                    val persistedJson = GoogleDriveBackupHelper.exportDatabaseToJson(parsed)
                    var restoreStream: java.io.FileOutputStream? = null
                    try {
                        restoreStream = atomic.startWrite()
                        restoreStream!!.write(persistedJson.toByteArray(Charsets.UTF_8))
                        atomic.finishWrite(restoreStream)
                        restoreStream = null
                        lastSaved = parsed
                    } catch (writeError: Exception) {
                        if (restoreStream != null) atomic.failWrite(restoreStream)
                        Log.e("TurniSyncStorage", "Auto-restore persistence failed", writeError)
                    }
                    FirstRunStore.complete(appContext)
                    val shiftCount = parsed.shifts.values.sumOf { it.size }
                    _autoRestoreEvent.value = AutoRestoreEvent(shiftCount, backupFile.lastModified())
                }
            }
            if(!designPreferences.getBoolean("approved_palette_adopted",false)) {
                DatabaseRestore.apply(adoptApprovedPalette(DatabaseSnapshot.capture()))
            }
        } catch (error: Exception) {
            // Preserve damaged input for recovery instead of replacing it with seeded defaults.
            persistenceBlocked = true
            loadError = "Dati locali non leggibili. Il file originale è stato conservato: ripristina un backup valido prima di salvare nuove modifiche."
            Log.e("TurniSyncStorage", "Local database could not be loaded; original file preserved", error)
        }
        scope.launch {
            snapshotFlow { DatabaseSnapshot.capture() }
                .debounce(180)
                .collect { snapshot ->
                    val gen = saveGeneration
                    if (!persistenceBlocked && snapshot != lastSaved) {
                        withContext(Dispatchers.IO) {
                            if (persistenceBlocked || gen != saveGeneration) return@withContext
                            var stream: java.io.FileOutputStream? = null
                            try {
                                val json = GoogleDriveBackupHelper.exportDatabaseToJson(snapshot)
                                if (persistenceBlocked || gen != saveGeneration) return@withContext
                                stream = atomic.startWrite()
                                stream!!.write(json.toByteArray(Charsets.UTF_8))
                                atomic.finishWrite(stream)
                                stream=null
                                if (persistenceBlocked || gen != saveGeneration) return@withContext
                                if(!designPreferences.getBoolean("approved_palette_adopted",false))
                                    designPreferences.edit().putBoolean("approved_palette_adopted",true).apply()
                                lastSaved = snapshot
                                val readSnapshot=androidx.compose.runtime.snapshots.Snapshot.takeSnapshot()
                                try {
                                    readSnapshot.enter {
                                        com.turni.calendario.widget.WidgetUpdateManager.notifyWidgetsChanged(appContext)
                                        com.turni.calendario.alarm.ShiftAlarmScheduler.scheduleNextAlarm(appContext)
                                    }
                                } finally { readSnapshot.dispose() }
                            } catch (error: Exception) {
                                if (stream != null) atomic.failWrite(stream)
                                Log.e("TurniSyncStorage", "Atomic save failed; last valid database preserved", error)
                            }
                        }
                    }
                }
        }
    }

    /** First-run completion waits for the ordinary atomic autosave rather than racing it. */
    suspend fun awaitCurrentSave() {
        check(!persistenceBlocked) { "Ripristina prima una copia valida dei dati locali." }
        val expected=DatabaseSnapshot.capture()
        withTimeout(8000) { while(lastSaved!=expected) delay(40) }
    }

    /** Explicit, validated user restore may replace an unreadable local file. */
    fun allowPersistenceAfterRestore() { persistenceBlocked = false; loadError = null }

    /** Block autosave after a wipe that keeps local backups so startup auto-restore runs cleanly. */
    fun blockPersistenceForPendingRestore() {
        saveGeneration++
        persistenceBlocked = true
        lastSaved = null
    }

    /** Cancel any in-flight autosave generation before clearing files on disk. */
    fun bumpSaveGeneration() {
        saveGeneration++
        lastSaved = null
    }
}
