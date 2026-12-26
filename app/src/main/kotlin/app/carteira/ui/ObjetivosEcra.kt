package app.carteira.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.carteira.dados.AnoAAno
import app.carteira.dados.AnoComparado
import app.carteira.dados.Dados
import app.carteira.dados.Desempenho
import app.carteira.dados.MoedaComparacao
import app.carteira.dados.Objetivo
import app.carteira.dados.Objetivos
import app.carteira.dados.OndeEstou
import app.carteira.dados.PontoCrescimento
import app.carteira.dados.Referencia
import app.carteira.dados.Retornos
import app.carteira.dados.SoAcoes
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt

/** Mundo no gráfico e na tabela: o azul das categorias (o S&P 500 é o dourado de toda a app). */
private val corMundo = Paleta.categoria(1)

/** "S&P 500" sem partir a linha entre as duas palavras. */
private val SP = "S&P${Formatos.NB}500"

/**
 * Objetivos ("onde me situo?"): a carteira desde set/2022 contra o S&P 500, o mundo e a taxa sem risco, os objetivos da
 * folha, cada ano lado a lado, a diferença de cada ano e quanto valem 100 investidos no início. Tudo da tab Evolução
 * Patrimonial (ponte v10); em euros ou em dólares.
 */
@Composable
fun ObjetivosEcra(estado: Estado, vm: CarteiraViewModel) {
    val d = estado.dados ?: return SemDados(estado, vm)
    val moeda = MoedaComparacao.de(estado.prefs.moedaObjetivos)
    // Só as ações: sem ETFs nem obrigações, a comparação com um índice de ações é justa.
    val dasAcoes = remember(d) { SoAcoes.anoAAno(d) }
    val soAcoes = estado.prefs.soAcoes && dasAcoes != null
    val a = if (soAcoes) dasAcoes else d.anoAAno
    val onde = remember(a, moeda) { a?.let { Objetivos.ondeEstou(it, moeda) } }
    ListaAtualizavel(estado, vm) {
        if (a != null && onde != null) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (dasAcoes != null) SeletorSoAcoes(soAcoes, vm::compararSoAcoes)
                    remember(d) { SoAcoes.oQueFalta(d) }?.let { TextoPequeno("Para comparar só as ações: $it.") }
                    Filtros(MoedaComparacao.entries.map { it.rotulo }, moeda.rotulo) { r -> vm.escolherMoedaObjetivos(MoedaComparacao.de(r)) }
                }
            }
            item {
                val emDinheiro = remember(d, soAcoes) { Desempenho.de(d)?.let { if (soAcoes) it.acoes else it.carteira }?.vsIndiceEur }
                CartaoOndeEstou(onde, soAcoes, emDinheiro)
            }
        }
        if (d.objetivos.isNotEmpty()) item { CartaoObjetivos(d.objetivos, soAcoes = if (soAcoes) dasAcoes else null) }
        if (a != null && onde != null) {
            item { CartaoAnoAAno(a, moeda, soAcoes) }
            item { CartaoDiferencas(onde, soAcoes) }
            item { CartaoCrescimento(a, moeda, soAcoes) }
        } else {
            item { AvisoPonteSemAnoAAno(vm) }
        }
        item {
            TextoPequeno(
                "Da tab Evolução Patrimonial: os objetivos (Estou no caminho?) e a rentabilidade ano a ano. " +
                    (if (soAcoes) "Só ações: sem os ETFs" else "A carteira são as ações e os ETFs") +
                    ", com dividendos, sem contar o dinheiro que entrou ou saiu." +
                    if (soAcoes) " Os objetivos são sempre os da carteira toda." else "",
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            )
        }
    }
}

internal const val CARTEIRA_TODA = "Carteira toda"
internal const val SO_ACOES = "Só ações"

/** O que se compara com os índices: a carteira toda ou só as ações. */
@Composable
internal fun SeletorSoAcoes(soAcoes: Boolean, aoEscolher: (Boolean) -> Unit) {
    Seletor(listOf(CARTEIRA_TODA, SO_ACOES), if (soAcoes) SO_ACOES else CARTEIRA_TODA) { aoEscolher(it == SO_ACOES) }
}

// ───────────────────────────── Onde me situo ─────────────────────────────

/** O cartão do topo: a carteira por ano desde o início, a distância ao S&P 500 e as três referências lado a lado. */
@Composable
private fun CartaoOndeEstou(o: OndeEstou, soAcoes: Boolean, vsIndiceEur: Double? = null) {
    val branco = Color.White
    val sp = o.contra(Referencia.SP500)
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Brush.linearGradient(listOf(Paleta.marinho, Paleta.marinhoClaro))),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                "Onde me situo · ${o.moeda.rotulo.lowercase()}" + if (soAcoes) " · só ações" else "",
                style = MaterialTheme.typography.labelLarge,
                color = branco.copy(alpha = 0.75f),
            )
            NumeroComLegenda(Formatos.pctSinal(o.carteiraPorAno), "por ano desde ${o.desde ?: "o início"}")
            sp?.diferenca?.let { dif ->
                SeloHero(
                    "${if (dif >= 0) "▲" else "▼"} ${Formatos.pp(abs(dif)).removePrefix("+")} " +
                        (if (dif >= 0) "à frente do $SP" else "atrás do $SP"),
                    dif >= 0,
                )
            }
            HorizontalDivider(color = branco.copy(alpha = 0.15f), modifier = Modifier.padding(vertical = 6.dp))
            Row(Modifier.fillMaxWidth()) {
                Referencia.entries.forEach { r ->
                    val c = o.contra(r)
                    ColunaReferencia(r.rotulo, c?.referenciaPorAno, c?.diferenca, Modifier.weight(1f))
                }
            }
            val linhas = listOfNotNull(
                sp?.takeIf { it.anosComparados > 0 }?.let { "À frente do $SP em ${it.anosGanhos} de ${it.anosComparados} anos" },
                o.esteAno?.let { ano ->
                    val x = ano.em(o.moeda)
                    "${ano.ano} até agora: ${if (soAcoes) "ações" else "carteira"} ${Formatos.pctSinal(x.carteira)} · $SP ${Formatos.pctSinal(x.sp500)}"
                },
                // A percentagem pesa os anos por igual; isto é o que contou no bolso.
                vsIndiceEur?.let {
                    "Em dinheiro: ${Formatos.eur(abs(it), 0)} ${if (it >= 0) "a mais" else "a menos"} do que com as mesmas compras no $SP"
                },
            )
            if (linhas.isNotEmpty()) {
                HorizontalDivider(color = branco.copy(alpha = 0.15f), modifier = Modifier.padding(vertical = 6.dp))
                linhas.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = branco.copy(alpha = 0.85f)) }
            }
        }
    }
}

/**
 * O número grande e, ao lado, "por ano desde set/2022"; se não couberem lado a lado (ecrã estreito, letra grande), a
 * legenda passa inteira para a linha de baixo.
 */
@Composable
private fun NumeroComLegenda(numero: String, legenda: String) {
    val estiloNumero = MaterialTheme.typography.displaySmall.numeros().copy(fontWeight = FontWeight.SemiBold)
    val estiloLegenda = MaterialTheme.typography.titleSmall
    val medidor = rememberTextMeasurer()
    val densidade = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val largura = with(densidade) {
            (medidor.measure(numero, estiloNumero).size.width + medidor.measure(" $legenda", estiloLegenda).size.width).toDp()
        }
        val cor = Color.White.copy(alpha = 0.75f)
        if (largura <= maxWidth) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(numero, style = estiloNumero, color = Color.White)
                Text(" $legenda", modifier = Modifier.padding(bottom = 6.dp), style = estiloLegenda, color = cor)
            }
        } else {
            Column {
                Text(numero, style = estiloNumero, color = Color.White)
                Text(legenda, style = estiloLegenda, color = cor)
            }
        }
    }
}

/** Uma referência no cartão do topo: o nome, quanto deu por ano e a tua diferença (verde se estás à frente). */
@Composable
private fun ColunaReferencia(rotulo: String, porAno: Double?, diferenca: Double?, modifier: Modifier) {
    Column(modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(rotulo, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.65f))
        Text(
            Formatos.pct(porAno),
            style = MaterialTheme.typography.titleSmall.numeros(),
            fontWeight = FontWeight.SemiBold,
            color = Color.White,
        )
        if (diferenca != null) {
            Text(
                "tu " + Formatos.pp(diferenca),
                style = MaterialTheme.typography.labelMedium.numeros(),
                color = if (diferenca >= 0) Paleta.verdeClaro else Paleta.vermelhoClaro,
            )
        }
    }
}

// ───────────────────────────── Objetivos da folha ─────────────────────────────

/** O objetivo "Bater o S&P 500" simples; o ajustado ao risco usa o beta da carteira toda e não se compara com as ações. */
private fun eBaterSp500(o: Objetivo) = o.objetivo.startsWith("Bater o S&P 500") && !o.objetivo.contains("ajustado")

/** Os objetivos da folha (Estou no caminho?): o real, a meta, a diferença e o estado, com uma barra até à meta. */
@Composable
internal fun CartaoObjetivos(objetivos: List<Objetivo>, titulo: String = "Os teus objetivos", soAcoes: AnoAAno? = null) {
    val (bons, total) = Objetivos.noCaminho(objetivos)
    Cartao(
        titulo,
        dica = "Da tab Evolução Patrimonial (Estou no caminho?): cada objetivo, o valor de hoje, a meta e o estado que a " +
            "folha lhe dá. A barra vai até à meta (o traço). Bater o S&P 500 ajustado ao risco usa o beta da carteira: com " +
            "menos risco do que o índice, a meta baixa; com mais, sobe.",
    ) {
        if (total > 0) TextoPequeno("$bons de $total no caminho")
        objetivos.forEachIndexed { k, o ->
            if (k > 0) HorizontalDivider(color = corBordaCartao())
            // Rentabilidades vêm em fração (0,139); património e reforço em euros.
            val emPercentagem = abs(o.real) < 2 && (o.meta == null || abs(o.meta) < 2)
            val formatar: (Double?) -> String = { x -> if (emPercentagem) Formatos.pct(x) else Formatos.eur(x, 0) }
            val cor = corDoEstado(o.estado)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f)) {
                        Text(o.objetivo, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        val diferenca = o.meta?.let { m -> if (emPercentagem) Formatos.pp(o.real - m) else Formatos.eurSinal(o.real - m) }
                        TextoPequeno("${formatar(o.real)} · meta ${formatar(o.meta)}" + (diferenca?.let { " ($it)" } ?: ""))
                        // O objetivo da folha é da carteira toda, com obrigações: mostra também as ações sozinhas (em dólares, como ele).
                        soAcoes?.porAnoUsd?.takeIf { eBaterSp500(o) }?.let { r ->
                            val acoes = r.carteira
                            val indice = r.sp500
                            if (acoes != null && indice != null) TextoPequeno("Só as ações: ${Formatos.pct(acoes)} (${Formatos.pp(acoes - indice)})")
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    SeloEstado(o.estado, cor)
                }
                val meta = o.meta
                if (meta != null && meta > 0 && o.real >= 0) {
                    BarraComMarca(valor = o.real, marca = meta, escala = max(o.real, meta) * 1.1, cor = cor)
                }
            }
        }
    }
}

// ───────────────────────────── Ano a ano ─────────────────────────────

/** Uma linha da tabela: o ano (ou "Por ano", "Acumulado") e as quatro rentabilidades. */
private data class LinhaAno(val rotulo: String, val r: Retornos, val resumo: Boolean = false)

/** O peso de cada coluna: o rótulo e as quatro rentabilidades. */
private val PESO_ROTULO = 1.35f
private val COLUNAS = listOf("Carteira", "S&P 500", "Mundo", "Sem risco")
private val COLUNAS_ACOES = listOf(SO_ACOES) + COLUNAS.drop(1)

/** A tabela da folha: cada ano, a carteira, o S&P 500, o mundo e a taxa sem risco; por baixo, por ano e acumulado. */
@Composable
private fun CartaoAnoAAno(a: AnoAAno, moeda: MoedaComparacao, soAcoes: Boolean) {
    val linhas = a.anos.map { ano -> LinhaAno(ano.ano.toString() + if (ano.parcial) "*" else "", ano.em(moeda)) }
    val rodape = listOfNotNull(
        a.porAno(moeda)?.let { LinhaAno("Por ano", it, resumo = true) },
        a.acumulado(moeda)?.let { LinhaAno("Acumulado", it, resumo = true) },
    )
    val parciais = a.anos.filter { it.parcial && !it.periodo.isNullOrBlank() }
    Cartao(
        "Ano a ano · ${moeda.rotulo.lowercase()}",
        dica = dicaAnoAAno(moeda, a.nota, soAcoes),
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val unidade = maxWidth / (PESO_ROTULO + COLUNAS.size)
            val valores = (linhas + rodape).flatMap { l -> listOf(l.r.carteira, l.r.sp500, l.r.mundo, l.r.semRisco).map { Formatos.pctSinal(it) } }
            val base = MaterialTheme.typography.labelLarge.numeros()
            val estiloValor = estiloQueCabeEm(valores, unidade - 4.dp, base.copy(fontWeight = FontWeight.SemiBold))
            val estiloAno = estiloQueCabeEm(linhas.map { it.rotulo }, unidade * PESO_ROTULO - 4.dp, base.copy(fontWeight = FontWeight.SemiBold))
            val estiloResumo = estiloQueCabeEm(rodape.map { it.rotulo }, unidade * PESO_ROTULO - 4.dp, base.copy(fontWeight = FontWeight.SemiBold))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    CelulaCabecalho("Ano", Modifier.weight(PESO_ROTULO), TextAlign.Start)
                    (if (soAcoes) COLUNAS_ACOES else COLUNAS).forEach { CelulaCabecalho(it, Modifier.weight(1f), TextAlign.End) }
                }
                linhas.forEach { LinhaTabelaAnos(it, estiloAno, estiloValor) }
                if (rodape.isNotEmpty()) {
                    HorizontalDivider(color = corBordaCartao())
                    rodape.forEach { LinhaTabelaAnos(it, estiloResumo, estiloValor) }
                }
            }
        }
        if (parciais.isNotEmpty()) TextoPequeno("* " + parciais.joinToString(" · ") { "${it.ano}: ${it.periodo}" })
    }
}

private fun dicaAnoAAno(moeda: MoedaComparacao, nota: String?, soAcoes: Boolean): String = buildString {
    if (soAcoes) {
        append(
            "Só ações: o valor das ações em cada fim de mês (tab Ações Histórico), com os dividendos delas e sem os ETFs nem as " +
                "obrigações. Cada compra ou venda conta pelos dias em que o dinheiro esteve investido, por isso um reforço " +
                "não conta como ganho. O S&P 500 e o mundo (FTSE All-World) contam com os dividendos.",
        )
    } else append(
        "Da tab Evolução Patrimonial (rentabilidade ano a ano). A carteira são as ações e os ETFs, com dividendos, sem " +
            "contar o dinheiro que entrou ou saiu: é a rentabilidade de cada mês da folha, encadeada. O S&P 500 e o mundo " +
            "(FTSE All-World, o índice do VWCE) contam com os dividendos.",
    )
    append(
        if (moeda == MoedaComparacao.EUR) {
            " Em euros, o que é em dólares passa ao câmbio do BCE do fim de cada ano; a taxa sem risco é a €STR, a taxa do " +
                "dinheiro de um dia para o outro na zona euro."
        } else {
            " Em dólares, a taxa sem risco é a dos bilhetes do Tesouro dos EUA a 3 meses."
        },
    )
    append("\n\nVerde: à frente do S&P 500 nesse ano; vermelho: atrás. O ano corrente vai até hoje.")
    nota?.takeIf { it.isNotBlank() && !soAcoes }?.let { append("\n\nComo se lê, na folha: ").append(it.replaceFirstChar { c -> c.lowercase() }) }
}

@Composable
private fun CelulaCabecalho(texto: String, modifier: Modifier, alinhamento: TextAlign) {
    Text(
        texto,
        modifier = modifier,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = alinhamento,
        maxLines = 2,
    )
}

@Composable
private fun LinhaTabelaAnos(l: LinhaAno, estiloRotulo: TextStyle, estiloValor: TextStyle) {
    val c = l.r.carteira
    val s = l.r.sp500
    val corCarteira = if (c != null && s != null) (if (c >= s) Paleta.verde else Paleta.vermelho) else Color.Unspecified
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
        Text(
            l.rotulo,
            modifier = Modifier.weight(PESO_ROTULO),
            style = if (l.resumo) estiloRotulo else estiloRotulo.copy(fontWeight = FontWeight.Medium),
            maxLines = 1,
            softWrap = false,
        )
        listOf(c, s, l.r.mundo, l.r.semRisco).forEachIndexed { k, v ->
            Text(
                Formatos.pctSinal(v),
                modifier = Modifier.weight(1f),
                style = if (k == 0 || l.resumo) estiloValor else estiloValor.copy(fontWeight = FontWeight.Normal),
                color = if (k == 0 && corCarteira != Color.Unspecified) legivel(corCarteira) else MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.End,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

/**
 * A letra de [base], mais pequena se o texto mais comprido não couber em [largura] (ecrãs estreitos e letra grande):
 * uma tabela com cinco colunas não pode partir os números.
 */
@Composable
internal fun estiloQueCabeEm(textos: List<String>, largura: Dp, base: TextStyle): TextStyle {
    val medidor = rememberTextMeasurer()
    val densidade = LocalDensity.current
    val disponivel = with(densidade) { largura.coerceAtLeast(16.dp).roundToPx() }
    return remember(textos, base, disponivel, densidade) {
        var estilo = base
        repeat(10) {
            val maior = textos.maxOfOrNull { medidor.measure(it, estilo, maxLines = 1, softWrap = false).size.width } ?: 0
            if (maior > disponivel) estilo = estilo.copy(fontSize = estilo.fontSize * 0.92f, letterSpacing = 0.sp)
        }
        estilo
    }
}

// ───────────────────────────── Diferença em cada ano ─────────────────────────────

/** A carteira menos a referência escolhida, ano a ano, em barras que crescem do meio (verde à frente, vermelho atrás). */
@Composable
private fun CartaoDiferencas(o: OndeEstou, soAcoes: Boolean) {
    var rotulo by rememberSaveable { mutableStateOf(Referencia.SP500.rotulo) }
    val r = Referencia.entries.firstOrNull { it.rotulo == rotulo } ?: Referencia.SP500
    val c = o.contra(r) ?: return
    Cartao(
        "Diferença em cada ano",
        dica = "A rentabilidade ${if (soAcoes) "das ações" else "da carteira"} menos a da referência, em pontos percentuais, em cada ano (${o.moeda.rotulo.lowercase()}). " +
            "O primeiro ano começa no fim de setembro e o corrente vai até hoje.",
    ) {
        Filtros(Referencia.entries.map { it.rotulo }, r.rotulo, compacto = true, quebrar = true) { rotulo = it }
        if (c.diferencas.isEmpty()) {
            TextoPequeno("A folha ainda não tem ${r.minusculas} nos anos da tabela.")
            return@Cartao
        }
        Text(
            "À frente ${r.contraida} em ${c.anosGanhos} de ${c.anosComparados} anos",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
        )
        val escala = c.diferencas.maxOf { abs(it.diferenca) }.takeIf { it > 0 } ?: 1.0
        // O ano e os pp com a largura do maior, para os eixos das barras ficarem alinhados.
        val estiloAno = MaterialTheme.typography.labelLarge.numeros()
        val estiloPp = estiloAno.copy(fontWeight = FontWeight.SemiBold)
        val medidor = rememberTextMeasurer()
        val densidade = LocalDensity.current
        val rotulos = c.diferencas.map { it.ano.ano.toString() + if (it.ano.parcial) "*" else "" }
        val larguraAno = with(densidade) { rotulos.maxOf { medidor.measure(it, estiloAno).size.width }.toDp() } + 2.dp
        val larguraPp = with(densidade) { c.diferencas.maxOf { medidor.measure(Formatos.pp(it.diferenca), estiloPp).size.width }.toDp() } + 2.dp
        c.diferencas.forEachIndexed { k, dAno ->
            Row(
                Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    rotulos[k],
                    modifier = Modifier.width(larguraAno),
                    style = estiloAno,
                    maxLines = 1,
                    softWrap = false,
                )
                BarraDivergente(dAno.diferenca, escala, Modifier.weight(1f).padding(horizontal = 8.dp))
                Text(
                    Formatos.pp(dAno.diferenca),
                    modifier = Modifier.width(larguraPp),
                    style = estiloPp,
                    color = legivel(if (dAno.diferenca >= 0) Paleta.verde else Paleta.vermelho),
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
        c.diferenca?.let { TextoPequeno("Por ano desde ${o.desde ?: "o início"}: ${Formatos.pp(it)}") }
    }
}

// ───────────────────────────── 100 investidos no início ─────────────────────────────

/** Quanto valem 100 investidos no início, no fim de cada ano: a carteira, os dois índices e a taxa sem risco. */
@Composable
private fun CartaoCrescimento(a: AnoAAno, moeda: MoedaComparacao, soAcoes: Boolean) {
    val pontos = remember(a, moeda) { Objetivos.crescimento(a, moeda) }
    if (pontos.size < 2) return
    var escolhido by remember(pontos) { mutableStateOf<Int?>(null) }
    val i = (escolhido ?: pontos.lastIndex).coerceIn(0, pontos.lastIndex)
    val p = pontos[i]
    val corCarteira = MaterialTheme.colorScheme.primary
    val ultimo = a.anos.last()
    Cartao(
        a.desde?.let { "100 investidos em $it" } ?: "100 investidos no início",
        dica = "Cada ano da tabela encadeado (${moeda.rotulo.lowercase()}): o que valiam 100 postos ${if (soAcoes) "nas tuas ações" else "na carteira"}, no S&P 500, " +
            "no mundo e a render a taxa sem risco no início, no fim de cada ano e hoje. Não conta o dinheiro que entrou " +
            "depois: é a rentabilidade, não o teu património. Toca ou arrasta no gráfico para ver um ano.",
    ) {
        Text(
            rotuloPonto(p, a, ultimo),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LinhaLegendas {
            Legenda(corCarteira, if (soAcoes) SO_ACOES else "Carteira", Formatos.numero(p.carteira, 0))
            Legenda(Paleta.dourado, "S&P 500", Formatos.numero(p.sp500, 0))
            Legenda(corMundo, "Mundo", Formatos.numero(p.mundo, 0))
            Legenda(Paleta.cinzento, "Sem risco", Formatos.numero(p.semRisco, 0), tracejado = true)
        }
        GraficoCrescimento(pontos, i, corCarteira, rotuloPonto(p, a, ultimo)) { escolhido = it }
        Row(Modifier.fillMaxWidth()) {
            TextoPequeno(a.desde ?: "início", modifier = Modifier.weight(1f))
            TextoPequeno(if (ultimo.parcial) "hoje" else "fim de ${ultimo.ano}")
        }
        val fim = pontos.last()
        Text(
            "Hoje valem ${Formatos.numero(fim.carteira, 0)} ${if (soAcoes) "nas ações" else "na carteira"}, ${Formatos.numero(fim.sp500, 0)} no S&P 500, " +
                "${Formatos.numero(fim.mundo, 0)} no mundo e ${Formatos.numero(fim.semRisco, 0)} sem risco.",
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

/** "Início (set/2022)", "Fim de 2024" ou "Hoje (2026: jan–11/12)". */
private fun rotuloPonto(p: PontoCrescimento, a: AnoAAno, ultimo: AnoComparado): String {
    val ano = p.ano ?: return "Início (${a.desde ?: "—"})"
    return if (ano == ultimo.ano && ultimo.parcial) "Hoje ($ano: ${ultimo.periodo ?: "até agora"})" else "Fim de $ano"
}

@Composable
private fun GraficoCrescimento(
    pontos: List<PontoCrescimento>,
    escolhido: Int,
    corCarteira: Color,
    descricao: String,
    aoEscolher: (Int) -> Unit,
) {
    val corGrelha = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
    val corBase = MaterialTheme.colorScheme.outline
    val corFundo = corCartao()
    val (baixo, alto, intervalos) = remember(pontos) {
        escalaCrescimento(pontos.flatMap { listOfNotNull(it.carteira, it.sp500, it.mundo, it.semRisco) } + 100.0)
    }
    val n = pontos.size
    Row {
        Canvas(
            Modifier
                .weight(1f)
                .height(160.dp)
                .pointerInput(pontos) { detectTapGestures { pos -> aoEscolher(pontoEm(pos.x, size.width.toFloat(), n)) } }
                .pointerInput(pontos) {
                    detectHorizontalDragGestures { mudanca, _ -> aoEscolher(pontoEm(mudanca.position.x, size.width.toFloat(), n)) }
                }
                // Tocar e arrastar não chegam a quem usa o TalkBack: as ações mudam de ano.
                .semantics {
                    contentDescription = "Gráfico, $descricao"
                    customActions = listOf(
                        CustomAccessibilityAction("Ano anterior") { aoEscolher((escolhido - 1).coerceAtLeast(0)); true },
                        CustomAccessibilityAction("Ano seguinte") { aoEscolher((escolhido + 1).coerceAtMost(n - 1)); true },
                    )
                },
        ) {
            val w = size.width
            val h = size.height
            val x = { k: Int -> w * k / (n - 1) }
            val y = { v: Double -> (h - (v - baixo) / (alto - baixo) * h).toFloat() }
            for (g in 0..intervalos) {
                val yy = h * g / intervalos
                drawLine(corGrelha, Offset(0f, yy), Offset(w, yy), strokeWidth = 1f)
            }
            // Os 100 do início.
            drawLine(
                corBase, Offset(0f, y(100.0)), Offset(w, y(100.0)), strokeWidth = 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 6f)),
            )
            val series = listOf(
                Triple(pontos.map { it.semRisco }, Paleta.cinzento, true),
                Triple(pontos.map { it.mundo }, corMundo, false),
                Triple(pontos.map { it.sp500 }, Paleta.dourado, false),
                Triple(pontos.map { it.carteira }, corCarteira, false),
            )
            series.forEach { (valores, cor, tracejado) ->
                val grossura = if (cor == corCarteira) 2.8.dp.toPx() else 2.dp.toPx()
                drawPath(
                    linhaDe(valores, x, y), cor,
                    style = Stroke(
                        width = grossura, cap = StrokeCap.Round, join = StrokeJoin.Round,
                        pathEffect = if (tracejado) PathEffect.dashPathEffect(floatArrayOf(10f, 8f)) else null,
                    ),
                )
                valores.forEachIndexed { k, v -> if (v != null) drawCircle(cor, if (k == escolhido) 4.5.dp.toPx() else 2.5.dp.toPx(), Offset(x(k), y(v))) }
            }
            // O ano escolhido.
            val px = x(escolhido)
            drawLine(corGrelha.copy(alpha = 1f), Offset(px, 0f), Offset(px, h), strokeWidth = 1.5f)
            pontos[escolhido].carteira?.let {
                drawCircle(corCarteira, 5.dp.toPx(), Offset(px, y(it)))
                drawCircle(corFundo, 2.dp.toPx(), Offset(px, y(it)))
            }
        }
        Column(
            Modifier.height(160.dp).padding(start = 6.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.End,
        ) {
            for (g in intervalos downTo 0) {
                Text(
                    Formatos.numero(baixo + (alto - baixo) * g / intervalos, 0),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * A escala do gráfico: de [baixo] a [alto] em [intervalos] passos redondos (5, 10, 20, 25, 50…), com um pouco de
 * folga à volta dos valores.
 */
private data class Escala(val baixo: Double, val alto: Double, val intervalos: Int)

private fun escalaCrescimento(valores: List<Double>): Escala {
    val minimo = (valores.minOrNull() ?: 100.0) - 2
    val maximo = (valores.maxOrNull() ?: 100.0) + 2
    for (passo in listOf(5.0, 10.0, 20.0, 25.0, 50.0, 100.0, 200.0, 250.0, 500.0, 1000.0)) {
        val baixo = (floor(minimo / passo) * passo).coerceAtLeast(0.0)
        val n = ceil((maximo - baixo) / passo).toInt().coerceAtLeast(2)
        if (n <= 5) return Escala(baixo, baixo + n * passo, n)
    }
    return Escala(0.0, ceil(maximo / 1000) * 1000, 4)
}

private fun pontoEm(px: Float, largura: Float, n: Int): Int =
    if (largura <= 0f || n < 2) 0 else (px / largura * (n - 1)).roundToInt().coerceIn(0, n - 1)

/** Uma linha pelos pontos; um valor que falta interrompe-a. */
private fun linhaDe(valores: List<Double?>, x: (Int) -> Float, y: (Double) -> Float): Path {
    val caminho = Path()
    var aberto = false
    valores.forEachIndexed { k, v ->
        if (v == null) {
            aberto = false
        } else if (!aberto) {
            caminho.moveTo(x(k), y(v))
            aberto = true
        } else {
            caminho.lineTo(x(k), y(v))
        }
    }
    return caminho
}

// ───────────────────────────── Ponte antiga ─────────────────────────────

@Composable
private fun AvisoPonteSemAnoAAno(vm: CarteiraViewModel) {
    Cartao("Falta a comparação ano a ano") {
        Text(
            "Para veres cada ano contra o S&P 500, o mundo e a taxa sem risco, atualiza a ponte da folha (versão 10 ou mais).",
            style = MaterialTheme.typography.bodyMedium,
        )
        TextButton(onClick = { vm.irPara(Ecra.Definicoes) }) { Text("Como atualizar") }
    }
}

// ───────────────────────────── Resumos (Mais e Desempenho) ─────────────────────────────

/** "4 de 7 objetivos no caminho · à frente do S&P 500 em 2 de 5 anos", para as entradas que abrem este ecrã. */
internal fun resumoObjetivos(d: Dados?, moeda: MoedaComparacao, querSoAcoes: Boolean = false): String {
    if (d == null) return "Os teus objetivos e cada ano contra os índices"
    val (bons, total) = Objetivos.noCaminho(d.objetivos)
    val dasAcoes = if (querSoAcoes) SoAcoes.anoAAno(d) else null
    val sp = (dasAcoes ?: d.anoAAno)?.let { Objetivos.ondeEstou(it, moeda).contra(Referencia.SP500) }
    val partes = listOfNotNull(
        "$bons de $total objetivos no caminho".takeIf { total > 0 },
        sp?.takeIf { it.anosComparados > 0 }?.let { "${if (dasAcoes != null) "ações " else ""}à frente do S&P 500 em ${it.anosGanhos} de ${it.anosComparados} anos" },
    )
    return partes.joinToString(" · ").replaceFirstChar { it.uppercase() }.ifEmpty { "Os teus objetivos e cada ano contra os índices" }
}
