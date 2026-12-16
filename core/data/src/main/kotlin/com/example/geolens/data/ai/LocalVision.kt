package com.example.geolens.data.ai

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.example.geolens.data.evolution.LocalEvolutionCatalog
import com.example.geolens.data.media.DraftMedia
import com.example.geolens.domain.*
import com.example.geolens.domain.evolution.Evolution
import com.example.geolens.domain.observation.*
import com.example.geolens.domain.observation.ObservationCategory.*
import java.nio.FloatBuffer
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class DeviceObservation(val analysis: Analysis, val evolution: Evolution? = null)
fun interface DeviceRecognizer {
    suspend fun recognize(id: RecordId): Outcome<DeviceObservation>
}

/** One CPU session per process. Do not initialize native code for samples or online requests. */
class LocalVision(context: Context, private val media: DraftMedia, private val catalog: LocalEvolutionCatalog) : DeviceRecognizer {
    private val assets = context.applicationContext.assets
    private val lock = Mutex()
    private val environment by lazy { OrtEnvironment.getEnvironment() }
    private val model by lazy {
        OrtSession.SessionOptions().use { options ->
            options.setIntraOpNumThreads(2)
            options.setInterOpNumThreads(1)
            val bytes = assets.open("vision/nature.onnx").use { it.readBytes() }
            environment.createSession(bytes, options)
        }
    }

    override suspend fun recognize(id: RecordId): Outcome<DeviceObservation> = withContext(Dispatchers.Default) {
        val file = when (val found = media.findDraft(id)) {
            is Outcome.Error -> return@withContext found
            is Outcome.Success -> found.value
        }
        try {
            lock.withLock {
                val photo = BitmapFactory.decodeFile(file.path) ?: return@withLock Outcome.Error(Failure.INVALID_IMAGE)
                val pixels = try { crop(photo) } finally { photo.recycle() }
                val rgb = FloatArray(3 * pixels.size)
                val mean = floatArrayOf(.48145466f, .4578275f, .40821073f)
                val std = floatArrayOf(.26862954f, .26130258f, .27577711f)
                for (channel in 0..2) for (i in pixels.indices) {
                    val byte = (pixels[i] shr (16 - 8 * channel)) and 255
                    rgb[channel * pixels.size + i] = (byte / 255f - mean[channel]) / std[channel]
                }
                ensureActive()
                val scores = OnnxTensor.createTensor(environment, FloatBuffer.wrap(rgb), longArrayOf(1,3,224,224)).use { tensor ->
                    model.run(mapOf("pixel_values" to tensor)).use { (it[0].value as Array<*>)[0] as FloatArray }
                }
                ensureActive()
                val match = FieldLabels.classify(scores)
                val analysis = match.first.copy(clues = match.first.clues + PhotoEvidence.describe(pixels, 224))
                val timeline = match.second?.let { fieldSequence(analysis, it, catalog.facts()) }
                Outcome.Success(DeviceObservation(analysis.copy(timelineEligible = timeline != null), timeline))
            }
        } catch (cancel: CancellationException) { throw cancel }
        catch (_: LinkageError) { Outcome.Error(Failure.LOCAL_MODEL) }
        catch (_: Exception) { Outcome.Error(Failure.LOCAL_MODEL) }
    }

    private fun crop(photo: Bitmap): IntArray {
        val side = minOf(photo.width, photo.height)
        val center = Bitmap.createBitmap(photo, (photo.width-side)/2, (photo.height-side)/2, side, side)
        val scaled = Bitmap.createScaledBitmap(center, 224, 224, true)
        if (center !== photo && center !== scaled) center.recycle()
        val pixels = IntArray(224 * 224)
        scaled.getPixels(pixels, 0, 224, 0, 0, 224, 224)
        if (scaled !== photo) scaled.recycle()
        return pixels
    }
}

internal object FieldLabels {
    private data class Subject(val label: String, val category: ObservationCategory, val hint: String, val scene: String? = null)
    // Same order as specs/006-discovery/export.py. Remaining prompts are rejection classes.
    private val subjects = listOf(
        Subject("河流峡谷", LANDFORM, "沿着河道看，两侧谷壁的层纹能接上吗？", "river-valley"),
        Subject("台地边缘", LANDFORM, "把顶部轮廓和陡坡一起拍进画面，看看坡度在哪里改变。", "plateau-edge"),
        Subject("雪山", LANDFORM, "看看山脊两侧的积雪边界是否一样高。"),
        Subject("山地湖泊", LANDFORM, "沿岸线观察山坡与水面相接的形状。"),
        Subject("瀑布", LANDFORM, "从远处观察水流越过岩壁的位置。", "falls"),
        Subject("海滩", LANDFORM, "观察潮线附近沙粒的颜色变化。"),
        Subject("沙丘", LANDFORM, "对比沙脊两侧的坡度和波纹。"),
        Subject("疑似火山地貌", LANDFORM, "记录山顶轮廓和周边地形，仅凭外形无法确定成因。"),
        Subject("林地", PLANT, "想辨认树种，可以再拍一张叶片和树皮的近景。"),
        Subject("蕨类植物", PLANT, "观察小叶排列与叶背的斑点。"),
        Subject("植物叶片", PLANT, "拍清叶缘、叶脉和叶柄与枝条的连接处。"),
        Subject("开花植物", PLANT, "数一数花瓣，再拍一张带叶片的全株。"),
        Subject("松果类球果", PLANT, "观察鳞片的排列和开合状态。"),
        Subject("仙人掌类植物", PLANT, "从远处观察茎的轮廓与刺座排列。"),
        Subject("苔藓覆盖物", PLANT, "观察绿色覆盖物的边缘和细小枝叶。"),
        Subject("树干与树皮", PLANT, "观察树皮纹路，补拍树冠和叶片。"),
        Subject("层状岩石", ROCK, "观察层纹的方向和连续性，补拍包含周围岩层的全景。", "layers"),
        Subject("石块或卵石", ROCK, "看看边角是否圆滑，补拍清晰的颗粒细节。"),
        Subject("矿物晶体", ROCK, "换个角度看晶面与反光，颜色不足以辨别矿种。"),
        Subject("疑似菊石化石", FOSSIL, "观察螺旋纹与分隔线，记录原地周围岩层。"),
        Subject("疑似化石", FOSSIL, "补拍纹理和周围基岩，保留原地状态。"),
        Subject("草地", PLANT, "选一株拍清叶片与花序。"),
        Subject("河谷", LANDFORM, "沿河道观察两侧的坡面和谷底宽度。", "river-valley"),
        Subject("岩壁", LANDFORM, "从远处拍下坡顶与坡脚，对照层纹。", "cliff")
    )

    fun classify(scores: FloatArray): Pair<Analysis, String?> {
        require(scores.size == 46 && scores.all { it.isFinite() })
        val order = scores.indices.sortedByDescending { scores[it] }
        val first = order[0]
        val margin = scores[first] - scores[order[1]]
        // Similarities are not probabilities. Abstain on poor separation or unrelated subjects.
        val subject = subjects.getOrNull(first)?.takeIf { scores[first] >= .35f && margin >= .006f }
            ?: return Analysis(UNKNOWN, "还看不清主体", listOf("画面中央没有足够明确的自然类别匹配。"),
                emptyList(), "可能是主体太小、类别相似，或超出了本机模型的识别范围。",
                "让一个主体占据画面中央，换个角度再拍一次。", false, Source.LOCAL) to null
        val other = subjects.getOrNull(order[1])?.takeIf { margin < .025f }
        val caveat = when {
            other != null -> "也可能是${other.label}，建议换角度确认。"
            subject.category == FOSSIL -> "纹理也可能自然形成，需专业鉴定。"
            subject.category == LANDFORM -> "仅凭照片无法确定地点、年代与成因。"
            else -> "仅作外观初筛，无法确定具体种类。"
        }
        val scene = subject.scene?.takeIf { margin >= .018f }
        val reason = "本机模型将照片中央的方形区域与预设类别比较，最接近「${subject.label}」。"
        return Analysis(subject.category, subject.label, listOf(reason),
            listOf(Candidate(subject.label, subject.hint)), caveat, subject.hint, scene != null, Source.LOCAL) to scene
    }
}
