package app.carteira.ui

import androidx.compose.ui.graphics.Color
import app.carteira.dados.AnalisePatrimonio
import app.carteira.dados.Dados
import app.carteira.dados.MesReforco
import app.carteira.dados.Reforco
import app.carteira.dados.Sinais
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** O tipo de uma coisa a fazer: dá o selo, a cor e o que abre ao tocar. */
enum class TipoAfazer(val selo: String) {
    REFORCO("Reforço"),
    FEITO("Feito"),
    PATRIMONIO("Património"),
    DIVIDENDO("Dividendo"),
    COMPRA("Comprar"),
    REDUZIR("Reduzir"),
    SAIR("Sair"),
    SETOR("Setor"),
    REGRA("Regra"),
    PRECO_COMPRA("Preço de compra, mas não comprar"),
    PRECO_VENDA("Preço de venda, mas não vender"),
}

/**
 * Uma coisa a fazer, sem o toque (o Hoje e o widget decidem o que abre). [chave]: "P:ALFA" quando é uma posição;
 * [mes]: o mês do património por gravar ("aaaa-mm").
 */
data class ItemAfazer(
    val tipo: TipoAfazer,
    val titulo: String,
    val detalhe: String?,
    val chave: String? = null,
    val mes: String? = null,
)

/** A cor de cada tipo (para traços e fundos; o texto passa por legivel). */
fun corDoAfazer(t: TipoAfazer): Color = when (t) {
    TipoAfazer.REFORCO, TipoAfazer.COMPRA -> Paleta.verde
    TipoAfazer.FEITO -> Paleta.cinzento
    TipoAfazer.PATRIMONIO, TipoAfazer.REDUZIR, TipoAfazer.REGRA -> Paleta.ambar
    TipoAfazer.DIVIDENDO -> Paleta.dourado
    TipoAfazer.SAIR, TipoAfazer.SETOR -> Paleta.vermelho
    TipoAfazer.PRECO_COMPRA, TipoAfazer.PRECO_VENDA -> Paleta.cinzento
}

/** O que há a fazer agora, para o cartão "Fazer agora" do Hoje e para o widget. Sem Compose: só contas e textos. */
object Afazeres {

    /**
     * O reforço do mês, o património do mês que acabou por gravar e quem paga dividendos este mês. [eur] escreve o
     * dinheiro (a app esconde-o no modo privado com os Formatos; o widget com a sua escolha).
     */
    fun doMes(d: Dados, reforco: MesReforco, prefs: Preferencias, hoje: LocalDate, eur: (Double?) -> String): List<ItemAfazer> {
        val mesHoje = hoje.toString().take(7)
        val nomeMes = mesLongo(mesHoje).substringBefore(" de ")
        val r = reforco.takeIf { it.mes == mesHoje } ?: MesReforco(mesHoje)
        val habitual = reforcoHabitual(d, prefs)
        val montante = r.montanteEur ?: habitual?.first ?: 0.0
        val falta = (montante - r.registadoEur).coerceAtLeast(0.0)
        val itens = mutableListOf<ItemAfazer>()
        itens += when {
            montante <= 0 -> ItemAfazer(TipoAfazer.REFORCO, "Reforço do mês", "Escolhe quanto investes por mês")
            falta < 1 -> ItemAfazer(TipoAfazer.FEITO, "✓ Reforço de $nomeMes registado", "${eur(r.registadoEur)} investidos")
            else -> {
                val etf = prefs.etfReforco.ifBlank { null }
                val plano = Reforco.planear(d, falta, prefs.reforcoFracoes, etf, Reforco.porRefletir(d, r.registados), prefs.novoNoEtf)
                ItemAfazer(
                    TipoAfazer.REFORCO,
                    "Reforço de $nomeMes: ${eur(falta)} por investir",
                    if (plano.compras.isEmpty()) null else "→ " + plano.compras.joinToString(", ") { it.ticker } +
                        if (plano.soEtf && !plano.porEscolha) " (ações acima do alvo: só o ETF)" else "",
                )
            }
        }
        // O mês que acabou ainda sem património na folha (o registo da tab Evolução Patrimonial).
        val hojeFolha = d.meta.hoje.take(7)
        if (d.versaoPonte >= 3 && hojeFolha.length == 7) {
            val anterior = AnalisePatrimonio.somarMeses(hojeFolha, -1)
            val linha = d.evolucao.firstOrNull { it.mes == anterior }
            if (linha != null && linha.netWorthFolhaEur == null) {
                itens += ItemAfazer(
                    TipoAfazer.PATRIMONIO,
                    "Gravar o património de ${mesLongo(anterior).substringBefore(" de ")}",
                    "Ainda não tem valor na folha",
                    mes = anterior,
                )
            }
        }
        // Quem paga dividendos este mês, pelo calendário da folha: para os registares quando chegarem.
        val k = d.meta.hoje.takeIf { it.length >= 7 }?.substring(5, 7)?.toIntOrNull()?.minus(1)
        val mesCal = if (k != null && d.dividendos.calendario.size == 12) d.dividendos.calendario[k] else null
        val pagam = mesCal?.quemPaga?.trim()?.takeIf { it.isNotEmpty() && it != "—" }
        // Os que já estão na folha saem da lista, para não os registares duas vezes.
        val registados = d.dividendosPorMes.filter { it.mes == d.meta.hoje.take(7) && it.usd > 0 }.map { it.ticker }.toSet()
        val todos = pagam?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
        val faltam = todos.filter { it !in registados }
        if (mesCal != null && faltam.isNotEmpty()) {
            itens += ItemAfazer(
                TipoAfazer.DIVIDENDO,
                "Dividendos de ${mesLongo(hojeFolha).substringBefore(" de ")}",
                if (faltam.size < todos.size) {
                    "Por registar: ${faltam.joinToString(", ")}"
                } else {
                    faltam.joinToString(", ") + (mesCal.previstoLiquidoEur?.let { " · ≈ ${eur(it)} líquidos" } ?: "")
                },
            )
        }
        return itens
    }

    /** Pelos SINAIS da folha (as tuas regras), não pelas zonas: é o que manda agir. Primeiro as compras. */
    fun atencao(d: Dados, hoje: LocalDate = LocalDate.now()): List<ItemAfazer> {
        val itens = mutableListOf<ItemAfazer>()
        d.posicoes.filter { Sinais.compra(it.sinal) }.sortedByDescending { Sinais.compraForte(it.sinal) }.forEach { p ->
            itens += ItemAfazer(
                TipoAfazer.COMPRA,
                "${p.ticker} · ${Sinais.semEmoji(p.sinal)}",
                listOfNotNull(p.nome, p.precoUsd?.let { Formatos.preco(it, "USD") }, p.zona?.let { "zona ${Sinais.semEmoji(it)}" }).joinToString(" · "),
                "P:${p.ticker}",
            )
        }
        d.posicoes.filter { Sinais.reduzir(it.sinal) }.forEach { p ->
            itens += ItemAfazer(
                TipoAfazer.REDUZIR,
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
                runCatching { ChronoUnit.DAYS.between(hoje, LocalDate.of(aa.toInt(), mm.toInt(), dd.toInt())) }.getOrNull()
            }
            val falta = dias?.let { if (it >= 0) " · faltam $it dias" else " · prazo passou" } ?: ""
            itens += ItemAfazer(
                TipoAfazer.SAIR,
                prazo,
                ps.joinToString(", ") { it.ticker } + falta,
                if (ps.size == 1) "P:${ps[0].ticker}" else null,
            )
        }
        d.setores.filter { it.acima }.forEach { s ->
            itens += ItemAfazer(
                TipoAfazer.SETOR,
                "Setor acima do limite: ${nomeSetor(s.setor)}",
                "${Formatos.pct(s.pesoAcoes)} das ações · limite ${Formatos.pct(s.limite, 0)}",
            )
        }
        d.regras.filter { it.alerta }.forEach { r ->
            val detalhe = listOfNotNull(
                "hoje ${r.hoje}".takeIf { r.hoje.isNotBlank() },
                "limite ${r.limite}".takeIf { r.limite.isNotBlank() && r.limite != "—" },
            ).joinToString(" · ")
            itens += ItemAfazer(TipoAfazer.REGRA, r.regra, detalhe.ifBlank { null })
        }
        return itens
    }

    /** Para o Hoje: as regras com aviso numa linha e, se houver várias a reduzir, essas também. */
    fun resumir(itens: List<ItemAfazer>): List<ItemAfazer> {
        val reduzir = itens.filter { it.tipo == TipoAfazer.REDUZIR }
        val regras = itens.filter { it.tipo == TipoAfazer.REGRA }
        val saida = mutableListOf<ItemAfazer>()
        itens.forEach { i ->
            when {
                i.tipo == TipoAfazer.REDUZIR && reduzir.size > 1 -> if (i === reduzir[0]) {
                    saida += ItemAfazer(TipoAfazer.REDUZIR, "${reduzir.size} a reduzir", reduzir.joinToString(", ") { it.titulo.substringBefore(" · ") })
                }
                i.tipo == TipoAfazer.REGRA && regras.size > 1 -> if (i === regras[0]) {
                    saida += ItemAfazer(TipoAfazer.REGRA, "${regras.size} regras com aviso", regras.joinToString(" · ") { it.titulo })
                }
                else -> saida += i
            }
        }
        return saida
    }

    /** Preços de compra forte e de venda em que as regras não mandam agir: só para saber. Primeiro as compras. */
    fun soPreco(d: Dados): List<ItemAfazer> = d.posicoes.mapNotNull { p -> Sinais.soPreco(p.zona, p.sinal)?.takeIf { it.forte }?.let { p to it } }
        .sortedByDescending { it.second.compra }
        .map { (p, s) ->
            val a = p.avaliacao
            val moeda = a?.moeda ?: "USD"
            val limite = if (s.compra) a?.reforcarForteAbaixo else a?.venderAcima
            ItemAfazer(
                if (s.compra) TipoAfazer.PRECO_COMPRA else TipoAfazer.PRECO_VENDA,
                "${p.ticker} · ${s.preco}",
                s.regra.replaceFirstChar { it.uppercase() } + (a?.precoLocal?.let { " · ${Formatos.preco(it, moeda)}" } ?: "") +
                    (limite?.let { " (${if (s.compra) "abaixo" else "acima"} de ${Formatos.preco(it, moeda)})" } ?: ""),
                "P:${p.ticker}",
            )
        }
}
