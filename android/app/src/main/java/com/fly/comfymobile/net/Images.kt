package com.fly.comfymobile.net

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.net.URLEncoder

/** 图片加载 + 内存缓存（不引入 Coil/Glide，保持包小） */
object Images {

    /** 按字节计的内存缓存（48MB）：比按张数算更稳，系统内存紧张时也不会留下几百张图 */
    private val cache = object : LruCache<String, Bitmap>(48 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    suspend fun load(
        base: String,
        token: String,
        insecure: Boolean,
        path: String,
        thumb: Int? = null,
        onProgress: ((Float) -> Unit)? = null
    ): Bitmap? = withContext(Dispatchers.IO) {
        val key = "$base|${thumb ?: 0}|$path"
        cache.get(key)?.let { return@withContext it }

        val enc = URLEncoder.encode(path, "UTF-8").replace("+", "%20")
        val api = if (thumb != null) "/api/v1/thumb?p=$enc&s=$thumb" else "/api/v1/image?p=$enc"
        val bytes = (if (onProgress == null)
            Api.raw(base, api, token, 25000, insecure)
        else
            Api.rawProgress(base, api, token, 45000, insecure) { onProgress(it) })
            ?: return@withContext null

        val opts = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        var sample = 1
        val target = thumb ?: 1600
        if (opts.outWidth > 0) {
            while (opts.outWidth / (sample * 2) >= target) sample *= 2
        }
        val real = BitmapFactory.Options().apply { inSampleSize = sample }
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, real)
        if (bmp != null) cache.put(key, bmp)
        bmp
    }

    /** 并发闸门：最多同时下载/解码 4 张，既不打满 CPU 又避免慢图堵死整屏 */
    private val imageGate = kotlinx.coroutines.sync.Semaphore(4)

    /** 磁盘缓存目录（由 App 启动时注入） */
    var cacheDir: java.io.File? = null

    /** 带磁盘缓存的接口图（标签示例图等），命中后零流量 */
    suspend fun loadApiCached(
        base: String,
        token: String,
        insecure: Boolean,
        apiPath: String,
        target: Int = 180
    ): Bitmap? = coroutineScope {
        imageGate.withPermit {
            loadApiCachedInner(base, token, insecure, apiPath, target)
        }
    }

    private suspend fun loadApiCachedInner(
        base: String,
        token: String,
        insecure: Boolean,
        apiPath: String,
        target: Int = 180
    ): Bitmap? = withContext(Dispatchers.IO) {
        val memKey = "api|$apiPath"
        cache.get(memKey)?.let { return@withContext it }
        val dir = cacheDir?.let {
            java.io.File(it, "tagimg2").apply { mkdirs() }
        }
        val fname = Integer.toHexString(apiPath.hashCode()) + "_" + apiPath.length + ".img"
        val file = dir?.let { java.io.File(it, fname) }
        var bytes: ByteArray? = null
        if (file != null && file.isFile && file.length() > 0) {
            bytes = try { file.readBytes() } catch (e: Exception) { null }
        }
        if (bytes == null) {
            val fetched = Api.raw(base, apiPath, token, 25000, insecure)
            if (fetched != null && fetched.size > 128) {
                val probe = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(fetched, 0, fetched.size, probe)
                if (probe.outWidth > 0) {
                    bytes = fetched
                    if (file != null) {
                        try { file.writeBytes(fetched) } catch (e: Exception) { }
                    }
                }
            }
        }
        if (bytes == null || bytes.isEmpty()) return@withContext null
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        if (opts.outWidth <= 0 || opts.outHeight <= 0) {
            // 不是有效图片（早期缓存的坏数据）：删掉，下次重新拉
            try { file?.delete() } catch (e: Exception) { }
            return@withContext null
        }
        var sample = 1
        while (opts.outWidth / (sample * 2) >= target) sample *= 2
        val bmp = BitmapFactory.decodeByteArray(
            bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample }
        )
        if (bmp != null) cache.put(memKey, bmp)
        bmp
    }

    /** 取原图字节（不解码，保存时用，保证无损） */
    suspend fun fetchBytes(
        base: String, token: String, insecure: Boolean, path: String,
        onProgress: ((Float) -> Unit)? = null
    ): ByteArray? = withContext(Dispatchers.IO) {
        val enc = URLEncoder.encode(path, "UTF-8").replace("+", "%20")
        val api = "/api/v1/image?p=$enc"
        if (onProgress == null) Api.raw(base, api, token, 45000, insecure)
        else Api.rawProgress(base, api, token, 45000, insecure) { onProgress(it) }
    }

    /** 全分辨率解码（仅在像素数不超过预算时），超出返回 null */
    suspend fun loadFull(
        base: String, token: String, insecure: Boolean, path: String,
        maxPixels: Long = 24_000_000L
    ): Bitmap? = withContext(Dispatchers.IO) {
        val key = "$base|full|$path"
        cache.get(key)?.let { return@withContext it }
        val bytes = fetchBytes(base, token, insecure, path) ?: return@withContext null
        val probe = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, probe)
        val px = probe.outWidth.toLong() * probe.outHeight.toLong()
        if (probe.outWidth <= 0 || px > maxPixels) return@withContext null
        val real = BitmapFactory.Options().apply {
            inSampleSize = 1
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, real)
        if (bmp != null) cache.put(key, bmp)
        bmp
    }

    /** 直接按网关 API 路径取图（例如 /api/v1/tag-thumb?t=…） */
    suspend fun loadApi(
        base: String,
        token: String,
        insecure: Boolean,
        apiPath: String,
        target: Int = 180
    ): Bitmap? = withContext(Dispatchers.IO) {
        val key = "api|$apiPath"
        cache.get(key)?.let { return@withContext it }
        val bytes = Api.raw(base, apiPath, token, 20000, insecure) ?: return@withContext null
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        var sample = 1
        if (opts.outWidth > 0) {
            while (opts.outWidth / (sample * 2) >= target) sample *= 2
        }
        val bmp = BitmapFactory.decodeByteArray(
            bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample }
        )
        if (bmp != null) cache.put(key, bmp)
        bmp
    }

    fun clear() = cache.evictAll()

    fun diskCacheBytes(): Long {
        val dir = cacheDir?.let { java.io.File(it, "tagimg2") } ?: return 0L
        if (!dir.isDirectory) return 0L
        return dir.listFiles()?.sumOf { if (it.isFile) it.length() else 0L } ?: 0L
    }

    fun clearAllCaches() {
        cache.evictAll()
        val dir = cacheDir?.let { java.io.File(it, "tagimg2") } ?: return
        if (dir.isDirectory) {
            dir.listFiles()?.forEach { try { it.delete() } catch (_: Exception) {} }
        }
    }
}
