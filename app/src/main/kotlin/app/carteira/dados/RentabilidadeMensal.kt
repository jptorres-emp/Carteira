package app.carteira.dados

import kotlin.math.sqrt

/*
 * As ações sozinhas mês a mês (tab Ações Histórico, ponte v8) contra o S&P 500 (tab Evolução Patrimonial): a
 * rentabilidade de cada mês encadeada, sem o dinheiro que entrou ou saiu e sem dividendos, em dólares, como o YTD da
 * carteira; e o risco das ações sozinhas: a maior queda, a volatilidade e o beta.
 */
object RentabilidadeMensal {

    /** Os períodos do gráfico, como no resto da app. */
    val PERIODOS = listOf("YTD", "1A", "3A", "Tudo")

    /** A rentabilidade de cada mês do S&P 500 ("aaaa-mm" → fração), da tab Evolução Patrimonial (ponte v6). */
    fun sp500Mensal(evolucao: List<PontoEvolucao>): Map<String, Double> =
        evolucao.mapNotNull { p -> p.sp500Mensal?.let { p.mes.take(7) to it } }.toMap()

    /**
     * A rentabilidade acumulada das ações e do S&P 500 a partir do fim de [base] ("aaaa-mm"), mês a mês: o 1.º ponto é o
     * fim de base, a 0%. O S&P 500 fica null a partir do primeiro mês sem a rentabilidade dele.
     */
    fun acumulada(meses: List<MesAcoes>, sp500Mensal: Map<String, Double>, base: String): List<PontoYtd> {
        val depois = meses.filter { it.mes > base }
        if (depois.isEmpty()) return emptyList()
        val comSp = sp500Mensal.isNotEmpty()
        val pontos = mutableListOf(PontoYtd(base, 0.0, if (comSp) 0.0 else null))
        var acoes = 1.0
        var sp: Double? = if (comSp) 1.0 else null
        for (m in depois) {
            acoes *= 1 + (m.ror ?: 0.0)
            sp = sp?.let { v -> sp500Mensal[m.mes]?.let { r -> v * (1 + r) } }
            pontos += PontoYtd(m.mes, acoes - 1, sp?.let { it - 1 })
        }
        return pontos
    }

    /**
     * O fim do mês de onde parte cada período: YTD, o fim do ano passado; 1A e 3A, 12 e 36 meses antes do último; Tudo,
     * o primeiro mês da série. Null se a série não chega lá.
     */
    fun base(meses: List<MesAcoes>, periodo: String): String? {
        val primeiro = meses.firstOrNull()?.mes ?: return null
        val ultimo = meses.last().mes
        val b = when (periodo) {
            "YTD" -> "${(ultimo.take(4).toIntOrNull() ?: return null) - 1}-12"
            "1A" -> AnalisePatrimonio.somarMeses(ultimo, -12)
            "3A" -> AnalisePatrimonio.somarMeses(ultimo, -36)
            else -> primeiro
        }
        return b.takeIf { it >= primeiro && it < ultimo }
    }

    /** A maior queda do valor encadeado, de um máximo até ao mínimo a seguir (negativa); null sem dois meses. */
    fun maiorQueda(meses: List<MesAcoes>): Double? {
        if (meses.size < 2) return null
        var indice = 1.0
        var maximo = 1.0
        var pior = 0.0
        for (m in meses.drop(1)) {
            indice *= 1 + (m.ror ?: 0.0)
            if (indice > maximo) maximo = indice
            pior = minOf(pior, indice / maximo - 1)
        }
        return pior
    }

    /** O desvio-padrão da rentabilidade mensal × √12 (por ano); null com menos de 12 meses. */
    fun volatilidade(meses: List<MesAcoes>): Double? {
        val r = meses.drop(1).mapNotNull { it.ror }
        if (r.size < 12) return null
        val media = r.average()
        return sqrt(r.sumOf { (it - media) * (it - media) } / (r.size - 1)) * sqrt(12.0)
    }

    /**
     * O beta contra o S&P 500: a covariância das rentabilidades mensais ÷ a variância das do S&P 500, nos meses com as
     * duas; null com menos de 12 meses.
     */
    fun beta(meses: List<MesAcoes>, sp500Mensal: Map<String, Double>): Double? {
        val pares = meses.drop(1).mapNotNull { m ->
            val a = m.ror
            val s = sp500Mensal[m.mes]
            if (a != null && s != null) a to s else null
        }
        if (pares.size < 12) return null
        val ma = pares.map { it.first }.average()
        val ms = pares.map { it.second }.average()
        val cov = pares.sumOf { (it.first - ma) * (it.second - ms) }
        val varS = pares.sumOf { (it.second - ms) * (it.second - ms) }
        return if (varS > 0) cov / varS else null
    }
}
