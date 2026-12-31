package app.carteira

import app.carteira.dados.AnoDividendos
import app.carteira.dados.Dividendos
import app.carteira.dados.Indicador
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DividendosPorAnoTest {
    private fun ano(a: Int, total: Double) = AnoDividendos(a, List(12) { total / 12 }, total)

    private fun dividendos(vararg anos: AnoDividendos) = Dividendos(
        indicadores = listOf(Indicador("BRUTO 2027 (\$)", 200.0, "200")),
        previsaoAno = 2027,
        calendario = emptyList(),
        anos = anos.toList(),
        esteAno = null,
    )

    @Test
    fun `antes do ano novo a linha a zeros nao aparece e fica a previsao`() {
        val b = dividendos(ano(2025, 100.0), ano(2026, 150.0), ano(2027, 0.0)).barrasPorAno(2026)
        assertEquals(listOf(2025, 2026, 2027), b.map { it.ano })
        assertTrue(b[1].emCurso)
        assertTrue(b[2].previsao)
        assertEquals(200.0, b[2].usd, 1e-9)
    }

    @Test
    fun `em janeiro o ano novo nao mostra uma queda e mantem a previsao`() {
        val b = dividendos(ano(2025, 100.0), ano(2026, 150.0), ano(2027, 0.0)).barrasPorAno(2027)
        assertEquals(listOf(2025, 2026, 2027, 2027), b.map { it.ano })
        assertEquals(0.5, b[1].crescimento!!, 1e-9)
        assertTrue(b[2].emCurso)
        assertNull(b[2].crescimento)
        assertTrue(b[3].previsao)
    }

    @Test
    fun `uma previsao de um ano que ja passou nao aparece`() {
        val b = dividendos(ano(2026, 150.0), ano(2027, 180.0), ano(2028, 10.0)).barrasPorAno(2028)
        assertTrue(b.none { it.previsao })
    }
}
