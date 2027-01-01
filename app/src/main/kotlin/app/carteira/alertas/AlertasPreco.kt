package app.carteira.alertas

import app.carteira.dados.Dados
import app.carteira.dados.Mercado
import app.carteira.ui.Formatos
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

/** Um preço que escolheste para uma posição, um ETF ou uma empresa da Watchlist: avisa uma vez quando lá chegar. */
data class AlertaPreco(
    val id: Long,
    /** "P:ALFA" (posição), "E:MUND" (ETF) ou "W:KAPA" (Watchlist). */
    val chave: String,
    /** O preço, na moeda da cotação ([moeda]; vazia na Watchlist, porque a folha não a diz). */
    val nivel: Double,
    /** Avisa quando o preço subir até ao nível (true) ou descer até ele (false). */
    val acima: Boolean,
    val moeda: String,
    /**
     * Quanto vale 1 da moeda da cotação na moeda em que a verificação lê o preço (dólares nas ações): a resposta leve
     * da ponte só traz dólares. Acerta-se sempre que a app lê a folha toda.
     */
    val fator: Double = 1.0,
    /** Quando avisou (aaaa-mm-ddThh:mm); null enquanto espera. */
    val avisouEm: String? = null,
) {
    val ticker: String get() = chave.substringAfter(':')
    val ativo: Boolean get() = avisouEm == null
}

/** O preço de agora, na moeda da cotação. */
data class PrecoAgora(val nome: String, val preco: Double, val moeda: String, val fator: Double)

object AlertasPreco {

    fun precoAgora(d: Dados, chave: String): PrecoAgora? {
        val ticker = chave.substringAfter(':')
        if (chave.startsWith("E:")) {
            val e = d.etfs.firstOrNull { it.ticker == ticker } ?: return null
            return e.precoEur?.takeIf { it > 0 }?.let { PrecoAgora(e.nome ?: ticker, it, "EUR", 1.0) }
        }
        if (chave.startsWith("W:")) {
            // A app e a verificação leem o mesmo preço, na moeda da bolsa: não há câmbio a fazer.
            val w = d.watchlist.firstOrNull { it.ticker == ticker } ?: return null
            return w.preco?.takeIf { it > 0 }?.let { PrecoAgora(w.empresa ?: ticker, it, "", 1.0) }
        }
        val p = d.posicoes.firstOrNull { it.ticker == ticker } ?: return null
        val usd = p.precoUsd?.takeIf { it > 0 }
        val local = p.avaliacao?.precoLocal?.takeIf { it > 0 }
        val moeda = p.avaliacao?.moeda
        return when {
            usd == null -> null
            // Também em dólares quando a avaliação é por outra unidade (um ADR que vale duas ações, por exemplo).
            local != null && moeda != null && (moeda != "USD" || outraUnidade(local, usd)) -> PrecoAgora(p.nome, local, moeda, usd / local)
            else -> PrecoAgora(p.nome, usd, "USD", 1.0)
        }
    }

    /** O preço da avaliação é de outra unidade (um ADR de várias ações)? Mais de 2% não é só a hora da cotação. */
    fun outraUnidade(local: Double, usd: Double): Boolean = usd > 0 && abs(local / usd - 1) > 0.02

    /** Um alerta novo; o sentido (subir ou descer) sai do preço de agora. Null se o nível não serve. */
    fun criar(id: Long, chave: String, nivel: Double, agora: PrecoAgora): AlertaPreco? {
        if (!nivel.isFinite() || nivel <= 0 || nivel == agora.preco) return null
        return AlertaPreco(id, chave, nivel, nivel > agora.preco, agora.moeda, agora.fator)
    }

    /** Acerta o câmbio de cada alerta com o da folha acabada de ler. */
    fun acertarCambio(lista: List<AlertaPreco>, d: Dados): List<AlertaPreco> = lista.map { a ->
        val p = precoAgora(d, a.chave)
        when {
            p == null || p.moeda != a.moeda -> a
            // Mudou a unidade e não o câmbio: o nível passa para a unidade nova, para continuar no mesmo preço.
            abs(p.fator / a.fator - 1) > 0.3 -> a.copy(nivel = a.nivel * a.fator / p.fator, fator = p.fator)
            else -> a.copy(fator = p.fator)
        }
    }

    /** Os que chegaram ao preço passam a avisados e dão um alerta cada; os outros ficam à espera. */
    fun verificar(lista: List<AlertaPreco>, mercado: Mercado, agora: LocalDateTime): Pair<List<Alerta>, List<AlertaPreco>> {
        val quando = agora.truncatedTo(ChronoUnit.MINUTES).toString().take(16)
        val cotacoes = mercado.cotacoes.associateBy { it.chave }
        val novos = mutableListOf<Alerta>()
        val depois = lista.map { a ->
            val c = cotacoes[a.chave]
            val preco = c?.preco?.takeIf { it > 0 }?.div(a.fator)
            val chegou = preco != null && (if (a.acima) preco >= a.nivel else preco <= a.nivel)
            if (!a.ativo || c == null || !chegou) return@map a
            val nivel = Formatos.preco(a.nivel, a.moeda)
            novos += Alerta(
                tipo = TipoAlerta.ALVO,
                chave = a.chave,
                ticker = a.ticker,
                titulo = "${a.ticker} ${if (a.acima) "subiu a" else "desceu a"} $nivel",
                texto = "${c.nome} · agora ${Formatos.preco(preco, a.moeda)}" +
                    (c.varDiaPct?.let { " (hoje ${Formatos.pctSinal(it)})" } ?: "") + " · o teu alerta de preço",
                quando = quando,
                positivo = a.acima,
            )
            a.copy(avisouEm = quando)
        }
        return novos to depois
    }

    fun paraJson(lista: List<AlertaPreco>): String = JSONArray(
        lista.map {
            JSONObject().put("id", it.id).put("chave", it.chave).put("nivel", it.nivel).put("acima", it.acima)
                .put("moeda", it.moeda).put("fator", it.fator).put("avisou", it.avisouEm ?: JSONObject.NULL)
        },
    ).toString()

    fun deJson(texto: String?): List<AlertaPreco> {
        if (texto.isNullOrBlank()) return emptyList()
        return runCatching {
            val a = JSONArray(texto)
            (0 until a.length()).mapNotNull { k ->
                val o = a.optJSONObject(k) ?: return@mapNotNull null
                val nivel = o.optDouble("nivel")
                val chave = o.optString("chave")
                if (!nivel.isFinite() || chave.isEmpty()) return@mapNotNull null
                AlertaPreco(
                    id = o.optLong("id"),
                    chave = chave,
                    nivel = nivel,
                    acima = o.optBoolean("acima"),
                    moeda = o.optString("moeda", "USD"),
                    fator = o.optDouble("fator", 1.0).takeIf { it.isFinite() && it > 0 } ?: 1.0,
                    avisouEm = if (o.isNull("avisou")) null else o.optString("avisou"),
                )
            }
        }.getOrDefault(emptyList())
    }
}
