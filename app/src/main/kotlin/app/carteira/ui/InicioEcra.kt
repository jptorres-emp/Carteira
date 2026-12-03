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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.carteira.alertas.Alerta
import app.carteira.alertas.TipoAlerta
import app.carteira.dados.AnalisePatrimonio
import app.carteira.dados.Dados
import app.carteira.dados.Desempenho
import app.carteira.dados.MesReforco
import app.carteira.dados.Parte
import app.carteira.dados.Reforco
import app.carteira.dados.RentabilidadeMensal
import app.carteira.dados.Ytd
import app.carteira.dados.Sinais
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Separador Hoje ("o que faço hoje?"): o património e o dia, o que há a fazer (o reforço do mês, o património
 * por gravar, os dividendos do mês e os avisos das regras), os sinais de compra, as partes da carteira contra o
 * S&P 500 e quem mais mexeu hoje.
 */
@Composable
fun InicioEcra(estado: Estado, vm: CarteiraViewModel) {
    val d = estado.dados ?: return SemDados(estado, vm)
    val a = remember(d) { AnalisePatrimonio.de(d) }
    val des = remember(d) { Desempenho.de(d) }
    val atencao = itensAtencao(d)
    val recentes = estado.alertas.filter { recente(it.quando, 3) }.take(3)

    ListaAtualizavel(estado, vm) {
        item { CartaoPrincipal(d, a, vm) }
        if (estado.conviteAlertas) item { ConviteAlertas(estado, vm) }
        if (recentes.isNotEmpty()) item { CartaoAlertasRecentes(recentes, estado.alertasNaoVistos, vm) }
        item { CartaoFazerAgora(d, estado, atencao.filter { it.nivel != Nivel.COMPRA }, vm) }
        val compras = atencao.filter { it.nivel == Nivel.COMPRA }
        if (compras.isNotEmpty()) item { CartaoSinaisCompra(compras, vm) }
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

/** Variação de hoje em euros e em % da carteira, a partir da variação diária de cada posição e ETF. */
private fun variacaoHojeEur(d: Dados): Pair<Double, Double>? {
    var mudanca = 0.0
    var total = 0.0
    var algum = false
    val valores = d.posicoes.map { it.valorEur to it.varDiaPct } + d.etfs.map { it.valorEur to it.varDiaPct }
    valores.forEach { (v, r) ->
        if (v == null) return@forEach
        total += v
        if (r == null) return@forEach
        mudanca += v * r / (1 + r)
        algum = true
    }
    if (!algum || total <= 0) return null
    return mudanca to mudanca / (total - mudanca)
}

// ───────────────────────────── Cartão principal ─────────────────────────────

/**
 * O número grande é o património (sem ele, a carteira), com o dia (as ações e os ETFs mexem; o resto não) e o
 * mês; por baixo, as ações, os ETFs e o resto, que abrem o Desempenho ou o Património.
 */
@Composable
private fun CartaoPrincipal(d: Dados, a: AnalisePatrimonio?, vm: CarteiraViewModel) {
    val acoes = d.totaisAcoes?.valorEur ?: d.posicoes.sumOf { it.valorEur ?: 0.0 }
    val etfs = d.totaisEtfs?.valorEur ?: d.etfs.sumOf { it.valorEur ?: 0.0 }
    val carteira = d.indicador("VALOR TOTAL (EUR)")?.valor ?: (acoes + etfs)
    val patrimonio = d.patrimonio?.totalEur ?: d.indicador("PATRIMÓNIO TOTAL (NET WORTH)")?.valor
    val total = patrimonio ?: carteira
    val hoje = variacaoHojeEur(d)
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
                if (hoje != null) {
                    val pct = if (patrimonio != null && total - hoje.first > 0) hoje.first / (total - hoje.first) else hoje.second
                    SeloHero("${if (hoje.first >= 0) "▲" else "▼"} ${Formatos.eurSinal(hoje.first)} (${Formatos.pctSinal(pct, 2)}) hoje", hoje.first >= 0)
                }
                val mes = a?.vsMesAnteriorEur
                if (patrimonio != null && mes != null) {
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
                    ColunaHero("Resto", Formatos.eur(patrimonio - acoes - etfs, 0), Modifier.weight(1f), "Ver o património") {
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
private fun SeloHero(texto: String, positivo: Boolean) {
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
            "Aviso-te quando uma posição tem sinal de compra pelas regras da tua folha, quando uma empresa da " +
                "watchlist fica abaixo do valor justo e quando há uma variação grande de preço.",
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
    }
    val simbolo = when (a.tipo) {
        TipoAlerta.COMPRA -> "🟢"
        TipoAlerta.WATCHLIST -> "👀"
        TipoAlerta.VENDA -> "🟠"
        TipoAlerta.VARIACAO -> if (a.positivo) "▲" else "▼"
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

// ───────────────────────────── Precisa de atenção ─────────────────────────────

private enum class Nivel { COMPRA, REDUZIR, SAIR, SETOR, REGRA }

private data class ItemAtencao(val nivel: Nivel, val titulo: String, val detalhe: String?, val chave: String?)

/** Pelos SINAIS da folha (as tuas regras), não pelas zonas: é o que manda agir. */
private fun itensAtencao(d: Dados): List<ItemAtencao> {
    val itens = mutableListOf<ItemAtencao>()
    d.posicoes.filter { Sinais.compra(it.sinal) }.sortedByDescending { Sinais.compraForte(it.sinal) }.forEach { p ->
        itens += ItemAtencao(
            Nivel.COMPRA,
            "${p.ticker} · ${Sinais.semEmoji(p.sinal)}",
            listOfNotNull(p.nome, p.precoUsd?.let { Formatos.preco(it, "USD") }, p.zona?.let { "zona ${Sinais.semEmoji(it)}" }).joinToString(" · "),
            "P:${p.ticker}",
        )
    }
    d.posicoes.filter { Sinais.reduzir(it.sinal) }.forEach { p ->
        itens += ItemAtencao(
            Nivel.REDUZIR,
            "${p.ticker} · ${Sinais.semEmoji(p.sinal)}",
            listOfNotNull(
                p.nome,
                p.pesoTotal?.let { "peso ${Formatos.pct(it)}" + (p.pesoMaximo?.let { m -> " (máx. ${Formatos.pct(m)})" } ?: "") },
            ).joinToString(" · "),
            "P:${p.ticker}",
        )
    }
    // Saídas planeadas, juntas pelo prazo: "Sair até 31/12/2026: AAA, BBB, CCC".
    d.posicoes.filter { Sinais.sair(it.sinal) }.groupBy { Sinais.semEmoji(it.sinal) }.forEach { (prazo, ps) ->
        val dias = Regex("""(\d{2})/(\d{2})/(\d{4})""").find(prazo)?.destructured?.let { (dd, mm, aa) ->
            runCatching { ChronoUnit.DAYS.between(LocalDate.now(), LocalDate.of(aa.toInt(), mm.toInt(), dd.toInt())) }.getOrNull()
        }
        val falta = dias?.let { if (it >= 0) " · faltam $it dias" else " · prazo passou" } ?: ""
        itens += ItemAtencao(
            Nivel.SAIR,
            prazo,
            ps.joinToString(", ") { it.ticker } + falta,
            if (ps.size == 1) "P:${ps[0].ticker}" else null,
        )
    }
    d.setores.filter { it.acima }.forEach { s ->
        itens += ItemAtencao(
            Nivel.SETOR,
            "Setor acima do limite: ${nomeSetor(s.setor)}",
            "${Formatos.pct(s.pesoAcoes)} das ações · limite ${Formatos.pct(s.limite, 0)}",
            null,
        )
    }
    d.regras.filter { it.alerta }.forEach { r ->
        val detalhe = listOfNotNull(
            "hoje ${r.hoje}".takeIf { r.hoje.isNotBlank() },
            "limite ${r.limite}".takeIf { r.limite.isNotBlank() && r.limite != "—" },
        ).joinToString(" · ")
        itens += ItemAtencao(Nivel.REGRA, r.regra, detalhe.ifBlank { null }, null)
    }
    return itens
}

/** Uma linha do "Fazer agora": o que é, o detalhe, um selo com o tipo e o que abre ao tocar. */
private data class Afazer(val titulo: String, val detalhe: String?, val selo: String, val cor: Color, val acao: (() -> Unit)?)

private fun corDoNivel(n: Nivel): Color = when (n) {
    Nivel.COMPRA -> Paleta.verde
    Nivel.REDUZIR, Nivel.REGRA -> Paleta.ambar
    Nivel.SAIR, Nivel.SETOR -> Paleta.vermelho
}

private fun seloDoNivel(n: Nivel): String = when (n) {
    Nivel.COMPRA -> "Comprar"
    Nivel.REDUZIR -> "Reduzir"
    Nivel.SAIR -> "Sair"
    Nivel.SETOR -> "Setor"
    Nivel.REGRA -> "Regra"
}

/**
 * O que há a fazer agora: o reforço do mês, o património do mês que falta gravar, os dividendos que chegam este
 * mês e o que as tuas regras pedem (reduzir, sair, setores e regras com aviso).
 */
@Composable
private fun CartaoFazerAgora(d: Dados, estado: Estado, avisos: List<ItemAtencao>, vm: CarteiraViewModel) {
    val mesHoje = LocalDate.now().toString().take(7)
    val nomeMes = mesLongo(mesHoje).substringBefore(" de ")
    val r = estado.reforco.takeIf { it.mes == mesHoje } ?: MesReforco(mesHoje)
    val prefs = estado.prefs
    val habitual = reforcoHabitual(d, prefs)
    val montante = r.montanteEur ?: habitual?.first ?: 0.0
    val falta = (montante - r.registadoEur).coerceAtLeast(0.0)
    val etf = prefs.etfReforco.ifBlank { null }
    val plano = remember(d, falta, prefs.reforcoFracoes, etf, r.registados) {
        Reforco.planear(d, falta, prefs.reforcoFracoes, etf, Reforco.porRefletir(d, r.registados))
    }
    val itens = mutableListOf<Afazer>()
    itens += when {
        montante <= 0 -> Afazer("Reforço do mês", "Escolhe quanto investes por mês", "Reforço", Paleta.verde) { vm.irPara(Ecra.Reforco) }
        falta < 1 -> Afazer("✓ Reforço de $nomeMes registado", "${Formatos.eur(r.registadoEur, 0)} investidos", "Feito", Paleta.cinzento) {
            vm.irPara(Ecra.Reforco)
        }
        else -> Afazer(
            "Reforço de $nomeMes: ${Formatos.eur(falta, 0)} por investir",
            if (plano.compras.isEmpty()) null else "→ " + plano.compras.joinToString(", ") { it.ticker } +
                if (plano.soEtf) " (ações acima do alvo: só o ETF)" else "",
            "Reforço",
            Paleta.verde,
        ) { vm.irPara(Ecra.Reforco) }
    }
    // O mês que acabou ainda sem património na folha (o registo da tab Evolução Patrimonial).
    val hojeFolha = d.meta.hoje.take(7)
    if (d.versaoPonte >= 3 && hojeFolha.length == 7) {
        val anterior = AnalisePatrimonio.somarMeses(hojeFolha, -1)
        val linha = d.evolucao.firstOrNull { it.mes == anterior }
        if (linha != null && linha.netWorthFolhaEur == null) {
            itens += Afazer(
                "Gravar o património de ${mesLongo(anterior).substringBefore(" de ")}",
                "Ainda não tem valor na folha",
                "Património",
                Paleta.ambar,
            ) { vm.irPara(Ecra.AtualizarPatrimonio(anterior)) }
        }
    }
    // Quem paga dividendos este mês, pelo calendário da folha: para os registares quando chegarem.
    val k = d.meta.hoje.takeIf { it.length >= 7 }?.substring(5, 7)?.toIntOrNull()?.minus(1)
    val mesCal = if (k != null && d.dividendos.calendario.size == 12) d.dividendos.calendario[k] else null
    val pagam = mesCal?.quemPaga?.trim()?.takeIf { it.isNotEmpty() && it != "—" }
    if (mesCal != null && pagam != null) {
        itens += Afazer(
            "Dividendos de ${mesLongo(hojeFolha).substringBefore(" de ")}",
            pagam + (mesCal.previstoLiquidoEur?.let { " · ≈ ${Formatos.eur(it, 0)} líquidos" } ?: ""),
            "Dividendo",
            Paleta.dourado,
        ) { vm.irPara(Ecra.Registar(ModoRegisto.DIVIDENDO)) }
    }
    itens += avisos.map { item ->
        val acao: (() -> Unit)? = when {
            item.chave != null -> { { vm.abrir(item.chave) } }
            item.nivel == Nivel.REGRA -> { { vm.irPara(Ecra.Regras) } }
            else -> null
        }
        Afazer(item.titulo, item.detalhe, seloDoNivel(item.nivel), corDoNivel(item.nivel), acao)
    }
    ListaDeAfazeres("Fazer agora", itens, mostrar = 5)
}

/** Os sinais de compra da folha (as tuas regras): os 3 primeiros e o resto num toque. */
@Composable
private fun CartaoSinaisCompra(compras: List<ItemAtencao>, vm: CarteiraViewModel) {
    val itens = compras.map { item ->
        Afazer(item.titulo, item.detalhe, seloDoNivel(item.nivel), corDoNivel(item.nivel), item.chave?.let { c -> { vm.abrir(c) } })
    }
    ListaDeAfazeres("Sinais de compra (${compras.size})", itens, mostrar = 3)
}

@Composable
private fun ListaDeAfazeres(titulo: String, itens: List<Afazer>, mostrar: Int) {
    var tudo by rememberSaveable(titulo) { mutableStateOf(false) }
    val visiveis = if (tudo) itens else itens.take(mostrar)
    Cartao(titulo) {
        visiveis.forEachIndexed { k, item ->
            if (k > 0) HorizontalDivider(color = corBordaCartao())
            val acao = item.acao
            Row(
                Modifier
                    .fillMaxWidth()
                    .then(if (acao != null) Modifier.clickable(onClick = acao) else Modifier)
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(item.titulo, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    item.detalhe?.let { TextoPequeno(it) }
                }
                Spacer(Modifier.width(8.dp))
                SeloEstado(item.selo, item.cor)
            }
        }
        if (itens.size > mostrar) {
            TextButton(onClick = { tudo = !tudo }) { Text(if (tudo) "Mostrar menos" else "Ver todos (${itens.size})") }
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
                    TextoPequeno(
                        "lucro ${Formatos.eurSinal(p.lucroEur)}" +
                            (p.tir?.let { t -> " · ${Formatos.pct(t)}/ano" + (p.tirIndice?.let { " (S&P ${Formatos.pct(it)})" } ?: "") } ?: ""),
                    )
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
            d.serieAcoes?.takeIf { it.confiavel }?.let { s ->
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
    Cartao("Hoje") {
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
