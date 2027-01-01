package app.carteira.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.abs

/**
 * Números à portuguesa: espaço nos milhares e vírgula nas décimas ("1 234,56 €"). Os espaços são
 * inquebráveis, para um número nunca ficar partido no fim de uma linha nem o "€" sozinho na seguinte.
 */
object Formatos {
    /**
     * Modo privado: os valores em dinheiro e as quantidades aparecem como "•••". É estado do Compose, por
     * isso os ecrãs redesenham-se sozinhos quando muda. Percentagens e preços de mercado (preco) ficam.
     */
    var privado by mutableStateOf(false)

    const val OCULTO = "•••"

    /** Espaço inquebrável. */
    const val NB = '\u00A0'

    private val simbolos = DecimalFormatSymbols(Locale.forLanguageTag("pt-PT")).apply {
        groupingSeparator = NB
        decimalSeparator = ','
    }

    private fun padrao(casas: Int): DecimalFormat {
        val decimais = if (casas > 0) "." + "0".repeat(casas) else ""
        return DecimalFormat("#,##0$decimais", simbolos).apply { roundingMode = RoundingMode.HALF_UP }
    }

    fun numero(x: Double?, casas: Int = 2): String = if (x == null) "—" else padrao(casas).format(x)

    /** Até `max` casas, sem zeros a mais (0,4245 · 1,5 · 12). */
    fun numeroLivre(x: Double?, max: Int = 4): String {
        if (x == null) return "—"
        val f = DecimalFormat("#,##0." + "#".repeat(max), simbolos).apply { roundingMode = RoundingMode.HALF_UP }
        return f.format(x)
    }

    /** Dinheiro em euros (escondido no modo privado). */
    fun eur(x: Double?, casas: Int = 2): String = if (x == null) "—" else if (privado) "$OCULTO$NB€" else numero(x, casas) + "$NB€"

    /** Dinheiro em dólares (escondido no modo privado). */
    fun usd(x: Double?, casas: Int = 2): String = if (x == null) "—" else if (privado) "$OCULTO$NB$" else numero(x, casas) + "$NB$"

    private fun simbolo(moeda: String?): String = when (moeda) {
        null, "USD" -> "$"
        "EUR" -> "€"
        "GBP" -> "£"
        else -> moeda
    }

    /** Dinheiro na moeda dada ("USD", "EUR", "GBP", "DKK", ...), escondido no modo privado. */
    fun moeda(x: Double?, moeda: String?, casas: Int = 2): String =
        if (x != null && privado) "$OCULTO$NB${simbolo(moeda)}" else preco(x, moeda, casas)

    /** Preço de mercado (por ação ou unidade) na moeda dada: aparece também no modo privado. */
    fun preco(x: Double?, moeda: String?, casas: Int = 2): String =
        if (x == null) "—" else numero(x, casas) + (if (moeda == "") "" else NB + simbolo(moeda))

    /** Número de ações ou unidades: escondido no modo privado (com o preço, dava o valor). */
    fun quantidade(x: Double?): String = if (x == null) "—" else if (privado) OCULTO else numeroLivre(x)

    /** Para um campo de texto: sem espaços nos milhares ("31894,41"), fácil de editar. */
    fun paraCampo(x: Double, casas: Int = 2): String = numero(x, casas).replace(NB.toString(), "")

    /** Percentagem guardada como fração (0,2096 → "20,96%"). */
    fun pct(x: Double?, casas: Int = 1): String = if (x == null) "—" else numero(x * 100, casas) + "%"

    /** Percentagem com sinal (+1,2% / −0,8%), para variações e ganhos. */
    fun pctSinal(x: Double?, casas: Int = 1): String {
        if (x == null) return "—"
        val sinal = if (x > 0) "+" else if (x < 0) "−" else ""
        return sinal + numero(abs(x) * 100, casas) + "%"
    }

    /** Valor com sinal (+1 234 € / −56 €). */
    fun eurSinal(x: Double?, casas: Int = 0): String {
        if (x == null) return "—"
        if (privado) return "$OCULTO$NB€"
        val sinal = if (x > 0) "+" else if (x < 0) "−" else ""
        return sinal + numero(abs(x), casas) + "$NB€"
    }

    fun usdSinal(x: Double?, casas: Int = 0): String {
        if (x == null) return "—"
        if (privado) return "$OCULTO$NB$"
        val sinal = if (x > 0) "+" else if (x < 0) "−" else ""
        return sinal + numero(abs(x), casas) + "$NB$"
    }

    /** Números grandes em curto, para eixos: 60 k, 1,2 M (dinheiro: escondido no modo privado). */
    fun compacto(x: Double?): String {
        if (x == null) return "—"
        if (privado) return OCULTO
        val a = abs(x)
        return when {
            a >= 1_000_000 -> numeroLivre(x / 1_000_000, 1) + "${NB}M"
            a >= 10_000 -> numero(x / 1_000, 0) + "${NB}k"
            a >= 1_000 -> numeroLivre(x / 1_000, 1) + "${NB}k"
            else -> numero(x, 0)
        }
    }

    /**
     * Intervalo de dinheiro em curto, com a unidade uma só vez: "41,9–42,6 k €", "246–263 k €". Abaixo de
     * 100 mil leva uma casa decimal, para dois valores próximos não darem o mesmo número.
     */
    fun intervaloEur(de: Double?, ate: Double?): String {
        if (de == null || ate == null) return "—"
        if (privado) return "$OCULTO$NB€"
        val maior = maxOf(abs(de), abs(ate))
        return when {
            maior >= 1_000_000 -> numero(de / 1_000_000, 2) + "–" + numero(ate / 1_000_000, 2) + "${NB}M$NB€"
            maior >= 100_000 -> numero(de / 1_000, 0) + "–" + numero(ate / 1_000, 0) + "${NB}k$NB€"
            maior >= 1_000 -> numero(de / 1_000, 1) + "–" + numero(ate / 1_000, 1) + "${NB}k$NB€"
            else -> numero(de, 0) + "–" + numero(ate, 0) + "$NB€"
        }
    }

    /** Diferença de duas percentagens em pontos percentuais (+7,4 pp). */
    fun pp(x: Double?, casas: Int = 1): String {
        if (x == null) return "—"
        val sinal = if (x > 0) "+" else if (x < 0) "−" else ""
        return sinal + numero(abs(x) * 100, casas) + "${NB}pp"
    }

    /**
     * A ponte escreve a hora no fuso da folha ("2026-11-16T07:42:00-08:00"): passa para a hora do telemóvel. Sem fuso
     * no texto (os alertas), fica como está.
     */
    internal fun horaLocal(iso: String, zona: java.time.ZoneId = java.time.ZoneId.systemDefault()): String =
        runCatching { java.time.OffsetDateTime.parse(iso).atZoneSameInstant(zona).toLocalDateTime().withNano(0).toString() }.getOrDefault(iso)

    /** "2026-11-16T15:42" → "hoje às 15:42", "ontem às 15:42" ou "13/11 às 15:42". */
    fun quando(texto: String?, hoje: java.time.LocalDate = java.time.LocalDate.now()): String {
        if (texto == null || texto.length < 16) return texto ?: "—"
        val iso = horaLocal(texto)
        val dia = runCatching { java.time.LocalDate.parse(iso.substring(0, 10)) }.getOrNull() ?: return iso
        val hora = iso.substring(11, 16)
        return when (dia) {
            hoje -> "hoje às $hora"
            hoje.minusDays(1) -> "ontem às $hora"
            else -> iso.substring(8, 10) + "/" + iso.substring(5, 7) + " às " + hora
        }
    }

    /** "2026-11-16" → "16/11/2026". */
    fun data(iso: String?): String {
        if (iso == null || iso.length < 10) return iso ?: "—"
        return iso.substring(8, 10) + "/" + iso.substring(5, 7) + "/" + iso.substring(0, 4)
    }

    /** "2026-11-16T09:40:35+00:00" → "16/11 às 09:40". */
    fun momento(texto: String?): String {
        if (texto == null || texto.length < 16) return texto ?: "—"
        val iso = horaLocal(texto)
        return iso.substring(8, 10) + "/" + iso.substring(5, 7) + " às " + iso.substring(11, 16)
    }

    /** "16/11/2026" ou "16-11-2026" → "2026-11-16"; null se não for uma data válida. */
    fun dataIso(texto: String): String? {
        val m = Regex("""^\s*(\d{1,2})[/.-](\d{1,2})[/.-](\d{4})\s*$""").find(texto) ?: return null
        val (d, mes, a) = m.destructured
        val dia = d.toInt()
        val mm = mes.toInt()
        val ano = a.toInt()
        if (mm !in 1..12 || dia !in 1..31) return null
        val diasNoMes = java.time.YearMonth.of(ano, mm).lengthOfMonth()
        if (dia > diasNoMes) return null
        return "%04d-%02d-%02d".format(ano, mm, dia)
    }

    /** Lê "1 234,5" ou "1234.5"; null se não for número. */
    fun lerNumero(texto: String): Double? {
        val t = texto.trim().replace(" ", "").replace(" ", "").replace(" ", "")
        if (t.isEmpty()) return null
        val normal = if (t.contains(',')) t.replace(".", "").replace(',', '.') else t
        return normal.toDoubleOrNull()
    }
}
