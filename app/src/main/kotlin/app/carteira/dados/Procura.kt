package app.carteira.dados

import java.text.Normalizer

/**
 * Procura de empresas por ticker ou nome, tolerante ao que se escreve no telemóvel: sem maiúsculas, sem acentos e
 * sem pontuação ("obriens" acha "O'Brien's"), o ticker com ou sem a bolsa ("0042" acha "XTK:0042") e, quando nada
 * bate à letra, o nome com uma ou duas letras trocadas ("obrains" também acha "O'Brien's").
 */
object Procura {
    /** Quanto menor, melhor. */
    const val TICKER_EXATO = 0
    const val TICKER_COMECA = 1
    const val NOME_COMECA = 2
    const val CONTEM = 3
    /** Uma palavra da nota (o setor) começa pelo termo: "luxo", "software". */
    const val NOTA = 4
    /** Nada bate à letra, mas o nome fica a uma ou duas letras do termo. */
    const val PARECIDO = 5

    /** O que a procura encontrou; [parecidos] quando nada bateu à letra e são só nomes parecidos. */
    data class Encontrados<T>(val itens: List<T>, val parecidos: Boolean)

    private val MARCAS = Regex("\\p{M}+")
    private val NAO_ALFANUMERICO = Regex("[^a-z0-9]+")
    private val SEPARADORES = Regex("[\\s\\-/·,;:()&+.]+")

    /** Minúsculas, sem acentos e só letras e algarismos: "Óptica d'Ouro" → "opticadouro". */
    fun normalizar(texto: String?): String =
        Normalizer.normalize(texto ?: "", Normalizer.Form.NFD).replace(MARCAS, "").lowercase().replace(NAO_ALFANUMERICO, "")

    /** As palavras, já normalizadas: "Óptica d'Ouro, SA" → [optica, douro, sa]. */
    fun palavras(texto: String?): List<String> =
        (texto ?: "").split(SEPARADORES).map(::normalizar).filter { it.isNotEmpty() }

    /** Quão bem [termo] bate numa empresa (ver as constantes), ou null se não bate. */
    fun pontuar(termo: String, ticker: String, nome: String?, nota: String? = null): Int? {
        val t = normalizar(termo)
        if (t.isEmpty()) return TICKER_EXATO
        // "XTK:0042" também se procura só por "0042".
        val tickers = listOf(normalizar(ticker), normalizar(ticker.substringAfterLast(':'))).filter { it.isNotEmpty() }.distinct()
        val nomeTodo = normalizar(nome)
        val doNome = palavras(nome)
        // Com mais de uma palavra ("ver cloud"), cada uma tem de começar uma palavra do nome ou o ticker.
        val doTermo = palavras(termo)
        val varias = doTermo.size > 1
        return when {
            tickers.any { it == t } -> TICKER_EXATO
            tickers.any { it.startsWith(t) } -> TICKER_COMECA
            nomeTodo.startsWith(t) || doNome.any { it.startsWith(t) } -> NOME_COMECA
            tickers.any { it.contains(t) } || nomeTodo.contains(t) || (varias && todasComecam(doTermo, doNome + tickers)) -> CONTEM
            t.length >= 3 && palavras(nota).let { n -> n.any { it.startsWith(t) } || (varias && todasComecam(doTermo, n)) } -> NOTA
            parecido(t, listOf(nomeTodo) + doNome) -> PARECIDO
            else -> null
        }
    }

    /**
     * As empresas que batem com [termo], das que batem melhor para as que batem pior (empatadas, pela ordem de
     * [itens]). Os nomes só parecidos aparecem quando nada bate à letra. Sem termo, devolve tudo.
     */
    fun <T> procurar(
        itens: List<T>,
        termo: String,
        ticker: (T) -> String,
        nome: (T) -> String?,
        nota: (T) -> String? = { null },
    ): Encontrados<T> {
        if (normalizar(termo).isEmpty()) return Encontrados(itens, parecidos = false)
        val pontuados = itens.mapNotNull { item -> pontuar(termo, ticker(item), nome(item), nota(item))?.let { item to it } }
        val aLetra = pontuados.filter { it.second < PARECIDO }
        val escolhidos = aLetra.ifEmpty { pontuados }
        return Encontrados(escolhidos.sortedBy { it.second }.map { it.first }, parecidos = aLetra.isEmpty() && pontuados.isNotEmpty())
    }

    /**
     * Quantas letras é preciso trocar, tirar ou pôr para [a] ser o início de [b] (a distância de Levenshtein até ao
     * melhor prefixo): "obrains" e "obrienscafes" dão 2.
     */
    fun distanciaAoInicio(a: String, b: String): Int {
        var anterior = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val atual = IntArray(b.length + 1)
            atual[0] = i
            for (j in 1..b.length) {
                val troca = if (a[i - 1] == b[j - 1]) 0 else 1
                atual[j] = minOf(anterior[j] + 1, atual[j - 1] + 1, anterior[j - 1] + troca)
            }
            anterior = atual
        }
        return anterior.min()
    }

    private fun todasComecam(termos: List<String>, palavras: List<String>): Boolean =
        termos.all { t -> palavras.any { it.startsWith(t) } }

    /** Até 3 letras não se adivinha; de 4 a 6 aceita uma letra trocada; a partir de 7, duas. */
    private fun parecido(t: String, candidatos: List<String>): Boolean {
        val limite = when {
            t.length < 4 -> return false
            t.length < 7 -> 1
            else -> 2
        }
        return candidatos.any { it.isNotEmpty() && distanciaAoInicio(t, it) <= limite }
    }
}
