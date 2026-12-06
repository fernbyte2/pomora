package io.github.fernbyte2.pomora.ui.about

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class LicenseTextFormattingTest {

    @Test
    fun `hard wrapped prose is reflowed into one line`() {
        val raw = """
            "This License" refers to version 3 of the GNU Affero General Public License.

            "Copyright" also means copyright-like laws that apply to other kinds of
            works, such as semiconductor masks.
        """.trimIndent()

        val blocks = raw.toDisplayParagraphs()

        assertEquals(2, blocks.size)
        assertEquals(
            "\"Copyright\" also means copyright-like laws that apply to other kinds of " +
                "works, such as semiconductor masks.",
            blocks[1],
        )
        assertFalse(blocks[1].contains('\n'))
    }

    @Test
    fun `indented body clauses are reflowed too`() {
        val raw = """
            Some clause that sets up the list:

                a) The work must carry prominent notices stating that you modified
                it, and giving a relevant date.

                b) The work must carry prominent notices stating that it is
                released under this License.
        """.trimIndent()

        val blocks = raw.toDisplayParagraphs()

        assertEquals(3, blocks.size)
        assertEquals(
            "a) The work must carry prominent notices stating that you modified it, " +
                "and giving a relevant date.",
            blocks[1],
        )
        assertFalse(blocks[1].contains('\n'))
    }

    @Test
    fun `appendix notice template is reflowed as well`() {
        // 原文是 70 列的硬换行，手机竖屏远窄于此；保留换行只会让每行先自然折、
        // 再额外断一次。声明模板是给人复制到源码头部的说明文字，流式重排更好读。
        val raw = """
            How to Apply These Terms to Your New Programs

                This program is free software: you can redistribute it and/or modify
                it under the terms of the GNU Affero General Public License as published by
                the Free Software Foundation, either version 3 of the License, or
                (at your option) any later version.
        """.trimIndent()

        val blocks = raw.toDisplayParagraphs()

        assertEquals(2, blocks.size)
        assertEquals(
            "This program is free software: you can redistribute it and/or modify it " +
                "under the terms of the GNU Affero General Public License as published " +
                "by the Free Software Foundation, either version 3 of the License, or " +
                "(at your option) any later version.",
            blocks[1],
        )
        assertFalse(blocks[1].contains('\n'))
    }

    @Test
    fun `consecutive spaces inside prose collapse to one`() {
        val raw = "License.  Each licensee is addressed as \"you\".  \"Licensees\" and"

        assertEquals(
            "License. Each licensee is addressed as \"you\". \"Licensees\" and",
            raw.toDisplayParagraphs().single(),
        )
    }

    @Test
    fun `blank line count does not leak into paragraphs`() {
        val raw = "first\n\n\n\nsecond\n\n"

        assertEquals(listOf("first", "second"), raw.toDisplayParagraphs())
    }

    @Test
    fun `no characters other than whitespace are changed`() {
        val raw = """
            The licenses for most software and other practical works are designed
            to take away your freedom to share and change the works.  By contrast,
            our General Public Licenses are intended to guarantee your freedom to
            share and change all versions of a program--to make sure it remains free
            software for all its users.
        """.trimIndent()

        val collapsed = raw.toDisplayParagraphs().single()

        // 去掉所有空白后必须与原文完全一致 —— 重排只动空白，不动内容。
        assertEquals(raw.filterNot { it.isWhitespace() }, collapsed.filterNot { it.isWhitespace() })
    }
}
