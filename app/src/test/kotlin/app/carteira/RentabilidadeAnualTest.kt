package app.carteira

import app.carteira.dados.AnoAAno
import app.carteira.dados.AnoComparado
import app.carteira.dados.AnoDividendos
import app.carteira.dados.Leitor
import app.carteira.dados.MoedaComparacao
import app.carteira.dados.PontoEvolucao
import app.carteira.dados.RentabilidadeAnual
import app.carteira.dados.Retornos
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Quanto a carteira rendeu de 1 de janeiro a 31 de dezembro de cada ano (números inventados). */
class RentabilidadeAnualTest {

    private val amostra by lazy {
        Leitor.lerResposta(javaClass.classLoader!!.getResourceAsStream("amostra-ecras.json")!!.bufferedReader(Charsets.UTF_8).use { it.readText() })
    }

    private fun mes(mes: String, valor: Double, investido: Double?, reforcoEur: Double?) =
        PontoEvolucao(mes, valor, investido, null, null, reforcoEur, null)

    private fun so(carteira: Double) = Retornos(carteira, null, null, null)

    private val serie = listOf(
        mes("2022-09", 1000.0, 1000.0, 900.0),
        mes("2022-10", 1100.0, 1100.0, 100.0),
        mes("2022-12", 1300.0, 1250.0, 140.0),
        mes("2023-06", 1600.0, 1450.0, 180.0),
        mes("2023-12", 2000.0, 1650.0, 190.0),
    )

    private val dados by lazy {
        amostra.copy(
            evolucao = serie,
            anoAAno = AnoAAno(
                anos = listOf(
                    // O euro começou a 1,00 por dólar: 0,90 × 1,05 ÷ 0,945.
                    AnoComparado(2022, "out–dez", usd = so(0.05), eur = so(-0.055), cambioFim = 0.90),
                    AnoComparado(2023, "jan–dez", usd = so(0.21), eur = so(0.24), cambioFim = 0.92),
                ),
                desde = "set/2022",
            ),
            dividendos = amostra.dividendos.copy(
                anos = listOf(
                    AnoDividendos(2022, List(12) { if (it == 9) 10.0 else 0.0 }, 10.0),
                    AnoDividendos(2023, List(12) { if (it == 5) 20.0 else 0.0 }, 20.0),
                ),
            ),
            // Sem o câmbio médio de junho de 2023, conta o do fim do ano.
            cambioMensal = mapOf("2022-10" to 1.0),
        )
    }

    @Test
    fun emEurosContaOCambio() {
        val anos = RentabilidadeAnual.anos(dados, MoedaComparacao.EUR)
        assertEquals(listOf(2022, 2023), anos.map { it.ano })
        assertEquals(listOf(-0.055, 0.24), anos.map { it.rentabilidade })
        // 1300 × 0,90 − 1000 × 1,00 − (100 + 140) + 10 × 1,00: o que entrou até setembro é o ponto de partida.
        assertEquals(-60.0, anos[0].ganho!!, 1e-9)
        // 2000 × 0,92 − 1300 × 0,90 − (180 + 190) + 20 × 0,92.
        assertEquals(318.4, anos[1].ganho!!, 1e-9)
        assertTrue(anos[0].parcial)
        assertFalse(anos[1].parcial)
        assertEquals("out–dez", anos[0].periodo)
    }

    @Test
    fun emDolaresNaoConta() {
        val anos = RentabilidadeAnual.anos(dados, MoedaComparacao.USD)
        assertEquals(listOf(0.05, 0.21), anos.map { it.rentabilidade })
        // 1300 − 1000 − (1250 − 1000) + 10; 2000 − 1300 − (1650 − 1250) + 20.
        assertEquals(60.0, anos[0].ganho!!, 1e-9)
        assertEquals(320.0, anos[1].ganho!!, 1e-9)
    }

    @Test
    fun semUmDadoFicaSoAPercentagem() {
        val semReforco = dados.copy(evolucao = serie.map { if (it.mes == "2023-06") it.copy(reforcoEur = null) else it })
        val anos = RentabilidadeAnual.anos(semReforco, MoedaComparacao.EUR)
        assertEquals(-60.0, anos[0].ganho!!, 1e-9)
        assertNull(anos[1].ganho)
        assertEquals(0.24, anos[1].rentabilidade, 1e-12)
        // Um ano que a folha ainda não calculou (sem a rentabilidade da carteira) não aparece.
        val semCarteira = dados.copy(
            anoAAno = dados.anoAAno!!.copy(anos = dados.anoAAno!!.anos + AnoComparado(2024, "jan–02/01", Retornos(null, 0.1, null, null), Retornos(null, 0.1, null, null))),
        )
        assertEquals(listOf(2022, 2023), RentabilidadeAnual.anos(semCarteira, MoedaComparacao.EUR).map { it.ano })
        assertTrue(RentabilidadeAnual.anos(dados.copy(anoAAno = null), MoedaComparacao.EUR).isEmpty())
    }

    /** A amostra dos ecrãs: os cinco anos têm percentagem e ganho nas duas moedas, e o corrente vai até hoje. */
    @Test
    fun amostraDosEcras() {
        MoedaComparacao.entries.forEach { m ->
            val anos = RentabilidadeAnual.anos(amostra, m)
            assertEquals(listOf(2022, 2023, 2024, 2025, 2026), anos.map { it.ano })
            anos.forEach { assertNotNull("${m.name} ${it.ano}", it.ganho) }
            assertEquals(listOf(true, false, false, false, true), anos.map { it.parcial })
        }
        val eur = RentabilidadeAnual.anos(amostra, MoedaComparacao.EUR).last()
        assertEquals("jan–16/11", eur.periodo)
        assertEquals(0.0541, eur.rentabilidade, 1e-9)
        assertEquals(165.88, eur.ganho!!, 0.01)
        assertEquals(1357.41, RentabilidadeAnual.anos(amostra, MoedaComparacao.USD).last().ganho!!, 0.01)
    }
}
