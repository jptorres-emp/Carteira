package app.carteira.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.carteira.dados.Faixa
import app.carteira.dados.OpcaoReforco
import app.carteira.dados.ProjecaoRendimentos

/**
 * Rendimentos no futuro: quanto o património pode pagar por mês daqui a 1 a 30 anos. Primeiro a resposta do ano
 * escolhido (o cenário do meio e o que muda com mercados maus ou bons), depois todos os anos em barras (tocar num
 * muda a resposta), de onde vem esse património, quando se chega aos próximos marcos e, por fim, os pressupostos.
 *
 * As contas são as da ProjecaoRendimentos: Monte Carlo a partir dos valores, taxas e reforços de hoje.
 */
@Composable
internal fun CartaoProjecao(
    p: ProjecaoRendimentos,
    comIrs: Boolean = true,
    aoMudarIrs: (Boolean) -> Unit = {},
    novoNoEtf: Boolean = true,
    aoMudarNovo: (Boolean) -> Unit = {},
) {
    if (p.reforcos.isEmpty()) return
    var reforcoEscolhido by rememberSaveable { mutableIntStateOf(p.indiceReforcoPadrao) }
    var nominais by rememberSaveable { mutableStateOf(false) }
    var anosEscolhidos by rememberSaveable { mutableIntStateOf(10) }
    var aberto by rememberSaveable { mutableStateOf(false) }
    val reforco = p.reforcos[reforcoEscolhido.coerceIn(0, p.reforcos.lastIndex)]
    // Com IRS, os dividendos reinvestem-se líquidos e o rendimento mostra-se depois dos 28%; sem IRS, tudo bruto.
    val projecao = remember(p, comIrs, novoNoEtf) { p.comIrs(comIrs).comNovoNoEtf(novoNoEtf) }
    val todos = remember(projecao, reforco.mensalEur) { projecao.anoAAno().simular(reforco.mensalEur) }
    val pontos = todos.filter { it.anos in p.horizontes }
    if (pontos.isEmpty()) return
    val emValores = { f: Faixa, anos: Int -> if (nominais) f else f.map { ProjecaoRendimentos.emEurosDeHoje(it, anos) } }
    val porMes = { f: Faixa, anos: Int -> emValores(f, anos).map { it * projecao.fatorLiquido / 12 } }
    val hojePorMes = p.rendimentoHojeEur * projecao.fatorLiquido / 12
    val ponto = pontos.firstOrNull { it.anos == anosEscolhidos } ?: pontos.last()
    val mes = porMes(ponto.rendimento, ponto.anos)

    Cartao("Rendimentos no futuro", dica = dicaProjecao(projecao, reforco, nominais)) {
        TextoPequeno("${emAnos(ponto.anos).replaceFirstChar { it.uppercase() }}, em ${ponto.ano}, o teu património pode pagar-te")
        Text(
            "${Formatos.eur(mes.p50, 0)} por mês",
            style = MaterialTheme.typography.headlineSmall.numeros(),
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            "${Formatos.eur(mes.p50 * 12, 0)} por ano" +
                if (hojePorMes >= 1) " · ${Formatos.numero(mes.p50 / hojePorMes, 1)} vezes os ${Formatos.eur(hojePorMes, 0)} de hoje" else "",
            style = MaterialTheme.typography.bodyMedium.numeros(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (comIrs) {
            TextoPequeno("Depois de 28% de IRS. Bruto: ${Formatos.eur(mes.p50 / projecao.fatorLiquido, 0)} por mês.")
        }
        Cenarios(mes)
        TextoPequeno("Por mês, em cada ano. Toca num para ver os detalhes.")
        val escala = pontos.maxOf { porMes(it.rendimento, it.anos).p90 }
        Column(Modifier.selectableGroup()) {
            LinhaAnoFuturo("Hoje", null, Faixa(hojePorMes, hojePorMes, hojePorMes), escala, ativo = false, aoTocar = null)
            pontos.forEach { pt ->
                LinhaAnoFuturo(
                    if (pt.anos == 1) "1 ano" else "${pt.anos} anos",
                    pt.ano.toString(),
                    porMes(pt.rendimento, pt.anos),
                    escala,
                    ativo = pt.anos == ponto.anos,
                ) { anosEscolhidos = pt.anos }
            }
        }
        LinhaLegendas {
            Legenda(MaterialTheme.colorScheme.primary, "Cenário do meio")
            Legenda(MaterialTheme.colorScheme.primary.copy(alpha = ALFA_BONS), "Mercados bons")
        }

        HorizontalDivider(color = corBordaCartao())
        val patrimonio = emValores(ponto.patrimonio, ponto.anos).p50
        val partes = projecao.partes(ponto, reforco.mensalEur, nominais)
        LinhaValor("Património em ${ponto.ano}", Formatos.eur(patrimonio, 0), destaque = true)
        if (partes.crescimentoEur >= 0) {
            BarraEmpilhada(
                listOf(
                    partes.hojeEur to MaterialTheme.colorScheme.primary,
                    partes.reforcosEur to Paleta.categoria(1),
                    partes.crescimentoEur to Paleta.dourado,
                ),
                altura = 10.dp,
            )
        }
        LinhaLegendas {
            Legenda(MaterialTheme.colorScheme.primary, "Já tens", Formatos.eur(partes.hojeEur, 0))
            Legenda(Paleta.categoria(1), "Vais pôr", Formatos.eur(partes.reforcosEur, 0))
            Legenda(Paleta.dourado, "Crescimento", Formatos.eurSinal(partes.crescimentoEur))
        }
        val prudente = patrimonio * ProjecaoRendimentos.LEVANTAMENTO_PRUDENTE
        val classico = patrimonio * ProjecaoRendimentos.LEVANTAMENTO
        TextoComDica(
            "Se nessa altura vendesses um pouco todos os anos (3,5–4%), tiravas " +
                "${Formatos.eur(prudente / 12, 0)} a ${Formatos.eur(classico / 12, 0)} por mês, já com os rendimentos" + if (comIrs) " e antes do IRS dessas vendas." else ".",
            dica = "Quanto podias levantar por ano do património mediano com boa hipótese de durar uns 30 anos (não é garantido): ${Formatos.eur(prudente, 0)} a " +
                "${Formatos.eur(classico, 0)} por ano. Os rendimentos de cima já estão incluídos: não se somam. A regra dos 4% " +
                "vem dos EUA; na Europa, 3,5% é mais prudente.\n\n" +
                "Numa carteira de acumulação é este o número que conta: os ETFs de acumulação não pagam dividendos, mas crescem." +
                if (comIrs) " Antes do IRS das mais-valias (28% do lucro de cada venda)." else "",
            tituloDica = "Levantar do património",
        )

        val marcos = projecao.marcos(todos, nominais)
        if (marcos.isNotEmpty()) {
            HorizontalDivider(color = corBordaCartao())
            Text("Quando chegas a", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            marcos.forEach { m -> LinhaValor("${Formatos.eur(m.mensalEur, 0)} por mês", "${m.ano} · ${emAnos(m.anos)}") }
        }

        HorizontalDivider(color = corBordaCartao())
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button) { aberto = !aberto }
                .heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("Pressupostos", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                TextoPequeno(
                    listOf(
                        "${Formatos.eur(reforco.mensalEur, 0)} por mês",
                        if (nominais) "euros desse ano" else "euros de hoje",
                        if (comIrs) "depois de 28% de IRS" else "sem IRS",
                        if (novoNoEtf) "dinheiro novo no ETF global" else "dinheiro novo pelas metas",
                    ).joinToString(" · "),
                )
            }
            Text(
                if (aberto) "Fechar" else "Mudar",
                Modifier.padding(start = 12.dp),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        if (aberto) {
            val rotulosReforcos = p.reforcos.map { "${it.nome} ${Formatos.eur(it.mensalEur, 0)}" }
            LinhaEscolha("Reforço", rotulosReforcos, rotulosReforcos[p.reforcos.indexOf(reforco)]) { rotulo ->
                reforcoEscolhido = rotulosReforcos.indexOf(rotulo).coerceAtLeast(0)
            }
            LinhaEscolha("Dinheiro novo", listOf(NOVO_ETF, NOVO_METAS), if (novoNoEtf) NOVO_ETF else NOVO_METAS) { rotulo ->
                aoMudarNovo(rotulo == NOVO_ETF)
            }
            LinhaEscolha("Valores", listOf(VALORES_DE_HOJE, VALORES_DO_ANO), if (nominais) VALORES_DO_ANO else VALORES_DE_HOJE) { rotulo ->
                nominais = rotulo == VALORES_DO_ANO
            }
            LinhaEscolha("IRS", listOf(COM_IRS, SEM_IRS), if (comIrs) COM_IRS else SEM_IRS) { rotulo -> aoMudarIrs(rotulo == COM_IRS) }
            resumoEvolucao(p)?.let { (resumo, dica) -> TextoComDica(resumo, dica, tituloDica = "A tua evolução") }
        }
    }
}

private fun emAnos(anos: Int): String = if (anos == 1) "daqui a 1 ano" else "daqui a $anos anos"

/** O que se recebe por mês com mercados maus, no cenário do meio e com mercados bons. */
@Composable
private fun Cenarios(mes: Faixa) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(corTrilhoCenarios())
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        listOf("Mercados maus" to mes.p10, "Cenário do meio" to mes.p50, "Mercados bons" to mes.p90).forEach { (nome, v) ->
            Column(Modifier.weight(1f)) {
                Text(nome, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(Formatos.eur(v, 0), style = MaterialTheme.typography.titleSmall.numeros(), fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun corTrilhoCenarios() = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)

/** "10 anos / 2036", a barra (o cenário do meio e, mais clara, até aos mercados bons) e o valor por mês. */
@Composable
private fun LinhaAnoFuturo(rotulo: String, ano: String?, mes: Faixa, escala: Double, ativo: Boolean, aoTocar: (() -> Unit)?) {
    val letra = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val cor = MaterialTheme.colorScheme.primary
    val peso = if (ativo) FontWeight.SemiBold else FontWeight.Normal
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .then(if (ativo) Modifier.background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)) else Modifier)
            .then(if (aoTocar != null) Modifier.selectable(selected = ativo, role = Role.RadioButton, onClick = aoTocar) else Modifier)
            .heightIn(min = 44.dp)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.width(56.dp * letra)) {
            Text(rotulo, style = MaterialTheme.typography.bodyMedium, fontWeight = peso, maxLines = 1)
            if (ano != null) Text(ano, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Box(Modifier.weight(1f).height(12.dp)) {
            fun parte(v: Double) = if (escala > 0) (v / escala).toFloat().coerceIn(0.015f, 1f) else 0.015f
            Box(Modifier.fillMaxWidth(parte(mes.p90)).height(12.dp).clip(RoundedCornerShape(6.dp)).background(cor.copy(alpha = ALFA_BONS)))
            Box(Modifier.fillMaxWidth(parte(mes.p50)).height(12.dp).clip(RoundedCornerShape(6.dp)).background(cor))
        }
        Text(
            Formatos.eur(mes.p50, 0),
            Modifier.width(66.dp * letra),
            style = MaterialTheme.typography.bodyMedium.numeros(),
            fontWeight = if (ativo) FontWeight.SemiBold else FontWeight.Medium,
            textAlign = TextAlign.End,
            maxLines = 1,
        )
    }
}

private const val ALFA_BONS = 0.25f
private const val VALORES_DE_HOJE = "Euros de hoje"
private const val VALORES_DO_ANO = "Euros desse ano"
private const val NOVO_ETF = "ETF global"
private const val NOVO_METAS = "Pelas metas"
private const val COM_IRS = "Com 28%"
private const val SEM_IRS = "Sem"

/** Como se calcula: o método, o intervalo, os pressupostos e o IRS (o que antes enchia o cartão). */
private fun dicaProjecao(p: ProjecaoRendimentos, reforco: OpcaoReforco, nominais: Boolean): String {
    val comIrs = p.irs > 0
    val deOnde = if (reforco.nome == ProjecaoRendimentos.TEU_REFORCO) "a tua média dos últimos 12 meses" else "o reforço do plano"
    val volatilidade = Formatos.pct(p.volatilidade) + if (p.volatilidadeReal) ", a da tua carteira" else ", de referência"
    val metas = p.parteAcoesNovo?.let { " (as tuas metas: ${Formatos.pct(it, 0)} em ações e o resto no ETF de acumulação, que não paga)" } ?: ""
    return "Mediana de ${Formatos.numero(ProjecaoRendimentos.SIMULACOES.toDouble(), 0)} simulações de mercado, mês a mês, " +
        "como nos simuladores de reforma. O cenário do meio é a mediana: metade das simulações fica acima e " +
        "metade abaixo. Mercados maus é o percentil 10 e mercados bons o 90: 8 em cada 10 simulações ficam entre os dois.\n\n" +
        "Pressupostos: ${Formatos.eur(reforco.mensalEur, 0)} por mês para ações e ETFs ($deOnde); a carteira a crescer " +
        "${Formatos.pct(p.taxaMediana)} ao ano na mediana (o cenário base do teu plano), com volatilidade de $volatilidade, " +
        (if (comIrs) "e os dividendos reinvestidos depois dos 28% de IRS. " else "e os dividendos reinvestidos por inteiro. ") +
        "O que já tens rende ${Formatos.pct(p.taxaExistente)} " +
        "(a previsão de dividendos, já sem as vendas do plano); " +
        (
            if (p.novoNoEtf) {
                "o dinheiro novo vai todo para o ETF global de acumulação, que não paga dividendos: cresce em valor. "
            } else {
                "o dinheiro novo rende ${Formatos.pct(p.taxaNovo)}$metas. "
            }
        ) +
        "Certificados, P2P e saldos às taxas da tab Investimentos, sem reforços. O teu reforço fica sempre igual em euros: " +
        "com a inflação vale menos, e por isso «Vais pôr» é menor do que a soma, em euros de hoje.\n\n" +
        (
            if (comIrs) {
                "IRS: com 28%, a taxa liberatória sobre dividendos e juros, os valores são o que te fica depois do imposto. " +
                    "Sem IRS, tudo bruto. Vale também para o cartão «Quanto rende hoje».\n\n"
            } else {
                "IRS: desligado, os valores são brutos e os dividendos reinvestem-se por inteiro. Com 28%, ficam depois da " +
                    "taxa liberatória. Vale também para o cartão «Quanto rende hoje».\n\n"
            }
        ) +
        "Tudo se recalcula com os dados da folha. " +
        if (nominais) "Valores em euros de cada ano, sem descontar a inflação." else "Valores em euros de hoje (${Formatos.pct(ProjecaoRendimentos.INFLACAO, 0)} de inflação ao ano)."
}

/**
 * "Investes 446 €/mês (plano 400 €) · a carteira rendeu 8,3%/ano (plano 6,5%)", com a explicação no ⓘ.
 * Null se a folha não tiver nem o teu reforço nem a tua rendibilidade.
 */
private fun resumoEvolucao(p: ProjecaoRendimentos): Pair<String, String>? {
    val partes = mutableListOf<String>()
    val dica = mutableListOf<String>()
    p.teuReforco?.let { teu ->
        partes += "Investes ${Formatos.eur(teu.mensalEur, 0)}/mês" + (p.reforcoDoPlano?.let { " (plano ${Formatos.eur(it.mensalEur, 0)})" } ?: "")
        dica += "Investes: a média dos teus reforços nos últimos 12 meses fechados (tab Evolução Patrimonial)."
    }
    p.twrReal?.let { twr ->
        partes += "a carteira rendeu ${Formatos.pct(twr)}/ano (plano ${Formatos.pct(p.taxaMediana)})"
        dica += "Rendeu: o TWR anualizado com dividendos desde o início" +
            (p.ritmoUltimos12m?.let { " (${Formatos.pct(it)} nos últimos 12 meses)" } ?: "") + ". A projeção usa os " +
            "${Formatos.pct(p.taxaMediana)} do plano e não o teu passado: poucos anos, de mercado em alta e medidos em dólares, " +
            "não chegam para projetar trinta."
    }
    if (partes.isEmpty()) return null
    return partes.joinToString(" · ") to dica.joinToString("\n\n")
}

/** "Reforço  [O teu 446 €] [Plano 400 €]": uma linha de escolhas com o nome à esquerda. */
@Composable
private fun LinhaEscolha(nome: String, opcoes: List<String>, escolhida: String, aoEscolher: (String) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextoPequeno(nome, modifier = Modifier.width(58.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)))
        Filtros(opcoes, escolhida, compacto = true, quebrar = true, aoEscolher = aoEscolher)
    }
}
