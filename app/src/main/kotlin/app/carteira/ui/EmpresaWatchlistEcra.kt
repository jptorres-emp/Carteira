package app.carteira.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.carteira.dados.ChecklistCamadas
import app.carteira.dados.CriteriosCamadas
import app.carteira.dados.ItemWatchlist

/**
 * Os detalhes de uma empresa da Watchlist: a checklist das camadas (cada critério de Core A e Core B, com o
 * porquê do limite) e a classificação no fim; o preço face ao valor justo; a rendibilidade indicativa e o
 * teste de troca da regra 14; e as notas da folha (porquê, quando comprar).
 */
@Composable
fun EmpresaWatchlistEcra(estado: Estado, vm: CarteiraViewModel, ticker: String) {
    val d = estado.dados ?: return SemDados(estado, vm)
    val w = d.watchlist.firstOrNull { it.ticker == ticker }
    if (w == null) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Text("$ticker já não está na watchlist.")
        }
        return
    }
    // Sem a ponte 9 não há os números de 5 anos: em vez da checklist, diz como a ter.
    val temChecklist = d.criteriosCamadas != null ||
        d.watchlist.any { it.roic5a != null || it.conversaoFcf != null || it.dividaEbitda != null || it.receitas5a != null }
    val check = ChecklistCamadas.de(w, d.criteriosCamadas ?: CriteriosCamadas())
    val naCarteira = d.posicoes.firstOrNull { it.ticker == w.ticker }
    val substituida = w.substituiria?.let { s -> d.posicoes.firstOrNull { it.ticker == s } }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { CabecalhoEmpresa(w) }
        if (naCarteira != null) {
            item {
                CartaoClicavel({ vm.irPara(Ecra.Posicao(naCarteira.ticker)) }) {
                    Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Já está na tua carteira (${naCarteira.camada ?: "—"})", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        Text("Ver", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
        item {
            if (temChecklist) {
                CartaoChecklist(w, check)
            } else {
                Cartao("Checklist das camadas") {
                    LinhaValor("Camada na folha", w.camadaPotencial ?: "—", destaque = true)
                    TextoPequeno(
                        "Para ver critério a critério onde passa e onde falha, publica a ponte 9 na folha " +
                            "(Extensões > Apps Script > Implementar > Gerir implementações > Nova versão).",
                    )
                }
            }
        }
        item { CartaoPrecoEValor(w) }
        // Se já a tens, os alertas são os mesmos da página da posição.
        if (naCarteira != null) {
            item { CartaoAlertasPreco(estado, vm, "P:${w.ticker}") }
        } else if (w.preco != null) {
            item { CartaoAlertasPreco(estado, vm, "W:${w.ticker}", valorJusto = w.valorJusto) }
        }
        item { CartaoRetornoETroca(w, substituida?.ticker) { t -> vm.irPara(Ecra.Posicao(t)) } }
        w.porque?.let { texto -> item { Cartao("Porquê") { Text(texto, style = MaterialTheme.typography.bodyMedium) } } }
        w.comprarQuando?.let { texto ->
            item { Cartao("Comprar quando / reconsiderar se") { Text(texto, style = MaterialTheme.typography.bodyMedium) } }
        }
        item {
            TextoPequeno(
                "Da tab Watchlist da folha. Os limites de cada camada são os da tab Regras da Carteira (secção 1) e " +
                    "a camada é a mesma conta da coluna Camada potencial (regras 2 e 14). Análise, não aconselhamento financeiro.",
            )
        }
    }
}

// ───────────────────────────── Cabeçalho ─────────────────────────────

@Composable
private fun CabecalhoEmpresa(w: ItemWatchlist) {
    Cartao {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(w.ticker, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                w.empresa?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    "${Formatos.numero(w.preco)} → ${Formatos.numero(w.valorJusto)}",
                    style = MaterialTheme.typography.titleSmall.numeros(),
                )
                Text(
                    "margem ${Formatos.pctSinal(w.margem)}",
                    color = legivel(corDoSinal(w.margem)),
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
        w.nota?.let { TextoPequeno(it) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            SeloZona(w.sinal)
            w.camadaPotencial?.let { SeloEstado(it, corDaCamada(it)) }
            TextoPequeno("tabela ${nomeCurto(w.tabela)}")
        }
        w.prioridade?.let { TextoPequeno(if (it.startsWith("Prioridade", ignoreCase = true)) it else "Prioridade: $it") }
    }
}

// ───────────────────────────── Checklist ─────────────────────────────

@Composable
private fun CartaoChecklist(w: ItemWatchlist, r: ChecklistCamadas.Resultado) {
    Cartao("Checklist das camadas", dica = "Os mesmos testes da coluna Camada potencial da Watchlist. $DICA_CHECKLIST") {
        ListaCriterios(r)
        HorizontalDivider(color = corBordaCartao())
        Spacer(Modifier.height(2.dp))
        ResultadoCamada(w, r)
    }
}

@Composable
private fun ResultadoCamada(w: ItemWatchlist, r: ChecklistCamadas.Resultado) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Classificação", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        SeloEstado(r.camada, corDaCamada(r.camada))
    }
    val linhas = buildList {
        addAll(linhasDasFalhas(r))
        if (r.mantidaPelaRegra14) {
            add(
                "Fica ${r.camada} pela regra 14: é a 1.ª revisão a falhar só no crescimento, por isso mantém a camada " +
                    "até à revisão seguinte (a vigiar e sem compras).",
            )
        }
        linhaAVigiar(r)?.let { add(it) }
        // Se os números já não condizem com a tabela onde está (na folha, a célula fica amarela).
        val daTabela = nomeCurto(w.tabela)
        if (daTabela in listOf("Core A", "Core B", "Satélite") && daTabela != r.camada) {
            add("Está na tabela $daTabela da Watchlist, mas os números dão ${r.camada}.")
        }
        // Os limites da app vêm da folha; se mesmo assim a folha disser outra coisa, mostra as duas.
        w.camadaPotencial?.let { folha -> if (folha != r.camada) add("A folha diz $folha (os limites mudaram desde a última leitura?).") }
    }
    linhas.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
}

// ───────────────────────────── Preço e valor ─────────────────────────────

@Composable
private fun CartaoPrecoEValor(w: ItemWatchlist) {
    Cartao("Preço e valor justo", dica = "Valor justo = EPS dos últimos 12 meses × o teu P/E justo (azul na folha). Margem = valor justo ÷ preço − 1.") {
        LinhaValor("Preço", Formatos.numero(w.preco))
        LinhaValor("EPS (12 meses)", Formatos.numero(w.eps))
        LinhaValor("P/E hoje · justo", "${vezesP(w.pe)} · ${vezesP(w.peJusto)}")
        LinhaValor("Valor justo", Formatos.numero(w.valorJusto), destaque = true)
        LinhaValor("Margem", Formatos.pctSinal(w.margem), cor = corDoSinal(w.margem))
        w.dividendYield?.let { LinhaValor("Dividendo (yield)", Formatos.pct(it, 2)) }
        w.intervalo52s?.let { texto ->
            LinhaValor("Intervalo de 52 semanas", texto)
            fracaoDoIntervalo(texto)?.let { f ->
                // A barra vai do mínimo ao máximo das 52 semanas; o preço de hoje é onde a cor acaba.
                Box(
                    Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                ) {
                    Box(Modifier.fillMaxWidth(f).fillMaxHeight().background(Paleta.marinhoClaro))
                }
                Row {
                    TextoPequeno("mínimo", Modifier.weight(1f))
                    TextoPequeno("máximo")
                }
            }
        }
    }
}

private fun vezesP(x: Double?): String = if (x == null) "—" else Formatos.numero(x, 1) + "x"

/** "21% do intervalo" → 0,21. */
internal fun fracaoDoIntervalo(texto: String): Float? =
    Regex("""(-?\d+(?:[.,]\d+)?)\s*%""").find(texto)?.groupValues?.get(1)?.replace(',', '.')?.toFloatOrNull()
        ?.let { (it / 100f).coerceIn(0f, 1f) }

// ───────────────────────────── Retorno e troca ─────────────────────────────

@Composable
private fun CartaoRetornoETroca(w: ItemWatchlist, posicaoSubstituida: String?, abrirPosicao: (String) -> Unit) {
    Cartao(
        "Retorno e teste de troca",
        dica = "Regra 14: só se troca por uma candidata de camada igual ou superior, com a rendibilidade indicativa (a mesma " +
            "fórmula dos dois lados) pelo menos 2 pp/ano acima da posição depois do custo fiscal, e confirmada pela " +
            "avaliação de 3 cenários. O dividendo está dentro do FCF yield.",
    ) {
        LinhaValor("FCF yield hoje", Formatos.pct(w.fcfYield, 1))
        // O crescimento que conta é o que sobra da rendibilidade (o esperado, ou o dos 5 anos, até ao teto).
        val crescimentoUsado = if (w.rendIndicativa != null && w.fcfYield != null) w.rendIndicativa - w.fcfYield else null
        LinhaValor(
            if (w.crescimento != null) "+ crescimento esperado" else "+ crescimento (5 anos)",
            Formatos.pct(crescimentoUsado ?: w.crescimento ?: w.receitas5a),
        )
        LinhaValor("= Rend. indicativa", Formatos.pct(w.rendIndicativa), destaque = true)
        if (w.substituiria != null) {
            HorizontalDivider(color = corBordaCartao())
            LinhaValor("Substituiria", w.substituiria)
            LinhaValor("Rend. indicativa dela", Formatos.pct(w.rendIndicativaDela))
            LinhaValor("Custo fiscal da troca", "${Formatos.pct(w.custoFiscalTroca)}/ano")
            val vantagem = if (w.rendIndicativa != null && w.rendIndicativaDela != null) {
                w.rendIndicativa - w.rendIndicativaDela - (w.custoFiscalTroca ?: 0.0)
            } else {
                null
            }
            vantagem?.let { LinhaValor("Vantagem depois do imposto", "${Formatos.pctSinal(it)}/ano", cor = if (it >= 0.02) Paleta.verde else Paleta.vermelho) }
        }
        w.testeTroca?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = when {
                    it.startsWith("✓") -> legivel(Paleta.verde)
                    it.startsWith("⏳") -> legivel(Paleta.ambar)
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
        if (posicaoSubstituida != null) {
            Text(
                "Ver $posicaoSubstituida na carteira",
                Modifier.clickable { abrirPosicao(posicaoSubstituida) }.padding(vertical = 2.dp),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}
