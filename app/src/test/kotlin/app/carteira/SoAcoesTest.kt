package app.carteira

import app.carteira.dados.AnoAAno
import app.carteira.dados.AnoComparado
import app.carteira.dados.AnoDividendos
import app.carteira.dados.DividendoMes
import app.carteira.dados.Leitor
import app.carteira.dados.MesAcoes
import app.carteira.dados.MoedaComparacao
import app.carteira.dados.Movimento
import app.carteira.dados.Retornos
import app.carteira.dados.SerieAcoes
import app.carteira.dados.SoAcoes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import kotlin.math.pow

/** As ações sozinhas contra os índices (números inventados). */
class SoAcoesTest {

    private val amostra by lazy {
        Leitor.lerResposta(javaClass.classLoader!!.getResourceAsStream("amostra-ecras.json")!!.bufferedReader(Charsets.UTF_8).use { it.readText() })
    }

    private fun mov(data: String, usd: Double, tipo: String = "Compra", classe: String = "Ação", ticker: String = "ALFA") = Movimento(
        linha = 1, data = data, tipo = tipo, classe = classe, ticker = ticker, unidades = 1.0, preco = usd, moeda = "USD",
        valor = usd, cambio = 0.9, valorEur = usd * 0.9, comissaoEur = 0.0,
    )

    @Test
    fun cadaCompraContaPelosDias() {
        val julho = listOf(mov("2025-06-01", 300.0), mov("2025-06-30", 300.0))
        // A 1.ª quase todo o mês (29,5 ÷ 30) e a última meio dia.
        assertEquals(300 * 29.5 / 30 + 300 * 0.5 / 30, SoAcoes.pesado("2025-06", 600.0, julho, null), 1e-9)
        // No mês em curso, só os dias até hoje: uma compra a 5 de 10 dias conta 5,5 ÷ 10.
        assertEquals(55.0, SoAcoes.pesado("2025-06", 100.0, listOf(mov("2025-06-05", 100.0)), LocalDate.parse("2025-06-10")), 1e-9)
        // Transações que não explicam o fluxo da folha: a meio do mês.
        assertEquals(400.0, SoAcoes.pesado("2025-06", 800.0, julho, null), 1e-9)
    }

    /** Dois anos: um só com um reforço (0%) e outro com 10% e dividendos de uma ação e de um ETF. */
    private val dados by lazy {
        val valores = (0..15).map { k ->
            val mes = if (k < 4) "2022-%02d".format(9 + k) else "2023-%02d".format(k - 3)
            // 1 000 até ao reforço de 500 em nov/2022; em jun/2023 sobe 10%. Oscila o bastante para não parecer custo.
            val base = when { k < 2 -> 1000.0; k < 9 -> 1500.0; else -> 1650.0 }
            val v = if (k in listOf(5, 7, 11, 13)) base * 1.05 else base
            MesAcoes(mes, v, if (k == 2) 500.0 else 0.0, null)
        }
        amostra.copy(
            serieAcoes = SerieAcoes(valores, 0, null, null),
            movimentos = listOf(mov("2022-11-30", 500.0), mov("2022-10-01", 200.0, classe = "ETF", ticker = "MUND")),
            dividendosPorMes = listOf(DividendoMes("ALFA", "2023-12", 16.5), DividendoMes("MUND", "2023-12", 40.0)),
            dividendos = amostra.dividendos.copy(anos = listOf(AnoDividendos(2023, List(12) { if (it == 11) 56.5 else 0.0 }, 56.5))),
            anoAAno = AnoAAno(
                anos = listOf(
                    AnoComparado(2022, "out–dez", Retornos(0.02, 0.05, null, null), Retornos(-0.082, 0.0, null, null), cambioFim = 0.90),
                    AnoComparado(2023, "jan–dez", Retornos(0.03, 0.20, null, null), Retornos(0.05, 0.22, null, null), cambioFim = 0.945),
                ),
                porAnoUsd = Retornos(0.04, 1.26.pow(0.8) - 1, null, null),
                acumuladoUsd = Retornos(0.05, 0.26, null, null),
            ),
        )
    }

    @Test
    fun umReforcoNaoContaComoGanho() {
        val a = SoAcoes.anoAAno(dados)!!
        // 2022: passou de 1 000 a 1 500 só pelo reforço de 500.
        assertEquals(0.0, a.anos[0].usd.carteira!!, 1e-9)
        assertEquals(0.0, SoAcoes.ganho(dados, dados.anoAAno!!.anos[0], MoedaComparacao.USD)!!, 1e-9)
        // Os índices não mudam.
        assertEquals(0.05, a.anos[0].usd.sp500!!, 0.0)
        // 2023: +10% e 16,50 $ de dividendos sobre 1 650 $; os 40 $ do ETF ficam de fora.
        assertEquals(1.10 * 1.01 - 1, a.anos[1].usd.carteira!!, 1e-9)
        assertEquals(166.5, SoAcoes.ganho(dados, dados.anoAAno!!.anos[1], MoedaComparacao.USD)!!, 1e-9)
    }

    @Test
    fun emEurosEPorAno() {
        val a = SoAcoes.anoAAno(dados)!!
        // 2022 começou a 0,90 × 1,02 ÷ 0,918 = 1,00 € por dólar.
        assertEquals(-0.10, a.anos[0].eur.carteira!!, 1e-9)
        assertEquals(1.111 * 0.945 / 0.90 - 1, a.anos[1].eur.carteira!!, 1e-9)
        assertEquals(0.111, a.acumuladoUsd!!.carteira!!, 1e-9)
        // A tabela tem 1,25 anos (o S&P 500 dá 26% no total e 1,26^0,8 por ano).
        assertEquals(1.111.pow(0.8) - 1, a.porAnoUsd!!.carteira!!, 1e-9)
    }

    @Test
    fun semASerieFixadaNaoHaComparacao() {
        assertNull(SoAcoes.anoAAno(dados.copy(serieAcoes = dados.serieAcoes!!.copy(porFixar = 3))))
        assertNull(SoAcoes.anoAAno(dados.copy(serieAcoes = null)))
        assertEquals(true, SoAcoes.oQueFalta(dados.copy(serieAcoes = dados.serieAcoes!!.copy(porFixar = 3)))!!.contains("fim de mês"))
        // A 1 de janeiro, o ano que acabou fica sem câmbio até ser escrito na folha: diz qual é.
        val a = dados.anoAAno!!
        val semCambio = dados.copy(anoAAno = a.copy(anos = listOf(a.anos[0], a.anos[1].copy(cambioFim = null))))
        assertNull(SoAcoes.anoAAno(semCambio))
        assertEquals("falta o câmbio de 31/12/2023 (tab Evolução Patrimonial, valores de base)", SoAcoes.oQueFalta(semCambio))
        assertNull(SoAcoes.oQueFalta(dados))
    }
}
