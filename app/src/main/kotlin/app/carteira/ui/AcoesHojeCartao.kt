package app.carteira.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.carteira.dados.Dados
import app.carteira.dados.DiaDasAcoes
import app.carteira.dados.MovimentoDoDia
import kotlin.math.abs

/**
 * As ações no dia de hoje, por baixo do património: quanto valem, quanto mexeram (sem os ETFs), quantas sobem e
 * descem e quanto mexeu o S&P 500. A lista abre num toque, com o valor e o dia de cada uma, da que mais deu para a que
 * mais tirou em euros.
 */
@Composable
internal fun CartaoAcoesHoje(d: Dados, vm: CarteiraViewModel) {
    val dia = remember(d) { DiaDasAcoes.de(d) } ?: return
    var aberta by rememberSaveable { mutableStateOf(false) }
    Cartao(
        "Ações hoje",
        acao = if (aberta) "Mostrar menos" else "Ver todas",
        aoAcao = { aberta = !aberta },
        dica = "O valor das tuas ações, sem os ETFs, e quanto mexeram hoje: a variação do preço de cada uma (coluna Var. Dia % " +
            "da tab Carteira) sobre o que tens. O câmbio do dia não conta. O S&P 500 é o índice em dólares, também só o preço. " +
            "Com a bolsa fechada, é a variação da última sessão.",
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                Formatos.eur(dia.valorEur, 0),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.headlineSmall.numeros(),
                fontWeight = FontWeight.SemiBold,
            )
            dia.mudancaEur?.let { m ->
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        "${seta(m)}${ganhoDoDia(m)}",
                        style = MaterialTheme.typography.titleMedium.numeros(),
                        fontWeight = FontWeight.SemiBold,
                        color = corDoSinal(m),
                    )
                    dia.mudancaPct?.let {
                        Text(Formatos.pctSinal(it, 2), style = MaterialTheme.typography.labelLarge.numeros(), color = corDoSinal(it))
                    }
                }
            }
        }
        if (dia.mudancaEur == null) {
            TextoPequeno("A folha ainda não tem a variação de hoje.")
        } else {
            SobemEDescem(dia)
        }
        dia.sp500Pct?.let { Sp500NoDia(it, dia.contraSp500) }
        if (aberta) {
            TabelaDoDia(dia.movimentos, vm)
            // Também no fim: com muitas ações, o do título já ficou para trás.
            TextButton(onClick = { aberta = false }, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Fechar a lista") }
        }
    }
}

/** Abaixo de 1 € com cêntimos, para uma mudança pequena não aparecer como "−0 €". */
private fun ganhoDoDia(x: Double?): String = Formatos.eurSinal(x, if (x != null && x != 0.0 && abs(x) < 1) 2 else 0)

private fun seta(x: Double) = if (x > 0) "▲ " else if (x < 0) "▼ " else ""

/** O que deram as que sobem contra o que tiraram as que descem: a barra e quantas são de cada lado. */
@Composable
private fun SobemEDescem(dia: DiaDasAcoes) {
    if (dia.ganhosEur > 0 || dia.perdasEur < 0) {
        BarraEmpilhada(
            listOf(dia.ganhosEur to Paleta.verde, abs(dia.perdasEur) to Paleta.vermelho).filter { it.first > 0 },
            altura = 8.dp,
        )
    }
    LinhaLegendas(espaco = 16.dp) {
        if (dia.aSubir.isNotEmpty()) Legenda(Paleta.verde, contar(dia.aSubir.size, "sobe", "sobem"), ganhoDoDia(dia.ganhosEur))
        if (dia.aDescer.isNotEmpty()) Legenda(Paleta.vermelho, contar(dia.aDescer.size, "desce", "descem"), ganhoDoDia(dia.perdasEur))
        if (dia.semMudar > 0) Legenda(MaterialTheme.colorScheme.outline, contar(dia.semMudar, "sem mudar", "sem mudar"))
    }
}

/** O S&P 500 no mesmo dia e a diferença para as ações, em pontos percentuais. */
@Composable
private fun Sp500NoDia(sp500: Double, diferenca: Double?) {
    HorizontalDivider(color = corBordaCartao())
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("S&P 500 hoje", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            diferenca?.let { TextoPequeno(compararComSp500(it)) }
        }
        Text(
            "${seta(sp500)}${Formatos.pctSinal(sp500, 2)}",
            modifier = Modifier.padding(start = 12.dp),
            style = MaterialTheme.typography.titleMedium.numeros(),
            fontWeight = FontWeight.SemiBold,
            color = corDoSinal(sp500),
        )
    }
}

/** Menos de 0,05 pontos não chega a ser diferença: os preços da folha chegam com minutos de atraso. */
internal fun compararComSp500(diferenca: Double): String {
    if (abs(diferenca) < 0.0005) return "As tuas ações estão a par do índice"
    return "As tuas ações estão " + Formatos.pp(abs(diferenca), 2).removePrefix("+") + if (diferenca > 0) " acima" else " abaixo"
}

private fun contar(n: Int, um: String, varios: String) = "$n ${if (n == 1) um else varios}"

/** Quanto espaço leva cada coluna: a ação, o valor, a variação e o que isso vale em euros. */
private const val PESO_ACAO = 1.3f
private const val PESO_NUMERO = 1f

/** Uma linha por ação; tocar abre o detalhe. */
@Composable
private fun TabelaDoDia(movimentos: List<MovimentoDoDia>, vm: CarteiraViewModel) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val unidade = maxWidth / (PESO_ACAO + 3 * PESO_NUMERO)
        val base = MaterialTheme.typography.labelLarge.numeros()
        // As letras grandes encolhem o que for preciso para nenhum número ficar cortado.
        val estiloAcao = estiloQueCabeEm(movimentos.map { it.ticker }, unidade * PESO_ACAO - 6.dp, base)
        val estiloNumero = estiloQueCabeEm(
            movimentos.flatMap { listOf(Formatos.eur(it.valorEur, 0), Formatos.pctSinal(it.variacao, 2), ganhoDoDia(it.impactoEur)) },
            unidade * PESO_NUMERO - 6.dp,
            base.copy(fontWeight = FontWeight.SemiBold),
        )
        Column {
            Row(Modifier.fillMaxWidth().padding(bottom = 2.dp)) {
                CabecalhoDoDia("Ação", Modifier.weight(PESO_ACAO), TextAlign.Start)
                listOf("Valor", "Hoje", "Ganho").forEach { CabecalhoDoDia(it, Modifier.weight(PESO_NUMERO), TextAlign.End) }
            }
            movimentos.forEachIndexed { k, m ->
                if (k > 0) HorizontalDivider(color = corBordaCartao())
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(onClickLabel = "Abrir ${m.nome}") { vm.abrir("P:${m.ticker}") }
                        .padding(vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val neutra = MaterialTheme.colorScheme.onSurfaceVariant
                    CelulaDoDia(m.ticker, estiloAcao, MaterialTheme.colorScheme.onSurface, Modifier.weight(PESO_ACAO), TextAlign.Start)
                    CelulaDoDia(Formatos.eur(m.valorEur, 0), estiloNumero.copy(fontWeight = FontWeight.Normal), neutra, Modifier.weight(PESO_NUMERO))
                    CelulaDoDia(Formatos.pctSinal(m.variacao, 2), estiloNumero, corDoSinal(m.variacao), Modifier.weight(PESO_NUMERO))
                    CelulaDoDia(ganhoDoDia(m.impactoEur), estiloNumero.copy(fontWeight = FontWeight.Normal), neutra, Modifier.weight(PESO_NUMERO))
                }
            }
        }
    }
}

@Composable
private fun CabecalhoDoDia(texto: String, modifier: Modifier, alinhar: TextAlign) {
    Text(
        texto,
        modifier = modifier,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = alinhar,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun CelulaDoDia(texto: String, estilo: TextStyle, cor: Color, modifier: Modifier, alinhar: TextAlign = TextAlign.End) {
    Text(texto, modifier = modifier, style = estilo, color = cor, textAlign = alinhar, maxLines = 1, softWrap = false)
}
