package app.carteira

import app.carteira.dados.Alocacao
import app.carteira.dados.AnalisePatrimonio
import app.carteira.dados.ClasseAlocacao
import app.carteira.dados.Leitor
import app.carteira.dados.MesAcoes
import app.carteira.dados.PontoYtd
import app.carteira.dados.RentabilidadeMensal
import app.carteira.dados.SerieAcoes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

/** As ações sozinhas mês a mês, a alocação ideal e a leitura da ponte v8, com valores inventados. */
class RentabilidadeMensalTest {

    private fun mes(mes: String, ror: Double?, valor: Double = 1000.0) = MesAcoes(mes, valor, 0.0, ror)

    // dez/2024 (sem rentabilidade: é o 1.º), depois +10%, −20%, +5% e +10%.
    private val meses = listOf(
        mes("2024-12", null), mes("2025-01", 0.10), mes("2025-02", -0.20), mes("2025-03", 0.05), mes("2025-04", 0.10),
    )
    private val sp = mapOf("2025-01" to 0.02, "2025-02" to -0.05, "2025-03" to 0.03, "2025-04" to 0.01)

    @Test
    fun acumuladaDesdeOFimDeUmMes() {
        val p = RentabilidadeMensal.acumulada(meses, sp, "2024-12")
        assertEquals(listOf("2024-12", "2025-01", "2025-02", "2025-03", "2025-04"), p.map { it.mes })
        assertEquals(PontoYtd("2024-12", 0.0, 0.0), p[0])
        assertEquals(0.10, p[1].carteira!!, 1e-12)
        assertEquals(1.1 * 0.8 - 1, p[2].carteira!!, 1e-12)
        assertEquals(1.1 * 0.8 * 1.05 * 1.1 - 1, p[4].carteira!!, 1e-12)
        assertEquals(1.02 * 0.95 * 1.03 * 1.01 - 1, p[4].sp500!!, 1e-12)
        // A partir de fevereiro: o 1.º ponto é o fim de fevereiro, a 0%.
        val desdeFev = RentabilidadeMensal.acumulada(meses, sp, "2025-02")
        assertEquals(listOf("2025-02", "2025-03", "2025-04"), desdeFev.map { it.mes })
        assertEquals(1.05 * 1.1 - 1, desdeFev.last().carteira!!, 1e-12)
        // Um mês sem o S&P 500 corta a linha dele a partir daí; sem nenhum, não há linha.
        val semMarco = RentabilidadeMensal.acumulada(meses, sp - "2025-03", "2024-12")
        assertNull(semMarco[3].sp500)
        assertNull(semMarco[4].sp500)
        assertTrue(RentabilidadeMensal.acumulada(meses, emptyMap(), "2024-12").all { it.sp500 == null })
        assertTrue(RentabilidadeMensal.acumulada(meses, sp, "2025-04").isEmpty())
    }

    @Test
    fun ondeComecaCadaPeriodo() {
        assertEquals("2024-12", RentabilidadeMensal.base(meses, "YTD"))
        assertEquals("2024-12", RentabilidadeMensal.base(meses, "Tudo"))
        // 12 e 36 meses antes de abril de 2025: antes do 1.º mês da série.
        assertNull(RentabilidadeMensal.base(meses, "1A"))
        assertNull(RentabilidadeMensal.base(meses, "3A"))
        // De set/2022 a dez/2025: o YTD e 1A partem do fim de 2024; 3A, do fim de 2022.
        val longa = (0 until 40).map { k -> mes(app.carteira.dados.AnalisePatrimonio.somarMeses("2022-09", k.toLong()), 0.01) }
        assertEquals("2025-12", longa.last().mes)
        assertEquals("2024-12", RentabilidadeMensal.base(longa, "1A"))
        assertEquals("2022-12", RentabilidadeMensal.base(longa, "3A"))
        assertEquals("2024-12", RentabilidadeMensal.base(longa, "YTD"))
        assertEquals("2022-09", RentabilidadeMensal.base(longa, "Tudo"))
    }

    @Test
    fun maiorQuedaVolatilidadeEBeta() {
        // Do máximo de janeiro (1,10) ao mínimo de fevereiro (0,88): −20%.
        assertEquals(-0.20, RentabilidadeMensal.maiorQueda(meses)!!, 1e-12)
        // Com menos de 12 meses não há volatilidade nem beta.
        assertNull(RentabilidadeMensal.volatilidade(meses))
        assertNull(RentabilidadeMensal.beta(meses, sp))
        // 13 meses: as ações fazem sempre o dobro do S&P 500 (beta 2).
        val r = listOf(0.01, -0.02, 0.03, 0.0, 0.02, -0.01, 0.04, -0.03, 0.01, 0.02, -0.02, 0.03)
        val ms = listOf("2025-01", "2025-02", "2025-03", "2025-04", "2025-05", "2025-06", "2025-07", "2025-08", "2025-09",
            "2025-10", "2025-11", "2025-12")
        val acoes = listOf(mes("2024-12", null)) + ms.mapIndexed { k, m -> mes(m, 2 * r[k]) }
        val spAno = ms.mapIndexed { k, m -> m to r[k] }.toMap()
        assertEquals(2.0, RentabilidadeMensal.beta(acoes, spAno)!!, 1e-12)
        val media = r.map { 2 * it }.average()
        val esperada = sqrt(r.sumOf { (2 * it - media) * (2 * it - media) } / 11) * sqrt(12.0)
        assertEquals(esperada, RentabilidadeMensal.volatilidade(acoes)!!, 1e-12)
        assertEquals(mapOf("2025-01" to 0.01), RentabilidadeMensal.sp500Mensal(emptyList()) + mapOf("2025-01" to 0.01))
    }

    @Test
    fun soConfiaNaSerieFixadaComCotacoes() {
        fun serie(m: List<MesAcoes>, porFixar: Int = 0) = SerieAcoes(m, porFixar, if (porFixar > 0) "C11:C12" else null, 1000.0)
        assertTrue(serie(meses).confiavel)
        // Meses fechados ainda com a fórmula (a ponte não lê o GOOGLEFINANCE histórico): sem valor, não se mostra.
        val porFixar = listOf(MesAcoes("2024-12", null, 0.0, null), MesAcoes("2025-01", null, 0.0, null)) + meses.drop(2)
        assertFalse(serie(porFixar, porFixar = 2).confiavel)
        assertFalse(serie(meses.take(1)).confiavel)
        // 14 meses com cotações a sério (±4% ao mês) e o mês em curso: confia.
        val ms = (0L..14L).map { AnalisePatrimonio.somarMeses("2025-01", it) }
        val aSerio = ms.mapIndexed { k, m -> mes(m, if (k == 0) null else if (k % 2 == 0) 0.04 else -0.035) }
        assertFalse(serie(aSerio).pareceCusto)
        assertTrue(serie(aSerio).confiavel)
        // Os mesmos meses colados ao preço de compra: quase não mexem (±0,4%), mesmo com um salto no mês em curso.
        val aoCusto = ms.mapIndexed { k, m -> mes(m, if (k == 0) null else if (k == 14) 0.16 else if (k % 2 == 0) 0.004 else -0.003) }
        assertTrue(serie(aoCusto).pareceCusto)
        assertFalse(serie(aoCusto).confiavel)
    }

    @Test
    fun reservaDaAlocacao() {
        fun classe(nome: String, ideal: Double, hoje: Double, parte: Boolean = false) =
            ClasseAlocacao(nome, parte, ideal, null, null, hoje, null, null)
        val a = Alocacao(
            totalEur = 50_000.0,
            classes = listOf(
                classe("Cash e saldos nas corretoras", 0.06, 0.10),
                classe("Certificados de Aforro", 0.14, 0.20),
                classe("Criptomoedas", 0.02, 0.03),
                classe("Carteira: ações + ETFs (o resto)", 0.78, 0.67),
                // Uma parte da de cima: não conta duas vezes (e não é reserva, mesmo que o nome tivesse "cash").
                classe("Ações (cash-flow)", 0.55, 0.47, parte = true),
            ),
            acoesNaCarteiraAlvo = 0.7, acoesNaCarteiraHoje = 0.7, despesasMensaisEur = 900.0, mesesFundo = 6.0,
            reservaMinima = 0.2, quedaMaxima = 0.45, quedaIdeal = 0.42, quedaHoje = 0.36, quedaEstado = "✓",
        )
        assertEquals(0.30, a.reservaHoje!!, 1e-12)
        assertEquals(0.20, a.reservaIdeal!!, 1e-12)
        assertTrue(Alocacao.naReserva("Depósito a prazo"))
        assertFalse(Alocacao.naReserva("P2P e rendimento fixo"))
    }

    @Test
    fun lePonteV8() {
        val json = """
            {"ok":true,"versaoPonte":8,"dados":{"meta":{"folha":"T","atualizadoEm":"2026-12-03T10:00:00Z","hoje":"2026-12-03"},
             "serieAcoes":{"meses":[{"mes":"2026-11","valorUsd":1100.5,"fluxoUsd":50,"ror":-0.01},
               {"mes":"2026-10","valorUsd":1000,"fluxoUsd":null,"ror":null},{"mes":"x","valorUsd":1}],
               "porFixar":0,"celulasPorFixar":null,"carteiraUsd":1100.5},
             "alocacao":{"totalEur":10000,"classes":[
               {"classe":"Cash","parte":false,"idealPct":0.1,"idealEur":1000,"hojeEur":1500,"hojePct":0.15,"diferencaEur":500,"regra":"6 meses"},
               {"classe":"Ações","parte":true,"idealPct":0.5,"hojePct":0.45},{"parte":false}],
               "reservaMinima":0.2,"quedaMaxima":0.45,"quedaIdeal":0.4,"quedaHoje":0.38,"quedaEstado":"✓ dentro"}}}
        """.trimIndent()
        val d = Leitor.lerResposta(json)
        val s = d.serieAcoes!!
        assertEquals(listOf("2026-10", "2026-11"), s.meses.map { it.mes })
        assertEquals(-0.01, s.meses[1].ror!!, 1e-12)
        assertNull(s.meses[0].fluxoUsd)
        assertEquals(0, s.porFixar)
        assertNull(s.celulasPorFixar)
        assertTrue(s.confiavel)
        // Com meses por fixar: chegam sem valor e com as células a passar a valor.
        val porFixar = Leitor.lerResposta(
            json.replace("\"valorUsd\":1000,", "\"valorUsd\":null,").replace("\"porFixar\":0,\"celulasPorFixar\":null", "\"porFixar\":1,\"celulasPorFixar\":\"C11\""),
        ).serieAcoes!!
        assertNull(porFixar.meses[0].valorUsd)
        assertEquals("C11", porFixar.celulasPorFixar)
        assertFalse(porFixar.confiavel)
        val a = d.alocacao!!
        assertEquals(2, a.classes.size)
        assertEquals("6 meses", a.classes[0].regra)
        assertTrue(a.classes[1].parte)
        assertEquals(0.15, a.reservaHoje!!, 1e-12)
        assertEquals(0.38, a.quedaHoje!!, 1e-12)
        assertEquals("✓ dentro", a.quedaEstado)
        // Uma ponte antiga não traz nada disto.
        val antiga = Leitor.lerResposta("""{"ok":true,"versaoPonte":7,"dados":{"meta":{"folha":"T","atualizadoEm":"","hoje":""}}}""")
        assertNull(antiga.serieAcoes)
        assertNull(antiga.alocacao)
    }
}
