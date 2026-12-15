package com.timetrack.app.service

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.timetrack.app.TimeTrackApp
import com.timetrack.app.data.BackupFormat
import com.timetrack.app.data.BackupRepository
import com.timetrack.app.data.TimeTrackDatabase
import com.timetrack.app.util.Exporter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.concurrent.TimeUnit

const val BACKUP_MAX_BYTES = 20 * 1024 * 1024

fun InputStream.readBackup(): String {
    val result = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        val count = read(buffer)
        if (count < 0) break
        require(result.size() + count <= BACKUP_MAX_BYTES) { "备份超过 20 MB" }
        result.write(buffer, 0, count)
    }
    return result.toString(Charsets.UTF_8.name())
}

class BackupService : JobService() {
    private var job: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        val app = application as TimeTrackApp
        val folder = app.preferences.backupFolder ?: return false
        job = CoroutineScope(Dispatchers.IO).launch {
            val retry = try {
                writeFolderBackup(this@BackupService, Uri.parse(folder))
                app.preferences.markBackup(System.currentTimeMillis())
                false
            } catch (e: CancellationException) {
                return@launch
            } catch (e: SecurityException) {
                // The selection was revoked. Wait until the user selects another folder.
                false
            } catch (e: Exception) { true }
            jobFinished(params, retry)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        job?.cancel()
        return true
    }

    companion object {
        private const val JOB_ID = 3301

        fun schedule(context: Context): Boolean {
            val scheduler = context.getSystemService(JobScheduler::class.java)
            val job = JobInfo.Builder(JOB_ID, ComponentName(context, BackupService::class.java))
                .setPeriodic(TimeUnit.DAYS.toMillis(1))
                .setRequiresBatteryNotLow(true)
                .setPersisted(true)
                .build()
            return scheduler.schedule(job) == JobScheduler.RESULT_SUCCESS
        }

        fun cancel(context: Context) = context.getSystemService(JobScheduler::class.java).cancel(JOB_ID)
    }
}

suspend fun writeFolderBackup(context: Context, tree: Uri) {
    val data = BackupRepository(TimeTrackDatabase.get(context)).snapshot()
    val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
    val resolver = context.contentResolver
    val stamp = System.currentTimeMillis()
    val name = Exporter.suggestedFileName("json", stamp)
    val body = BackupFormat.encode(data).toByteArray(Charsets.UTF_8)
    require(body.size <= BACKUP_MAX_BYTES) { "备份超过 20 MB" }
    val file = DocumentsContract.createDocument(resolver, parent, "application/json", name)
        ?: error("无法在所选文件夹创建备份")
    try {
        (resolver.openOutputStream(file, "wt") ?: error("无法写入文件")).use { it.write(body) }
    } catch (e: Exception) {
        runCatching { DocumentsContract.deleteDocument(resolver, file) }
        throw e
    }
}
