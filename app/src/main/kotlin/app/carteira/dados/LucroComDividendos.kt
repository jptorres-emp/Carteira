package app.carteira.dados

/*
 * Estou em lucro sem os dividendos? E com eles? Para cada posição que tens, as duas contas lado a lado.
 *
 * As duas são o lucro total do Historico (o que vale hoje + o que recebeste nas vendas − o que pagaste nas compras,
 * com as comissões e o câmbio de cada dia): uma sem os dividendos e a outra com eles (brutos). A única diferença
 * entre as duas são os dividendos, por isso comparam-se diretamente. Não é o ganho da vista Lista, que só conta
 * o preço das ações que tens (sem as vendas nem as comissões).
 */

/** Em que lado ficas: em lucro mesmo sem dividendos, em lucro só com eles, ou em prejuízo mesmo com eles. */
enum class EstadoLucro(val emoji: String, val titulo: String, val explicacao: String) {
    MESMO_SEM_DIVIDENDOS(
        "🟢",
        "Em lucro, mesmo sem dividendos",
        "O preço (e as vendas) já dão lucro; os dividendos são extra.",
    ),
    SO_COM_DIVIDENDOS(
        "🟡",
        "Em lucro só com os dividendos",
        "Sem os dividendos estavas a perder: foram eles que pagaram a descida.",
    ),
    PREJUIZO(
        "🔴",
        "Em prejuízo, mesmo com dividendos",
        "Os dividendos ainda não chegam para pagar a descida.",
    ),
}

/** O lucro de uma posição que tens, em euros, sem e com os dividendos. */
data class LucroDaPosicao(
    val ticker: String,
    val nome: String,
    /** A camada da tab Carteira ("Core A", "Satélite"...), "ETFs" ou "Sem camada". */
    val camada: String,
    val etf: Boolean,
    /** O que vale hoje + o que recebeste nas vendas − o que pagaste nas compras (com as comissões). */
    val semDividendosEur: Double,
    /** Os dividendos brutos que recebeste desta posição. */
    val dividendosEur: Double,
    /** Tudo o que pagaste nas compras (a base das percentagens). */
    val compradoEur: Double,
) {
    val comDividendosEur: Double get() = semDividendosEur + dividendosEur
    val semDividendosPct: Double? get() = if (compradoEur > 0) semDividendosEur / compradoEur else null
    val comDividendosPct: Double? get() = if (compradoEur > 0) comDividendosEur / compradoEur else null
    val emLucroSemDividendos: Boolean get() = semDividendosEur >= -LIMIAR
    val emLucroComDividendos: Boolean get() = comDividendosEur >= -LIMIAR

    val estado: EstadoLucro
        get() = when {
            emLucroSemDividendos -> EstadoLucro.MESMO_SEM_DIVIDENDOS
            emLucroComDividendos -> EstadoLucro.SO_COM_DIVIDENDOS
            else -> EstadoLucro.PREJUIZO
        }

    private companion object {
        /** Meio cêntimo: um lucro de −0,00 € conta como zero (em lucro). */
        const val LIMIAR = 0.005
    }
}

/** Uma camada (ou os ETFs): as somas sem e com os dividendos e quantas posições estão em lucro de cada forma. */
data class LucroDaCamada(val camada: String, val posicoes: List<LucroDaPosicao>) {
    val semDividendosEur: Double get() = posicoes.sumOf { it.semDividendosEur }
    val comDividendosEur: Double get() = posicoes.sumOf { it.comDividendosEur }
    val compradoEur: Double get() = posicoes.sumOf { it.compradoEur }
    val semDividendosPct: Double? get() = if (compradoEur > 0) semDividendosEur / compradoEur else null
    val comDividendosPct: Double? get() = if (compradoEur > 0) comDividendosEur / compradoEur else null
    val emLucroSemDividendos: Int get() = posicoes.count { it.emLucroSemDividendos }
    val emLucroComDividendos: Int get() = posicoes.count { it.emLucroComDividendos }
}

object LucroComDividendos {
    const val ETFS = "ETFs"
    const val SEM_CAMADA = "Sem camada"
    private val ORDEM = listOf("Core A", "Core B", "Satélite", "Aposta")

    /** As posições que tens e que têm transações (ações e ETFs); vazio sem a ponte v4. */
    fun de(d: Dados): List<LucroDaPosicao> {
        val h = d.historico
        if (!h.temDados) return emptyList()
        val acoes = d.posicoes.mapNotNull { p ->
            h.de(p.ticker)?.takeIf { it.aberta }?.let { r ->
                LucroDaPosicao(
                    p.ticker, p.nome, p.camada?.takeIf { it.isNotBlank() } ?: SEM_CAMADA, false,
                    r.lucroEur - r.dividendosEur, r.dividendosEur, r.compradoEur,
                )
            }
        }
        val etfs = d.etfs.mapNotNull { e ->
            h.de(e.ticker)?.takeIf { it.aberta }?.let { r ->
                LucroDaPosicao(e.ticker, e.nome ?: e.ticker, ETFS, true, r.lucroEur - r.dividendosEur, r.dividendosEur, r.compradoEur)
            }
        }
        return acoes + etfs
    }

    /** Por camada: Core A, Core B, Satélite e Aposta, as outras (A–Z) e os ETFs no fim. */
    fun porCamada(lista: List<LucroDaPosicao>): List<LucroDaCamada> =
        lista.groupBy { it.camada }
            .map { (camada, posicoes) -> LucroDaCamada(camada, posicoes) }
            .sortedWith(
                compareBy<LucroDaCamada> { it.camada == ETFS }
                    .thenBy { ORDEM.indexOf(it.camada).let { k -> if (k < 0) ORDEM.size else k } }
                    .thenBy { it.camada },
            )
}
