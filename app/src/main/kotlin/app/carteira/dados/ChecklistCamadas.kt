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

    /** Os números que a checklist usa, venham da Watchlist ou da secção 4 das Regras (as posições). */
    data class Numeros(
        val roic5a: Double? = null,
        val roicSemGoodwill: Double? = null,
        val conversaoFcf: Double? = null,
        val dividaEbitda: Double? = null,
        val receitas5a: Double? = null,
        val crescimento: Double? = null,
        val moat: String? = null,
        val ameaca: String? = null,
        val tendenciaMoat: String? = null,
        val camadaMantida: String? = null,
    )

    fun de(w: ItemWatchlist, c: CriteriosCamadas = CriteriosCamadas()): Resultado = de(
        Numeros(
            roic5a = w.roic5a, roicSemGoodwill = w.roicSemGoodwill, conversaoFcf = w.conversaoFcf,
            dividaEbitda = w.dividaEbitda, receitas5a = w.receitas5a, crescimento = w.crescimento, moat = w.moat,
            ameaca = w.ameaca, tendenciaMoat = w.tendenciaMoat, camadaMantida = w.camadaMantida,
        ),
        c,
    )

    /** Uma posição: a camada que os números dão (a atribuída e as revisões a falhar ficam em [situacao]). */
    fun de(p: ChecklistPosicao, c: CriteriosCamadas = CriteriosCamadas()): Resultado = de(
        Numeros(
            roic5a = p.roic5a, conversaoFcf = p.conversaoFcf, dividaEbitda = p.dividaEbitda, receitas5a = p.receitas5a,
            crescimento = p.crescimento, moat = p.moat, ameaca = p.ameaca, tendenciaMoat = p.tendenciaMoat,
        ),
        c,
    )

    fun de(w: Numeros, c: CriteriosCamadas = CriteriosCamadas()): Resultado {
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
            // Menos de 5 anos de lucros: aposta, seja qual for o resto (como na secção 4 das Regras).
            w.ameaca?.trim().igual("Sem histórico") -> "Aposta" to false
            passaA -> "Core A" to false
            passaB -> if (mantida.igual("Core A")) "Core A" to true else "Core B" to false
            mantida != null -> mantida to true
            else -> "Satélite" to false
        }
        return Resultado(criterios, passaA, passaB, camada, pelaRegra14)
    }

    /** Como a camada atribuída de uma posição se compara com a dos números (a coluna "Coerente?" da secção 4). */
    enum class Situacao {
        /** A atribuída é a dos números. */
        IGUAL,
        /** Os números dão uma camada mais baixa, mas é a 1.ª revisão a falhar: fica, a vigiar e sem compras. */
        VIGIAR,
        /** 2 ou mais revisões seguidas a falhar, ou o moat a estreitar: desce para a [camadaAoDescer]. */
        DESCE,
        /** Os números já dão uma camada acima: sobe com 2 revisões seguidas a passar. */
        SOBE,
        RESIDUAL,
        SAIR,
        /** Sem camada dos números ou com uma camada que a folha não ordena. */
        DIFERENTE,
    }

    fun situacao(p: ChecklistPosicao, atribuida: String? = p.camadaAtribuida): Situacao {
        val l = atribuida?.trim().orEmpty()
        val k = p.camadaNumeros?.trim().orEmpty()
        return when {
            l.isNotEmpty() && l.equals(k, ignoreCase = true) -> Situacao.IGUAL
            l.startsWith("Sair", ignoreCase = true) -> Situacao.SAIR
            l.equals("Residual", ignoreCase = true) -> Situacao.RESIDUAL
            ordem(l) == 9 || ordem(k) == 9 -> Situacao.DIFERENTE
            ordem(l) < ordem(k) ->
                if ((p.revisoesAFalhar ?: 0) >= 2 || (moatAEstreitar(p) && ordem(l) < 3)) Situacao.DESCE else Situacao.VIGIAR
            else -> Situacao.SOBE
        }
    }

    /**
     * Para onde desce a camada atribuída: uma de cada vez (regra 9), mesmo que os números já deem duas abaixo. Com o
     * moat a estreitar vai logo para Satélite (regra 14). null se a camada não tiver outra abaixo.
     */
    fun camadaAoDescer(p: ChecklistPosicao, atribuida: String? = p.camadaAtribuida): String? = when (ordem(atribuida?.trim().orEmpty())) {
        1 -> if (moatAEstreitar(p)) "Satélite" else "Core B"
        2 -> "Satélite"
        3 -> "Aposta"
        else -> null
    }

    /** O moat a perder força, com prova nos resultados (↓ na secção 4). */
    fun moatAEstreitar(p: ChecklistPosicao): Boolean = p.tendenciaMoat?.trim() == "↓"

    private fun ordem(camada: String) = when (camada.lowercase()) {
        "core a" -> 1
        "core b" -> 2
        "satélite" -> 3
        "aposta" -> 4
        else -> 9
    }

    /** Como o "=" do Google Sheets, sem diferença entre maiúsculas e minúsculas. */
    private fun String?.igual(outro: String) = this != null && equals(outro, ignoreCase = true)
}
