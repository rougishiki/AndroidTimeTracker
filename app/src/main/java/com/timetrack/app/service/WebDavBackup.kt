package com.timetrack.app.service

import android.util.Base64
import java.net.URI
import javax.net.ssl.HttpsURLConnection

/** A user-selected HTTPS file. Credentials stay in memory for this operation. */
internal class WebDavBackup(address: String, private val user: String, private val password: String) {
    private val uri = URI(address.trim()).also {
        require(it.scheme.equals("https", true) && it.host != null && it.userInfo == null &&
            it.fragment == null && !it.path.isNullOrBlank() && !it.path.endsWith("/")
        ) { "请输入包含文件名的 HTTPS 地址" }
        require(':' !in user) { "用户名不能包含冒号" }
    }

    fun upload(data: String) = request("PUT") { connection ->
        val bytes = data.toByteArray(Charsets.UTF_8)
        require(bytes.size <= BACKUP_MAX_BYTES) { "备份超过 20 MB" }
        connection.doOutput = true
        connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
        connection.setRequestProperty("If-None-Match", "*")
        connection.setFixedLengthStreamingMode(bytes.size)
        connection.outputStream.use { it.write(bytes) }
        check(connection.responseCode != 412) { "该文件已存在，请使用新文件名" }
        requireSuccess(connection)
    }

    fun download(): String = request("GET") { connection ->
        requireSuccess(connection)
        connection.inputStream.use { it.readBackup() }
    }

    private fun requireSuccess(connection: HttpsURLConnection) {
        check(connection.responseCode in 200..299) { "WebDAV 返回 HTTP ${connection.responseCode}" }
    }

    private fun <T> request(method: String, action: (HttpsURLConnection) -> T): T {
        val connection = uri.toURL().openConnection() as HttpsURLConnection
        return try {
            connection.requestMethod = method
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 15_000
            connection.readTimeout = 30_000
            if (user.isNotEmpty()) {
                val token = Base64.encodeToString("$user:$password".toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
                connection.setRequestProperty("Authorization", "Basic $token")
            }
            action(connection)
        } finally {
            connection.disconnect()
        }
    }
}
