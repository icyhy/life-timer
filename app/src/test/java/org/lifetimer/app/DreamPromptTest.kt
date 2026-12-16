package org.lifetimer.app

import org.junit.Assert.*
import org.junit.Test

class DreamPromptTest {
    @Test fun explicitNoteAppendPreservesTheOriginalAndIgnoresRepeatTap() {
        val original="素材来自我的手绘  \n"
        val combined=appendPrompt(original,"日落")
        assertEquals(original+"\n\n绘图提示词\n日落",combined)
        assertEquals(combined,appendPrompt(combined,"日落"))
        assertEquals("绘图提示词\n日落",appendPrompt("","日落"))
    }

    @Test fun previewReflectsCurrentInputsAndComposition() {
        for(style in listOf("手绘","极简")) for(orientation in listOf("横屏","竖屏")) {
            val prompt=dreamPrompt(" 山间小屋 "," 屋前的梅花 ",style,orientation)
            for(detail in listOf("「山间小屋」","场景描述：屋前的梅花",style,orientation))
                assertTrue(detail in prompt)
        }
    }

    @Test fun diaryIsAbsentByDefaultAndOnlyIncludedAsImagination() {
        val secret="只写在日记里的私语"
        fun preview(diary:(()->String)?=null)=dreamPrompt("","  ","手绘","横屏",diary)
        val privatePreview=preview()
        assertFalse(secret in privatePreview)
        assertFalse("未来日记" in privatePreview)
        assertFalse("场景描述" in privatePreview)
        assertTrue("未来生活的一刻" in privatePreview)
        assertTrue("未来日记（想象）：$secret" in preview { secret })
        assertEquals(privatePreview,preview { " \n " })
        assertEquals(privatePreview,preview(null))
    }

    @Test fun longInputsAreExcerptedWithoutSplittingEmoji() {
        val prefix="🌙".repeat(promptExcerptLimit)
        val original=prefix+"不应复制的尾段"
        val preview=dreamPrompt(original,original,"手绘","横屏") { original }
        assertEquals(3,preview.split(prefix+"…").size-1)
        assertFalse("尾段" in preview)
    }
}
