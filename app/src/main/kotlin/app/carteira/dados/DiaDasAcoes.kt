package app.carteira.dados

/** Uma ação no dia de hoje: a variação do preço e quanto isso vale na posição, em euros. */
data class MovimentoDoDia(
    val ticker: String,
    val nome: String,
    val valorEur: Double?,
    /** 0,012 = +1,2%; null se a folha não tiver a variação de hoje. */
    val variacao: Double?,
    val impactoEur: Double?,
)

/**
 * O dia das ações sozinhas, sem os ETFs: quanto valem, quanto mexeram hoje e cada uma, da que mais deu para a que mais
 * tirou em euros. A variação é a dos preços (coluna Var. Dia % da tab Carteira); a mudança do câmbio não conta.
 */
data class DiaDasAcoes(
    val valorEur: Double,
    /** Quanto as ações subiram ou desceram hoje, em euros e em % do que valiam ontem; null sem a variação de nenhuma. */
    val mudancaEur: Double?,
    val mudancaPct: Double?,
    val movimentos: List<MovimentoDoDia>,
    /** Quanto o S&P 500 subiu ou desceu na mesma sessão, em %; null se a folha não o tiver. */
    val sp500Pct: Double? = null,
) {
    /** Quanto as ações renderam a mais do que o S&P 500 no dia (0,001 = 0,1 pontos percentuais). */
    val contraSp500: Double? get() = if (mudancaPct == null || sp500Pct == null) null else mudancaPct - sp500Pct

    val aSubir: List<MovimentoDoDia> = movimentos.filter { (it.variacao ?: 0.0) > 0 }
    val aDescer: List<MovimentoDoDia> = movimentos.filter { (it.variacao ?: 0.0) < 0 }

    /** As que não mudaram hoje (ou sem a variação na folha). */
    val semMudar: Int get() = movimentos.size - aSubir.size - aDescer.size

    /** O que deram as que sobem e o que tiraram as que descem (negativo), em euros. */
    val ganhosEur: Double get() = aSubir.sumOf { it.impactoEur ?: 0.0 }
    val perdasEur: Double get() = aDescer.sumOf { it.impactoEur ?: 0.0 }

    companion object {
        /** O título da célula da Dashboard com a variação do S&P 500 no dia (em dólares, sem dividendos). */
        const val INDICADOR_SP500 = "S&P 500 hoje (%)"

        /** null se não houver ações na carteira. */
        fun de(d: Dados): DiaDasAcoes? {
            if (d.posicoes.isEmpty()) return null
            val movimentos = d.posicoes
                .map { MovimentoDoDia(it.ticker, it.nome, it.valorEur, it.varDiaPct, impacto(it.valorEur, it.varDiaPct)) }
                .sortedWith(compareByDescending<MovimentoDoDia> { it.impactoEur ?: 0.0 }.thenByDescending { it.valorEur ?: 0.0 })
            val total = d.posicoes.sumOf { it.valorEur ?: 0.0 }
            val mudanca = movimentos.mapNotNull { it.impactoEur }.takeIf { it.isNotEmpty() }?.sum()
            return DiaDasAcoes(
                valorEur = d.totaisAcoes?.valorEur ?: total,
                mudancaEur = mudanca,
                mudancaPct = mudanca?.takeIf { total - it > 0 }?.let { it / (total - it) },
                movimentos = movimentos,
                sp500Pct = d.indicador(INDICADOR_SP500)?.valor,
            )
        }

        /** O que vale hoje menos o que valia ontem: v − v ÷ (1 + r). */
        internal fun impacto(valorEur: Double?, variacao: Double?): Double? =
            if (valorEur == null || variacao == null || variacao <= -1) null else valorEur * variacao / (1 + variacao)
    }
}
