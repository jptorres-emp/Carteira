package app.carteira.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.carteira.dados.AnalisePatrimonio
import app.carteira.dados.ResumoMeses
import app.carteira.dados.VariacaoMes
import kotlin.math.abs

/*
 * O que o cartão «Mês a mês» do Património diz à volta do gráfico: o mês escolhido (quanto mudou, porquê e como está
 * face ao plano) e os últimos 12 meses, um a um.
 */

/** "Março de 2026 · 28 410 € · +612 € no mês (compras menos vendas +446 €, o resto +166 €) · face à meta". */
@Composable
internal fun ResumoDoMes(a: AnalisePatrimonio, mes: String, valorEur: Double?, variacao: VariacaoMes?) {
    val corrente = mes == a.mesAtual
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            maiuscula(mesLongo(mes)) + if (valorEur == null) " (plano)" else if (corrente) ", até agora" else "",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (valorEur == null) return@Column
        if (variacao != null) {
            Text(
                "${Formatos.eurSinal(variacao.variacaoEur)} no mês",
                style = MaterialTheme.typography.headlineSmall.numeros(),
                fontWeight = FontWeight.SemiBold,
                color = corDoSinal(variacao.variacaoEur),
            )
            val reforco = variacao.reforcoEur
            val resto = variacao.restoEur
            TextoPequeno(
                if (reforco != null && resto != null) {
                    "Compras menos vendas ${Formatos.eurSinal(reforco)} · mercado, contas e poupanças ${Formatos.eurSinal(resto)}"
                } else {
                    "O reforço deste mês ainda não está na folha."
                },
            )
        }
        // No mês corrente compara-se com a meta de hoje, a mesma do cartão «Face ao plano».
        val meta = (if (corrente) a.metaHoje else a.metaDe(mes))?.baseEur
        if (meta != null) {
            val dif = valorEur - meta
            TextoPequeno(
                "${Formatos.eur(abs(dif), 0)} ${if (dif >= 0) "acima" else "abaixo"} da meta base" + if (corrente) " para hoje" else "",
                cor = if (dif >= 0) Paleta.verde else Paleta.ambar,
            )
        }
    }
}

/** Quanto mudou em cada um dos últimos 12 meses (tocar escolhe o mês no gráfico) e o que isso soma. */
@Composable
internal fun UltimosMeses(r: ResumoMeses, escolhido: String, aoEscolher: (String) -> Unit) {
    val maximo = r.meses.maxOf { maxOf(it.variacaoEur, 0.0) }
    val minimo = r.meses.minOf { minOf(it.variacaoEur, 0.0) }
    val amplitude = (maximo - minimo).takeIf { it > 0 } ?: 1.0
    val corZero = MaterialTheme.colorScheme.outline
    val fundoAtivo = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
    Text("Quanto mudou em cada mês", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
    Row(Modifier.fillMaxWidth().selectableGroup()) {
        r.meses.forEach { m ->
            val ativo = m.mes == escolhido
            val cor = if (m.variacaoEur >= 0) Paleta.verde else Paleta.vermelho
            Column(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(6.dp))
                    .then(if (ativo) Modifier.background(fundoAtivo) else Modifier)
                    .selectable(selected = ativo, role = Role.RadioButton) { aoEscolher(m.mes) }
                    .semantics { contentDescription = "${maiuscula(mesLongo(m.mes))}: ${Formatos.eurSinal(m.variacaoEur)}" }
                    .padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Canvas(Modifier.fillMaxWidth().height(84.dp)) {
                    val zero = (maximo / amplitude * size.height).toFloat()
                    val topo = ((maximo - maxOf(m.variacaoEur, 0.0)) / amplitude * size.height).toFloat()
                    val fundo = ((maximo - minOf(m.variacaoEur, 0.0)) / amplitude * size.height).toFloat()
                    val largura = size.width * 0.62f
                    drawRoundRect(
                        cor, Offset((size.width - largura) / 2, topo), Size(largura, (fundo - topo).coerceAtLeast(1.dp.toPx())),
                        CornerRadius(3.dp.toPx()),
                    )
                    drawLine(corZero, Offset(0f, zero), Offset(size.width, zero), strokeWidth = 1.dp.toPx())
                }
                Text(
                    mesCurto(m.mes).take(1).uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (ativo) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (ativo) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
    Text(
        "Subiu em ${r.aSubir} de ${r.meses.size} meses (com o deste até agora), em média ${Formatos.eurSinal(r.mediaEur)} por mês.",
        style = MaterialTheme.typography.bodyMedium,
    )
    val reforcos = r.reforcosEur
    val resto = r.restoEur
    LinhaValor("Total em ${r.meses.size} meses", Formatos.eurSinal(r.totalEur), destaque = true)
    if (reforcos != null && resto != null) {
        LinhaValor("Compras menos vendas", Formatos.eurSinal(reforcos))
        LinhaValor("Mercado, contas e poupanças", Formatos.eurSinal(resto))
    }
    LinhaValor("Melhor mês", "${mesCurto(r.melhor.mes)} · ${Formatos.eurSinal(r.melhor.variacaoEur)}")
    LinhaValor("Pior mês", "${mesCurto(r.pior.mes)} · ${Formatos.eurSinal(r.pior.variacaoEur)}")
}
