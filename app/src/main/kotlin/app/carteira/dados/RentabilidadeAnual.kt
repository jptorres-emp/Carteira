package app.carteira.dados

/** Um ano da carteira (ações e ETFs): quanto rendeu em percentagem e quanto deu em dinheiro, na moeda pedida. */
data class AnoDaCarteira(
    val ano: Int,
    /** "out–dez", "jan–dez" ou "jan–24/12". */
    val periodo: String?,
    /** Não é um ano inteiro: o primeiro ou o corrente. */
    val parcial: Boolean,
    /** Com dividendos e sem contar o dinheiro que entrou ou saiu (0,12 = 12%). */
    val rentabilidade: Double,
    /** O que valia no fim − o que valia no início − reforços + dividendos; null se faltar algum destes. */
    val ganho: Double?,
    /** O S&P 500 com dividendos no mesmo período e na mesma moeda. */
    val sp500: Double? = null,
)

/**
 * A carteira de 1 de janeiro a 31 de dezembro de cada ano. A rentabilidade é a da tabela da folha (tab Evolução
 * Patrimonial, ponte v10); o ganho em dinheiro faz-se aqui, com os valores do fim de cada mês da mesma tab.
 */
object RentabilidadeAnual {

    /** Do primeiro ano para o corrente; vazio se a ponte não trouxer a tabela. */
    fun anos(d: Dados, moeda: MoedaComparacao, soAcoes: Boolean = false): List<AnoDaCarteira> {
        if (soAcoes) {
            return SoAcoes.anoAAno(d)?.anos.orEmpty().mapNotNull { a ->
                val r = a.em(moeda).carteira ?: return@mapNotNull null
                AnoDaCarteira(a.ano, a.periodo, a.parcial, r, SoAcoes.ganho(d, a, moeda), a.em(moeda).sp500)
            }
        }
        val tabela = d.anoAAno?.anos ?: return emptyList()
        val serie = d.evolucao.sortedBy { it.mes }
        val dividendos = Historico.dividendosMensais(d)
        return tabela.mapNotNull { a ->
            val r = a.em(moeda).carteira ?: return@mapNotNull null
            val anterior = tabela.firstOrNull { it.ano == a.ano - 1 }
            AnoDaCarteira(a.ano, a.periodo, a.parcial, r, ganho(a, anterior, serie, dividendos, d.cambioMensal, moeda), a.em(moeda).sp500)
        }
    }

    /**
     * Em euros, o início e o fim contam ao câmbio do BCE do fim de cada ano (por isso o ganho inclui o que o dólar subiu ou
     * desceu), os reforços ao câmbio do dia de cada compra ou venda e os dividendos ao câmbio médio do mês.
     */
    private fun ganho(
        a: AnoComparado,
        anterior: AnoComparado?,
        serie: List<PontoEvolucao>,
        dividendosUsd: Map<String, Double>,
        cambioMensal: Map<String, Double>,
        moeda: MoedaComparacao,
    ): Double? {
        // O início é o fim do ano anterior; no primeiro ano, o primeiro mês da folha (o fim de setembro de 2022).
        val inicio = serie.lastOrNull { it.mes < "${a.ano}-01" } ?: serie.firstOrNull { it.mes.startsWith("${a.ano}-") } ?: return null
        val meses = serie.filter { it.mes.startsWith("${a.ano}-") && it.mes > inicio.mes }
        val fim = meses.lastOrNull() ?: return null
        if (moeda == MoedaComparacao.USD) {
            val investidoNoFim = fim.investidoUsd ?: return null
            val investidoNoInicio = inicio.investidoUsd ?: return null
            val dividendos = meses.sumOf { dividendosUsd[it.mes] ?: 0.0 }
            return fim.carteiraUsd - inicio.carteiraUsd - (investidoNoFim - investidoNoInicio) + dividendos
        }
        val cambioFim = a.cambioFim ?: return null
        val cambioInicio = anterior?.cambioFim ?: cambioNoInicio(a) ?: return null
        val reforcos = meses.map { it.reforcoEur ?: return null }.sum()
        val dividendos = meses.sumOf { (dividendosUsd[it.mes] ?: 0.0) * (cambioMensal[it.mes] ?: cambioFim) }
        return fim.carteiraUsd * cambioFim - inicio.carteiraUsd * cambioInicio - reforcos + dividendos
    }

    /** O câmbio com que o primeiro ano começou, tirado das duas rentabilidades: (1 + em euros) = (1 + em dólares) × fim ÷ início. */
    internal fun cambioNoInicio(a: AnoComparado): Double? {
        val usd = a.usd.carteira ?: return null
        val eur = a.eur.carteira ?: return null
        val fim = a.cambioFim ?: return null
        return if (eur > -1) fim * (1 + usd) / (1 + eur) else null
    }
}
