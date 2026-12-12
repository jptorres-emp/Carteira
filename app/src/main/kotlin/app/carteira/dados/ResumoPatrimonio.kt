package app.carteira.dados

/**
 * O número grande do Hoje (e do widget do património): o património (sem ele, a carteira), a variação de hoje (as
 * ações e os ETFs mexem; o resto não), a do mês e as partes.
 */
data class ResumoPatrimonio(
    /** O património total da folha; null se a ponte não o trouxer. */
    val patrimonioEur: Double?,
    /** Ações e ETFs. */
    val carteiraEur: Double,
    val acoesEur: Double,
    val etfsEur: Double,
    /** Variação de hoje em euros e em % do total (do património, se houver; senão da carteira). */
    val hojeEur: Double?,
    val hojePct: Double?,
    /** Contra o fim do mês passado (só com o património). */
    val mesEur: Double?,
) {
    val totalEur: Double get() = patrimonioEur ?: carteiraEur

    /** O que não são ações nem ETFs (dinheiro, PPR, imobiliário...); null sem o património. */
    val restoEur: Double? get() = patrimonioEur?.let { it - acoesEur - etfsEur }

    companion object {
        fun de(d: Dados, a: AnalisePatrimonio? = AnalisePatrimonio.de(d)): ResumoPatrimonio {
            val acoes = d.totaisAcoes?.valorEur ?: d.posicoes.sumOf { it.valorEur ?: 0.0 }
            val etfs = d.totaisEtfs?.valorEur ?: d.etfs.sumOf { it.valorEur ?: 0.0 }
            val carteira = d.indicador("VALOR TOTAL (EUR)")?.valor ?: (acoes + etfs)
            val patrimonio = d.patrimonio?.totalEur ?: d.indicador("PATRIMÓNIO TOTAL (NET WORTH)")?.valor
            val total = patrimonio ?: carteira
            val hoje = variacaoHojeEur(d)
            val pct = hoje?.let { (eur, pctCarteira) ->
                if (patrimonio != null && total - eur > 0) eur / (total - eur) else pctCarteira
            }
            return ResumoPatrimonio(
                patrimonioEur = patrimonio,
                carteiraEur = carteira,
                acoesEur = acoes,
                etfsEur = etfs,
                hojeEur = hoje?.first,
                hojePct = pct,
                mesEur = if (patrimonio != null) a?.vsMesAnteriorEur else null,
            )
        }

        /** Variação de hoje em euros e em % da carteira, a partir da variação diária de cada posição e ETF. */
        fun variacaoHojeEur(d: Dados): Pair<Double, Double>? {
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
    }
}
