package org.lifetimer.app

import android.graphics.BitmapFactory
import java.io.File

internal object RestoreImages {
    fun errors(backup:ReadBackup):List<String> = buildList {
        for((id,photo) in backup.photos) try { check(photo.file) }
        catch(ex:Exception) { add("附件/$id: ${ex.message ?: "照片无效"}") }
    }

    fun check(file:File) {
        val options=BitmapFactory.Options().apply { inJustDecodeBounds=true }
        BitmapFactory.decodeFile(file.path,options)
        require(options.outWidth>0 && options.outHeight>0) { "无法读取图片尺寸" }
        options.inJustDecodeBounds=false; options.inSampleSize=1
        while(maxOf(options.outWidth,options.outHeight)/options.inSampleSize>512) options.inSampleSize*=2
        val bitmap=BitmapFactory.decodeFile(file.path,options) ?: error("无法解码图片")
        bitmap.recycle()
    }
}
