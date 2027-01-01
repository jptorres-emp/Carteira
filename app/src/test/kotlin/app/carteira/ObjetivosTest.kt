package app.carteira

import app.carteira.dados.AnoAAno
import app.carteira.dados.AnoComparado
import app.carteira.dados.Leitor
import app.carteira.dados.MoedaComparacao
import app.carteira.dados.NivelEstado
import app.carteira.dados.Objetivo
import app.carteira.dados.Objetivos
import app.carteira.dados.Referencia
import app.carteira.dados.Retornos
import app.carteira.dados.nivelDoEstado
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** As contas do ecrã Objetivos (números inventados). */
class ObjetivosTest {

    private fun ano(ano: Int, periodo: String, usd: Retornos, eur: Retornos = usd) = AnoComparado(ano, periodo, usd, eur)

    private val tabela = AnoAAno(
        anos = listOf(
            ano(2022, "out–dez", Retornos(0.02, 0.05, 0.04, 0.01), Retornos(-0.03, -0.01, 0.00, 0.003)),
            ano(2023, "jan–dez", Retornos(0.20, 0.15, 0.18, 0.05), Retornos(0.16, 0.12, 0.14, 0.03)),
            ano(2024, "jan–dez", Retornos(0.05, 0.25, 0.10, 0.05), Retornos(0.10, 0.30, 0.15, 0.035)),
            ano(2025, "jan–15/06", Retornos(0.04, 0.03, null, 0.02), Retornos(0.01, 0.00, null, 0.01)),
        ),
        porAnoUsd = Retornos(0.10, 0.14, 0.11, 0.04),
        porAnoEur = Retornos(0.08, 0.13, 0.10, 0.025),
        acumuladoUsd = Retornos(0.33, 0.55, 0.36, 0.14),
        acumuladoEur = Retornos(0.25, 0.47, 0.32, 0.08),
        desde = "set/2022",
    )

    @Test
    fun nivelDosEstadosDaFolha() {
        listOf("🟢 OK", "✓ À frente", "Acima do plano", "No caminho", "✓").forEach { assertEquals(it, NivelEstado.BOM, nivelDoEstado(it)) }
        listOf("Abaixo", "🔴 Acima do limite").forEach { assertEquals(it, NivelEstado.MAU, nivelDoEstado(it)) }
        listOf("No limite", "⚠ Rever", "🟡 Perto").forEach { assertEquals(it, NivelEstado.ATENCAO, nivelDoEstado(it)) }
        listOf("", null, "ℹ Info").forEach { assertEquals(it, NivelEstado.NEUTRO, nivelDoEstado(it)) }
    }

    @Test
    fun ondeEstouContraCadaReferencia() {
        val o = Objetivos.ondeEstou(tabela, MoedaComparacao.USD)
        assertEquals(0.10, o.carteiraPorAno!!, 1e-12)
        assertEquals(0.33, o.carteiraAcumulado!!, 1e-12)
        val sp = o.contra(Referencia.SP500)!!
        assertEquals(-0.04, sp.diferenca!!, 1e-12)
        // À frente do S&P 500 em 2023 e 2025 (até junho); atrás em 2022 e 2024.
        assertEquals(2, sp.anosGanhos)
        assertEquals(4, sp.anosComparados)
        assertEquals(listOf(-0.03, 0.05, -0.20, 0.01), sp.diferencas.map { it.diferenca }.map { Math.round(it * 100) / 100.0 })
        // O mundo falta em 2025: compara-se nos outros três anos.
        assertEquals(3, o.contra(Referencia.MUNDO)!!.anosComparados)
        assertEquals(0.06, o.contra(Referencia.SEM_RISCO)!!.diferenca!!, 1e-12)
        // O ano corrente é o último, por estar a meio.
        assertEquals(2025, o.esteAno!!.ano)
        // Em euros, as contas são as da coluna em euros.
        val eur = Objetivos.ondeEstou(tabela, MoedaComparacao.EUR)
        assertEquals(-0.05, eur.contra(Referencia.SP500)!!.diferenca!!, 1e-12)
        assertEquals(2, eur.contra(Referencia.SP500)!!.anosGanhos)
    }

    @Test
    fun umSoAnoNaoEOAnoCorrente() {
        val so = AnoAAno(anos = listOf(ano(2022, "out–dez", Retornos(0.02, 0.05, 0.04, 0.01))))
        assertNull(Objetivos.ondeEstou(so, MoedaComparacao.USD).esteAno)
        assertTrue(so.anos[0].parcial)
        assertFalse(ano(2023, "jan-dez", Retornos(0.1, 0.1, 0.1, 0.1)).parcial)
    }

    @Test
    fun cemInvestidosNoInicio() {
        val pontos = Objetivos.crescimento(tabela, MoedaComparacao.USD)
        assertEquals(listOf(null, 2022, 2023, 2024, 2025), pontos.map { it.ano })
        assertEquals(100.0, pontos[0].carteira!!, 1e-9)
        // 100 × 1,02 × 1,20 × 1,05 × 1,04.
        assertEquals(100 * 1.02 * 1.20 * 1.05 * 1.04, pontos.last().carteira!!, 1e-9)
        assertEquals(100 * 1.05 * 1.15 * 1.25 * 1.03, pontos.last().sp500!!, 1e-9)
        // Sem o mundo de 2025, a série para aí (não soma períodos diferentes).
        assertEquals(100 * 1.04 * 1.18 * 1.10, pontos[3].mundo!!, 1e-9)
        assertNull(pontos[4].mundo)
    }

    /** Em janeiro a folha ainda não tem a taxa sem risco do ano: fica o valor do fim do ano anterior. */
    @Test
    fun anoNovoAindaSemTaxaSemRisco() {
        val novo = tabela.copy(anos = tabela.anos.dropLast(1) + ano(2025, "jan–01/01", Retornos(0.0, 0.0, 0.0, null)))
        val pontos = Objetivos.crescimento(novo, MoedaComparacao.USD)
        assertEquals(pontos[3].semRisco!!, pontos[4].semRisco!!, 1e-9)
        // Num ano que já acabou, a falta da taxa continua a parar a série.
        val falha = tabela.copy(anos = tabela.anos.map { if (it.ano == 2024) ano(2024, "jan–dez", Retornos(0.1, 0.1, 0.1, null)) else it })
        assertNull(Objetivos.crescimento(falha, MoedaComparacao.USD).last().semRisco)
    }

    @Test
    fun quantosObjetivosNoCaminho() {
        fun obj(estado: String) = Objetivo("x", 1.0, 1.0, null, null, null, estado)
        val (bons, total) = Objetivos.noCaminho(listOf(obj("No limite"), obj("No caminho"), obj("Abaixo"), obj("✓ À frente"), obj("")))
        assertEquals(2, bons)
        assertEquals(4, total)
    }

    /** A amostra dos ecrãs: o acumulado da folha é o encadear dos anos (o gráfico e a tabela dizem o mesmo). */
    @Test
    fun amostraDosEcrasBateCertoComOAcumulado() {
        val texto = javaClass.classLoader!!.getResourceAsStream("amostra-ecras.json")!!.bufferedReader(Charsets.UTF_8).use { it.readText() }
        val a = Leitor.lerResposta(texto).anoAAno!!
        assertEquals(listOf(2022, 2023, 2024, 2025, 2026), a.anos.map { it.ano })
        MoedaComparacao.entries.forEach { m ->
            val fim = Objetivos.crescimento(a, m).last()
            val acum = a.acumulado(m)!!
            assertEquals(m.name, 100 * (1 + acum.carteira!!), fim.carteira!!, 0.02)
            assertEquals(m.name, 100 * (1 + acum.sp500!!), fim.sp500!!, 0.02)
            assertEquals(m.name, 100 * (1 + acum.semRisco!!), fim.semRisco!!, 0.02)
        }
        val o = Objetivos.ondeEstou(a, MoedaComparacao.EUR)
        assertEquals(1, o.contra(Referencia.SP500)!!.anosGanhos)
        assertEquals(2026, o.esteAno!!.ano)
    }
}
