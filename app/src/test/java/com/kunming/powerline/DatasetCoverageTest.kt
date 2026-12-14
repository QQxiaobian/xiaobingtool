package com.kunming.powerline

import com.kunming.powerline.data.remote.model.DatasetBundleDto
import com.kunming.powerline.data.remote.model.DatasetPointsDto
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1.6.8 契约测试：数据集同步覆盖「除影像图层外的全部图层」。
 *
 * App 共 11 类图层：架空线路、电缆、收藏、起飞点、影像、交叉跨越、视频监控、
 * 护线员、危险点、专题图层、自定义绘制。其中影像图层（照片本体）按产品决定不纳入
 * 数据集同步。本测试用反射确认其余每一类都在同步模型里有对应字段，防止回归。
 */
class DatasetCoverageTest {

    @Test
    fun `数据集顶层覆盖专题图层与线路台账`() {
        val fields = DatasetBundleDto::class.java.declaredFields.map { it.name }
        assertTrue("缺 layers（专题图层）", "layers" in fields)
        assertTrue("缺 ledger（线路+杆塔）", "ledger" in fields)
        assertTrue("缺 points（点位层）", "points" in fields)
    }

    @Test
    fun `点位段覆盖全部非影像图层`() {
        val fields = DatasetPointsDto::class.java.declaredFields.map { it.name }
        // 架空线路/杆塔在 ledger；专题在 layers；影像不纳入。这里核对点位段：
        val expected = listOf(
            "cables",       // 输电电缆图层
            "favorites",    // 收藏点图层
            "takeoffs",     // 无人机起飞点图层
            "crossings",    // 交叉跨越图层
            "cameras",      // 视频监控图层
            "guardians",    // 护线员图层
            "dangerLayers", // 危险点图层（容器）
            "dangers",      // 危险点点位
            "overlays"      // 自定义绘制图层
        )
        expected.forEach { assertTrue("点位段缺图层字段：$it", it in fields) }
    }

    @Test
    fun `影像图层确实不在同步模型内(产品决定)`() {
        val fields = DatasetPointsDto::class.java.declaredFields.map { it.name }
        assertTrue("影像图层按决定不应出现在点位段", "photos" !in fields)
        assertTrue("影像图层按决定不应出现在点位段", "photo" !in fields)
    }
}
