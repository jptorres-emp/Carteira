package app.carteira.dados

/**
 * A checklist das camadas de uma empresa da Watchlist: os mesmos testes da coluna Camada potencial da folha
 * (regras 2 e 14 da tab Regras da Carteira), critério a critério, para Core A e para Core B.
 *
 * Como na folha: sem ROIC, conversão de FCF ou receitas conta 0; sem dívida ÷ EBITDA falha; sem crescimento
 * esperado não conta; a ameaça estrutural só conta para Core A. A camada mantida pela regra 14 (1.ª revisão a
 * falhar só no crescimento) sobe uma Core B a Core A e põe uma que falha as duas na camada que lá estiver.
 */
object ChecklistCamadas {
    enum class Teste { PASSA, VIGIAR, FALHA, NAO_CONTA }

    enum class Chave { ROIC, FCF, DIVIDA, RECEITAS, CRESCIMENTO, MOAT, AMEACA, TENDENCIA }

    data class Criterio(
        val chave: Chave,
        val coreA: Teste,
        val coreB: Teste,
        /** O valor, quando é um número (fração: 0,2 = 20%; na dívida, vezes). */
        val valor: Double? = null,
        /** O valor, quando é texto (moat, ameaça e tendência). */
        val texto: String? = null,
        val limiteA: Double? = null,
        val limiteB: Double? = null,
        /** No ROIC: o valor com goodwill, quando conta o sem goodwill (exceção da regra 2). */
        val comGoodwill: Double? = null,
        val porque: String? = null,
    )

    data class Resultado(
        val criterios: List<Criterio>,
        val passaA: Boolean,
        val passaB: Boolean,
        /** "Core A", "Core B" ou "Satélite" (ou a camada mantida), pelas mesmas contas da folha. */
        val camada: String,
        /** A camada vem da regra 14 (col. Camada mantida) e não só dos números. */
        val mantidaPelaRegra14: Boolean,
    ) {
        val falhasA: List<Criterio> get() = criterios.filter { it.coreA == Teste.FALHA }
        val falhasB: List<Criterio> get() = criterios.filter { it.coreB == Teste.FALHA }
        val aVigiar: List<Criterio> get() = criterios.filter { it.coreA == Teste.VIGIAR || it.coreB == Teste.VIGIAR }
    }

    fun de(w: ItemWatchlist, c: CriteriosCamadas = CriteriosCamadas()): Resultado {
        fun minimo(v: Double, limite: Double?) = if (limite == null || v >= limite) Teste.PASSA else Teste.FALHA

        val roic = w.roicSemGoodwill ?: w.roic5a
        val criterios = mutableListOf<Criterio>()
        criterios += Criterio(
            Chave.ROIC,
            minimo(roic ?: 0.0, c.roic.coreA),
            minimo(roic ?: 0.0, c.roic.coreB),
            valor = roic,
            limiteA = c.roic.coreA,
            limiteB = c.roic.coreB,
            comGoodwill = if (w.roicSemGoodwill != null) w.roic5a else null,
            porque = c.roic.porque,
        )
        criterios += Criterio(
            Chave.FCF,
            minimo(w.conversaoFcf ?: 0.0, c.fcf.coreA),
            minimo(w.conversaoFcf ?: 0.0, c.fcf.coreB),
            valor = w.conversaoFcf,
            limiteA = c.fcf.coreA,
            limiteB = c.fcf.coreB,
            porque = c.fcf.porque,
        )
        // A dívida é um máximo, e sem número falha (como o ISNUMBER da folha).
        fun maximo(v: Double?, limite: Double?) = when {
            v == null -> Teste.FALHA
            limite == null || v <= limite -> Teste.PASSA
            else -> Teste.FALHA
        }
        criterios += Criterio(
            Chave.DIVIDA,
            maximo(w.dividaEbitda, c.divida.coreA),
            maximo(w.dividaEbitda, c.divida.coreB),
            valor = w.dividaEbitda,
            limiteA = c.divida.coreA,
            limiteB = c.divida.coreB,
            porque = c.divida.porque,
        )
        criterios += Criterio(
            Chave.RECEITAS,
            minimo(w.receitas5a ?: 0.0, c.receitas.coreA),
            minimo(w.receitas5a ?: 0.0, c.receitas.coreB),
            valor = w.receitas5a,
            limiteA = c.receitas.coreA,
            limiteB = c.receitas.coreB,
            porque = c.receitas.porque,
        )
        // Sem previsão não conta. Entre o mínimo esperado e o dos 5 anos (7–8% em A, 4–5% em B) passa, a vigiar.
        fun crescimento(limite: Double?, de5anos: Double?): Teste {
            val v = w.crescimento ?: return Teste.NAO_CONTA
            return when {
                limite != null && v < limite -> Teste.FALHA
                de5anos != null && v < de5anos -> Teste.VIGIAR
                else -> Teste.PASSA
            }
        }
        criterios += Criterio(
            Chave.CRESCIMENTO,
            crescimento(c.crescimento.coreA, c.receitas.coreA),
            crescimento(c.crescimento.coreB, c.receitas.coreB),
            valor = w.crescimento,
            limiteA = c.crescimento.coreA,
            limiteB = c.crescimento.coreB,
            porque = c.crescimento.porque,
        )
        val moat = w.moat?.trim()
        criterios += Criterio(
            Chave.MOAT,
            if (moat.igual("Larga")) Teste.PASSA else Teste.FALHA,
            if (moat.igual("Larga") || moat.igual("Média")) Teste.PASSA else Teste.FALHA,
            texto = moat,
            porque = c.porqueMoat,
        )
        criterios += Criterio(
            Chave.AMEACA,
            if (w.ameaca?.trim().igual("Não")) Teste.PASSA else Teste.FALHA,
            Teste.NAO_CONTA,
            texto = w.ameaca?.trim(),
            porque = c.porqueMoat,
        )
        val tendencia = w.tendenciaMoat?.trim()
        val tendenciaTeste = if (tendencia == "↓") Teste.FALHA else Teste.PASSA
        criterios += Criterio(Chave.TENDENCIA, tendenciaTeste, tendenciaTeste, texto = tendencia, porque = c.porqueMoat)

        val passaA = criterios.none { it.coreA == Teste.FALHA }
        val passaB = criterios.none { it.coreB == Teste.FALHA }
        val mantida = w.camadaMantida?.trim()?.ifEmpty { null }
        val (camada, pelaRegra14) = when {
            passaA -> "Core A" to false
            passaB -> if (mantida.igual("Core A")) "Core A" to true else "Core B" to false
            mantida != null -> mantida to true
            else -> "Satélite" to false
        }
        return Resultado(criterios, passaA, passaB, camada, pelaRegra14)
    }

    /** Como o "=" do Google Sheets, sem diferença entre maiúsculas e minúsculas. */
    private fun String?.igual(outro: String) = this != null && equals(outro, ignoreCase = true)
}
