package org.lifetimer.frame

import android.graphics.Bitmap
import android.graphics.BitmapFactory

internal class FramePhoto(val sha: String, val bitmap: Bitmap) {
    companion object {
        fun decode(photo: FrameReply.Photo): FramePhoto {
            val bytes = photo.bytes
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            require(bounds.outMimeType == "image/png" && bounds.outWidth in 1..2048 && bounds.outHeight in 1..2048)
            val bitmap = requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size))
            require(bitmap.width == bounds.outWidth && bitmap.height == bounds.outHeight)
            return FramePhoto(photo.sha, bitmap)
        }
    }
}
