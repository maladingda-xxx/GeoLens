package com.example.geolens.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.example.geolens.domain.observation.Analysis
import com.example.geolens.domain.observation.QuestionTurn
import com.example.geolens.domain.Source
import com.example.geolens.domain.observation.ObservationCategory
import com.example.geolens.domain.evolution.FactRef
import com.example.geolens.ui.theme.*

@Composable
fun Report(result: Analysis, actions: @Composable () -> Unit = {}) {
    var expanded by remember(result) { mutableStateOf(false) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Kicker(result.category.label)
        SourceBadge(result.source)
    }
    Text(result.title, style = type.headlineMedium, modifier = Modifier.semantics { heading() })
    val local = result.source == Source.LOCAL
    val demo = result.source == Source.MOCK
    if (demo) Note("固定科普样例，未对照片进行鉴定。")
    else Note(result.uncertainty)
    actions()
    if (local) {
        Heading("下一步观察")
        Text(result.nextObservation)
    }
    Note("仅供观察参考，请勿据此食用、采样或判断户外安全。")
    HorizontalDivider()
    Link(if (expanded) "收起判断依据" else "查看判断依据", { expanded = !expanded },
        if (expanded) Mark.Down else Mark.Next)
    if (expanded) {
        Heading(if (local) "照片线索与识别范围" else "可见线索")
        result.clues.forEach { clue -> Text(clue) }
        if (!local) {
            Heading("可能的解释")
            if (result.candidates.isEmpty()) Note("线索还不够，暂时无法判断。")
            result.candidates.forEach {
                Text(it.label, style = type.titleMedium, color = palette.primary)
                Text(it.reason)
            }
            if (demo) Note(result.uncertainty)
            Heading("下一步观察")
            Text(result.nextObservation)
        }
        if (!demo) Reading(result)
    }
}

@Composable
private fun Reading(result: Analysis) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val browser = androidx.compose.ui.platform.LocalUriHandler.current
    val facts by produceState(emptyList<FactRef>(), result) {
        val catalog = com.example.geolens.data.evolution.LocalEvolutionCatalog(context)
        val query = result.title + result.candidates.joinToString { it.label } + result.clues.joinToString()
        val ids = buildList {
            if ("蕨" in query) add("fern.sori")
            if ("砂岩" in query || "层状岩" in query || "沉积" in query) add("rock.sedimentary")
            if ("花岗" in query || "岩浆" in query || "玄武岩" in query) add("rock.igneous")
            if ("变质" in query || "片麻" in query) add("rock.metamorphic")
            if ("沙丘" in query) add("dune.example")
            if ("峡谷" in query || "河谷" in query) add("river.example")
            if ("岩溶" in query || "喀斯特" in query) add("karst.dissolve")
            if (result.category == ObservationCategory.ROCK) add("rock.types")
            if (result.category == ObservationCategory.FOSSIL) add("fossil.traces")
        }
        if (ids.isNotEmpty()) value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val byId = catalog.facts().byId
            ids.take(2).mapNotNull(byId::get)
        }
    }
    if (facts.isNotEmpty()) {
        Heading("延伸阅读")
        Note("以下资料解释一般原理或其他地点的案例，不能证实本次判断。")
        facts.forEach { fact ->
            Text(fact.statement)
            Link(fact.sourceTitle, { runCatching { browser.openUri(fact.reference) } }, Mark.Next)
        }
    }
}

@Composable
fun Questions(turns: List<QuestionTurn>) {
    turns.forEach { turn ->
        HorizontalDivider()
        Text(turn.question, style = type.titleMedium, color = palette.primary)
        Text(turn.answer)
        Note("仍需留意  ${turn.uncertainty}")
        SourceBadge(turn.source)
    }
}
