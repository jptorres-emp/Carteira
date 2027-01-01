package app.carteira.dados

/** Como um estado da folha se lê: bem (verde), com atenção (âmbar), mal (vermelho) ou sem cor. */
enum class NivelEstado { BOM, ATENCAO, MAU, NEUTRO }

/**
 * O nível de um estado da folha ("🟢 OK", "✓ À frente", "No caminho", "Acima do plano", "No limite", "Abaixo", "⚠ …").
 * É a regra das cores dos selos da app e dos widgets.
 */
fun nivelDoEstado(estado: String?): NivelEstado {
    val e = estado?.trim().orEmpty()
    val minusculas = e.lowercase()
    return when {
        e.startsWith("🟢") || e.startsWith("✓") || "acima do plano" in minusculas || "no caminho" in minusculas ||
            "à frente" in minusculas -> NivelEstado.BOM
        e.startsWith("🔴") || "abaixo" in minusculas -> NivelEstado.MAU
        e.startsWith("🟡") || e.startsWith("🟠") || e.startsWith("⚠") || "limite" in minusculas -> NivelEstado.ATENCAO
        else -> NivelEstado.NEUTRO
    }
}

/** As três referências contra que a carteira se mede. [minusculas]: "o S&P 500"; [contraida]: "do S&P 500". */
enum class Referencia(val rotulo: String, val minusculas: String, val contraida: String) {
    SP500("S&P 500", "o S&P 500", "do S&P 500"),
    MUNDO("Mundo", "o mundo", "do mundo"),
    SEM_RISCO("Sem risco", "a taxa sem risco", "da taxa sem risco");

    fun de(r: Retornos?): Double? = when (this) {
        SP500 -> r?.sp500
        MUNDO -> r?.mundo
        SEM_RISCO -> r?.semRisco
    }
}

/**
 * A carteira contra uma referência, numa moeda: a rentabilidade por ano desde o início de cada uma e, ano a ano, a
 * diferença (carteira − referência) e quantos anos a carteira ganhou.
 */
data class Confronto(
    val referencia: Referencia,
    val carteiraPorAno: Double?,
    val referenciaPorAno: Double?,
    val diferencas: List<DiferencaAno>,
) {
    /** Carteira − referência, por ano desde o início (0,05 = 5 pp). */
    val diferenca: Double? get() = if (carteiraPorAno != null && referenciaPorAno != null) carteiraPorAno - referenciaPorAno else null

    val anosGanhos: Int get() = diferencas.count { it.diferenca >= 0 }
    val anosComparados: Int get() = diferencas.size
}

/** Um ano: carteira − referência (0,05 = 5 pp). */
data class DiferencaAno(val ano: AnoComparado, val diferenca: Double)

/** Onde estás, numa moeda: a carteira desde o início, cada referência e o ano corrente. */
data class OndeEstou(
    val moeda: MoedaComparacao,
    /** "set/2022". */
    val desde: String?,
    val carteiraPorAno: Double?,
    val carteiraAcumulado: Double?,
    val confrontos: List<Confronto>,
    /** O ano que ainda não acabou (o último da tabela, quando não é o primeiro). */
    val esteAno: AnoComparado?,
) {
    fun contra(r: Referencia): Confronto? = confrontos.firstOrNull { it.referencia == r }
}

/** Quanto valem 100 investidos no início, no fim de cada ano: a carteira e cada referência. ano = null: o início. */
data class PontoCrescimento(val ano: Int?, val carteira: Double?, val sp500: Double?, val mundo: Double?, val semRisco: Double?)

/** As contas do ecrã Objetivos e dos widgets, a partir da tabela da folha. */
object Objetivos {

    fun ondeEstou(a: AnoAAno, moeda: MoedaComparacao): OndeEstou {
        val porAno = a.porAno(moeda)
        val confrontos = Referencia.entries.map { r ->
            val difs = a.anos.mapNotNull { ano ->
                val x = ano.em(moeda)
                val c = x.carteira
                val v = r.de(x)
                if (c != null && v != null) DiferencaAno(ano, c - v) else null
            }
            Confronto(r, porAno?.carteira, r.de(porAno), difs)
        }
        val ultimo = a.anos.lastOrNull()
        return OndeEstou(
            moeda = moeda,
            desde = a.desde,
            carteiraPorAno = porAno?.carteira,
            carteiraAcumulado = a.acumulado(moeda)?.carteira,
            confrontos = confrontos,
            esteAno = ultimo?.takeIf { it.parcial && a.anos.size > 1 },
        )
    }

    /**
     * 100 no início e o que valem no fim de cada ano, encadeando os anos da tabela. Uma série fica null a partir do
     * primeiro ano que lhe falta (para não somar períodos diferentes).
     */
    fun crescimento(a: AnoAAno, moeda: MoedaComparacao): List<PontoCrescimento> {
        val pontos = mutableListOf(PontoCrescimento(null, 100.0, 100.0, 100.0, 100.0))
        var c: Double? = 100.0
        var s: Double? = 100.0
        var m: Double? = 100.0
        var r: Double? = 100.0
        a.anos.forEach { ano ->
            val x = ano.em(moeda)
            c = encadear(c, x.carteira)
            s = encadear(s, x.sp500)
            m = encadear(m, x.mundo)
            // O ano que corre pode ainda não ter a taxa na folha: fica o valor do fim do ano anterior.
            if (x.semRisco != null || !(ano.parcial && ano === a.anos.last())) r = encadear(r, x.semRisco)
            pontos += PontoCrescimento(ano.ano, c, s, m, r)
        }
        return pontos
    }

    private fun encadear(valor: Double?, retorno: Double?): Double? = if (valor == null || retorno == null) null else valor * (1 + retorno)

    /** Quantos objetivos da folha estão bem (verdes) e quantos têm estado. */
    fun noCaminho(objetivos: List<Objetivo>): Pair<Int, Int> {
        val comEstado = objetivos.filter { nivelDoEstado(it.estado) != NivelEstado.NEUTRO }
        return comEstado.count { nivelDoEstado(it.estado) == NivelEstado.BOM } to comEstado.size
    }
}
