package com.fly.comfymobile.net

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.cert.X509Certificate
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/**
 * 极简 HTTP 客户端：只依赖 JDK 自带的 HttpURLConnection 和 Android 内置的 org.json，
 * 不额外引入 OkHttp / Retrofit，保持包小、构建快。
 */
object Api {

    data class Resp(val code: Int, val body: String) {
        val ok: Boolean get() = code in 200..299
        fun json(): JSONObject? = try {
            JSONObject(body)
        } catch (e: Exception) {
            null
        }
    }

    fun get(
        base: String, path: String, token: String,
        timeoutMs: Int = 10000, insecure: Boolean = true
    ): Resp = request(base, path, token, null, timeoutMs, insecure)

    fun post(
        base: String, path: String, token: String, payload: String,
        timeoutMs: Int = 60000, insecure: Boolean = true
    ): Resp = request(base, path, token, payload, timeoutMs, insecure)

    /** 取二进制（图片） */
    fun raw(
        base: String, path: String, token: String,
        timeoutMs: Int = 20000, insecure: Boolean = true
    ): ByteArray? {
        var conn: HttpURLConnection? = null
        return try {
            val url = URL(base.trimEnd('/') + path)
            conn = url.openConnection() as HttpURLConnection
            if (insecure && url.protocol == "https" && conn is HttpsURLConnection) {
                conn.sslSocketFactory = looseFactory
                conn.hostnameVerifier = anyHost
            }
            conn.connectTimeout = timeoutMs
            conn.readTimeout = timeoutMs
            conn.setRequestProperty("Authorization", "Bearer $token")
            if (conn.responseCode !in 200..299) null
            else conn.inputStream.use { it.readBytes() }
        } catch (e: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    /** 边下边报告进度（0..1；未知长度时给 -1f） */
    fun rawProgress(
        base: String, path: String, token: String,
        timeoutMs: Int = 20000, insecure: Boolean = true,
        onProgress: (Float) -> Unit
    ): ByteArray? {
        var conn: HttpURLConnection? = null
        return try {
            val url = URL(base.trimEnd('/') + path)
            conn = url.openConnection() as HttpURLConnection
            if (insecure && url.protocol == "https" && conn is HttpsURLConnection) {
                conn.sslSocketFactory = looseFactory
                conn.hostnameVerifier = anyHost
            }
            conn.connectTimeout = timeoutMs
            conn.readTimeout = timeoutMs
            conn.setRequestProperty("Authorization", "Bearer $token")
            if (conn.responseCode !in 200..299) return null
            val total = conn.contentLengthLong
            val buf = ByteArray(16 * 1024)
            val out = java.io.ByteArrayOutputStream(total.coerceAtLeast(0).toInt().coerceAtMost(1 shl 24))
            conn.inputStream.use { input ->
                var read: Int
                var done = 0L
                onProgress(if (total > 0) 0f else -1f)
                while (input.read(buf).also { read = it } > 0) {
                    out.write(buf, 0, read)
                    done += read
                    if (total > 0) onProgress((done.toFloat() / total).coerceIn(0f, 1f))
                }
            }
            out.toByteArray()
        } catch (e: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    /** 允许自签名证书（Caddy 内部 CA 场景） */
    private val trustAll: TrustManager = object : X509TrustManager {
        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }

    private val looseFactory by lazy {
        SSLContext.getInstance("TLS").apply {
            init(null, arrayOf(trustAll), java.security.SecureRandom())
        }.socketFactory
    }

    private val anyHost = HostnameVerifier { _, _ -> true }

    private fun request(
        base: String,
        path: String,
        token: String,
        payload: String?,
        timeoutMs: Int,
        insecure: Boolean = true
    ): Resp {
        var conn: HttpURLConnection? = null
        return try {
            val url = URL(base.trimEnd('/') + path)
            conn = url.openConnection() as HttpURLConnection
            if (insecure && url.protocol == "https" && conn is HttpsURLConnection) {
                conn.sslSocketFactory = looseFactory
                conn.hostnameVerifier = anyHost
            }
            conn.connectTimeout = timeoutMs
            conn.readTimeout = timeoutMs
            conn.requestMethod = if (payload == null) "GET" else "POST"
            conn.setRequestProperty("Authorization", "Bearer $token")
            conn.setRequestProperty("Accept", "application/json")
            if (payload != null) {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            Resp(code, text)
        } catch (e: Exception) {
            Resp(-1, e.message ?: "网络错误")
        } finally {
            conn?.disconnect()
        }
    }
}
