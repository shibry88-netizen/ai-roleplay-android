package com.airoleplay.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.File
import java.io.FileOutputStream

object ImageStore {
    fun import(context: Context, uri: Uri): String? {
        return try {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            while (bounds.outWidth / sample > 1080 || bounds.outHeight / sample > 1080) sample *= 2
            val bmp = BitmapFactory.decodeByteArray(
                bytes, 0, bytes.size,
                BitmapFactory.Options().apply { inSampleSize = sample }
            ) ?: return null
            val dir = File(context.filesDir, "avatars").apply { mkdirs() }
            val file = File(dir, "a_${System.currentTimeMillis()}.jpg")
            FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.JPEG, 88, it) }
            bmp.recycle()
            file.absolutePath
        } catch (t: Throwable) {
            null
        }
    }

    /** 从云端恢复头像：按角色 id 命名，重复恢复会覆盖同一张。 */
    fun saveAvatar(context: Context, charId: String, bytes: ByteArray): String? {
        if (bytes.isEmpty()) return null
        return try {
            val dir = File(context.filesDir, "avatars").apply { mkdirs() }
            val safe = charId.filter { it.isLetterOrDigit() || it == '-' || it == '_' }
            val file = File(dir, "r_$safe.jpg")
            FileOutputStream(file).use { it.write(bytes) }
            file.absolutePath
        } catch (t: Throwable) {
            null
        }
    }

    /** 角色卡 PNG 直接当头像存下来（保留原图，不二次压缩）。 */
    fun saveCardAvatar(context: Context, png: ByteArray): String? {
        if (png.isEmpty()) return null
        return try {
            val dir = File(context.filesDir, "avatars").apply { mkdirs() }
            val file = File(dir, "a_${System.currentTimeMillis()}.png")
            FileOutputStream(file).use { it.write(png) }
            file.absolutePath
        } catch (t: Throwable) {
            null
        }
    }

    /**
     * 存一张模型生成的画面。手机屏幕用不到原图，压到 1440 以内既省空间又不糊。
     * 解不出来说明上游返回的不是图片（常见于网关把错误页当 200 返回），这里返回 null 让上层报错。
     */
    fun saveImage(context: Context, bytes: ByteArray): String? {
        if (bytes.isEmpty()) return null
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (bounds.outWidth / sample > 1440 || bounds.outHeight / sample > 1440) sample *= 2
            val bmp = BitmapFactory.decodeByteArray(
                bytes, 0, bytes.size,
                BitmapFactory.Options().apply { inSampleSize = sample }
            ) ?: return null
            val dir = File(context.filesDir, "images").apply { mkdirs() }
            val file = File(dir, "i_${System.currentTimeMillis()}.jpg")
            FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            bmp.recycle()
            file.absolutePath
        } catch (t: Throwable) {
            null
        }
    }
}
