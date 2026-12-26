package app.carteira.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import app.carteira.dados.AnoDaCarteira
import app.carteira.dados.Dados
import app.carteira.dados.MoedaComparacao
import app.carteira.dados.SoAcoes
import app.carteira.dados.RentabilidadeAnual
import kotlin.math.abs

/**
 * No fim do Património: quanto a carteira (ações e ETFs) rendeu de 1 de janeiro a 31 de dezembro de cada ano, em
 * percentagem e em dinheiro, do ano corrente para trás; por baixo, por ano desde o início e o ganho de todos os anos.
 * A moeda é a mesma do ecrã Objetivos.
 */
@Composable
internal fun CartaoRentabilidadeAnual(
    d: Dados,
    moeda: MoedaComparacao,
    aoMudarMoeda: (MoedaComparacao) -> Unit,
    aoComparar: () -> Unit,
    querSoAcoes: Boolean,
    aoMudarSoAcoes: (Boolean) -> Unit,
) {
    val dasAcoes = remember(d) { SoAcoes.anoAAno(d) }
    val soAcoes = querSoAcoes && dasAcoes != null
    val anos = remember(d, moeda, soAcoes) { RentabilidadeAnual.anos(d, moeda, soAcoes) }
    val tabela = (if (soAcoes) dasAcoes else d.anoAAno) ?: return
    if (anos.isEmpty()) return
    val dinheiro = { x: Double -> if (moeda == MoedaComparacao.EUR) Formatos.eurSinal(x) else Formatos.usdSinal(x) }
    Cartao(
        "Rentabilidade da carteira por ano",
        acao = "Comparar",
        aoAcao = aoComparar,
        dica = dicaRentabilidadeAnual(moeda, soAcoes),
    ) {
        if (dasAcoes != null) SeletorSoAcoes(soAcoes, aoMudarSoAcoes)
        remember(d) { SoAcoes.oQueFalta(d) }?.let { TextoPequeno("Para ver só as ações: $it.") }
        TextoPequeno("Quanto rendeu de 1 de janeiro a 31 de dezembro, com dividendos e sem contar os reforços.")
        Filtros(MoedaComparacao.entries.map { it.rotulo }, moeda.rotulo, compacto = true) { r -> aoMudarMoeda(MoedaComparacao.de(r)) }
        LinhasDosAnos(anos.reversed(), dinheiro)
        HorizontalDivider(color = corBordaCartao())
        val desde = "desde ${tabela.desde ?: "o início"}"
        tabela.porAno(moeda)?.carteira?.let { LinhaValor("Por ano, $desde", Formatos.pctSinal(it), cor = corDoSinal(it), destaque = true) }
        tabela.porAno(moeda)?.sp500?.let { LinhaValor("S&P 500 por ano", Formatos.pctSinal(it)) }
        // Só com todos os anos: uma soma a que falte um ano enganava.
        if (anos.all { it.ganho != null }) {
            val total = anos.sumOf { it.ganho ?: 0.0 }
            LinhaValor("Ganho $desde", dinheiro(total), cor = corDoSinal(total), destaque = true)
        }
    }
}

/** Cada ano numa linha: o ano (e o período, se não for inteiro), a barra que cresce do meio, a percentagem e o ganho. */
@Composable
private fun LinhasDosAnos(anos: List<AnoDaCarteira>, dinheiro: (Double) -> String) {
    val escala = anos.maxOf { abs(it.rentabilidade) }.takeIf { it > 0 } ?: 1.0
    val estiloAno = MaterialTheme.typography.labelLarge.numeros()
    val estiloPct = estiloAno.copy(fontWeight = FontWeight.SemiBold)
    val estiloPequeno = MaterialTheme.typography.labelSmall.numeros()
    // As colunas dos lados com a largura do maior texto, para as barras ficarem alinhadas.
    val medidor = rememberTextMeasurer()
    val densidade = LocalDensity.current
    val periodo = { y: AnoDaCarteira -> y.periodo.takeIf { y.parcial } }
    val larguraAno = with(densidade) {
        anos.maxOf { y ->
            maxOf(medidor.measure(y.ano.toString(), estiloAno).size.width, periodo(y)?.let { medidor.measure(it, estiloPequeno).size.width } ?: 0)
        }.toDp()
    } + 2.dp
    val larguraValor = with(densidade) {
        anos.maxOf { y ->
            maxOf(
                medidor.measure(Formatos.pctSinal(y.rentabilidade), estiloPct).size.width,
                y.ganho?.let { medidor.measure(dinheiro(it), estiloPequeno).size.width } ?: 0,
            )
        }.toDp()
    } + 2.dp
    anos.forEach { y ->
        Row(
            Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.width(larguraAno)) {
                Text(y.ano.toString(), style = estiloAno, maxLines = 1, softWrap = false)
                periodo(y)?.let {
                    Text(it, style = estiloPequeno, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, softWrap = false)
                }
            }
            Column(Modifier.weight(1f).padding(horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                BarraDivergente(y.rentabilidade, escala)
                y.sp500?.let { TextoPequeno("S&P 500 ${Formatos.pctSinal(it)}") }
            }
            Column(Modifier.width(larguraValor), horizontalAlignment = Alignment.End) {
                Text(
                    Formatos.pctSinal(y.rentabilidade),
                    style = estiloPct,
                    color = corDoSinal(y.rentabilidade),
                    maxLines = 1,
                    softWrap = false,
                )
                y.ganho?.let {
                    Text(dinheiro(it), style = estiloPequeno, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

private fun dicaRentabilidadeAnual(moeda: MoedaComparacao, soAcoes: Boolean): String =
    (
        if (soAcoes) {
            "Só as ações, sem os ETFs nem as obrigações: o valor delas em cada fim de mês (tab Ações Histórico), com os dividendos"
        } else {
            "A percentagem é a da tab Evolução Patrimonial (rentabilidade ano a ano): as ações e os ETFs, com dividendos"
        }
    ) + ", sem contar o dinheiro que entrou ou saiu. Cada compra ou venda conta pelos dias em que o dinheiro esteve investido." +
        " O primeiro ano só começa no fim de setembro e o corrente vai até hoje.\n\n" +
        "O valor por baixo é o que deu nesse ano: o que valia no fim menos o que valia no início, menos os " +
        "reforços, mais os dividendos (brutos)." +
        if (moeda == MoedaComparacao.EUR) {
            " Em euros, conta também o que o dólar subiu ou desceu."
        } else {
            " Em dólares, o câmbio não conta."
        } +
        "\n\nA percentagem não depende de quando puseste o dinheiro e o ganho depende: num ano em que reforçaste antes de uma " +
        "queda, podem ter sinais diferentes.\n\nEm «Comparar» vês os mesmos anos ao lado do S&P 500, do mundo e da taxa sem risco."

/** Com uma ponte anterior à 10, que não traz a tabela ano a ano. */
@Composable
internal fun AvisoPonteSemRentabilidadeAnual(vm: CarteiraViewModel) {
    Cartao("Rentabilidade da carteira por ano") {
        Text(
            "Para veres quanto a carteira rendeu em cada ano, atualiza a ponte da folha (versão 10 ou mais).",
            style = MaterialTheme.typography.bodyMedium,
        )
        TextButton(onClick = { vm.irPara(Ecra.Definicoes) }) { Text("Como atualizar") }
    }
}
