package app.carteira.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.carteira.dados.Alocacao
import app.carteira.dados.AnalisePatrimonio
import app.carteira.dados.AnoPatrimonio
import app.carteira.dados.ClassePatrimonio
import app.carteira.dados.Faixa
import app.carteira.dados.GruposPatrimonio
import app.carteira.dados.OpcaoReforco
import app.carteira.dados.Patrimonio
import app.carteira.dados.PatrimonioPorTipo
import app.carteira.dados.PosicaoPlano
import app.carteira.dados.ProjecaoRendimentos
import app.carteira.dados.Rendimentos
import kotlin.math.max
import kotlin.math.min

/*
 * Peças do separador Património (SeparadorPatrimonio): o topo, o gráfico com o plano,
 * "Face ao plano", os marcos, o ano a ano e a composição de hoje.
 */

internal fun textoPosicao(p: PosicaoPlano): Pair<String, Color> = when (p) {
    PosicaoPlano.ACIMA_BASE -> "Acima da meta base" to Paleta.verde
    PosicaoPlano.ENTRE_REFERENCIA_E_BASE -> "No limite" to Paleta.ambar
    PosicaoPlano.ABAIXO_REFERENCIA -> "Abaixo da referência" to Paleta.vermelho
}

// ───────────────────────────── Topo ─────────────────────────────

@Composable
internal fun TopoPatrimonio(a: AnalisePatrimonio) {
    val branco = Color.White
    val ano = a.mesAtual.take(4)
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Brush.linearGradient(listOf(Paleta.marinho, Paleta.marinhoClaro))),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Património total", style = MaterialTheme.typography.labelLarge, color = branco.copy(alpha = 0.75f))
            Text(
                Formatos.eur(a.atualEur, 0),
                style = MaterialTheme.typography.displaySmall.numeros(),
                fontWeight = FontWeight.SemiBold,
                color = branco,
            )
            // Os selos passam para baixo um do outro se não couberem lado a lado.
            LinhaLegendas(espaco = 8.dp) {
                a.vsMesAnteriorEur?.let { v ->
                    SeloTopo("${if (v >= 0) "▲" else "▼"} ${Formatos.eurSinal(v)} este mês", if (v >= 0) Paleta.verde else Paleta.vermelho)
                }
                a.posicaoPlano?.let { p ->
                    val (texto, cor) = textoPosicao(p)
                    SeloTopo(texto, cor)
                }
            }
            HorizontalDivider(color = branco.copy(alpha = 0.15f), modifier = Modifier.padding(vertical = 6.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                a.esteAnoEur?.let { v ->
                    ColunaTopo("Em $ano", Formatos.eurSinal(v), a.esteAnoPct?.let { Formatos.pctSinal(it) }, Modifier.weight(1f))
                }
                ColunaTopo(
                    "Desde ${mesCurto(a.inicio.mes)}",
                    Formatos.eurSinal(a.desdeInicioEur),
                    if (a.inicio.valorEur > 0) "×${Formatos.numero(a.atualEur / a.inicio.valorEur, 1)}" else null,
                    Modifier.weight(1f),
                )
                a.ritmoMensal12mEur?.let {
                    ColunaTopo("Por mês", Formatos.eurSinal(it), "em 12 meses", Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun SeloTopo(texto: String, cor: Color) {
    Surface(color = cor.copy(alpha = 0.45f), shape = RoundedCornerShape(50)) {
        Text(
            texto,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelLarge.numeros(),
            color = Color.White,
        )
    }
}

@Composable
private fun ColunaTopo(rotulo: String, valor: String, detalhe: String?, modifier: Modifier) {
    Column(modifier) {
        Text(rotulo, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.65f))
        Text(
            valor,
            style = MaterialTheme.typography.titleSmall.numeros(),
            fontWeight = FontWeight.SemiBold,
            color = Color.White,
        )
        if (detalhe != null) {
            Text(detalhe, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.65f))
        }
    }
}

// ───────────────────────────── Plano ─────────────────────────────

@Composable
internal fun CartaoPlano(a: AnalisePatrimonio) {
    val plano = a.plano
    val dicaPlano = buildString {
        append("A meta de hoje fica entre a do fim do mês passado e a do fim deste mês, pelo dia do mês.")
        if (plano?.taxaBase != null) {
            val taxas = listOfNotNull(plano.taxaReferencia, plano.taxaBase, plano.taxaAlargada).joinToString(" / ") { Formatos.pct(it) }
            append("\n\nPressupostos (linha 3 da tab Evolução Patrimonial): ")
            plano.reforcoMensalEur?.let { append("${Formatos.eur(it, 0)} por mês e ") }
            append("$taxas ao ano (referência / base / alargada).")
        }
    }
    Cartao("Face ao plano", dica = dicaPlano) {
        val hoje = a.metaHoje
        val base = hoje?.baseEur
        if (hoje != null && base != null) {
            val dif = a.atualEur - base
            Text(
                "${Formatos.eur(kotlin.math.abs(dif), 0)} ${if (dif >= 0) "acima" else "abaixo"}",
                style = MaterialTheme.typography.headlineSmall.numeros(),
                fontWeight = FontWeight.SemiBold,
                color = legivel(if (dif >= 0) Paleta.verde else Paleta.ambar),
            )
            TextoPequeno("da meta base para hoje")
            ReguaPlano(a.atualEur, hoje.referenciaEur, base, hoje.alargadaEur)
            LinhaLegendas {
                Legenda(MaterialTheme.colorScheme.primary, "Hoje", Formatos.eur(a.atualEur, 0))
                Legenda(Paleta.dourado, "Meta base", Formatos.eur(base, 0))
                val r = hoje.referenciaEur
                val al = hoje.alargadaEur
                if (r != null && al != null) {
                    Legenda(Paleta.dourado.copy(alpha = 0.45f), "Intervalo", Formatos.intervaloEur(r, al))
                }
            }
            HorizontalDivider(color = corBordaCartao())
        }
        a.metaDoMes?.baseEur?.let { doMes ->
            val falta = doMes - a.atualEur
            LinhaValor("Meta do fim de ${mesLongo(a.mesAtual).substringBefore(" de")}", Formatos.eur(doMes, 0))
            TextoPequeno(
                if (falta > 0) "Faltam ${Formatos.eur(falta, 0)}." else "Já a passaste.",
                cor = if (falta > 0) Color.Unspecified else Paleta.verde,
            )
        }
        val reforcoPlano = plano?.reforcoMensalEur
        a.reforcoMedio12mEur?.let { real ->
            LinhaValor(
                "O teu reforço (média de 12 meses)",
                Formatos.eur(real, 0) + "/mês",
                cor = if (reforcoPlano != null && real < reforcoPlano * 0.9) Paleta.ambar else Color.Unspecified,
            )
            if (reforcoPlano != null) TextoPequeno("O plano assume ${Formatos.eur(reforcoPlano, 0)} por mês.")
        }
        val fim = a.fimDoPlano
        if (fim != null && fim.mes > a.mesAtual) {
            HorizontalDivider(color = corBordaCartao())
            fim.baseEur?.let { LinhaValor("Onde o plano te leva (${mesCurto(fim.mes)})", Formatos.eur(it, 0), destaque = true) }
            val r = fim.referenciaEur
            val al = fim.alargadaEur
            if (r != null && al != null) LinhaValor("Entre a referência e a alargada", Formatos.intervaloEur(r, al))
            fim.historicaEur?.let { LinhaValor("Ao ritmo a que a carteira rendeu", Formatos.eur(it, 0)) }
        }
    }
}

/** Régua com a faixa do plano (referência → alargada), o traço da meta base e um ponto em hoje. */
@Composable
private fun ReguaPlano(atual: Double, referencia: Double?, base: Double, alargada: Double?) {
    val corAtual = MaterialTheme.colorScheme.primary
    val trilho = MaterialTheme.colorScheme.surfaceVariant
    val fundo = corCartao()
    val lo0 = min(min(referencia ?: base, base), atual)
    val hi0 = max(max(alargada ?: base, base), atual)
    val folga = max((hi0 - lo0) * 0.25, hi0 * 0.002)
    val lo = lo0 - folga
    val hi = hi0 + folga
    Canvas(Modifier.fillMaxWidth().height(28.dp)) {
        val x = { v: Double -> ((v - lo) / (hi - lo) * size.width).toFloat() }
        val meio = size.height / 2
        val alt = 10.dp.toPx()
        drawRoundRect(trilho, Offset(0f, meio - alt / 2), Size(size.width, alt), CornerRadius(alt / 2))
        if (referencia != null && alargada != null) {
            drawRoundRect(
                Paleta.dourado.copy(alpha = 0.3f), Offset(x(referencia), meio - alt / 2),
                Size(x(alargada) - x(referencia), alt), CornerRadius(alt / 2),
            )
        }
        drawLine(Paleta.dourado, Offset(x(base), meio - alt), Offset(x(base), meio + alt), strokeWidth = 3.dp.toPx())
        drawCircle(corAtual, 7.dp.toPx(), Offset(x(atual), meio))
        drawCircle(fundo, 2.5.dp.toPx(), Offset(x(atual), meio))
    }
}

// ───────────────────────────── Marcos ─────────────────────────────

@Composable
internal fun CartaoMarcos(a: AnalisePatrimonio) {
    val proximo = a.proximoMarcoEur ?: return
    val anterior = a.marcoAnteriorEur ?: 0.0
    Cartao("Marcos", dica = "O ritmo dos últimos 12 meses inclui reforços e mercado: um ano mau no mercado atrasa a data. Nos marcos que já passaste, os meses são o tempo que cada um levou.") {
        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                TextoPequeno("Próximo marco")
                Text(Formatos.eur(proximo, 0), style = MaterialTheme.typography.headlineSmall.numeros(), fontWeight = FontWeight.SemiBold)
            }
            Column(horizontalAlignment = Alignment.End) {
                TextoPequeno("Faltam")
                Text(Formatos.eur(proximo - a.atualEur, 0), style = MaterialTheme.typography.titleMedium.numeros(), fontWeight = FontWeight.SemiBold)
            }
        }
        BarraComMarca(a.atualEur - anterior, null, proximo - anterior, MaterialTheme.colorScheme.primary)
        Row(Modifier.fillMaxWidth()) {
            TextoPequeno(Formatos.eur(anterior, 0), modifier = Modifier.weight(1f))
            TextoPequeno(Formatos.pct((a.atualEur - anterior) / (proximo - anterior), 0) + " do caminho")
        }
        a.marcoAoRitmo?.let { m ->
            LinhaValor("Ao ritmo dos últimos 12 meses", mesCurto(m), destaque = true)
        }
        a.marcoPeloPlano?.let { m ->
            LinhaValor("Pela meta base da folha", mesCurto(m))
        }
        if (a.marcosAtingidos.isNotEmpty()) {
            HorizontalDivider(color = corBordaCartao())
            TextoPequeno("Já passaste")
            val cronologico = a.marcosAtingidos.reversed()
            a.marcosAtingidos.forEach { m ->
                val k = cronologico.indexOf(m)
                val desde = if (k > 0) cronologico[k - 1].atingidoEm else a.inicio.mes
                val meses = AnalisePatrimonio.mesesEntre(desde, m.atingidoEm)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(Paleta.verde))
                    Spacer(Modifier.width(8.dp))
                    Text(Formatos.eur(m.valorEur, 0), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium.numeros())
                    Spacer(Modifier.width(8.dp))
                    Text(
                        mesCurto(m.atingidoEm) + if (meses > 0) " · $meses meses" else "",
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.End,
                    )
                }
            }
        }
    }
}

// ───────────────────────────── Ano a ano ─────────────────────────────

@Composable
internal fun CartaoAnoAAno(a: AnalisePatrimonio) {
    var todos by rememberSaveable { mutableStateOf(false) }
    Cartao(
        "Ano a ano",
        dica = "O património no fim de cada ano; o deste ano é o de agora.\n\nA mudança divide-se em compras menos vendas de " +
            "ações e ETFs (tab Transações) e no resto: a valorização e o que juntaste fora da carteira (contas, certificados…).",
    ) {
        BarrasAnuais(
            a.anos.map { y ->
                BarraAno(
                    rotulo = y.ano.toString(),
                    valor = y.fimEur,
                    nota = y.crescimentoPct?.let { Formatos.pctSinal(it, 0) },
                    corNota = corDoSinal(y.crescimentoEur),
                )
            },
            formatar = { Formatos.compacto(it) },
        )
        HorizontalDivider(color = corBordaCartao())
        LinhaLegendas {
            Legenda(MaterialTheme.colorScheme.primary, "Compras menos vendas")
            Legenda(Paleta.dourado, "Mercado, contas e poupanças")
        }
        val anos = a.anos.reversed()
        (if (todos) anos else anos.take(ANOS_A_VISTA)).forEach { y -> LinhaAno(y) }
        if (anos.size > ANOS_A_VISTA) {
            TextButton(onClick = { todos = !todos }) { Text(if (todos) "Mostrar menos" else "Ver os ${anos.size} anos") }
        }
    }
}

private const val ANOS_A_VISTA = 3

@Composable
private fun LinhaAno(y: AnoPatrimonio) {
    val periodo = when {
        y.parcial && y.mesInicio.endsWith("-01").not() -> "${mesCurto(y.mesInicio).substringBefore('/')}–${mesCurto(y.mesFim).substringBefore('/')}"
        y.parcial -> "até ${mesCurto(y.mesFim).substringBefore('/')}"
        else -> null
    }
    val resto = y.crescimentoEur - y.reforcosEur
    Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(y.ano.toString(), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            if (periodo != null) {
                Spacer(Modifier.width(6.dp))
                TextoPequeno(periodo)
            }
            Spacer(Modifier.weight(1f))
            Text(
                Formatos.eurSinal(y.crescimentoEur) + (y.crescimentoPct?.let { " (${Formatos.pctSinal(it)})" } ?: ""),
                style = MaterialTheme.typography.bodyMedium.numeros(),
                fontWeight = FontWeight.Medium,
                color = corDoSinal(y.crescimentoEur),
            )
        }
        if (y.crescimentoEur > 0 && y.reforcosEur >= 0 && resto >= 0) {
            BarraEmpilhada(
                listOf(y.reforcosEur to MaterialTheme.colorScheme.primary, resto to Paleta.dourado),
                altura = 8.dp,
            )
        }
        TextoPequeno("Compras menos vendas ${Formatos.eurSinal(y.reforcosEur)} · o resto ${Formatos.eurSinal(resto)}")
    }
}

// ───────────────────────────── Composição ─────────────────────────────

/** Junta as classes da tab Investimentos em grupos legíveis. */
internal fun agruparClasses(classes: List<ClassePatrimonio>): List<Pair<String, Double>> = GruposPatrimonio.composicao(classes)

@Composable
internal fun CartaoComposicao(p: Patrimonio, porTipo: PatrimonioPorTipo? = null) {
    val tipos = porTipo?.tipos?.takeIf { it.isNotEmpty() }
    val grupos = GruposPatrimonio.composicao(p.classes, tipos)
    if (grupos.isEmpty()) return
    val total = (if (tipos != null) porTipo?.totalEur else null) ?: p.totalEur ?: grupos.sumOf { it.second }
    val dica = if (tipos != null) {
        "Da tab Investimentos, por tipo de ativo: ações e ETFs ao vivo; uma conta com várias coisas (cripto, ETFs, ações e " +
            "dinheiro na mesma corretora) aparece repartida; o resto é o último saldo que lá puseste."
    } else {
        "Da tab Investimentos: ações e ETFs ao vivo; o resto é o último saldo que lá puseste."
    }
    Cartao("Composição hoje", dica = dica) {
        BarraEmpilhada(grupos.mapIndexed { k, (_, v) -> v to Paleta.categoria(k) })
        grupos.forEachIndexed { k, (nome, valor) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(Paleta.categoria(k)))
                Spacer(Modifier.width(8.dp))
                Text(nome, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Text(Formatos.eur(valor, 0), style = MaterialTheme.typography.bodyMedium.numeros())
                Text(
                    Formatos.pct(if (total > 0) valor / total else null, 0),
                    modifier = Modifier.width(48.dp),
                    style = MaterialTheme.typography.bodySmall.numeros(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                )
            }
        }
    }
}

// ───────────────────────────── Alocação ideal ─────────────────────────────

/**
 * A alocação ideal do património contra a de hoje (tab Investimentos, ponte v8): cada classe numa barra com o traço no
 * ideal e a diferença em euros (tocar mostra a regra da folha); a reserva contra o mínimo; e a queda estimada num crash
 * como o de 2008 contra a que aceitas.
 */
@Composable
internal fun CartaoAlocacaoIdeal(a: Alocacao) {
    var abertas by rememberSaveable { mutableStateOf(listOf<String>()) }
    val escala = a.classes.maxOf { max(it.hojePct ?: 0.0, it.idealPct ?: 0.0) }.coerceAtLeast(0.01) * 1.05
    Cartao(
        "Alocação: hoje e ideal",
        dica = "Da tab Investimentos: a barra é o peso de hoje no património e o traço o ideal. As linhas recuadas são " +
            "partes da de cima (as ações e os ETFs da carteira). Toca numa classe para ver a regra da folha.",
    ) {
        a.classes.forEach { c ->
            val aberta = c.classe in abertas
            val hoje = c.hojePct ?: 0.0
            Column(
                Modifier
                    .fillMaxWidth()
                    .clickable(enabled = c.regra != null, onClickLabel = if (aberta) "Esconder a regra" else "Ver a regra") {
                        abertas = if (aberta) abertas - c.classe else abertas + c.classe
                    }
                    .padding(start = if (c.parte) 16.dp else 0.dp, top = 3.dp, bottom = 3.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        c.classe + if (c.regra != null) (if (aberta) " ▴" else " ▾") else "",
                        Modifier.weight(1f),
                        style = if (c.parte) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        Formatos.pct(hoje) + (c.idealPct?.let { " · ideal ${Formatos.pct(it)}" } ?: ""),
                        style = MaterialTheme.typography.bodySmall.numeros(),
                    )
                }
                BarraComMarca(hoje, c.idealPct, escala, if (c.parte) Paleta.categoria(1) else Paleta.categoria(0), altura = 8.dp)
                val dif = c.diferencaEur
                if (dif != null && kotlin.math.abs(dif) >= 50) {
                    TextoPequeno(if (dif > 0) "${Formatos.eur(dif, 0)} acima do ideal" else "faltam ${Formatos.eur(-dif, 0)} para o ideal")
                }
                if (aberta) c.regra?.let { TextoPequeno(it) }
            }
        }
    }
}

/**
 * Aguentas um crash? A reserva (o que não cai) contra o mínimo, os meses de despesas que ela paga e a queda estimada
 * num crash como o de 2008 contra a que aceitas.
 */
@Composable
internal fun CartaoSeguranca(a: Alocacao) {
    val reserva = a.reservaHoje
    val minimo = a.reservaMinima
    val queda = a.quedaHoje
    val maximo = a.quedaMaxima
    val reservaOk = reserva == null || minimo == null || reserva >= minimo
    val quedaOk = queda == null || maximo == null || queda <= maximo
    Cartao("Segurança", dica = a.quedaEstado) {
        if (minimo != null || maximo != null) {
            Text(
                when {
                    reservaOk && quedaOk -> "Dentro dos teus limites."
                    !reservaOk && !quedaOk -> "A reserva e a queda estão fora dos teus limites."
                    !reservaOk -> "A reserva está abaixo do teu mínimo."
                    else -> "Num crash, a queda passava a que aceitas."
                },
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = legivel(if (reservaOk && quedaOk) Paleta.verde else Paleta.vermelho),
            )
        }
        if (reserva != null) {
            LinhaValor(
                "Reserva (cash e certificados)",
                Formatos.pct(reserva) + (minimo?.let { " · mínimo ${Formatos.pct(it, 0)}" } ?: ""),
                cor = if (minimo == null) Color.Unspecified else if (reservaOk) Paleta.verde else Paleta.vermelho,
            )
            val total = a.totalEur
            val despesas = a.despesasMensaisEur
            if (total != null && despesas != null && despesas > 0) {
                TextoPequeno("Paga ${Formatos.numero(reserva * total / despesas, 0)} meses das tuas despesas.")
            }
        }
        if (queda != null) {
            LinhaValor(
                "Num crash como o de 2008",
                "−${Formatos.pct(queda)}" + (maximo?.let { " · aceitas −${Formatos.pct(it, 0)}" } ?: ""),
                cor = if (maximo == null) Color.Unspecified else if (quedaOk) Paleta.verde else Paleta.vermelho,
            )
            a.totalEur?.let { TextoPequeno("Seriam cerca de ${Formatos.eur(queda * it, 0)} a menos.") }
            a.quedaIdeal?.let { LinhaValor("Com a alocação ideal", "−${Formatos.pct(it)}") }
        }
        a.acoesNaCarteiraHoje?.let { h ->
            LinhaValor("Ações dentro da carteira", Formatos.pct(h) + (a.acoesNaCarteiraAlvo?.let { " · alvo ${Formatos.pct(it, 0)}" } ?: ""))
        }
    }
}

// ───────────────────────────── Rendimentos ─────────────────────────────

/**
 * Dividendos, juros, P2P…: quanto o património rende por ano, de onde vem e o que já recebeste. Os valores são brutos,
 * como na folha; com [comIrs], mostra também o que fica depois dos 28% de IRS.
 */
@Composable
internal fun CartaoRendimentos(r: Rendimentos, comIrs: Boolean = true) {
    if (r.tipos.isEmpty()) return
    val total = r.totalEur
    val dicaRendimentos = "Ao ritmo de hoje: o valor de cada classe × a taxa da tab Investimentos" +
        (if (r.temPagosUltimos12m) "; os ETFs que lá estão a 0%, pelo que pagaram nos últimos 12 meses" else "") +
        if (comIrs) {
            ". O valor grande é o que te fica depois dos 28% de IRS (a taxa liberatória sobre dividendos e juros), como em " +
                "Rendimentos no futuro; a lista por tipo é bruta."
        } else {
            ". O IRS está desligado (escolhe-se em Rendimentos no futuro)."
        }
    Cartao("Quanto rende hoje", dica = dicaRendimentos) {
        Text(
            "${Formatos.eur(if (comIrs) r.liquidoEur / 12 else r.porMesEur, 0)} por mês",
            style = MaterialTheme.typography.headlineSmall.numeros(),
            fontWeight = FontWeight.SemiBold,
        )
        // O líquido em cima, como em «Rendimentos no futuro», para os dois cartões se poderem comparar.
        if (comIrs) TextoPequeno("Depois de 28% de IRS · ${Formatos.eur(r.liquidoEur, 0)} por ano")
        TextoPequeno(
            listOfNotNull(
                if (comIrs) "Bruto: ${Formatos.eur(r.porMesEur, 0)} por mês" else null,
                "${Formatos.eur(total, 0)} por ano",
                "${Formatos.eur(r.porDiaEur, 2)} por dia",
                r.taxa?.let { "${Formatos.pct(it)} do património" },
            ).joinToString(" · "),
        )
        TextoPequeno("De onde vem, por ano" + if (comIrs) " (bruto)" else "")
        BarraEmpilhada(r.tipos.mapIndexed { k, t -> t.valorEur to Paleta.categoria(k) })
        r.tipos.forEachIndexed { k, t ->
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(Paleta.categoria(k)))
                    Spacer(Modifier.width(8.dp))
                    Text(t.tipo, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    Text(Formatos.eur(t.valorEur, 0), style = MaterialTheme.typography.bodyMedium.numeros())
                    Text(
                        Formatos.pct(if (total > 0) t.valorEur / total else null, 0),
                        modifier = Modifier.width(48.dp),
                        style = MaterialTheme.typography.bodySmall.numeros(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.End,
                        maxLines = 1,
                    )
                }
                // As partes ("Ações 865 € · ETFs 236 €"), se o tipo tiver mais do que a que lhe dá o nome.
                if (t.partes.size > 1 || t.partes.first().nome != t.tipo) {
                    TextoPequeno(
                        t.partes.joinToString(" · ") { p ->
                            "${p.nome} ${Formatos.eur(p.valorEur, 0)}" + if (p.pagoUltimos12m) " (pagos em 12 meses)" else ""
                        },
                        modifier = Modifier.padding(start = 16.dp),
                    )
                }
            }
        }
        HorizontalDivider(color = corBordaCartao())
        r.dividendos12mEur?.let { v ->
            TextoPequeno(
                "Dividendos recebidos: ${Formatos.eur(v, 0)} nos últimos 12 meses" +
                    (r.dividendosAnoEur?.let { a -> " · ${Formatos.eur(a, 0)} em ${r.ano}" } ?: "") + ".",
            )
        }
    }
}
