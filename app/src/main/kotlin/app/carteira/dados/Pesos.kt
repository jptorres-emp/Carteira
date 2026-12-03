package app.carteira.dados

/**
 * Sobre que total se calcula o peso de cada posição na vista Pesos:
 * - ACOES: só as ações (os ETFs ficam de fora), para ver o portefólio de ações sozinho;
 * - CARTEIRA: ações + ETFs, a base das tuas regras (os alvos e máximos da folha são desta base);
 * - TUDO: o património todo, com o resto (certificados, PPR, P2P, saldos…) em linhas à parte.
 */
enum class BasePesos(val rotulo: String, val nome: String) {
    ACOES("Ações", "das ações"),
    CARTEIRA("Ações + ETFs", "da carteira"),
    TUDO("Tudo", "do património");

    companion object {
        val ROTULOS: List<String> = entries.map { it.rotulo }

        /** A base pelo rótulo guardado nas preferências; a carteira se não houver ou não se reconhecer. */
        fun de(rotulo: String?): BasePesos = entries.firstOrNull { it.rotulo == rotulo } ?: CARTEIRA
    }
}

/**
 * O total de uma base e como converter para ela.
 * fatorRegras: os pesos, alvos e máximos da folha são % da carteira (ações + ETFs); multiplicados por este fator
 * passam a % desta base com o mesmo valor em euros, por isso o âmbar e o vermelho caem nas mesmas posições.
 * outras: o resto do património (só na base TUDO), por grupos e do maior para o menor.
 */
data class BaseDosPesos(
    val base: BasePesos,
    val totalEur: Double,
    val acoesEur: Double,
    val etfsEur: Double,
    val fatorRegras: Double,
    val outras: List<ParteDoPatrimonio>,
    /** Na base TUDO sem o património da folha (ponte antiga): fica igual à carteira. */
    val semPatrimonio: Boolean = false,
) {
    val incluiEtfs: Boolean get() = base != BasePesos.ACOES

    /** Um peso, alvo ou máximo da folha (em % da carteira) convertido para esta base. */
    fun naBase(pesoNaCarteira: Double?): Double? = pesoNaCarteira?.let { it * fatorRegras }

    /** O peso de um valor em euros nesta base. */
    fun peso(valorEur: Double): Double = valorEur / totalEur

    val outrasEur: Double get() = outras.sumOf { it.valorEur }
}

data class ParteDoPatrimonio(val nome: String, val valorEur: Double)

/** Os grupos da tab Investimentos, com os nomes do cartão Composição. */
object GruposPatrimonio {
    const val ACOES = "Ações"
    const val ETFS = "ETFs"

    fun de(classe: String): String {
        val n = classe.trim().lowercase()
        return when {
            n.startsWith("ações") || n.startsWith("acoes") -> ACOES
            n.startsWith("etf") -> ETFS
            "certificado" in n -> "Certificados de Aforro"
            "ppr" in n -> "PPR"
            "p2p" in n -> "P2P"
            "cripto" in n -> "Cripto"
            // Os saldos das corretoras podem ter mais do que dinheiro (cripto, ETFs): com a ponte v7, usa-se deTipo.
            "saldo" in n || "cash" in n || "revolut" in n || "depósito" in n || "deposito" in n -> "Corretoras e liquidez"
            else -> classe.trim()
        }
    }

    /**
     * O grupo de uma linha do património por tipo (ponte v7). "Ações (Carteira)" e "ETFs (Carteira)" são as posições da
     * Carteira; as outras linhas de ações ou ETFs (por ex. as de outra corretora) ficam com o nome que têm na folha.
     */
    fun deTipo(tipo: String): String {
        val n = tipo.trim().lowercase()
        val acoesOuEtfs = n.startsWith("ações") || n.startsWith("acoes") || n.startsWith("etf")
        return if (acoesOuEtfs && "carteira" !in n) tipo.trim() else de(tipo)
    }

    /** As ações e os ETFs da Carteira: na app são as linhas das posições. */
    fun daCarteira(grupo: String): Boolean = grupo == ACOES || grupo == ETFS

    /**
     * Os grupos do cartão Composição, do maior para o menor (sem os que pesam menos de 0,2%): pelo património por tipo
     * (ponte v7), que reparte as contas mistas, ou, sem ele, pelas classes da tab Investimentos.
     */
    fun composicao(classes: List<ClassePatrimonio>, tipos: List<TipoPatrimonio>? = null): List<Pair<String, Double>> {
        val grupos = linkedMapOf<String, Double>()
        if (!tipos.isNullOrEmpty()) {
            tipos.forEach { t -> deTipo(t.tipo).let { g -> grupos[g] = (grupos[g] ?: 0.0) + t.valorEur } }
        } else {
            classes.forEach { c -> de(c.classe).let { g -> grupos[g] = (grupos[g] ?: 0.0) + c.valorEur } }
        }
        val total = grupos.values.sum()
        return grupos.entries
            .filter { total > 0 && it.value / total >= 0.002 }
            .sortedByDescending { it.value }
            .map { it.key to it.value }
    }
}

object Pesos {
    /**
     * acoesEur e etfsEur: o valor de hoje das ações e dos ETFs (da Carteira, ao vivo); classes: o património
     * da folha (null se a ponte não o trouxer); tipos: o mesmo património por tipo de ativo (ponte v7), que
     * reparte as contas mistas e, se existir, é o que conta para o resto. As ações e os ETFs da Carteira não
     * entram no resto: já são as linhas das posições. Devolve null se o total da base não for positivo.
     */
    fun base(
        base: BasePesos,
        acoesEur: Double,
        etfsEur: Double,
        classes: List<ClassePatrimonio>?,
        tipos: List<TipoPatrimonio>? = null,
    ): BaseDosPesos? {
        val carteira = acoesEur + etfsEur
        if (carteira <= 0) return null
        return when (base) {
            BasePesos.ACOES ->
                if (acoesEur > 0) BaseDosPesos(base, acoesEur, acoesEur, etfsEur, carteira / acoesEur, emptyList()) else null
            BasePesos.CARTEIRA -> BaseDosPesos(base, carteira, acoesEur, etfsEur, 1.0, emptyList())
            BasePesos.TUDO -> {
                val outras = if (!tipos.isNullOrEmpty()) outrasPartesPorTipo(tipos) else outrasPartes(classes.orEmpty())
                val total = carteira + outras.sumOf { it.valorEur }
                BaseDosPesos(base, total, acoesEur, etfsEur, carteira / total, outras, semPatrimonio = classes == null && tipos.isNullOrEmpty())
            }
        }
    }

    /** O património por tipo (ponte v7) sem as ações e os ETFs da Carteira, por grupos, do maior para o menor. */
    fun outrasPartesPorTipo(tipos: List<TipoPatrimonio>): List<ParteDoPatrimonio> =
        tipos
            .filter { it.valorEur > 0 }
            .groupBy({ GruposPatrimonio.deTipo(it.tipo) }, { it.valorEur })
            .filterKeys { !GruposPatrimonio.daCarteira(it) }
            .map { (nome, valores) -> ParteDoPatrimonio(nome, valores.sum()) }
            .sortedByDescending { it.valorEur }

    /** O património sem as ações e os ETFs, junto por grupos (os de valor zero ficam de fora), do maior para o menor. */
    fun outrasPartes(classes: List<ClassePatrimonio>): List<ParteDoPatrimonio> =
        classes
            .filter { it.valorEur > 0 }
            .groupBy({ GruposPatrimonio.de(it.classe) }, { it.valorEur })
            .filterKeys { it != GruposPatrimonio.ACOES && it != GruposPatrimonio.ETFS }
            .map { (nome, valores) -> ParteDoPatrimonio(nome, valores.sum()) }
            .sortedByDescending { it.valorEur }
}
