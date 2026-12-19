package com.xingbaogu.core.ui.astro

import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/**
 * 归一化星点（x、y ∈ 0..1）。[magnitude] 越大越亮；[twinkle] 为闪烁相位偏移。
 */
data class Star(
    val x: Float,
    val y: Float,
    val magnitude: Float,
    val twinkle: Float,
)

object StarField {

    /** 固定种子生成星点。亮星少、暗星多，近似真实星等分布（幂次 3）。 */
    fun generate(seed: Int, count: Int): List<Star> {
        val rnd = Random(seed)
        return List(count.coerceAtLeast(0)) {
            val m = rnd.nextFloat()
            Star(
                x = rnd.nextFloat(),
                y = rnd.nextFloat(),
                magnitude = m * m * m,
                twinkle = rnd.nextFloat(),
            )
        }
    }

    /** 闪烁亮度 0.35..1。暗星闪得更明显，亮星稳定，像真实的大气视宁度。 */
    fun brightness(star: Star, phase: Float): Float {
        val wave = sin(2.0 * PI * (phase * 3 + star.twinkle)).toFloat()
        val depth = 0.35f * (1f - star.magnitude)
        return (1f - depth + depth * wave).coerceIn(0.35f, 1f)
    }
}

/**
 * 星座连线（归一化坐标）。原创图形，非真实星座：
 * 「苇」—— 一枝芦苇的抽象，七星，取「杏鲍菇以航」之意。
 */
internal val ReedConstellation: List<Pair<Float, Float>> = listOf(
    0.70f to 0.07f,
    0.74f to 0.13f,
    0.79f to 0.16f,
    0.83f to 0.12f,
    0.86f to 0.19f,
    0.91f to 0.24f,
    0.88f to 0.31f,
)

/** 连线顺序（下标对）：主茎 + 一片苇叶。 */
internal val ReedEdges: List<Pair<Int, Int>> = listOf(
    0 to 1, 1 to 2, 2 to 3, 2 to 4, 4 to 5, 5 to 6,
)
