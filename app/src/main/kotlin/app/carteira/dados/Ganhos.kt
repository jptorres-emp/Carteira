package app.carteira.dados

import kotlin.math.abs

/** De onde vem o dinheiro ganho ou perdido. recebido: já entrou (ou está garantido); o resto ainda muda com o mercado. */
enum class OrigemGanho(val rotulo: String, val recebido: Boolean) {
    DIVIDENDOS("Dividendos", true),
    VENDAS("Vendas já feitas", true),
    JUROS("Juros dos certificados", true),
    P2P("P2P", true),
    CONTAS("Contas", true),
    VALORIZACAO("Valorização do que ainda tens", false),
    CRIPTO("Cripto", false),
    PPR("PPR", false),
    OUTROS("Outros", false),
}

/** Uma empresa, um ETF, um certificado: quanto ganhaste (ou perdeste) com ele, no total. */
data class ItemGanho(val nome: String, val ganhoEur: Double, val vendida: Boolean = false, val empresa: Boolean = true)

data class GrupoGanho(
    val nome: String,
    /** O que puseste: nas ações e nos ETFs, todas as compras (também do que já vendeste). */
    val baseEur: Double,
    val partes: Map<OrigemGanho, Double>,
    /** Do que mais ganhou para o que mais perdeu. */
    val itens: List<ItemGanho>,
) {
    val totalEur: Double get() = partes.values.sum()
    val pct: Double? get() = if (baseEur > 0) totalEur / baseEur else null
}

/**
 * Todo o dinheiro ganho e perdido até hoje, em euros e antes de impostos: as ações e os ETFs pelas transações (preço,
 * vendas, comissões, câmbio e dividendos) e o resto pela tab Investimentos (valor atual − investido).
 */
data class Ganhos(
    val grupos: List<GrupoGanho>,
    /** Contas em que a folha tem o valor igual ao investido: os juros que pagaram não estão registados. */
    val semRegisto: List<String>,
    val desde: String?,
) {
    val totalEur: Double get() = grupos.sumOf { it.totalEur }
    private val itens: List<ItemGanho> get() = grupos.flatMap { it.itens }
    /** O que ganhou e o que perdeu, item a item: somados dão o total. */
    val soGanhosEur: Double get() = itens.filter { it.ganhoEur > 0 }.sumOf { it.ganhoEur }
    val soPerdasEur: Double get() = itens.filter { it.ganhoEur < 0 }.sumOf { it.ganhoEur }

    val porOrigem: List<Pair<OrigemGanho, Double>>
        get() = OrigemGanho.entries.mapNotNull { o ->
            grupos.sumOf { it.partes[o] ?: 0.0 }.takeIf { abs(it) >= 0.5 }?.let { o to it }
        }

    /** De que ativos vem uma origem ("Vendas já feitas": ações e ETFs); vazio se for só de um. */
    fun partesDe(o: OrigemGanho): List<Pair<String, Double>> =
        grupos.mapNotNull { g -> g.partes[o]?.takeIf { abs(it) >= 0.5 }?.let { g.nome to it } }.takeIf { it.size > 1 }.orEmpty()

    companion object {
        const val ACOES = "Ações"
        const val ETFS = "ETFs"
        private const val SEM_DETALHE = "Dividendos sem detalhe por empresa"

        private class Conta {
            var base = 0.0
            val partes = linkedMapOf<OrigemGanho, Double>()
            val itens = mutableListOf<ItemGanho>()
            fun juntar(o: OrigemGanho, eur: Double) { partes[o] = (partes[o] ?: 0.0) + eur }
        }

        fun de(d: Dados): Ganhos? {
            val contas = linkedMapOf<String, Conta>()
            fun conta(nome: String) = contas.getOrPut(nome) { Conta() }

            val h = d.historico
            h.porTicker.values.forEach { r ->
                val c = conta(if (r.etf) ETFS else ACOES)
                val vendas = r.maisValiasEur ?: 0.0
                c.base += r.compradoEur
                c.juntar(OrigemGanho.DIVIDENDOS, r.dividendosEur)
                c.juntar(OrigemGanho.VENDAS, vendas)
                c.juntar(OrigemGanho.VALORIZACAO, r.lucroEur - r.dividendosEur - vendas)
                c.itens += ItemGanho(r.nome?.takeIf { it != r.ticker }?.let { "$it (${r.ticker})" } ?: r.ticker, r.lucroEur, vendida = !r.aberta)
            }
            if (h.temDados) dividendosSemDetalhe(d).takeIf { it >= 0.5 }?.let { eur ->
                conta(ACOES).juntar(OrigemGanho.DIVIDENDOS, eur)
                conta(ACOES).itens += ItemGanho(SEM_DETALHE, eur, empresa = false)
            }

            val semRegisto = mutableListOf<String>()
            linhas(d).forEach { l ->
                val (grupo, origem) = classificar(l.nome)
                // As ações e os ETFs da Carteira já contam pelas transações.
                if (l.daCarteira && h.temDados) return@forEach
                val ganho = l.valorEur - l.investidoEur
                if (abs(ganho) < 0.5) {
                    if (origem == OrigemGanho.CONTAS || origem == OrigemGanho.OUTROS) semRegisto += l.nome
                    return@forEach
                }
                val c = conta(grupo)
                c.base += l.investidoEur
                c.juntar(origem, ganho)
                c.itens += ItemGanho(l.nome, ganho)
            }
            val grupos = contas.map { (nome, c) ->
                GrupoGanho(nome, c.base, c.partes.filterValues { abs(it) >= 0.005 }, c.itens.sortedByDescending { it.ganhoEur })
            }.filter { g -> g.itens.any { abs(it.ganhoEur) >= 0.5 } }.sortedByDescending { it.totalEur }
            if (grupos.isEmpty()) return null
            return Ganhos(grupos, semRegisto, d.movimentos.minOfOrNull { it.data }?.take(7)?.takeIf { it.length == 7 })
        }

        private class Linha(val nome: String, val investidoEur: Double, val valorEur: Double, val daCarteira: Boolean)

        /** As linhas da tab Investimentos; uma conta repartida entra pelas partes (ponte v12) e não também pelo total. */
        private fun linhas(d: Dados): List<Linha> {
            fun daCarteira(nome: String) = nome.trim().lowercase() in listOf("ações", "etfs")
            if (d.saldos.isEmpty()) {
                return d.patrimonio?.classes.orEmpty().mapNotNull { c ->
                    c.investidoEur?.let { Linha(c.classe, it, c.valorEur, daCarteira(c.classe)) }
                }
            }
            val totais = d.saldos.filter { it.grupo != null }.groupBy { it.grupo }.values.map { g -> g.sumOf { it.valorEur } }
            return d.saldos.mapNotNull { s ->
                val somaDasPartes = s.grupo == null && !s.valorEditavel && !daCarteira(s.nome) && totais.any { abs(it - s.valorEur) < 0.02 }
                if (somaDasPartes) null else s.investidoEur?.let { Linha(s.nome, it, s.valorEur, s.grupo == null && daCarteira(s.nome)) }
            }
        }

        /** O que uma linha dos saldos rende por ano são dividendos (ações e ETFs) ou juros (o resto). */
        fun eDividendo(nome: String): Boolean = classificar(nome).second == OrigemGanho.VALORIZACAO

        internal fun classificar(nome: String): Pair<String, OrigemGanho> {
            val n = nome.lowercase()
            if ("etf" in n) return ETFS to OrigemGanho.VALORIZACAO
            if ("ações" in n) return ACOES to OrigemGanho.VALORIZACAO
            val (tipo, parte) = Rendimentos.tipoDe(nome)
            return when {
                "cripto" in n -> "Cripto" to OrigemGanho.CRIPTO
                "ppr" in n -> "PPR" to OrigemGanho.PPR
                tipo == Rendimentos.P2P -> "P2P" to OrigemGanho.P2P
                "rendimento fixo" in n -> "Contas" to OrigemGanho.CONTAS
                parte.startsWith("Certificados") || parte == "Obrigações" -> parte to OrigemGanho.JUROS
                tipo == Rendimentos.JUROS -> "Contas" to OrigemGanho.CONTAS
                else -> nome to OrigemGanho.OUTROS
            }
        }

        /** O que a tabela mensal tem a mais do que a soma das empresas: os meses de antes do detalhe por empresa. */
        private fun dividendosSemDetalhe(d: Dados): Double {
            if (d.dividendosPorMes.isEmpty()) return 0.0
            val cambioHoje = d.cambio.usdEur ?: return 0.0
            val porEmpresa = d.dividendosPorMes.groupBy { it.mes }.mapValues { (_, l) -> l.sumOf { it.usd } }
            val comTransacoes = d.dividendosPorMes.filter { it.ticker in d.historico.porTicker }.groupBy { it.mes }.mapValues { (_, l) -> l.sumOf { it.usd } }
            return Historico.dividendosMensais(d).entries.sumOf { (mes, usd) ->
                // Num mês com detalhe, falta só o das empresas que não têm transações.
                val contado = comTransacoes[mes] ?: 0.0
                val total = maxOf(usd, porEmpresa[mes] ?: 0.0)
                (total - contado).coerceAtLeast(0.0) * (d.cambioMensal[mes] ?: cambioHoje)
            }
        }
    }
}
