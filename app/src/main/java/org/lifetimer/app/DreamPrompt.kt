package org.lifetimer.app

internal const val promptExcerptLimit=400

internal fun appendPrompt(note:String,preview:String):String {
    val block="绘图提示词\n$preview"
    if (note.endsWith(block)) return note
    return if (note.isEmpty()) block else "$note\n\n$block"
}

private fun String.excerpt():String {
    val text=trim()
    if(text.length<=promptExcerptLimit || text.codePointCount(0,text.length)<=promptExcerptLimit) return text
    return text.substring(0,text.offsetByCodePoints(0,promptExcerptLimit))+"…"
}

internal fun dreamPrompt(title:String,scene:String,style:String,orientation:String,diary:(()->String)?=null):String = buildString {
    val subject=title.excerpt().ifEmpty { "未来生活的一刻" }
    append("请以「$subject」为主题，画一幅想象中的未来生活插画。\n")
    if(scene.isNotBlank()) append("场景描述：${scene.excerpt()}\n")
    diary?.invoke()?.excerpt()?.takeIf { it.isNotEmpty() }?.let { append("未来日记（想象）：$it\n") }
    append(if(style=="极简") "采用极简画风，以简洁色块勾勒主体，保留充足留白。" else "采用手绘画风，用细腻的铅笔线条与轻透的水彩表现光影。")
    append(if(orientation=="竖屏") "使用竖屏构图，让视线从近景向上延伸。" else "使用横屏构图，让视线从主体自然延伸至两侧远景。")
    append("画面安静而明亮，不添加文字或水印。")
}
