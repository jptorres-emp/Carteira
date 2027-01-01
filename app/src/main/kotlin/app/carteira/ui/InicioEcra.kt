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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.carteira.alertas.Alerta
import app.carteira.alertas.TipoAlerta
import app.carteira.dados.Bolsa
import app.carteira.dados.SoAcoes
import app.carteira.dados.ItemWatchlist
import app.carteira.dados.AnalisePatrimonio
import app.carteira.dados.Dados
import app.carteira.dados.ResumoPatrimonio
import app.carteira.dados.Desempenho
import app.carteira.dados.Parte
import app.carteira.dados.RentabilidadeMensal
import app.carteira.dados.Ytd
import java.time.LocalDate

/**
 * Separador Hoje ("o que faço hoje?"): o património e o dia, as ações hoje (o valor e o movimento de cada uma), o que
 * há a fazer (o reforço do mês, o património por gravar, os dividendos do mês e os avisos das regras), os sinais de
 * compra, as partes da carteira contra o S&P 500 e quem mais mexeu hoje, com os ETFs.
 */
@Composable
fun InicioEcra(estado: Estado, vm: CarteiraViewModel) {
    val d = estado.dados ?: return SemDados(estado, vm)
    val a = remember(d) { AnalisePatrimonio.de(d) }
    val des = remember(d) { Desempenho.de(d) }
    val atencao = remember(d) { Afazeres.atencao(d) }
    val recentes = estado.alertas.filter { recente(it.quando, 3) }.take(3)

    ListaAtualizavel(estado, vm) {
        item { CartaoPrincipal(d, a, vm) }
        if (d.posicoes.isNotEmpty()) item { CartaoAcoesHoje(d, vm) }
        if (recentes.isNotEmpty()) item { CartaoAlertasRecentes(recentes, estado.alertasNaoVistos, vm) }
        item { CartaoFazerAgora(d, estado, Afazeres.resumir(atencao.filter { it.tipo != TipoAfazer.COMPRA }), vm) }
        val compras = atencao.filter { it.tipo == TipoAfazer.COMPRA }
        if (compras.isNotEmpty()) item { CartaoSinaisCompra(compras, vm) }
        val soPreco = Afazeres.soPreco(d)
        if (soPreco.isNotEmpty()) item { CartaoSoPreco(soPreco, vm) }
        // O convite só depois do que há a fazer: não empurra para baixo o que interessa todos os dias.
        val seguidas = aSeguir(d, estado.favoritos)
        if (seguidas.isNotEmpty()) item { CartaoASeguir(seguidas, vm) }
        if (estado.conviteAlertas) item { ConviteAlertas(estado, vm) }
        if (des != null) item { CartaoContraIndiceHoje(d, des, vm) }
        item { CartaoHoje(d, vm) }
        item {
            TextoPequeno(
                "Dados da folha de ${Formatos.momento(d.meta.atualizadoEm)}. Puxa para baixo para atualizar.",
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            )
        }
    }
}

private fun recente(quando: String, dias: Long): Boolean {
    val dia = runCatching { LocalDate.parse(quando.take(10)) }.getOrNull() ?: return false
    return !dia.isBefore(LocalDate.now().minusDays(dias))
}

// ───────────────────────────── Cartão principal ─────────────────────────────

/**
 * O número grande é o património (sem ele, a carteira), com o dia (as ações e os ETFs mexem; o resto não) e o
 * mês; por baixo, as ações, os ETFs e o resto, que abrem o Desempenho ou o Património.
 */
@Composable
private fun CartaoPrincipal(d: Dados, a: AnalisePatrimonio?, vm: CarteiraViewModel) {
    val r = remember(d, a) { ResumoPatrimonio.de(d, a) }
    val acoes = r.acoesEur
    val etfs = r.etfsEur
    val carteira = r.carteiraEur
    val patrimonio = r.patrimonioEur
    val total = r.totalEur
    val branco = Color.White

    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Brush.linearGradient(listOf(Paleta.marinho, Paleta.marinhoClaro))),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (patrimonio != null) "Património" else "Valor da carteira",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.labelLarge,
                    color = branco.copy(alpha = 0.75f),
                )
                Text(Formatos.momento(d.meta.atualizadoEm), style = MaterialTheme.typography.labelSmall, color = branco.copy(alpha = 0.6f))
            }
            Text(
                Formatos.eur(total, 0),
                style = MaterialTheme.typography.displaySmall.numeros(),
                fontWeight = FontWeight.SemiBold,
                color = branco,
            )
            // Os selos passam para baixo um do outro se não couberem lado a lado.
            LinhaLegendas(espaco = 8.dp) {
                val hoje = r.hojeEur
                if (hoje != null) {
                    SeloHero("${if (hoje >= 0) "▲" else "▼"} ${Formatos.eurSinal(hoje)} (${Formatos.pctSinal(r.hojePct, 2)}) ${Bolsa.quando(d.meta.hoje)}", hoje >= 0)
                }
                val mes = r.mesEur
                if (mes != null) {
                    SeloHero("${if (mes >= 0) "▲" else "▼"} ${Formatos.eurSinal(mes)} este mês", mes >= 0)
                }
            }
            HorizontalDivider(color = branco.copy(alpha = 0.15f), modifier = Modifier.padding(vertical = 6.dp))
            Row(Modifier.fillMaxWidth()) {
                ColunaHero("Ações", Formatos.eur(acoes, 0), Modifier.weight(1f), "Ver o desempenho das ações") {
                    vm.abrirDesempenho(Parte.ACOES)
                }
                ColunaHero("ETFs", Formatos.eur(etfs, 0), Modifier.weight(1f), "Ver o desempenho dos ETFs") {
                    vm.abrirDesempenho(Parte.ETFS)
                }
                if (patrimonio != null) {
                    ColunaHero("Resto", Formatos.eur(r.restoEur, 0), Modifier.weight(1f), "Ver o património") {
                        vm.irPara(Ecra.Patrimonio)
                    }
                } else {
                    ColunaHero("Carteira", Formatos.eur(carteira, 0), Modifier.weight(1f), "Ver o desempenho da carteira") {
                        vm.abrirDesempenho(Parte.CARTEIRA)
                    }
                }
            }
        }
    }
}

@Composable
internal fun SeloHero(texto: String, positivo: Boolean) {
    Surface(color = (if (positivo) Paleta.verde else Paleta.vermelho).copy(alpha = 0.45f), shape = RoundedCornerShape(50)) {
        Text(
            texto,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelLarge.numeros(),
            color = Color.White,
        )
    }
}

@Composable
private fun ColunaHero(rotulo: String, valor: String, modifier: Modifier, descricao: String, aoTocar: () -> Unit) {
    Column(modifier.clip(RoundedCornerShape(8.dp)).clickable(onClickLabel = descricao, onClick = aoTocar).padding(vertical = 2.dp)) {
        Text("$rotulo ›", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.65f))
        Text(
            valor,
            style = MaterialTheme.typography.titleSmall.numeros(),
            fontWeight = FontWeight.SemiBold,
            color = Color.White,
        )
    }
}

// ───────────────────────────── Alertas ─────────────────────────────

@Composable
private fun ConviteAlertas(estado: Estado, vm: CarteiraViewModel) {
    Cartao("Alertas no telemóvel") {
        Text(
            "Aviso-te de sinais de compra, de empresas da watchlist abaixo do valor justo e de variações grandes de preço.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            BotaoAtivarAlertas(estado, vm)
            TextButton(onClick = { vm.dispensarConviteAlertas() }) { Text("Agora não") }
        }
    }
}

@Composable
private fun CartaoAlertasRecentes(recentes: List<Alerta>, naoVistos: Int, vm: CarteiraViewModel) {
    Cartao(
        if (naoVistos > 0) "Alertas novos ($naoVistos)" else "Alertas recentes",
        acao = "Ver todos",
        aoAcao = { vm.irPara(Ecra.Alertas) },
    ) {
        recentes.forEachIndexed { k, a ->
            if (k > 0) HorizontalDivider(color = corBordaCartao())
            LinhaAlerta(a) { vm.abrir(a.chave) }
        }
    }
}

/** Uma linha de alerta (usada aqui e no ecrã de alertas). */
@Composable
fun LinhaAlerta(a: Alerta, aoTocar: () -> Unit) {
    val cor = when (a.tipo) {
        TipoAlerta.COMPRA, TipoAlerta.WATCHLIST -> Paleta.verde
        TipoAlerta.VENDA -> Paleta.ambar
        TipoAlerta.VARIACAO -> if (a.positivo) Paleta.verde else Paleta.vermelho
        TipoAlerta.PRECO -> Paleta.cinzento
        TipoAlerta.ALVO -> if (a.positivo) Paleta.verde else Paleta.vermelho
    }
    val simbolo = when (a.tipo) {
        TipoAlerta.COMPRA -> "🟢"
        TipoAlerta.WATCHLIST -> "👀"
        TipoAlerta.VENDA -> "🟠"
        TipoAlerta.VARIACAO -> if (a.positivo) "▲" else "▼"
        TipoAlerta.PRECO -> "ⓘ"
        TipoAlerta.ALVO -> "🔔"
    }
    Row(
        Modifier.fillMaxWidth().clickable(onClick = aoTocar).padding(vertical = 4.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            Modifier.size(28.dp).clip(CircleShape).background(cor.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Text(simbolo, style = MaterialTheme.typography.labelMedium, color = legivel(cor))
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(a.titulo, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            TextoPequeno(a.texto)
            Text(
                Formatos.quando(a.quando),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

// ───────────────────────────── Fazer agora ─────────────────────────────

/** Uma linha do "Fazer agora": o que é, o detalhe, um ponto com a cor do tipo e o que abre ao tocar. */
private data class Afazer(val titulo: String, val detalhe: String?, val selo: String, val cor: Color, val acao: (() -> Unit)?)

/** O que abre cada coisa a fazer, dentro da app (o Voltar regressa ao Hoje). */
private fun acaoDe(item: ItemAfazer, vm: CarteiraViewModel): (() -> Unit)? = when {
    item.chave != null -> { { vm.abrir(item.chave) } }
    item.tipo == TipoAfazer.REFORCO || item.tipo == TipoAfazer.FEITO -> { { vm.irPara(Ecra.Reforco) } }
    item.tipo == TipoAfazer.PATRIMONIO -> { { vm.irPara(Ecra.AtualizarPatrimonio(item.mes)) } }
    item.tipo == TipoAfazer.DIVIDENDO -> { { vm.irPara(Ecra.Registar(ModoRegisto.DIVIDENDO)) } }
    item.tipo == TipoAfazer.REGRA -> { { vm.irPara(Ecra.Regras) } }
    item.tipo == TipoAfazer.REDUZIR -> { { vm.irPara(Ecra.Posicoes) } }
    else -> null
}

private fun afazerDe(item: ItemAfazer, vm: CarteiraViewModel) =
    Afazer(item.titulo, item.detalhe, item.tipo.selo, corDoAfazer(item.tipo), acaoDe(item, vm))

/**
 * O que há a fazer agora: o reforço do mês, o património do mês que falta gravar, os dividendos que chegam este
 * mês e o que as tuas regras pedem (reduzir, sair, setores e regras com aviso).
 */
@Composable
private fun CartaoFazerAgora(d: Dados, estado: Estado, avisos: List<ItemAfazer>, vm: CarteiraViewModel) {
    val privado = Formatos.privado
    val itens = remember(d, estado.reforco, estado.prefs, privado) {
        Afazeres.doMes(d, estado.reforco, estado.prefs, LocalDate.now()) { Formatos.eur(it, 0) }
    } + avisos
    ListaDeAfazeres("Fazer agora", itens.map { afazerDe(it, vm) }, mostrar = 5)
}

/** Os sinais de compra da folha (as tuas regras): os 3 primeiros e o resto num toque. */
@Composable
private fun CartaoSinaisCompra(compras: List<ItemAfazer>, vm: CarteiraViewModel) {
    ListaDeAfazeres("Sinais de compra (${compras.size})", compras.map { afazerDe(it, vm) }, mostrar = 3)
}

/** Preços de compra forte ou de venda sem que as regras mandem agir. */
@Composable
private fun CartaoSoPreco(itens: List<ItemAfazer>, vm: CarteiraViewModel) {
    ListaDeAfazeres(
        "Só pelo preço (${itens.size})", itens.map { afazerDe(it, vm) }, mostrar = 4,
        dica = "Só para saberes: o preço está em compra forte ou em venda, mas as tuas regras não mandam agir. " +
            "Cada linha diz porquê e a partir de que preço.",
    )
}

@Composable
private fun ListaDeAfazeres(titulo: String, itens: List<Afazer>, mostrar: Int, dica: String? = null) {
    var tudo by rememberSaveable(titulo) { mutableStateOf(false) }
    val visiveis = if (tudo) itens else itens.take(mostrar)
    Cartao(titulo, dica = dica) {
        visiveis.forEachIndexed { k, item ->
            if (k > 0) HorizontalDivider(color = corBordaCartao())
            val acao = item.acao
            Row(
                Modifier
                    .fillMaxWidth()
                    .then(if (acao != null) Modifier.clickable(onClick = acao) else Modifier)
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // O título já diz o que é: um selo com o tipo repetia-o e partia o título em duas linhas.
                Box(
                    Modifier.size(10.dp).clip(CircleShape).background(item.cor).semantics { contentDescription = item.selo },
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(item.titulo, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    item.detalhe?.let { TextoPequeno(it) }
                }
                if (acao != null) {
                    Spacer(Modifier.width(8.dp))
                    SetaAbrir()
                }
            }
        }
        if (itens.size > mostrar) {
            TextButton(onClick = { tudo = !tudo }) { Text(if (tudo) "Mostrar menos" else "Ver todos (${itens.size})") }
        }
    }
}

// ───────────────────────────── A seguir ─────────────────────────────

/** As favoritas da Watchlist com valor justo, das mais baratas para as mais caras (uma vez cada). */
private fun aSeguir(d: Dados, favoritos: Set<String>): List<ItemWatchlist> =
    d.watchlist.filter { it.ticker in favoritos && it.margem != null && it.preco != null }
        .distinctBy { it.ticker }
        .sortedByDescending { it.margem }

/** As empresas que segues: o preço da folha, o valor justo e quanto falta (ou sobra) até lá. */
@Composable
private fun CartaoASeguir(empresas: List<ItemWatchlist>, vm: CarteiraViewModel) {
    var tudo by rememberSaveable { mutableStateOf(false) }
    Cartao(
        "A seguir na Watchlist",
        acao = "Ver todas",
        aoAcao = { vm.irPara(Ecra.Watchlist) },
        dica = "As tuas favoritas (★), das mais baratas para as mais caras. A percentagem compara o valor justo da folha com o " +
            "preço: a verde, o preço está abaixo do justo. Estar barata não chega para comprar: as regras decidem.",
    ) {
        (if (tudo) empresas else empresas.take(4)).forEachIndexed { k, w ->
            if (k > 0) HorizontalDivider(color = corBordaCartao())
            Row(
                Modifier.fillMaxWidth().clickable { vm.irPara(Ecra.EmpresaWatchlist(w.ticker)) }.padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(w.empresa ?: w.ticker, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    TextoPequeno("${w.ticker.substringAfter(':')} · preço ${Formatos.numero(w.preco, 2)} · justo ${Formatos.numero(w.valorJusto, 2)}")
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    Formatos.pctSinal(w.margem, 0),
                    style = MaterialTheme.typography.labelLarge.numeros(),
                    color = corDoSinal(w.margem),
                )
                Spacer(Modifier.width(8.dp))
                SetaAbrir()
            }
        }
        if (empresas.size > 4) {
            TextButton(onClick = { tudo = !tudo }) { Text(if (tudo) "Mostrar menos" else "Mostrar as ${empresas.size}") }
        }
    }
}

// ───────────────────────────── Contra o S&P 500 ─────────────────────────────

/** As ações, os ETFs e a carteira contra o mesmo dinheiro no S&P 500, desde o início; tocar abre o Desempenho. */
@Composable
private fun CartaoContraIndiceHoje(d: Dados, des: Desempenho, vm: CarteiraViewModel) {
    val partes = des.partes.mapNotNull { des.de(it) }.filter { it.vsIndiceEur != null }
    if (partes.isEmpty()) return
    Cartao("Contra o S&P 500, desde o início", acao = "Ver", aoAcao = { vm.irPara(Ecra.Desempenho) }) {
        partes.forEachIndexed { k, p ->
            if (k > 0) HorizontalDivider(color = corBordaCartao())
            val vs = p.vsIndiceEur ?: 0.0
            Row(
                Modifier.fillMaxWidth().clickable { vm.abrirDesempenho(p.parte) }.padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(p.parte.rotulo, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    TextoPequeno("lucro ${Formatos.eurSinal(p.lucroEur)}")
                    p.tir?.let { t ->
                        TextoPequeno("${Formatos.pct(t)}/ano" + (p.tirIndice?.let { " · S&P ${Formatos.pct(it)}" } ?: ""))
                    }
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    "${if (vs >= 0) "▲" else "▼"} ${Formatos.eurSinal(vs)}",
                    style = MaterialTheme.typography.bodyMedium.numeros(),
                    fontWeight = FontWeight.SemiBold,
                    color = corDoSinal(vs),
                )
            }
        }
        // Este ano: as ações sozinhas (ponte v8, se a tab Ações Histórico bater com a Carteira), a carteira e o S&P 500,
        // até ao último mês que tem o S&P 500 (o mês em curso pode ainda não o ter).
        val ytdPontos = remember(d) { Ytd.calcular(d.evolucao)?.pontos.orEmpty() }
        val acoesPontos = remember(d) {
            SoAcoes.serie(d)?.takeIf { it.confiavel }?.let { s ->
                RentabilidadeMensal.base(s.meses, "YTD")?.let { b ->
                    RentabilidadeMensal.acumulada(s.meses, RentabilidadeMensal.sp500Mensal(d.evolucao), b)
                }
            }.orEmpty()
        }
        val ytd = ytdPontos.drop(1).lastOrNull { it.carteira != null && it.sp500 != null } ?: ytdPontos.drop(1).lastOrNull()
        val acoesYtd = acoesPontos.drop(1).lastOrNull { it.sp500 != null } ?: acoesPontos.drop(1).lastOrNull()
        val esteAno = listOfNotNull(
            acoesYtd?.carteira?.let { "ações ${Formatos.pctSinal(it)}" },
            ytd?.carteira?.let { "carteira ${Formatos.pctSinal(it)}" },
            (ytd?.sp500 ?: acoesYtd?.sp500)?.let { "S&P 500 ${Formatos.pctSinal(it)}" },
        )
        val ate = (ytd ?: acoesYtd)?.mes?.let { mesLongo(it).substringBefore(" de ") }
        if (esteAno.isNotEmpty()) {
            TextoPequeno("Este ano (${ate?.let { "até $it, " } ?: ""}em dólares): " + esteAno.joinToString(" · "))
        }
    }
}

// ───────────────────────────── Hoje ─────────────────────────────

private data class Movimento(val ticker: String, val variacao: Double, val impactoEur: Double?, val chave: String)

@Composable
private fun CartaoHoje(d: Dados, vm: CarteiraViewModel) {
    val todos = d.posicoes.mapNotNull { p ->
        p.varDiaPct?.let { r -> Movimento(p.ticker, r, p.valorEur?.let { it * r / (1 + r) }, "P:${p.ticker}") }
    } + d.etfs.mapNotNull { e ->
        e.varDiaPct?.let { r -> Movimento(e.ticker, r, e.valorEur?.let { it * r / (1 + r) }, "E:${e.ticker}") }
    }
    if (todos.isEmpty()) return
    val sobem = todos.filter { it.variacao > 0 }.sortedByDescending { it.variacao }.take(3)
    val descem = todos.filter { it.variacao < 0 }.sortedBy { it.variacao }.take(3)
    Cartao("Maiores movimentos ${Bolsa.quando(d.meta.hoje)}") {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            ColunaMovimentos("Sobem mais", sobem, Modifier.weight(1f), vm)
            ColunaMovimentos("Descem mais", descem, Modifier.weight(1f), vm)
        }
    }
}

@Composable
private fun ColunaMovimentos(titulo: String, lista: List<Movimento>, modifier: Modifier, vm: CarteiraViewModel) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        TextoPequeno(titulo)
        if (lista.isEmpty()) Text("—", style = MaterialTheme.typography.bodyMedium)
        lista.forEach { m ->
            Row(
                Modifier.fillMaxWidth().clickable { vm.abrir(m.chave) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(m.ticker, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1)
                    m.impactoEur?.let {
                        Text(
                            Formatos.eurSinal(it),
                            style = MaterialTheme.typography.labelSmall.numeros(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Text(
                    Formatos.pctSinal(m.variacao, 2),
                    style = MaterialTheme.typography.bodyMedium.numeros(),
                    color = corDoSinal(m.variacao),
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

/** Nomes dos setores (GICS, em inglês na folha) em português. */
fun nomeSetor(setor: String): String = when (setor.trim().lowercase()) {
    "information technology", "technology" -> "Tecnologia"
    "healthcare", "health care" -> "Saúde"
    "financials", "financial services" -> "Financeiro"
    "consumer discretionary", "consumer cyclical" -> "Consumo discricionário"
    "communication services" -> "Comunicações"
    "consumer staples", "consumer defensive" -> "Consumo básico"
    "industrial", "industrials" -> "Indústria"
    "real estate" -> "Imobiliário"
    "energy" -> "Energia"
    "materials", "basic materials" -> "Materiais"
    "utilities" -> "Utilities"
    else -> setor
}

/** Botão que liga os alertas (e pede a autorização das notificações no Android 13+). */
@Composable
fun BotaoAtivarAlertas(estado: Estado, vm: CarteiraViewModel, texto: String = "Ativar alertas") {
    val pedir = lembrarPedidoNotificacoes { concedida ->
        vm.definirAlertas(estado.defAlertas.copy(ativo = true))
        if (!concedida) vm.mostrar("Sem autorização para notificações: os alertas ficam só na app (no sino).")
    }
    Button(onClick = pedir) { Text(texto) }
}
