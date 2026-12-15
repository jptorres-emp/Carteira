package app.carteira.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.carteira.dados.Dados
import app.carteira.dados.EstadoLucro
import app.carteira.dados.LucroComDividendos
import app.carteira.dados.LucroDaCamada
import app.carteira.dados.LucroDaPosicao

/*
 * A vista "Lucro" da Carteira: estou em lucro sem os dividendos? E com eles? Por camada (como as vistas Pesos e
 * Camadas) e posição a posição, com as duas colunas sempre na mesma ordem e alinhadas: sem dividendos à esquerda,
 * com dividendos à direita. As posições ficam em três grupos, pela resposta.
 */

/** A largura de cada coluna de valores: igual em todas as linhas, para as colunas alinharem. */
private val LARGURA_VALOR = 92.dp

/** As duas colunas por baixo do título: o cartão do resumo e o cabeçalho de cada grupo. */
@Composable
private fun CabecalhoColunas(modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
        Spacer(Modifier.weight(1f))
        listOf("Sem dividendos", "Com dividendos").forEach { rotulo ->
            Text(
                rotulo,
                Modifier.width(LARGURA_VALOR),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.End,
            )
        }
    }
}

/** Euros e, por baixo, a percentagem do que pagaste: verde em lucro, vermelho em prejuízo. */
@Composable
private fun ValorLucro(eur: Double, pct: Double?, destaque: Boolean = false) {
    Column(Modifier.width(LARGURA_VALOR), horizontalAlignment = Alignment.End) {
        Text(
            Formatos.eurSinal(eur),
            style = (if (destaque) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodySmall).numeros(),
            fontWeight = if (destaque) FontWeight.Bold else FontWeight.SemiBold,
            color = corDoSinal(eur),
            maxLines = 1,
        )
        if (pct != null) {
            Text(
                Formatos.pctSinal(pct),
                style = MaterialTheme.typography.labelSmall.numeros(),
                color = corDoSinal(eur),
                maxLines = 1,
            )
        }
    }
}

/** O ponto da cor da camada (a mesma das vistas Pesos e Camadas). */
@Composable
private fun PontoCamada(cor: Color) {
    Box(Modifier.size(8.dp).background(cor, CircleShape))
}

/**
 * O resumo: quantas posições estão em lucro sem e com os dividendos, e cada camada nas duas colunas. Só as posições
 * que tens; as já vendidas numa linha que abre as Vendas.
 */
@Composable
private fun CartaoLucroPorCamada(
    camadas: List<LucroDaCamada>,
    corDaCamada: (String) -> Color,
    vendidas: Pair<Int, Double>?,
    aoVerVendas: () -> Unit,
) {
    val n = camadas.sumOf { it.posicoes.size }
    val semDiv = camadas.sumOf { it.emLucroSemDividendos }
    val comDiv = camadas.sumOf { it.emLucroComDividendos }
    val totalSem = camadas.sumOf { it.semDividendosEur }
    val totalCom = camadas.sumOf { it.comDividendosEur }
    val comprado = camadas.sumOf { it.compradoEur }
    Cartao(
        "Em lucro sem e com dividendos?",
        dica = "Sem dividendos: o que valem hoje + o que já recebeste nas vendas − o que pagaste nas compras, com as " +
            "comissões e o câmbio de cada dia. Com dividendos: o mesmo, mais os dividendos brutos que recebeste. A " +
            "diferença entre as duas colunas são só os dividendos. Antes de impostos.\n\nO ganho da vista Lista é só o " +
            "preço das ações que tens, por isso pode ser diferente nas posições de onde já vendeste uma parte. Aqui só " +
            "entram as posições que tens: o lucro do topo também conta as já vendidas e os dividendos de antes do " +
            "detalhe por empresa.",
    ) {
        Text(
            "Em lucro: $semDiv de $n sem dividendos · $comDiv de $n com dividendos",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
        )
        CabecalhoColunas(Modifier.padding(top = 4.dp))
        camadas.forEach { c ->
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    PontoCamada(corDaCamada(c.camada))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "${c.camada} · ${c.posicoes.size}",
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                ValorLucro(c.semDividendosEur, c.semDividendosPct)
                ValorLucro(c.comDividendosEur, c.comDividendosPct)
            }
        }
        HorizontalDivider(color = corBordaCartao())
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Total do que tens", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            ValorLucro(totalSem, if (comprado > 0) totalSem / comprado else null, destaque = true)
            ValorLucro(totalCom, if (comprado > 0) totalCom / comprado else null, destaque = true)
        }
        if (vendidas != null && vendidas.first > 0) {
            Text(
                "Já vendidas: ${plural(vendidas.first, "empresa", "empresas")} · ${Formatos.eurSinal(vendidas.second)} com " +
                    "dividendos ›",
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClickLabel = "Ver as vendas", onClick = aoVerVendas)
                    .padding(vertical = 6.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

/** O título de um grupo (a resposta), o que quer dizer e as duas colunas. */
@Composable
private fun CabecalhoEstado(estado: EstadoLucro, n: Int) {
    Column(Modifier.fillMaxWidth().padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            "${estado.emoji} ${estado.titulo} · $n",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        TextoPequeno(estado.explicacao)
        // Alinhadas com os valores dentro dos cartões (margem de 14 dp e a borda).
        CabecalhoColunas(Modifier.padding(top = 2.dp, end = 15.dp))
    }
}

/** Uma posição: o ticker, a camada e o nome; o lucro sem e com os dividendos. */
@Composable
private fun LinhaLucro(l: LucroDaPosicao, cor: Color, aoTocar: () -> Unit) {
    CartaoClicavel(aoTocar) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(l.ticker, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PontoCamada(cor)
                    Spacer(Modifier.width(4.dp))
                    TextoPequeno(l.camada)
                }
                Text(
                    l.nome,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            ValorLucro(l.semDividendosEur, l.semDividendosPct)
            ValorLucro(l.comDividendosEur, l.comDividendosPct)
        }
    }
}

/**
 * Os itens da vista Lucro: o resumo por camada (todas as posições que tens) e as posições que passam a procura e o
 * filtro, em três grupos pela resposta e, em cada um, do maior para o menor lucro com dividendos.
 */
internal fun LazyListScope.itensLucro(
    d: Dados,
    visiveis: Set<String>,
    corDaCamada: (String) -> Color,
    aoVerVendas: () -> Unit,
    abrir: (LucroDaPosicao) -> Unit,
) {
    val todas = LucroComDividendos.de(d)
    if (todas.isEmpty()) {
        item(key = "lucro-sem-dados") {
            Cartao {
                TextoPequeno(
                    "Para veres o lucro sem e com dividendos, a app precisa das transações da folha (ponte da versão 4 " +
                        "ou mais: Mais > Definições).",
                )
            }
        }
        return
    }
    val fechadas = d.historico.fechadas
    item(key = "lucro-camadas") {
        CartaoLucroPorCamada(
            LucroComDividendos.porCamada(todas),
            corDaCamada,
            fechadas.size to fechadas.sumOf { it.lucroEur },
            aoVerVendas,
        )
    }
    val lista = todas.filter { it.ticker in visiveis }
    item(key = "lucro-contagem") {
        TextoPequeno(
            if (lista.isEmpty()) {
                "Nenhuma posição com esta procura ou este filtro."
            } else {
                "${plural(lista.size, "posição", "posições")} · em cada grupo, do maior para o menor lucro com dividendos."
            },
        )
    }
    EstadoLucro.entries.forEach { estado ->
        val doEstado = lista.filter { it.estado == estado }.sortedByDescending { it.comDividendosEur }
        if (doEstado.isNotEmpty()) {
            item(key = "lucro-${estado.name}") { CabecalhoEstado(estado, doEstado.size) }
            items(doEstado, key = { "lucro-${it.ticker}" }) { l -> LinhaLucro(l, corDaCamada(l.camada)) { abrir(l) } }
        }
    }
    // As posições sem transações na folha não têm estas contas: diz quais são, para não parecer que faltam.
    val semContas = visiveis.filter { d.historico.de(it) == null }
    if (semContas.isNotEmpty()) {
        item(key = "lucro-sem-contas") {
            TextoPequeno("Sem transações na folha (ficam de fora): ${semContas.sorted().joinToString(", ")}.")
        }
    }
}
