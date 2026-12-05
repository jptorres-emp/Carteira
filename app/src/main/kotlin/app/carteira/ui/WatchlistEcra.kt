package app.carteira.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.carteira.dados.ItemWatchlist
import app.carteira.dados.Posicao
import app.carteira.dados.Procura
import app.carteira.dados.Sinais

@Composable
fun WatchlistEcra(estado: Estado, vm: CarteiraViewModel) {
    val d = estado.dados ?: return SemDados(estado, vm)
    var filtro by rememberSaveable { mutableStateOf("Todas") }
    var aberto by rememberSaveable { mutableStateOf("") }
    var procura by rememberSaveable { mutableStateOf("") }

    val tabelas = d.watchlist.map { it.tabela }.distinct()
    val nomes = tabelas.associateWith { nomeCurto(it) }
    val opcoes = listOf("Todas", FILTRO_JUSTO) + tabelas.map { nomes.getValue(it) }
    val porMargem = d.watchlist.sortedByDescending { it.margem ?: Double.NEGATIVE_INFINITY }
    val visiveis = porMargem.filter { w ->
        when (filtro) {
            "Todas" -> true
            // O mesmo critério da folha: 🟢 Subvalorizada ou 🟡 Perto do justo (sem sinal, usa a margem).
            FILTRO_JUSTO -> w.sinal?.let { it.startsWith("🟢") || it.startsWith("🟡") } ?: ((w.margem ?: -1.0) >= -0.20)
            else -> nomes[w.tabela] == filtro
        }
    }
    // Primeiro as que passam o teste de troca da folha (pelo ganho por ano); depois pela margem.
    val oportunidades = d.watchlist.filter { Sinais.compra(it.sinal) }
        .sortedWith(compareByDescending<ItemWatchlist> { ganhoDaTroca(it) ?: -1.0 }.thenByDescending { it.margem ?: 0.0 })

    // A procura passa por cima do filtro: todas as tabelas, pelo ticker (com ou sem a bolsa), pelo nome ou pelo
    // setor, sem acentos, e com letras trocadas se nada bater à letra. Empatadas, ficam pela margem.
    val aProcurar = Procura.normalizar(procura).isNotEmpty()
    val encontradas = if (aProcurar) Procura.procurar(porMargem, procura, { it.ticker }, { it.empresa }, { it.nota }) else null
    // Se não está na watchlist mas é uma posição, diz que está na carteira (e abre-a).
    val naCarteira = if (encontradas != null && encontradas.itens.isEmpty()) {
        Procura.procurar(d.posicoes, procura, { it.ticker }, { it.empresa }).itens.take(3)
    } else {
        emptyList()
    }

    // Vindo de um alerta: mostra a empresa aberta e desliza até ela.
    val lista = rememberLazyListState()
    val destaque = estado.destaqueWatchlist
    LaunchedEffect(destaque) {
        if (destaque == null) return@LaunchedEffect
        filtro = "Todas"
        procura = ""
        val k = porMargem.indexOfFirst { it.ticker == destaque }
        if (k >= 0) {
            aberto = porMargem[k].tabela + porMargem[k].ticker
            // Antes da lista: o aviso de erro (se houver), a procura, as oportunidades, os filtros e a contagem.
            val cabecalho = (if (estado.erro != null) 1 else 0) + 1 + (if (oportunidades.isNotEmpty()) 1 else 0) + 2
            runCatching { lista.animateScrollToItem(k + cabecalho) }
        }
        vm.destaqueMostrado()
    }

    ListaAtualizavel(estado, vm, lista) {
        item { CampoProcura(procura, "Procurar ticker ou empresa", { procura = it }) }
        if (encontradas != null) {
            val termo = "«${procura.trim()}»"
            item {
                TextoPequeno(
                    when {
                        encontradas.itens.isEmpty() -> "Nenhuma empresa da watchlist com $termo."
                        encontradas.parecidos -> "Nada com $termo à letra. Parecidas:"
                        encontradas.itens.size == 1 -> "1 empresa com $termo."
                        else -> "${encontradas.itens.size} empresas com $termo, das que batem melhor para as que batem pior."
                    },
                )
            }
            items(naCarteira, key = { "carteira:" + it.ticker }) { p ->
                EntradaNaCarteira(p) { vm.irPara(Ecra.Posicao(p.ticker)) }
            }
            items(encontradas.itens, key = { it.tabela + it.ticker }) { w ->
                val chave = w.tabela + w.ticker
                // Se só há uma, já vem aberta.
                CartaoWatchlist(w, aberto == chave || encontradas.itens.size == 1, { vm.irPara(Ecra.EmpresaWatchlist(w.ticker)) }) {
                    aberto = if (aberto == chave) "" else chave
                }
            }
            return@ListaAtualizavel
        }
        if (oportunidades.isNotEmpty()) item { CartaoOportunidades(oportunidades, vm) }
        item { Filtros(opcoes, filtro) { filtro = it } }
        item {
            TextoPequeno(
                "${visiveis.size} empresas, das mais baratas para as mais caras face ao valor justo da folha. " +
                    "Toca numa para ver a nota.",
            )
        }
        items(visiveis, key = { it.tabela + it.ticker }) { w ->
            val chave = w.tabela + w.ticker
            CartaoWatchlist(w, aberto == chave, { vm.irPara(Ecra.EmpresaWatchlist(w.ticker)) }) {
                aberto = if (aberto == chave) "" else chave
            }
        }
    }
}

/** Uma posição que bate com a procura mas não está na watchlist: toca para a abrir na Carteira. */
@Composable
private fun EntradaNaCarteira(p: Posicao, aoTocar: () -> Unit) {
    CartaoClicavel(aoTocar) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("${p.ticker} está na tua carteira", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                TextoPequeno(listOfNotNull(p.empresa, p.camada).joinToString(" · "))
            }
            Spacer(Modifier.width(8.dp))
            Text("Ver", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
    }
}

private const val FILTRO_JUSTO = "🟢🟡 Abaixo ou perto do justo"

/** "POTENCIAL CORE A" → "Core A". */
internal fun nomeCurto(tabela: String): String {
    val t = tabela.removePrefix("POTENCIAL").trim()
    return when (t.uppercase()) {
        "CORE A" -> "Core A"
        "CORE B" -> "Core B"
        "SATÉLITE" -> "Satélite"
        else -> t.lowercase().replaceFirstChar { it.uppercase() }
    }
}

@Composable
private fun CartaoWatchlist(w: ItemWatchlist, aberto: Boolean, aoDetalhes: () -> Unit, aoTocar: () -> Unit) {
    CartaoClicavel(aoTocar) {
        Column(
            Modifier.padding(horizontal = 14.dp, vertical = 10.dp).animateContentSize(),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(w.ticker, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.width(8.dp))
                        TextoPequeno(nomeCurto(w.tabela))
                    }
                    Text(
                        w.empresa ?: "",
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        "${Formatos.numero(w.preco)} → ${Formatos.numero(w.valorJusto)}",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        "margem ${Formatos.pctSinal(w.margem)}",
                        color = corDoSinal(w.margem),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                SeloZona(w.sinal)
                w.camadaPotencial?.let { TextoPequeno("camada: $it") }
            }
            if (aberto) {
                w.nota?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                w.testeTroca?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = if (it.startsWith("✓")) legivel(Paleta.verde) else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                w.prioridade?.let { LinhaValor("Prioridade", it) }
                LinhaValor("P/E atual / justo", "${Formatos.numero(w.pe, 1)} / ${Formatos.numero(w.peJusto, 1)}")
                w.moat?.let { LinhaValor("Moat", it) }
                w.crescimento?.let { LinhaValor("Crescimento esperado", Formatos.pct(it)) }
                w.fcfYield?.let { LinhaValor("FCF yield", Formatos.pct(it, 2)) }
                w.intervalo52s?.let { LinhaValor("Intervalo de 52 semanas", it) }
                // A checklist das camadas, o valor e a troca, num ecrã só para a empresa.
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = aoDetalhes) { Text("Ver detalhes e checklist") }
                }
            }
        }
    }
}

/** "✓ Avaliar troca com DUNA: +15,3%/ano" → 15,3. Só conta se o teste passou (✓). */
private fun ganhoDaTroca(w: ItemWatchlist): Double? {
    val t = w.testeTroca ?: return null
    if (!t.startsWith("✓")) return null
    return Regex("""\+(\d+(?:,\d+)?)%/ano""").find(t)?.groupValues?.get(1)?.replace(',', '.')?.toDoubleOrNull()
}

// ───────────────────────────── Oportunidades ─────────────────────────────

@Composable
private fun CartaoOportunidades(lista: List<ItemWatchlist>, vm: CarteiraViewModel) {
    Cartao("Oportunidades agora") {
        TextoPequeno(
            "${lista.size} abaixo do valor justo (🟢 Subvalorizada). Primeiro as que passam o teste de troca da folha, " +
                "pelo ganho por ano. Toca para abrir.",
        )
        lista.take(3).forEachIndexed { k, w ->
            if (k > 0) HorizontalDivider(color = corBordaCartao())
            Row(
                Modifier.fillMaxWidth().clickable { vm.abrir("W:${w.ticker}") }.padding(vertical = 2.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(w.ticker, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                    Text(
                        w.empresa ?: "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    w.testeTroca?.takeIf { it.startsWith("✓") }?.let { TextoPequeno(it, cor = Paleta.verde) }
                }
                Spacer(Modifier.width(8.dp))
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        "${Formatos.numero(w.preco)} → ${Formatos.numero(w.valorJusto)}",
                        style = MaterialTheme.typography.bodySmall.numeros(),
                    )
                    Text(
                        "margem ${Formatos.pctSinal(w.margem)}",
                        style = MaterialTheme.typography.labelMedium.numeros(),
                        color = corDoSinal(w.margem),
                    )
                }
            }
        }
    }
}
