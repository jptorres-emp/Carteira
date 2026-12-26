package app.carteira.dados

import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow

/**
 * As ações sozinhas, sem os ETFs (nem os de obrigações): é a comparação justa com um índice de ações. Parte do valor das
 * ações em cada fim de mês (tab Ações Histórico, ponte v8), tira o dinheiro que entrou ou saiu e soma os dividendos.
 *
 * Cada mês é um Modified Dietz, como a tab Evolução Patrimonial: uma compra ou venda conta pelos dias em que o dinheiro
 * esteve investido. Assim um reforço nunca conta como ganho.
 */
object SoAcoes {

    /** A série das ações com a rentabilidade de cada mês (sem dividendos) refeita com os dias; null sem a tab. */
    fun serie(d: Dados): SerieAcoes? = d.serieAcoes?.let { s -> s.copy(meses = meses(d, s, comDividendos = false)) }

    /**
     * A tabela ano a ano da folha com as ações no lugar da carteira; os índices e a taxa sem risco ficam iguais. Null se
     * a série não for de confiança ou não cobrir todos os anos da tabela.
     */
    fun anoAAno(d: Dados): AnoAAno? {
        val a = d.anoAAno ?: return null
        val s = d.serieAcoes?.takeIf { it.confiavel } ?: return null
        val meses = meses(d, s, comDividendos = true)
        val anos = a.anos.map { ano ->
            val usd = doAno(meses, ano.ano) ?: return null
            val fim = ano.cambioFim ?: return null
            val inicio = cambioInicio(a, ano) ?: return null
            ano.copy(
                usd = ano.usd.copy(carteira = usd),
                eur = ano.eur.copy(carteira = (1 + usd) * fim / inicio - 1),
            )
        }
        val usd = anos.fold(1.0) { x, ano -> x * (1 + (ano.usd.carteira ?: 0.0)) } - 1
        val eur = anos.fold(1.0) { x, ano -> x * (1 + (ano.eur.carteira ?: 0.0)) } - 1
        val anosDecorridos = anosDecorridos(a) ?: return null
        val porAno = { x: Double -> (1 + x).pow(1 / anosDecorridos) - 1 }
        return a.copy(
            anos = anos,
            porAnoUsd = a.porAnoUsd?.copy(carteira = porAno(usd)),
            porAnoEur = a.porAnoEur?.copy(carteira = porAno(eur)),
            acumuladoUsd = a.acumuladoUsd?.copy(carteira = usd),
            acumuladoEur = a.acumuladoEur?.copy(carteira = eur),
        )
    }

    /** Porque é que não há comparação só das ações (o que falta na folha); null se houver ou se a ponte não a trouxer. */
    fun oQueFalta(d: Dados): String? {
        val a = d.anoAAno ?: return null
        val s = d.serieAcoes ?: return null
        if (anoAAno(d) != null) return null
        val semCambio = a.anos.firstOrNull { it.cambioFim == null }
        return when {
            !s.confiavel -> "falta o valor das ações de algum fim de mês (tab Ações Histórico)"
            semCambio != null -> "falta o câmbio de 31/12/${semCambio.ano} (tab Evolução Patrimonial, valores de base)"
            else -> "a tab Ações Histórico não cobre todos os anos"
        }
    }

    /** O que as ações deram num ano, em dinheiro: o fim − o início − as compras + as vendas + os dividendos. */
    fun ganho(d: Dados, ano: AnoComparado, moeda: MoedaComparacao): Double? {
        val s = d.serieAcoes?.takeIf { it.confiavel } ?: return null
        val inicio = inicioDoAno(s.meses, ano.ano) ?: return null
        val doAno = s.meses.filter { it.mes.startsWith("${ano.ano}-") && it.mes > inicio.mes }
        val v1 = doAno.lastOrNull()?.valorUsd ?: return null
        val v0 = inicio.valorUsd ?: return null
        val dividendos = dividendos(d)
        if (moeda == MoedaComparacao.USD) {
            return v1 - v0 - doAno.sumOf { it.fluxoUsd ?: 0.0 } + doAno.sumOf { dividendos[it.mes] ?: 0.0 }
        }
        val a = d.anoAAno ?: return null
        val fim = ano.cambioFim ?: return null
        val cambioInicio = cambioInicio(a, ano) ?: return null
        val chaves = doAno.map { it.mes }.toSet()
        val reforcos = d.movimentos.filter { !it.etf && it.data.take(7) in chaves }.sumOf { if (it.compra) it.valorEur else -it.valorEur }
        return v1 * fim - v0 * cambioInicio - reforcos +
            doAno.sumOf { (dividendos[it.mes] ?: 0.0) * (d.cambioMensal[it.mes] ?: fim) }
    }

    // ── As contas ──

    private fun meses(d: Dados, s: SerieAcoes, comDividendos: Boolean): List<MesAcoes> {
        val dividendos = if (comDividendos) dividendos(d) else emptyMap()
        val trocas = d.movimentos.filter { !it.etf }.groupBy { it.data.take(7) }
        val hoje = runCatching { LocalDate.parse(d.meta.hoje.take(10)) }.getOrNull()
        return s.meses.mapIndexed { k, m ->
            val antes = s.meses.getOrNull(k - 1)?.valorUsd
            val v = m.valorUsd
            if (antes == null || v == null || antes <= 0) return@mapIndexed m.copy(ror = null)
            val fluxo = m.fluxoUsd ?: 0.0
            val base = antes + pesado(m.mes, fluxo, trocas[m.mes].orEmpty(), hoje)
            m.copy(ror = if (base > 0) (v - antes - fluxo + (dividendos[m.mes] ?: 0.0)) / base else null)
        }
    }

    /**
     * O fluxo do mês pesado pelos dias que faltavam para o fim em cada compra ou venda. Se as transações não explicarem o
     * fluxo da folha (por ex. numa ponte antiga), conta a meio do mês.
     */
    internal fun pesado(mes: String, fluxoUsd: Double, trocas: List<Movimento>, hoje: LocalDate?): Double {
        val ym = runCatching { YearMonth.parse(mes) }.getOrNull() ?: return fluxoUsd / 2
        val dias = if (hoje != null && YearMonth.from(hoje) == ym) hoje.dayOfMonth else ym.lengthOfMonth()
        val comDia = trocas.mapNotNull { t ->
            val dia = t.data.drop(8).take(2).toIntOrNull() ?: return@mapNotNull null
            val usd = if (t.moeda == "USD") t.valor else t.cambio?.takeIf { it > 0 }?.let { t.valorEur / it } ?: return@mapNotNull null
            dia to if (t.compra) usd else -usd
        }
        if (abs(comDia.sumOf { it.second } - fluxoUsd) > maxOf(5.0, abs(fluxoUsd) * 0.03)) return fluxoUsd / 2
        return comDia.sumOf { (dia, usd) -> usd * ((dias - dia + 0.5) / dias).coerceIn(0.0, 1.0) }
    }

    /** Os dividendos das ações em cada mês, em dólares: o total do mês menos o que pagaram os ETFs. */
    private fun dividendos(d: Dados): Map<String, Double> {
        val etfs = (d.movimentos.filter { it.etf }.map { it.ticker } + d.etfs.map { it.ticker }).toSet()
        val dosEtfs = d.dividendosPorMes.filter { it.ticker in etfs }.groupBy { it.mes }.mapValues { (_, l) -> l.sumOf { it.usd } }
        return Historico.dividendosMensais(d).mapValues { (mes, usd) -> (usd - (dosEtfs[mes] ?: 0.0)).coerceAtLeast(0.0) }
    }

    /** O fim do ano anterior ou, no primeiro ano, o primeiro mês da série (o fim de setembro de 2022). */
    private fun inicioDoAno(meses: List<MesAcoes>, ano: Int): MesAcoes? =
        meses.lastOrNull { it.mes < "$ano-01" } ?: meses.firstOrNull { it.mes.startsWith("$ano-") }

    private fun doAno(meses: List<MesAcoes>, ano: Int): Double? {
        val inicio = inicioDoAno(meses, ano) ?: return null
        val doAno = meses.filter { it.mes.startsWith("$ano-") && it.mes > inicio.mes }
        if (doAno.isEmpty()) return null
        return doAno.fold(1.0) { x, m -> x * (1 + (m.ror ?: return null)) } - 1
    }

    private fun cambioInicio(a: AnoAAno, ano: AnoComparado): Double? =
        a.anos.firstOrNull { it.ano == ano.ano - 1 }?.cambioFim ?: RentabilidadeAnual.cambioNoInicio(ano)

    /** Há quantos anos começou a tabela, tirado do acumulado e do valor por ano de uma das séries dela. */
    private fun anosDecorridos(a: AnoAAno): Double? {
        val pares = listOf(
            a.acumuladoUsd?.sp500 to a.porAnoUsd?.sp500, a.acumuladoUsd?.carteira to a.porAnoUsd?.carteira,
            a.acumuladoEur?.sp500 to a.porAnoEur?.sp500,
        )
        return pares.firstNotNullOfOrNull { (total, porAno) ->
            if (total == null || porAno == null || abs(porAno) < 0.005 || total <= -1 || porAno <= -1) null
            else (ln(1 + total) / ln(1 + porAno)).takeIf { it > 0 }
        }
    }
}
