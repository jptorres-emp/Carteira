package app.carteira.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.carteira.dados.Ganhos
import app.carteira.dados.GrupoGanho
import app.carteira.dados.ItemGanho

private const val POR_ATIVO = "Por ativo"
private const val POR_ORIGEM = "Por origem"

@Composable
private fun corDoGanho(x: Double) = legivel(if (x >= 0) Paleta.verde else Paleta.vermelho)

/** Todo o dinheiro ganho e perdido até hoje: por ativo (toca num para ver o detalhe) ou por origem. */
@Composable
internal fun CartaoGanhos(g: Ganhos) {
    var vista by rememberSaveable { mutableStateOf(POR_ATIVO) }
    var aberto by rememberSaveable { mutableStateOf<String?>(null) }
    Cartao(
        "Ganhos e perdas até agora",
        dica = "Em euros e antes de impostos. Nas ações e nos ETFs: o que valem hoje, mais as vendas e os dividendos, menos " +
            "todas as compras, com as comissões e o câmbio de cada dia (também o que já vendeste). No resto: o valor atual " +
            "menos o investido, da tab Investimentos.\n\nA percentagem é sobre tudo o que puseste nesse ativo, não é por ano.",
    ) {
        Text(
            Formatos.eurSinal(g.totalEur, 0),
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.SemiBold,
            color = corDoGanho(g.totalEur),
        )
        TextoPequeno(
            "Ganhaste ${Formatos.eur(g.soGanhosEur, 0)} e perdeste ${Formatos.eur(-g.soPerdasEur, 0)}" +
                (g.desde?.let { ", desde ${mesCurto(it)}" } ?: "") + ".",
        )
        Seletor(listOf(POR_ATIVO, POR_ORIGEM), vista) { vista = it }
        if (vista == POR_ATIVO) {
            g.grupos.forEachIndexed { i, grupo ->
                if (i > 0) HorizontalDivider(color = corBordaCartao())
                LinhaGrupo(grupo, aberto == grupo.nome) { aberto = if (aberto == grupo.nome) null else grupo.nome }
            }
        } else {
            val (recebido, porRealizar) = g.porOrigem.partition { it.first.recebido }
            listOf("Já realizado" to recebido, "Ainda muda com o mercado" to porRealizar).filter { it.second.isNotEmpty() }.forEach { (titulo, linhas) ->
                Text(titulo, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                linhas.forEach { (o, eur) ->
                    Column {
                        LinhaValor(o.rotulo, Formatos.eurSinal(eur, 0), cor = corDoGanho(eur))
                        // Dentro de cada ativo só se vê a parte dele: aqui diz-se de que ativos vem a soma.
                        val partes = g.partesDe(o)
                        if (partes.isNotEmpty()) TextoPequeno(partes.joinToString(" · ") { (nome, x) -> "$nome ${Formatos.eurSinal(x, 0)}" })
                    }
                }
                LinhaValor("Soma", Formatos.eurSinal(linhas.sumOf { it.second }, 0), destaque = true)
            }
        }
        if (g.semRegisto.isNotEmpty()) {
            TextoPequeno("Sem ganho registado na folha: ${g.semRegisto.joinToString(", ")}. Se pagaram juros, não contam aqui.")
        }
    }
}

@Composable
private fun LinhaGrupo(g: GrupoGanho, aberto: Boolean, aoTocar: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth().clickable(onClick = aoTocar).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(g.nome, style = MaterialTheme.typography.bodyLarge)
                TextoPequeno(if (aberto) "Toca para fechar" else "Toca para ver o detalhe")
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    Formatos.eurSinal(g.totalEur, 0),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = corDoGanho(g.totalEur),
                )
                g.pct?.let { TextoPequeno(Formatos.pctSinal(it)) }
            }
        }
        if (aberto) DetalheGrupo(g)
    }
}

@Composable
private fun DetalheGrupo(g: GrupoGanho) {
    var todas by rememberSaveable(g.nome) { mutableStateOf(false) }
    Column(Modifier.padding(start = 12.dp, bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        LinhaValor("Puseste ao todo", Formatos.eur(g.baseEur, 0))
        if (g.partes.size > 1) g.partes.forEach { (o, eur) -> LinhaValor(o.rotulo, Formatos.eurSinal(eur, 0), cor = corDoGanho(eur)) }
        // Muitos (as ações): os 3 melhores e os 3 piores, com todos a um toque.
        val curtos = g.itens.size <= 7
        if (curtos || todas) {
            if (g.itens.size > 1) Titulo("Um a um")
            if (g.itens.size > 1) g.itens.forEach { LinhaItem(it) }
        } else {
            Titulo("Mais ganharam")
            g.itens.filter { it.ganhoEur > 0 && it.empresa }.take(3).forEach { LinhaItem(it) }
            val piores = g.itens.filter { it.ganhoEur < 0 }.takeLast(3).reversed()
            if (piores.isNotEmpty()) Titulo("Mais perderam")
            piores.forEach { LinhaItem(it) }
        }
        if (!curtos) TextButton(onClick = { todas = !todas }) { Text(if (todas) "Ver menos" else "Ver as ${g.itens.size}") }
    }
}

@Composable
private fun Titulo(texto: String) = Text(texto, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)

@Composable
private fun LinhaItem(i: ItemGanho) =
    LinhaValor(i.nome + if (i.vendida) " · vendida" else "", Formatos.eurSinal(i.ganhoEur, 0), cor = corDoGanho(i.ganhoEur))
