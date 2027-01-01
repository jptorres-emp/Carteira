package app.carteira.widgets

import app.carteira.dados.Bolsa
import app.carteira.dados.Dados
import app.carteira.dados.MesReforco
import app.carteira.dados.MoedaComparacao
import app.carteira.dados.NivelEstado
import app.carteira.dados.Objetivos
import app.carteira.dados.Referencia
import app.carteira.dados.SoAcoes
import app.carteira.dados.ResumoPatrimonio
import app.carteira.dados.nivelDoEstado
import app.carteira.ui.Afazeres
import app.carteira.ui.Formatos
import app.carteira.ui.ItemAfazer
import app.carteira.ui.Preferencias
import app.carteira.ui.TipoAfazer
import java.time.LocalDate
import kotlin.math.abs

/**
 * Como os widgets escrevem o dinheiro: como a app, mas com o modo privado das definições (os widgets desenham-se em
 * segundo plano, sem o ecrã da app). Percentagens e pontos percentuais ficam à vista, como na app.
 */
class FormatoWidget(val privado: Boolean) {
    private val oculto = "${Formatos.OCULTO}${Formatos.NB}€"

    fun eur(x: Double?): String = when {
        x == null -> "—"
        privado -> oculto
        else -> Formatos.numero(x, 0) + "${Formatos.NB}€"
    }

    fun eurSinal(x: Double?): String = when {
        x == null -> "—"
        privado -> oculto
        else -> sinal(x) + Formatos.numero(abs(x), 0) + "${Formatos.NB}€"
    }

    private fun sinal(x: Double) = if (x > 0) "+" else if (x < 0) "−" else ""
}

// ───────────────────────────── Património ─────────────────────────────

/** O widget do património: o número grande, o dia ([hojeCurto] no widget pequeno), o mês e as partes. */
data class ConteudoPatrimonio(
    val titulo: String,
    val valor: String,
    val hoje: String?,
    val hojeCurto: String?,
    val hojePositivo: Boolean,
    val mes: String?,
    val mesPositivo: Boolean,
    val partes: String,
    val quando: String,
)

// ───────────────────────────── Objetivos ─────────────────────────────

/** Uma linha à direita do widget dos objetivos: o nome, o valor e a tua diferença (verde se estás à frente). */
data class LinhaReferencia(val nome: String, val valor: String, val diferenca: String?, val aFrente: Boolean?)

/** O widget "Onde me situo": a carteira por ano desde o início contra o S&P 500, o mundo e a taxa sem risco. */
data class ConteudoObjetivos(
    val titulo: String,
    val valor: String,
    val legenda: String,
    val vsSp: String?,
    /** Para o widget pequeno: "▼ 7,0 pp vs S&P 500". */
    val vsSpCurto: String?,
    val vsSpAFrente: Boolean?,
    val referencias: List<LinhaReferencia>,
    val rodape: String?,
)

// ───────────────────────────── Fazer agora ─────────────────────────────

/** Uma linha do widget "Fazer agora". [abrir]: o que a app abre ao tocar ("ECRA:Reforco", "P:ALFA"...). */
data class LinhaAfazer(val titulo: String, val detalhe: String?, val selo: String, val tipo: TipoAfazer, val abrir: String)

data class ConteudoFazerAgora(val linhas: List<LinhaAfazer>, val quando: String)

/** O que cada widget mostra, a partir da última cópia dos dados da folha. Sem Android: só contas e textos. */
object ConteudoWidgets {

    /** "hoje às 09:40", "ontem às 18:02" ou "13/11 às 15:42" (quando a folha foi lida). */
    fun quando(d: Dados, hoje: LocalDate): String = Formatos.quando(d.meta.atualizadoEm, hoje)

    fun patrimonio(d: Dados, f: FormatoWidget, hoje: LocalDate): ConteudoPatrimonio {
        val r = ResumoPatrimonio.de(d)
        val diaCurto = r.hojeEur?.let { eur -> "${if (eur >= 0) "▲" else "▼"} ${f.eurSinal(eur)} (${Formatos.pctSinal(r.hojePct, 2)})" }
        val dia = diaCurto?.let { "$it ${if (Bolsa.quando(d.meta.hoje) == "hoje") "hoje" else "no fecho"}" }
        val mes = r.mesEur?.let { eur -> "${if (eur >= 0) "▲" else "▼"} ${f.eurSinal(eur)} este mês" }
        val partes = listOfNotNull(
            "Ações ${f.eur(r.acoesEur)}",
            "ETFs ${f.eur(r.etfsEur)}",
            r.restoEur?.let { "Resto ${f.eur(it)}" },
        ).joinToString(" · ")
        return ConteudoPatrimonio(
            titulo = if (r.patrimonioEur != null) "Património" else "Valor da carteira",
            valor = f.eur(r.totalEur),
            hoje = dia,
            hojeCurto = diaCurto,
            hojePositivo = (r.hojeEur ?: 0.0) >= 0,
            mes = mes,
            mesPositivo = (r.mesEur ?: 0.0) >= 0,
            partes = partes,
            quando = quando(d, hoje),
        )
    }

    fun objetivos(d: Dados, moeda: MoedaComparacao, querSoAcoes: Boolean = false): ConteudoObjetivos {
        val (bons, total) = Objetivos.noCaminho(d.objetivos)
        val noCaminho = "$bons de $total objetivos no caminho".takeIf { total > 0 }
        val dasAcoes = if (querSoAcoes) SoAcoes.anoAAno(d) else null
        val a = dasAcoes ?: d.anoAAno
        if (a == null) {
            // Ponte antiga (sem a tabela ano a ano): só os objetivos da folha.
            return ConteudoObjetivos(
                titulo = "Objetivos",
                valor = if (total > 0) "$bons de $total" else "—",
                legenda = if (total > 0) "objetivos no caminho" else "Abre a app para ler a folha",
                vsSp = null,
                vsSpCurto = null,
                vsSpAFrente = null,
                referencias = d.objetivos.take(3).map { o ->
                    val nivel = nivelDoEstado(o.estado)
                    LinhaReferencia(o.objetivo, o.realTexto ?: "", o.estado, if (nivel == NivelEstado.NEUTRO) null else nivel == NivelEstado.BOM)
                },
                rodape = if (total > 0) "Atualiza a ponte (v10) para veres os índices" else null,
            )
        }
        val o = Objetivos.ondeEstou(a, moeda)
        val sp = o.contra(Referencia.SP500)
        val dif = sp?.diferenca
        val esteAno = o.esteAno?.let { ano ->
            val x = ano.em(moeda)
            "${ano.ano}: ${Formatos.pctSinal(x.carteira)} (S&P ${Formatos.pctSinal(x.sp500)})"
        }
        return ConteudoObjetivos(
            titulo = "${if (dasAcoes != null) "Só ações" else "Onde me situo"} · ${moeda.rotulo.lowercase()}",
            valor = Formatos.pctSinal(o.carteiraPorAno),
            legenda = "por ano desde ${o.desde ?: "o início"}",
            vsSp = dif?.let {
                "${if (it >= 0) "▲" else "▼"} ${Formatos.pp(abs(it)).removePrefix("+")} ${if (it >= 0) "à frente do" else "atrás do"} S&P 500"
            },
            vsSpCurto = dif?.let { "${if (it >= 0) "▲" else "▼"} ${Formatos.pp(abs(it)).removePrefix("+")} vs S&P 500" },
            vsSpAFrente = dif?.let { it >= 0 },
            referencias = Referencia.entries.map { r ->
                val c = o.contra(r)
                LinhaReferencia(r.rotulo, Formatos.pct(c?.referenciaPorAno), c?.diferenca?.let { Formatos.pp(it) }, c?.diferenca?.let { it >= 0 })
            },
            rodape = listOfNotNull(noCaminho, esteAno).joinToString(" · ").ifEmpty { null },
        )
    }

    /**
     * O que há a fazer, como no cartão "Fazer agora" do Hoje: o reforço, o património por gravar, os dividendos do mês e
     * os avisos das regras; as compras e as regras com aviso juntam-se numa linha cada (o widget tem poucas linhas).
     */
    fun fazerAgora(d: Dados, reforco: MesReforco, prefs: Preferencias, hoje: LocalDate, f: FormatoWidget): ConteudoFazerAgora {
        val doMes = Afazeres.doMes(d, reforco, prefs, hoje, f::eur)
        val atencao = Afazeres.atencao(d, hoje)
        val compras = atencao.filter { it.tipo == TipoAfazer.COMPRA }
        val regras = atencao.filter { it.tipo == TipoAfazer.REGRA }
        val outras = Afazeres.resumir(atencao.filter { it.tipo != TipoAfazer.COMPRA && it.tipo != TipoAfazer.REGRA })
        val linhas = mutableListOf<LinhaAfazer>()
        linhas += (doMes + outras).map { linhaDe(it) }
        when {
            regras.size == 1 -> linhas += linhaDe(regras[0])
            regras.size > 1 -> linhas += LinhaAfazer(
                "${regras.size} regras com aviso",
                regras.joinToString(" · ") { it.titulo },
                "Regras",
                TipoAfazer.REGRA,
                "ECRA:Regras",
            )
        }
        when {
            compras.size == 1 -> linhas += linhaDe(compras[0])
            compras.size > 1 -> linhas += LinhaAfazer(
                "Sinais de compra (${compras.size})",
                compras.joinToString(", ") { it.titulo.substringBefore(" · ") },
                TipoAfazer.COMPRA.selo,
                TipoAfazer.COMPRA,
                "ECRA:Hoje",
            )
        }
        return ConteudoFazerAgora(linhas, quando(d, hoje))
    }

    private fun linhaDe(i: ItemAfazer) = LinhaAfazer(i.titulo, i.detalhe, i.tipo.selo, i.tipo, abrirDe(i))

    /** O que a app abre ao tocar numa linha (ver CarteiraViewModel.abrir). */
    fun abrirDe(i: ItemAfazer): String = when {
        i.chave != null -> i.chave
        i.tipo == TipoAfazer.REFORCO || i.tipo == TipoAfazer.FEITO -> "ECRA:Reforco"
        i.tipo == TipoAfazer.PATRIMONIO -> "ECRA:AtualizarPatrimonio" + (i.mes?.let { ":$it" } ?: "")
        i.tipo == TipoAfazer.DIVIDENDO -> "ECRA:Dividendo"
        i.tipo == TipoAfazer.REGRA -> "ECRA:Regras"
        i.tipo == TipoAfazer.SAIR || i.tipo == TipoAfazer.SETOR || i.tipo == TipoAfazer.REDUZIR -> "ECRA:Posicoes"
        else -> "ECRA:Hoje"
    }
}
