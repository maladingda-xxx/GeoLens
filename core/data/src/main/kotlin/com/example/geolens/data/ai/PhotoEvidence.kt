package com.example.geolens.data.ai

import com.example.geolens.domain.Source
import com.example.geolens.domain.evolution.*
import com.example.geolens.domain.observation.Analysis
import kotlin.math.abs

/** Descriptive statistics only. Pixel colour and edges are not diagnoses. */
internal object PhotoEvidence {
    fun describe(pixels: IntArray, width: Int): List<String> {
        require(width > 1 && pixels.size % width == 0 && pixels.size > width)
        val names = listOf("暗色", "浅白", "灰色", "红褐", "黄褐", "绿色", "青色", "蓝色", "紫红")
        val counts = IntArray(names.size)
        val grey = IntArray(pixels.size)
        var across = 0L
        var down = 0L
        pixels.forEachIndexed { i, rgb ->
            val r = rgb shr 16 and 255
            val g = rgb shr 8 and 255
            val b = rgb and 255
            val max = maxOf(r, g, b)
            val delta = max - minOf(r, g, b)
            val hue = when {
                delta == 0 -> 0
                r == max -> (360 + (g-b)*60/delta) % 360
                g == max -> 120 + (b-r)*60/delta
                else -> 240 + (r-g)*60/delta
            }
            val bin = when {
                max < 52 -> 0
                delta < 23 -> if (max > 203) 1 else 2
                hue < 25 || hue >= 345 -> 3
                hue < 69 -> 4
                hue < 160 -> 5
                hue < 195 -> 6
                hue < 260 -> 7
                else -> 8
            }
            counts[bin]++
            grey[i] = (r*299 + g*587 + b*114) / 1000
            if (i % width > 0) across += abs(grey[i] - grey[i-1])
            if (i >= width) down += abs(grey[i] - grey[i-width])
        }
        val colors = counts.indices.sortedByDescending { counts[it] }.take(2)
            .filter { counts[it]*20 >= pixels.size }
            .joinToString("、") { "${names[it]}约 ${counts[it]*100/pixels.size}%" }
        val detail = when {
            across + down < pixels.size * 4L -> "画面明暗变化较少，细节有限。"
            across > down * 1.4 -> "左右相邻像素的明暗变化更明显，可留意纵向边缘。"
            down > across * 1.4 -> "上下相邻像素的明暗变化更明显，可留意横向边缘。"
            else -> "横向和纵向都有明暗变化，没有突出方向。"
        }
        return listOf("取景框内的像素色调占比为$colors。光线与背景也会影响颜色。", detail)
    }
}

internal fun fieldSequence(analysis: Analysis, kind: String, catalog: ReviewedFacts): Evolution? {
    val stages = mutableListOf<Stage>()
    fun add(name: String, cue: SceneCue, note: String, id: String? = null) {
        stages += Stage(stages.size, name, cue, null, note, listOfNotNull(catalog.byId[id]))
    }
    if (kind in setOf("layers", "plateau-edge", "river-valley")) {
        add("沉积物累积", SceneCue.DEPOSITION, "如果出露的岩层来自沉积，颗粒可能先在低处逐层堆积。", "strata.superposition")
    }
    if (kind == "layers") {
        add("埋藏与固结", SceneCue.STATIC, "假如这些条带确实是沉积层，压实和胶结可能使松散颗粒固结。", "rock.sedimentary")
    } else {
        add("地表形成高差", SceneCue.LIFT, "地形高差可能与地壳运动有关，还需要区域资料判断。", "tectonic.plates")
    }
    when (kind) {
        "river-valley" -> add("河道下切", SceneCue.EROSION, "若谷底有河道，流水可能搬走碎屑，使谷地逐渐加深。", "uplift.erosion")
        "plateau-edge", "cliff" -> add("崖缘退缩", SceneCue.EROSION, "风化与侵蚀可能使崖壁后退。可以比较崖顶与崖脚的坡度。", "uplift.erosion")
        "falls" -> add("流水越过陡坎", SceneCue.EROSION, "河床上的高差可能形成跌水，流水继续带走松散物质。", "uplift.erosion")
        "layers" -> add("岩层出露", SceneCue.EROSION, "上覆物质被移走后，下方的岩层可能逐渐露出地表。", "uplift.erosion")
        else -> return null
    }
    add("回到这张照片", SceneCue.PRESENT, analysis.clues.takeLast(2).joinToString("") + analysis.nextObservation)
    return Evolution("${analysis.title}的可能演变", Source.LOCAL, stages).also { require(it.validate(catalog) == null) }
}
