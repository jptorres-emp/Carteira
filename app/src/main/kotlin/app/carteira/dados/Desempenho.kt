package app.carteira.dados

import java.time.LocalDate
import kotlin.math.abs

/*
 * O desempenho de cada parte da carteira: só as ações (as tuas escolhas), só os ETFs e a carteira toda.
 *
 * Cada parte usa as contas do Historico só com as suas transações e os seus dividendos: o lucro desde a primeira
 * compra (o que vale hoje + vendas + dividendos − compras, em euros), a TIR e o mesmo dinheiro no VUAA nas
 * mesmas datas (ponte v5). Contra o mundo (VWCE) vem da tab Validação S&P 500; a dos ETFs é a da carteira menos
 * a das ações (os dois espelhos somam-se).
 *
 * Os dividendos sem empresa (os da tabela mensal da folha de antes do detalhe por empresa e os de empresas sem
 * transações) contam nas ações, como na tab Validação S&P 500: os ETFs que distribuem têm sempre o detalhe.
 * Assim a diferença da carteira para o VUAA é a da folha.
 */

/** As partes da carteira no ecrã Desempenho. */
enum class Parte(val rotulo: String) { ACOES("Ações"), ETFS("ETFs"), CARTEIRA("Carteira") }

/** Um grupo de posições de uma parte: uma camada das ações, um tipo de ETF, as já vendidas. */
data class GrupoDesempenho(
    val nome: String,
    val posicoes: List<Rentabilidade>,
    /** Dividendos sem empresa: só no grupo deles, que não tem posições. */
    val extraEur: Double = 0.0,
) {
    val valorEur: Double get() = posicoes.sumOf { it.valorEur }
    val compradoEur: Double get() = posicoes.sumOf { it.compradoEur }
    val lucroEur: Double get() = posicoes.sumOf { it.lucroEur } + extraEur

    /** O lucro menos o do mesmo dinheiro no VUAA (as posições sem comparação ficam de fora). */
    val vsIndiceEur: Double get() = posicoes.sumOf { it.diferencaIndiceEur ?: 0.0 } + extraEur
    val abertas: Int get() = posicoes.count { it.aberta }
}

/** Uma parte da carteira: o que valeu o teu dinheiro e o mesmo dinheiro no S&P 500 e no mundo. */
data class DesempenhoParte(
    val parte: Parte,
    /** As posições da parte, abertas e fechadas. */
    val posicoes: List<Rentabilidade>,
    val compradoEur: Double,
    val vendidoEur: Double,
    /** Dividendos brutos, com os sem empresa (só nas ações e na carteira). */
    val dividendosEur: Double,
    val dividendosSemEmpresaEur: Double,
    val valorEur: Double,
    /** TIR do teu dinheiro (por ano, em euros); null com menos de um ano ou sem a ponte v5. */
    val tir: Double?,
    /** TIR do mesmo dinheiro no VUAA. */
    val tirIndice: Double?,
    val desde: LocalDate?,
    /** O que o mesmo dinheiro valeria hoje no VUAA (as posições com comparação); null sem os preços do índice. */
    val indiceEur: Double?,
    /** O lucro menos o do mesmo dinheiro no VUAA (positivo: bateste o S&P 500); null sem os preços do índice. */
    val vsIndiceEur: Double?,
    /** A diferença para o mesmo dinheiro no VWCE (tab Validação S&P 500); null se a folha não a tiver. */
    val vsMundoEur: Double?,
    val vsMundoPct: Double?,
    /** De onde vem a diferença: por camada (ações), por tipo (ETFs) ou por parte (carteira). */
    val grupos: List<GrupoDesempenho>,
    /** Posições sem o preço do índice de alguma transação: ficam fora da comparação. */
    val semIndice: List<String>,
) {
    val abertas: Int get() = posicoes.count { it.aberta }
    val fechadas: Int get() = posicoes.size - abertas
    val lucroEur: Double get() = valorEur + vendidoEur + dividendosEur - compradoEur
    val lucroPct: Double? get() = if (compradoEur > 0) lucroEur / compradoEur else null

    /** A diferença em % do que o mesmo dinheiro valeria hoje no VUAA, como a leitura da tab Validação S&P 500. */
    val vsIndicePct: Double? get() = vsIndiceEur?.let { v -> indiceEur?.takeIf { it > 0 }?.let { v / it } }

    /** As posições com comparação, da que mais bateu o S&P 500 para a que menos. */
    val contraIndice: List<Rentabilidade>
        get() = posicoes.filter { it.espelho != null && it.compradoEur > 0 }.sortedByDescending { it.diferencaIndiceEur }
}

/**
 * Os ETFs de obrigações contra o dinheiro sem risco: estão na carteira para amortecer as quedas das ações, não
 * para bater o S&P 500. [semRisco]: o que rendem hoje por ano os certificados e depósitos que tens (rendimento
 * anual ÷ valor, da tab Investimentos), do que mais rende para o que menos.
 */
data class Obrigacoes(
    val posicoes: List<Rentabilidade>,
    val tir: Double?,
    val semRisco: List<Pair<String, Double>>,
) {
    val valorEur: Double get() = posicoes.sumOf { it.valorEur }
    val compradoEur: Double get() = posicoes.sumOf { it.compradoEur }
    val lucroEur: Double get() = posicoes.sumOf { it.lucroEur }
    val vsIndiceEur: Double get() = posicoes.sumOf { it.diferencaIndiceEur ?: 0.0 }
}

class Desempenho(
    val acoes: DesempenhoParte?,
    val etfs: DesempenhoParte?,
    val carteira: DesempenhoParte,
    val obrigacoes: Obrigacoes?,
) {
    fun de(parte: Parte): DesempenhoParte? = when (parte) {
        Parte.ACOES -> acoes
        Parte.ETFS -> etfs
        Parte.CARTEIRA -> carteira
    }

    /** As partes que há (sem ETFs, só ações e carteira). */
    val partes: List<Parte> get() = Parte.entries.filter { de(it) != null }

    companion object {
        const val GRUPO_VENDIDAS = "Vendidas"
        const val GRUPO_SEM_CAMADA = "Sem camada"
        const val GRUPO_SEM_EMPRESA = "Dividendos sem empresa"
        const val GRUPO_ETF_ACOES = "ETFs de ações"
        const val GRUPO_ETF_OBRIGACOES = "ETFs de obrigações"
        const val GRUPO_ETF_VENDIDOS = "ETFs vendidos"

        /** Ordem das camadas quando a diferença empata (e sem preços do índice). */
        private val ORDEM_CAMADAS = listOf("Core A", "Core B", "Satélite", "Aposta")

        /** Null sem transações (ponte anterior à v4). */
        fun de(d: Dados): Desempenho? {
            val h = d.historico
            if (!h.temDados) return null
            val todas = h.porTicker.values.toList()
            val etfTickers = todas.filter { it.etf }.map { it.ticker }.toSet()
            val acoesTickers = h.porTicker.keys - etfTickers
            val v5 = h.v5
            val usdEur = d.cambio.usdEur ?: 1.0
            val fx = { mes: String -> d.cambioMensal[mes] ?: usdEur }

            // Dividendos de cada mês (em dólares): os da tabela da folha; os dos ETFs pelo detalhe por empresa.
            val tabela = if (v5) Historico.dividendosMensais(d) else emptyMap()
            val porEmpresa = { tickers: Set<String> ->
                d.dividendosPorMes.filter { it.ticker in tickers }.groupBy { it.mes }.mapValues { (_, l) -> l.sumOf { it.usd } }
            }
            val etfMensais = porEmpresa(etfTickers)
            val acoesMensais = (tabela.keys + etfMensais.keys)
                .associateWith { (tabela[it] ?: 0.0) - (etfMensais[it] ?: 0.0) }
                .filterValues { it > 0.005 }
            // Os dividendos da tabela que nenhuma empresa com transações explica (antes do detalhe, ou sem transações).
            val explicados = porEmpresa(h.porTicker.keys)
            val semEmpresa = if (!v5) 0.0 else (tabela.keys + explicados.keys)
                .sumOf { mes -> ((tabela[mes] ?: 0.0) - (explicados[mes] ?: 0.0)) * fx(mes) }
                .takeIf { abs(it) >= 0.005 } ?: 0.0

            val camadaDe = d.posicoes.associate { it.ticker to it.camada?.takeIf { c -> c.isNotBlank() } }
            val nomes = d.etfs.associate { it.ticker to it.nome } + d.tickers.associate { it.ticker to it.nome }
            val obrigacao = { r: Rentabilidade -> obrigacao(r.nome ?: nomes[r.ticker]) }

            val acoesPos = todas.filter { !it.etf }
            val etfsPos = todas.filter { it.etf }
            val gruposAcoes = agrupar(acoesPos) { r -> if (!r.aberta) GRUPO_VENDIDAS else camadaDe[r.ticker] ?: GRUPO_SEM_CAMADA } +
                listOfNotNull(semEmpresa.takeIf { it != 0.0 }?.let { GrupoDesempenho(GRUPO_SEM_EMPRESA, emptyList(), it) })
            val gruposEtfs = agrupar(etfsPos) { r ->
                when {
                    !r.aberta -> GRUPO_ETF_VENDIDOS
                    obrigacao(r) -> GRUPO_ETF_OBRIGACOES
                    else -> GRUPO_ETF_ACOES
                }
            }

            val mundo = { parte: String ->
                d.comparacoes.firstOrNull { it.comparacao.contains("VWCE", ignoreCase = true) && it.comparacao.startsWith(parte, ignoreCase = true) }
            }
            val mundoAcoes = mundo("Só ações")
            val mundoCarteira = mundo("Carteira toda")
            val mundoEtfs = if (mundoAcoes != null && mundoCarteira != null) {
                val dif = mundoCarteira.diferencaEur - mundoAcoes.diferencaEur
                val indice = if (mundoAcoes.indiceEur != null && mundoCarteira.indiceEur != null) mundoCarteira.indiceEur - mundoAcoes.indiceEur else null
                dif to indice?.takeIf { it > 0 }?.let { dif / it }
            } else {
                null
            }

            val tirAcoes = if (acoesPos.isEmpty()) null else Historico.de(d, acoesTickers, acoesMensais).carteira
            val tirEtfs = if (etfsPos.isEmpty()) null else Historico.de(d, etfTickers, etfMensais).carteira
            val acoes = if (acoesPos.isEmpty()) null else parte(
                Parte.ACOES, acoesPos, semEmpresa, tirAcoes, mundoAcoes?.diferencaEur, mundoAcoes?.diferencaPct, gruposAcoes,
            )
            val etfs = if (etfsPos.isEmpty()) null else parte(
                Parte.ETFS, etfsPos, 0.0, tirEtfs, mundoEtfs?.first, mundoEtfs?.second, gruposEtfs,
            )
            val gruposCarteira = listOfNotNull(
                acoes?.let { GrupoDesempenho(Parte.ACOES.rotulo, acoesPos, semEmpresa) },
            ) + gruposEtfs
            val carteira = parte(
                Parte.CARTEIRA, todas, semEmpresa, h.carteira, mundoCarteira?.diferencaEur, mundoCarteira?.diferencaPct,
                ordenar(gruposCarteira),
            )

            val obrigacoesPos = etfsPos.filter(obrigacao)
            val obrigacoes = if (obrigacoesPos.isEmpty()) null else {
                val tickers = obrigacoesPos.map { it.ticker }.toSet()
                Obrigacoes(
                    posicoes = obrigacoesPos,
                    tir = Historico.de(d, tickers, porEmpresa(tickers)).carteira?.tir,
                    semRisco = semRisco(d.patrimonio?.classes.orEmpty()),
                )
            }
            return Desempenho(acoes, etfs, carteira, obrigacoes)
        }

        private fun parte(
            parte: Parte,
            posicoes: List<Rentabilidade>,
            semEmpresa: Double,
            tir: TirCarteira?,
            vsMundo: Double?,
            vsMundoPct: Double?,
            grupos: List<GrupoDesempenho>,
        ): DesempenhoParte {
            val comIndice = posicoes.filter { it.espelho != null }
            val temIndice = comIndice.isNotEmpty()
            return DesempenhoParte(
                parte = parte,
                posicoes = posicoes,
                compradoEur = posicoes.sumOf { it.compradoEur },
                vendidoEur = posicoes.sumOf { it.vendidoEur },
                dividendosEur = posicoes.sumOf { it.dividendosEur } + semEmpresa,
                dividendosSemEmpresaEur = semEmpresa,
                valorEur = posicoes.sumOf { it.valorEur },
                tir = tir?.tir,
                tirIndice = tir?.tirIndice,
                desde = tir?.desde ?: posicoes.mapNotNull { r -> r.primeiraCompra?.let { runCatching { LocalDate.parse(it.take(10)) }.getOrNull() } }.minOrNull(),
                indiceEur = if (temIndice) comIndice.sumOf { it.espelho!!.valorEur } else null,
                vsIndiceEur = if (temIndice) comIndice.sumOf { it.diferencaIndiceEur ?: 0.0 } + semEmpresa else null,
                vsMundoEur = vsMundo,
                vsMundoPct = vsMundoPct,
                grupos = grupos,
                semIndice = posicoes.filter { it.semPrecoIndice > 0 }.map { it.ticker }.sorted(),
            )
        }

        private fun agrupar(posicoes: List<Rentabilidade>, grupo: (Rentabilidade) -> String): List<GrupoDesempenho> =
            ordenar(posicoes.groupBy(grupo).map { (nome, lista) -> GrupoDesempenho(nome, lista) })

        /**
         * Da que mais ajudou contra o S&P 500 para a que mais pesou (sem os preços do índice, pela ordem das
         * camadas); os dividendos sem empresa no fim.
         */
        private fun ordenar(grupos: List<GrupoDesempenho>): List<GrupoDesempenho> {
            val ordem = { g: GrupoDesempenho -> ORDEM_CAMADAS.indexOf(g.nome).let { if (it < 0) ORDEM_CAMADAS.size else it } }
            val comIndice = grupos.any { g -> g.posicoes.any { it.espelho != null } }
            return grupos.sortedWith(
                compareBy<GrupoDesempenho> { it.nome == GRUPO_SEM_EMPRESA }
                    .thenByDescending { if (comIndice) it.vsIndiceEur else 0.0 }
                    .thenBy(ordem)
                    .thenBy { it.nome },
            )
        }

        /** ETF de obrigações, pelo nome ("Bond", "Treasury", "Obrigações", "Tesouro"...). */
        fun obrigacao(nome: String?): Boolean =
            nome != null && Regex("""(?i)\b(bonds?|treasury|treasuries|obriga\p{L}*|tesouro|govt|government|aggregate|corporate|fixed income)\b""")
                .containsMatchIn(nome)

        /**
         * Os certificados e depósitos do património com rendimento: o nome sem o que está entre parênteses e o que
         * rendem hoje por ano (rendimento anual ÷ valor).
         */
        internal fun semRisco(classes: List<ClassePatrimonio>): List<Pair<String, Double>> =
            classes.filter { c ->
                Regex("""(?i)certificado|dep[óo]sito""").containsMatchIn(c.classe) && c.valorEur > 0 && (c.rendimentoAnualEur ?: 0.0) > 0
            }.map { c -> semParenteses(c.classe) to c.rendimentoAnualEur!! / c.valorEur }
                .sortedByDescending { it.second }

        /** "Certificado de Aforro E (subs. 01/02/2021)" → "Certificado de Aforro E". */
        internal fun semParenteses(nome: String): String = nome.replace(Regex("""\s*\([^)]*\)"""), "").trim().ifEmpty { nome }
    }
}
