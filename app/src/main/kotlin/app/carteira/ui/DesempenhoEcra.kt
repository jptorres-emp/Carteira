package app.carteira.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.carteira.dados.Dados
import app.carteira.dados.Desempenho
import app.carteira.dados.DesempenhoParte
import app.carteira.dados.GrupoDesempenho
import app.carteira.dados.Historico
import app.carteira.dados.Objetivo
import app.carteira.dados.Obrigacoes
import app.carteira.dados.Parte
import app.carteira.dados.Rentabilidade
import app.carteira.dados.RentabilidadeMensal
import app.carteira.dados.SerieAcoes
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.max

/**
 * Separador Desempenho ("como estou a ir?"): só as ações (as tuas escolhas), só os ETFs e a carteira toda, cada
 * uma contra o mesmo dinheiro no S&P 500 e no mundo, em euros; de onde vem a diferença (por camada); as
 * obrigações contra o dinheiro sem risco; e, na carteira, o mês a mês, o risco e os objetivos da folha.
 */
@Composable
fun DesempenhoEcra(estado: Estado, vm: CarteiraViewModel) {
    val d = estado.dados ?: return SemDados(estado, vm)
    val des = remember(d) { Desempenho.de(d) }
    ListaAtualizavel(estado, vm) {
        if (des == null) {
            item {
                Cartao("Desempenho") {
                    Text(
                        "Para veres o lucro das ações e dos ETFs desde a primeira compra e a comparação com o S&P 500, " +
                            "atualiza a ponte da folha (versão 5 ou mais).",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    TextButton(onClick = { vm.irPara(Ecra.Definicoes) }) { Text("Como atualizar") }
                }
            }
            itensCarteiraDaFolha(d, vm)
            return@ListaAtualizavel
        }
        val partes = des.partes
        val parte = estado.parteDesempenho.takeIf { it in partes } ?: partes.first()
        val p = des.de(parte) ?: return@ListaAtualizavel
        item { Filtros(partes.map { it.rotulo }, parte.rotulo) { r -> Parte.entries.firstOrNull { it.rotulo == r }?.let(vm::escolherParteDesempenho) } }
        item { CartaoResposta(p) }
        item { MosaicosParte(p) }
        if (p.vsIndiceEur != null && p.grupos.size >= 2) item { CartaoAtribuicao(p, vm) }
        if (parte == Parte.ACOES) {
            val tens = p.contraIndice.filter { it.aberta }
            if (tens.size >= 2) item { CartaoMelhoresPiores(tens, vm) }
            d.serieAcoes?.let { serie -> item { CartaoMesAMesAcoes(d, serie) } }
        }
        if (parte == Parte.ETFS) des.obrigacoes?.let { o -> item { CartaoObrigacoes(o) } }
        item { EntradaContraIndice(p) { vm.irPara(Ecra.Indice) } }
        item { EntradaVendas(d, d.historico) { vm.irPara(Ecra.Vendas) } }
        if (parte == Parte.CARTEIRA) itensCarteiraDaFolha(d, vm)
        if (p.semIndice.isNotEmpty()) {
            item {
                TextoPequeno(
                    "Sem comparação por faltar o preço do S&P 500 de alguma transação: ${p.semIndice.joinToString(", ")}.",
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                )
            }
        }
    }
}

/** "abr/22", sem quebrar a linha a seguir à barra. */
private fun mesAno(dia: LocalDate?): String = dia?.let { mesCurto(it.toString().take(7)).replace("/", "/\u2060") } ?: "—"

/** O cartão do topo: quanto vale, quanto ganhou desde a primeira compra e a diferença para o S&P 500. */
@Composable
private fun CartaoResposta(p: DesempenhoParte) {
    val titulo = when (p.parte) {
        Parte.ACOES -> "Só ações"
        Parte.ETFS -> "Só ETFs"
        Parte.CARTEIRA -> "Carteira toda (ações e ETFs)"
    }
    val vendidas = if (p.parte == Parte.ETFS) "vendidos" else "vendidas"
    val dica = buildString {
        append("Lucro = o que valem hoje + o que recebeste nas vendas + os dividendos − o que pagaste nas compras, ")
        append("em euros, com as comissões e o câmbio de cada dia.")
        append("\n\nContra o S&P 500: cada compra põe os mesmos euros no VUAA nesse dia e cada venda tira os mesmos ")
        append("euros, como a tab Validação S&P 500. A percentagem é sobre o que o VUAA valeria hoje.")
        if (p.dividendosSemEmpresaEur != 0.0) {
            append("\n\nInclui ${Formatos.eur(p.dividendosSemEmpresaEur, 0)} de dividendos que a folha não liga a nenhuma ")
            append("empresa (os de antes do detalhe por empresa): contam nas ações, como na folha.")
        }
    }
    Cartao(titulo, dica = dica) {
        TextoPequeno("${p.abertas} que tens · ${p.fechadas} já $vendidas · desde ${mesAno(p.desde)}")
        Text(
            Formatos.eur(p.valorEur, 0),
            style = MaterialTheme.typography.headlineMedium.numeros(),
            fontWeight = FontWeight.SemiBold,
        )
        val lucro = p.lucroEur
        Text(
            "${seta(lucro)} Lucro ${Formatos.eurSinal(lucro)} (${Formatos.pctSinal(p.lucroPct)})",
            style = MaterialTheme.typography.titleSmall.numeros(),
            color = corDoSinal(lucro),
            fontWeight = FontWeight.Medium,
        )
        val vs = p.vsIndiceEur
        if (vs != null) {
            Text(
                "${seta(vs)} ${Formatos.eur(abs(vs), 0)} ${if (vs >= 0) "à frente do" else "atrás do"} S&P 500" +
                    (p.vsIndicePct?.let { " (${Formatos.pct(abs(it))})" } ?: ""),
                style = MaterialTheme.typography.titleSmall.numeros(),
                color = corDoSinal(vs),
                fontWeight = FontWeight.SemiBold,
            )
            TextoPequeno("com o mesmo dinheiro, nas mesmas datas")
        }
    }
}

/** ▲ ou ▼: o sentido nunca vai só na cor. */
private fun seta(x: Double): String = if (x >= 0) "▲" else "▼"

/** A TIR contra a do S&P 500 e a diferença para o mundo (VWCE), lado a lado. */
@Composable
private fun MosaicosParte(p: DesempenhoParte) {
    LinhaDeMosaicos {
        Mosaico(
            "Por ano (TIR)",
            p.tir?.let { Formatos.pct(it) } ?: "—",
            Modifier.weight(1f).fillMaxHeight(),
            detalhe = when {
                p.tir == null -> "menos de 1 ano de história"
                p.tirIndice != null -> "S&P 500: ${Formatos.pct(p.tirIndice)}"
                else -> null
            },
            corDetalhe = if (p.tir != null && p.tirIndice != null) corDoSinal(p.tir - p.tirIndice) else androidx.compose.ui.graphics.Color.Unspecified,
        )
        val mundo = p.vsMundoEur
        if (mundo != null) {
            Mosaico(
                "Contra o mundo (VWCE)",
                Formatos.eurSinal(mundo),
                Modifier.weight(1f).fillMaxHeight(),
                detalhe = p.vsMundoPct?.let { (if (it >= 0) "à frente " else "atrás ") + Formatos.pct(abs(it)) },
                corDetalhe = corDoSinal(mundo),
            )
        }
    }
}

// ───────────────────────────── De onde vem a diferença ─────────────────────────────

@Composable
private fun CartaoAtribuicao(p: DesempenhoParte, vm: CarteiraViewModel) {
    val titulo = when (p.parte) {
        Parte.ACOES -> "Contra o S&P 500, por camada"
        Parte.ETFS -> "Contra o S&P 500, por tipo"
        Parte.CARTEIRA -> "Contra o S&P 500, por parte"
    }
    val dica = when (p.parte) {
        Parte.ACOES -> "A diferença de cada camada para o mesmo dinheiro no S&P 500: as posições que tens pela camada da tab " +
            "Carteira e as já vendidas juntas. Toca numa camada para ver as posições."
        Parte.ETFS -> "Os ETFs de obrigações estão lá para amortecer as quedas, não para bater o S&P 500: ficar atrás dele " +
            "é normal. Toca num grupo para ver os ETFs."
        Parte.CARTEIRA -> "As ações (as tuas escolhas) e os ETFs, cada um contra o mesmo dinheiro no S&P 500. Toca num grupo " +
            "para ver as posições."
    }
    var abertos by rememberSaveable { mutableStateOf(listOf<String>()) }
    val escala = p.grupos.maxOf { abs(it.vsIndiceEur) }.coerceAtLeast(1.0)
    Cartao(titulo, dica = dica) {
        p.grupos.forEachIndexed { k, g ->
            if (k > 0) HorizontalDivider(color = corBordaCartao())
            val aberto = g.nome in abertos
            LinhaGrupo(g, escala, aberto, podeAbrir = g.posicoes.isNotEmpty()) {
                abertos = if (aberto) abertos - g.nome else abertos + g.nome
            }
            if (aberto) {
                g.posicoes.filter { it.espelho != null }.sortedByDescending { it.diferencaIndiceEur }.forEach { r ->
                    LinhaPosicaoVs(r) { abrirPosicao(r, vm) }
                }
            }
        }
        HorizontalDivider(color = corBordaCartao())
        LinhaValor("Total", Formatos.eurSinal(p.vsIndiceEur), cor = corDoSinal(p.vsIndiceEur), destaque = true)
    }
}

@Composable
private fun LinhaGrupo(g: GrupoDesempenho, escala: Double, aberto: Boolean, podeAbrir: Boolean, aoTocar: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .then(if (podeAbrir) Modifier.clickable(onClickLabel = if (aberto) "Esconder as posições" else "Ver as posições", onClick = aoTocar) else Modifier)
            .padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val n = g.posicoes.size
            Text(
                g.nome + (if (n > 0) " · $n" else "") + (if (podeAbrir) (if (aberto) " ▴" else " ▾") else ""),
                Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                Formatos.eurSinal(g.vsIndiceEur),
                style = MaterialTheme.typography.bodyMedium.numeros(),
                fontWeight = FontWeight.SemiBold,
                color = corDoSinal(g.vsIndiceEur),
            )
        }
        BarraDivergente(g.vsIndiceEur, escala)
        if (g.posicoes.isNotEmpty()) {
            TextoPequeno("lucro ${Formatos.eurSinal(g.lucroEur)}" + if (g.valorEur > 0.5) " · vale ${Formatos.eur(g.valorEur, 0)}" else "")
        }
    }
}

/** Uma posição dentro de um grupo aberto: o ticker e a diferença para o S&P 500. */
@Composable
private fun LinhaPosicaoVs(r: Rentabilidade, aoTocar: (() -> Unit)?) {
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (aoTocar != null) Modifier.clickable(onClick = aoTocar) else Modifier)
            .padding(start = 12.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(r.ticker, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(6.dp))
        Text(
            if (r.aberta) r.nome.orEmpty() else "vendida",
            Modifier.weight(1f),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            Formatos.eurSinal(r.diferencaIndiceEur),
            style = MaterialTheme.typography.bodySmall.numeros(),
            color = corDoSinal(r.diferencaIndiceEur),
        )
    }
}

private fun abrirPosicao(r: Rentabilidade, vm: CarteiraViewModel): Unit? =
    if (r.aberta) vm.irPara(if (r.etf) Ecra.Etf(r.ticker) else Ecra.Posicao(r.ticker)) else null

// ───────────────────────────── Das que tens ─────────────────────────────

/** As três ações que tens mais à frente e mais atrás do S&P 500. */
@Composable
private fun CartaoMelhoresPiores(tens: List<Rentabilidade>, vm: CarteiraViewModel) {
    val frente = tens.filter { (it.diferencaIndiceEur ?: 0.0) > 0 }.take(3)
    val atras = tens.filter { (it.diferencaIndiceEur ?: 0.0) < 0 }.sortedBy { it.diferencaIndiceEur }.take(3)
    if (frente.isEmpty() && atras.isEmpty()) return
    Cartao(
        "Das ações que tens",
        dica = "As que mais bateram e as que mais ficaram atrás do mesmo dinheiro no S&P 500, desde a primeira compra, com " +
            "os dividendos. As já vendidas estão no grupo «Vendidas» do cartão de cima.",
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            ColunaVs("Mais à frente", frente, Modifier.weight(1f), vm)
            ColunaVs("Mais atrás", atras, Modifier.weight(1f), vm)
        }
    }
}

@Composable
private fun ColunaVs(titulo: String, lista: List<Rentabilidade>, modifier: Modifier, vm: CarteiraViewModel) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        TextoPequeno(titulo)
        if (lista.isEmpty()) Text("—", style = MaterialTheme.typography.bodyMedium)
        lista.forEach { r ->
            Row(Modifier.fillMaxWidth().clickable { abrirPosicao(r, vm) }, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(r.ticker, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1)
                    Text(
                        Formatos.pctSinal(r.pctEur),
                        style = MaterialTheme.typography.labelSmall.numeros(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    Formatos.eurSinal(r.diferencaIndiceEur),
                    style = MaterialTheme.typography.bodyMedium.numeros(),
                    color = corDoSinal(r.diferencaIndiceEur),
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

// ───────────────────────────── Mês a mês, só ações ─────────────────────────────

/**
 * As ações sozinhas mês a mês contra o S&P 500 (tab Ações Histórico, ponte v8), num período à escolha, e o risco delas
 * ao lado do da carteira. Se a tab ainda estiver a carregar cotações (o controlo não bate com a Carteira), diz isso.
 */
@Composable
private fun CartaoMesAMesAcoes(d: Dados, s: SerieAcoes) {
    val dica = "Da tab Ações Histórico: as ações que tinhas no fim de cada mês × o fecho desse dia, em dólares, sem os ETFs " +
        "e sem dividendos; cada mês sem o dinheiro que entrou ou saiu, encadeado, como o YTD da carteira. O S&P 500 é o da " +
        "tab Evolução Patrimonial (só o preço). O mês em curso usa o total das ações da Carteira, ao vivo.\n\nOs meses " +
        "fechados ficam em valor na folha: a Google não deixa a ponte ler as cotações antigas do GOOGLEFINANCE. A ponte " +
        "fixa cada fim de mês com o valor que vê nos últimos 7 dias do mês (quando abres a app ou os alertas correm).\n\n" +
        "O risco das ações sozinhas ao lado do da carteira (Dashboard da folha): a maior queda, de um máximo até ao mínimo " +
        "a seguir; a volatilidade por ano; e o beta contra o S&P 500 (1 = mexe como ele)."
    Cartao("Mês a mês, só ações", dica = dica) {
        if (!s.confiavel) {
            ComoFixarSerieAcoes(s)
            return@Cartao
        }
        var periodo by rememberSaveable { mutableStateOf("Tudo") }
        val sp = remember(d) { RentabilidadeMensal.sp500Mensal(d.evolucao) }
        val periodos = RentabilidadeMensal.PERIODOS.filter { RentabilidadeMensal.base(s.meses, it) != null }
        val escolhido = periodo.takeIf { it in periodos } ?: periodos.lastOrNull() ?: return@Cartao
        val base = RentabilidadeMensal.base(s.meses, escolhido) ?: return@Cartao
        val pontos = remember(s, sp, base) { RentabilidadeMensal.acumulada(s.meses, sp, base) }
        Filtros(periodos, escolhido, compacto = true) { periodo = it }
        GraficoAcumulado(pontos, "Ações", inicio = if (escolhido == "YTD") "fim de ${base.take(4)}" else "fim de ${mesCurto(base)}")
        HorizontalDivider(color = corBordaCartao())
        LinhaRisco("Desde ${mesCurto(s.meses.first().mes)}", "Ações", "Carteira", cabecalho = true)
        LinhaRisco(
            "Maior queda",
            Formatos.pctSinal(RentabilidadeMensal.maiorQueda(s.meses)),
            Formatos.pctSinal(d.indicador("Máximo Drawdown")?.valor),
        )
        LinhaRisco(
            "Volatilidade por ano",
            Formatos.pct(RentabilidadeMensal.volatilidade(s.meses)),
            Formatos.pct(d.indicador("Volatilidade Anualizada")?.valor),
        )
        LinhaRisco(
            "Beta vs S&P 500",
            Formatos.numero(RentabilidadeMensal.beta(s.meses, sp), 2),
            Formatos.numero(d.indicador("Beta vs S&P500")?.valor, 2),
        )
    }
}

/**
 * Porque é que a série não aparece e como a pôr a funcionar: os meses fechados por passar a valor na folha (uma vez, no
 * computador) ou colados com os preços de compra (com o GOOGLEFINANCE por carregar).
 */
@Composable
private fun ComoFixarSerieAcoes(s: SerieAcoes) {
    val celulas = s.celulasPorFixar ?: "a coluna do valor dos meses fechados"
    when {
        s.porFixar > 0 -> {
            Text(
                "Falta${if (s.porFixar == 1) "" else "m"} ${s.porFixar} ${if (s.porFixar == 1) "mês" else "meses"} em valor na tab Ações Histórico",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
            )
            TextoPequeno(
                "A Google não deixa a ponte ler as cotações antigas do GOOGLEFINANCE: os meses fechados têm de ficar em " +
                    "valor na folha. Faz-se uma vez, no computador:",
            )
            TextoPequeno("1. Abre a tab Ações Histórico e espera que a «Diferença», no fim da tab, fique perto de 0%.")
            TextoPequeno("2. Copia $celulas e cola só os valores (Ctrl+Shift+V).")
            TextoPequeno("Daí para a frente, a ponte fixa sozinha cada fim de mês.")
        }
        s.pareceCusto -> {
            Text(
                "Os meses em valor parecem estar ao preço de compra",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
            )
            TextoPequeno(
                "Quase não mexem (${Formatos.pct(RentabilidadeMensal.volatilidade(s.meses.dropLast(1)))} por ano): foram " +
                    "colados antes de o GOOGLEFINANCE carregar. Repõe a fórmula nessas células (copia a da linha do mês em " +
                    "curso) e cola outra vez só os valores, com a «Diferença» do fim da tab perto de 0%.",
            )
        }
        else -> TextoPequeno("Ainda não há meses que cheguem para o gráfico.")
    }
}

/** Uma linha da tabela do risco: o rótulo e os valores das ações e da carteira, alinhados à direita. */
@Composable
private fun LinhaRisco(rotulo: String, acoes: String, carteira: String, cabecalho: Boolean = false) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        val estilo = if (cabecalho) MaterialTheme.typography.labelMedium else MaterialTheme.typography.bodyMedium.numeros()
        Text(
            rotulo,
            Modifier.weight(1.4f),
            style = if (cabecalho) MaterialTheme.typography.labelMedium else MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            acoes,
            Modifier.weight(1f),
            style = estilo,
            fontWeight = if (cabecalho) FontWeight.Normal else FontWeight.SemiBold,
            textAlign = TextAlign.End,
        )
        Text(carteira, Modifier.weight(1f), style = estilo, textAlign = TextAlign.End)
    }
}

// ───────────────────────────── Obrigações ─────────────────────────────

@Composable
private fun CartaoObrigacoes(o: Obrigacoes) {
    Cartao(
        "Obrigações contra o dinheiro sem risco",
        dica = "As obrigações estão na carteira para amortecer as quedas das ações, não para bater o S&P 500: por isso " +
            "comparam-se com o dinheiro sem risco. TIR: o que renderam por ano, em euros, com os dividendos e o câmbio.\n\n" +
            "Os certificados e depósitos: o rendimento anual a dividir pelo valor, da tab Investimentos. É o que rendem " +
            "hoje os que tens; o dinheiro novo só pode entrar na série que está em subscrição.",
    ) {
        Text(
            o.posicoes.joinToString(", ") { it.ticker },
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
        )
        LinhaValor("Valem hoje", Formatos.eur(o.valorEur, 0))
        LinhaValor("Lucro desde a 1.ª compra", Formatos.eurSinal(o.lucroEur), cor = corDoSinal(o.lucroEur))
        LinhaValor("Renderam por ano (TIR)", o.tir?.let { Formatos.pct(it) } ?: "—", destaque = true)
        if (o.semRisco.isNotEmpty()) {
            HorizontalDivider(color = corBordaCartao())
            TextoPequeno("Sem risco, o que rendem hoje por ano")
            o.semRisco.forEach { (nome, taxa) ->
                val acima = o.tir != null && o.tir >= taxa
                LinhaValor(nome, Formatos.pct(taxa), cor = if (o.tir == null) androidx.compose.ui.graphics.Color.Unspecified else if (acima) Paleta.verde else Paleta.ambar)
            }
            o.tir?.let { tir ->
                val acima = o.semRisco.count { tir >= it.second }
                TextoPequeno(
                    when (acima) {
                        o.semRisco.size -> "As obrigações renderam mais do que todos."
                        0 -> "As obrigações renderam menos do que todos."
                        else -> "As obrigações renderam mais do que $acima de ${o.semRisco.size}."
                    },
                )
            }
        }
    }
}

// ───────────────────────────── Entradas ─────────────────────────────

/** Atalho para a lista de cada posição contra o S&P 500. */
@Composable
private fun EntradaContraIndice(p: DesempenhoParte, aoTocar: () -> Unit) {
    val lista = p.contraIndice
    val nome = when (p.parte) {
        Parte.ACOES -> "ações"
        Parte.ETFS -> "ETFs"
        Parte.CARTEIRA -> "posições"
    }
    EntradaComVer(
        "Cada posição contra o S&P 500",
        if (lista.isEmpty()) "Ainda sem $nome para comparar"
        else "${lista.count { (it.diferencaIndiceEur ?: 0.0) >= 0 }} de ${lista.size} $nome à frente do VUAA, com o mesmo dinheiro",
        aoTocar,
    )
}

/** Atalho para as Vendas: quantas há e as mais-valias do ano (o "de borla" é uma opção desse ecrã). */
@Composable
private fun EntradaVendas(d: Dados, h: Historico, aoTocar: () -> Unit) {
    val ano = d.meta.hoje.take(4).toIntOrNull()
    val esteAno = h.anos.firstOrNull { it.ano == ano }
    EntradaComVer(
        "Vendas e mais-valias",
        if (esteAno != null) "${h.vendas.size} vendas · mais-valias em ${esteAno.ano}: ${Formatos.eurSinal(esteAno.maisValiasEur)}"
        else "${h.vendas.size} vendas · ${h.fechadas.size} posições fechadas",
        aoTocar,
    )
}

/** Um cartão de uma linha que abre outro ecrã: título, o resumo e "Ver". */
@Composable
internal fun EntradaComVer(titulo: String, resumo: String, aoTocar: () -> Unit) {
    CartaoClicavel(aoTocar) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(titulo, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                TextoPequeno(resumo)
            }
            Spacer(Modifier.width(8.dp))
            Text("Ver", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
    }
}

// ───────────────────────────── Carteira (da folha) ─────────────────────────────

/** O mês a mês contra o S&P 500, o risco, os objetivos e os últimos movimentos, como no Dashboard da folha. */
private fun LazyListScope.itensCarteiraDaFolha(d: Dados, vm: CarteiraViewModel) {
    if (d.evolucao.size >= 2) {
        item {
            Cartao(
                "Mês a mês contra o S&P 500",
                dica = "Da tab Evolução Patrimonial: a carteira (ações e ETFs) no fim de cada mês, o mesmo dinheiro no S&P 500 " +
                    "e o que investiste, em dólares, como na folha. O último mês usa os valores de agora.",
            ) { GraficoEvolucao(d.evolucao) }
        }
    } else if (d.versaoPonte < 2) {
        item { AvisoPonteAntiga(vm) }
    }
    item { GrelhaRisco(d) }
    if (d.objetivos.isNotEmpty()) item { CartaoObjetivos(d.objetivos) }
    item { CartaoIndicadores(d) }
    if (d.transacoes.isNotEmpty()) item { CartaoMovimentos(d) }
}

@Composable
private fun AvisoPonteAntiga(vm: CarteiraViewModel) {
    Cartao("Há mais para ver") {
        Text(
            "Atualiza a ponte da folha para veres a evolução da carteira face ao S&P 500 e os teus objetivos.",
            style = MaterialTheme.typography.bodyMedium,
        )
        TextButton(onClick = { vm.irPara(Ecra.Definicoes) }) { Text("Como atualizar") }
    }
}

@Composable
private fun GrelhaRisco(d: Dados) {
    val doze = d.indicador("Retorno Rolling 12 Meses")?.valor
    val anual = d.indicador("TTWROR Anualizado c/ Dividendos")?.valor ?: d.indicador("TTWROR Anualizado")?.valor
    val queda = d.indicador("Máximo Drawdown")?.valor
    val volatilidade = d.indicador("Volatilidade Anualizada")?.valor
    if (doze == null && queda == null) return
    LinhaDeMosaicos {
        Mosaico(
            "Últimos 12 meses",
            Formatos.pctSinal(doze),
            Modifier.weight(1f).fillMaxHeight(),
            detalhe = anual?.let { "${Formatos.pct(it)}/ano desde o início" },
        )
        Mosaico(
            "Maior queda",
            Formatos.pctSinal(queda),
            Modifier.weight(1f).fillMaxHeight(),
            detalhe = volatilidade?.let { "volatilidade ${Formatos.pct(it)}" },
        )
    }
}

@Composable
private fun CartaoObjetivos(objetivos: List<Objetivo>) {
    Cartao("Estou no caminho?") {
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

/** Os indicadores da folha (em dólares, só as escolhas, desde set/22). A TIR está nos mosaicos do topo. */
@Composable
private fun CartaoIndicadores(d: Dados) {
    // (rótulo da folha, nome na app, é percentagem?)
    val linhas = listOf(
        Triple("TTWROR Anualizado", "Rendibilidade anual (TWR)", true),
        Triple("TTWROR Anualizado c/ Dividendos", "Anual com dividendos", true),
        Triple("TTWROR (acumulado, desde Set/22)", "Acumulada desde o início", true),
        Triple("Volatilidade Anualizada", "Volatilidade anual", true),
        Triple("Sharpe Ratio", "Sharpe", false),
        Triple("Beta vs S&P500", "Beta vs S&P 500", false),
        Triple("Melhor Mês", "Melhor mês", true),
        Triple("Pior Mês", "Pior mês", true),
        Triple("% Meses Positivos", "Meses positivos", true),
    ).mapNotNull { (rotulo, nome, pct) ->
        d.indicador(rotulo)?.let { i -> nome to if (pct) Formatos.pct(i.valor) else Formatos.numero(i.valor, 2) }
    }
    if (linhas.isEmpty()) return
    Cartao(
        "Risco e indicadores da folha",
        dica = "Do Dashboard da folha: a TWR mede só as escolhas, sem o efeito de quando entrou o dinheiro, em dólares e " +
            "desde set/22. A TIR do topo conta com as datas de cada compra, venda e dividendo, em euros.",
    ) {
        linhas.chunked(2).forEach { par ->
            // Valores alinhados por baixo: com letra grande, um rótulo pode ocupar duas linhas e o do lado uma.
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.Bottom) {
                par.forEach { (nome, valor) ->
                    Column(Modifier.weight(1f)) {
                        TextoPequeno(nome)
                        Text(valor, style = MaterialTheme.typography.titleSmall.numeros(), fontWeight = FontWeight.SemiBold)
                    }
                }
                if (par.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun CartaoMovimentos(d: Dados) {
    Cartao("Últimos movimentos") {
        d.transacoes.take(4).forEachIndexed { k, t ->
            if (k > 0) HorizontalDivider(color = corBordaCartao())
            val moeda = t.moeda ?: "USD"
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "${t.tipo ?: ""} ${Formatos.quantidade(t.unidades)} ${t.ticker}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                    TextoPequeno("${Formatos.data(t.data)} · a ${Formatos.preco(t.preco, moeda)}")
                }
                Text(
                    Formatos.moeda(t.valor, moeda, 0),
                    style = MaterialTheme.typography.bodyMedium.numeros(),
                    color = if (t.tipo == "Venda") legivel(Paleta.verde) else MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}
