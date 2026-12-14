package com.kunming.powerline

import com.kunming.powerline.data.remote.model.ServerFileDto
import com.kunming.powerline.data.remote.model.ServerFileKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1.6.8：服务器危险点 CSV 的识别与排序（供危险点页「从服务器获取」使用）。
 * 这里只测纯 Kotlin 内核，不依赖 Android / 网络。
 */
class ServerDangerCsvTest {

    private fun csv(
        name: String,
        ext: String = "csv",
        kind: String = "",
        dangerDir: Boolean = false
    ) = ServerFileDto(
        id = name, name = name, path = if (dangerDir) "危险点/$name" else name,
        ext = ext, kind = kind, dangerDir = dangerDir
    )

    @Test
    fun `按扩展名识别危险点CSV`() {
        assertTrue(ServerFileKind.isDangerCsv(csv("报告.csv")))
        assertTrue(ServerFileKind.isDangerCsv(csv("报告.CSV", ext = "csv")))
    }

    @Test
    fun `按服务端kind识别危险点CSV`() {
        // 老客户端可能拿不到 ext，仅靠 kind=danger-csv 也应识别
        assertTrue(ServerFileKind.isDangerCsv(csv("report", ext = "", kind = "danger-csv")))
    }

    @Test
    fun `地理文件不算危险点CSV`() {
        listOf("a.kml", "a.geojson", "a.gpx", "a.shp", "a.zip", "a.txt")
            .forEach { assertFalse(it, ServerFileKind.isDangerCsv(csv(it, ext = it.substringAfterLast('.', "")))) }
    }

    @Test
    fun `危险点目录优先排序`() {
        val inDir = csv("松万线.csv", dangerDir = true)
        val root = csv("aaa.csv")
        val vals = listOf(root, inDir).sortedWith(compareBy(ServerFileKind::dangerSortKey))
        assertEquals(inDir.name, vals.first().name)
    }

    @Test
    fun `同类按文件名排序`() {
        val a = csv("a.csv", dangerDir = true)
        val b = csv("b.csv", dangerDir = true)
        val vals = listOf(b, a).sortedWith(compareBy(ServerFileKind::dangerSortKey))
        assertEquals(listOf("a.csv", "b.csv"), vals.map { it.name })
    }

    @Test
    fun `CSV显示标签`() {
        assertEquals("危险点 CSV", ServerFileKind.label("净空报告.csv"))
    }
}
