package app.carteira

import app.carteira.dados.DiaDasAcoes
import app.carteira.dados.Leitor
import app.carteira.ui.Formatos
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** O cartão "Ações hoje", com a amostra dos ecrãs (toda inventada). */
class DiaDasAcoesTest {

    private val d by lazy {
        Leitor.lerResposta(javaClass.classLoader!!.getResourceAsStream("amostra-ecras.json")!!.bufferedReader(Charsets.UTF_8).use { it.readText() })
    }

    @Test
    fun oValorEOQueMexeuHojeSoComAsAcoes() {
        val dia = DiaDasAcoes.de(d)!!
        // O valor é o total das ações da folha; os ETFs ficam de fora do valor e do movimento.
        assertEquals(12_550.76, dia.valorEur, 0.01)
        assertEquals(55.61, dia.mudancaEur!!, 0.01)
        // Sobre o que valiam ontem: 55,61 ÷ (12 550,76 − 55,61).
        assertEquals(0.00445, dia.mudancaPct!!, 1e-5)
        assertEquals(6, dia.aSubir.size)
        assertEquals(4, dia.aDescer.size)
        assertEquals(0, dia.semMudar)
        assertEquals(88.57, dia.ganhosEur, 0.01)
        assertEquals(-32.96, dia.perdasEur, 0.01)
        assertEquals(dia.mudancaEur!!, dia.ganhosEur + dia.perdasEur, 1e-9)
    }

    @Test
    fun daQueMaisDeuParaAQueMaisTirou() {
        val dia = DiaDasAcoes.de(d)!!
        assertEquals(
            listOf("JADE", "ALFA", "HORT", "GIRA", "LON:ESTR", "CAST", "AMS:FARO", "ILHA", "BORE", "DUNA"),
            dia.movimentos.map { it.ticker },
        )
        val jade = dia.movimentos.first()
        // 1 795,48 € depois de subir 2,31%: ontem valia 1 754,94 €.
        assertEquals(40.54, jade.impactoEur!!, 0.01)
        assertEquals(0.0231, jade.variacao!!, 1e-9)
    }

    @Test
    fun semVariacaoOuSemAcoes() {
        // Sem a variação de uma, essa conta como "sem mudar" e não entra na soma.
        val uma = d.copy(posicoes = d.posicoes.map { if (it.ticker == "JADE") it.copy(varDiaPct = null) else it })
        val dia = DiaDasAcoes.de(uma)!!
        assertEquals(1, dia.semMudar)
        assertEquals(55.61 - 40.54, dia.mudancaEur!!, 0.02)
        assertEquals(12_550.76, dia.valorEur, 0.01)
        // Sem a de nenhuma (a folha fora do Google Sheets), há valor mas não há dia.
        val nenhuma = DiaDasAcoes.de(d.copy(posicoes = d.posicoes.map { it.copy(varDiaPct = null) }))!!
        assertNull(nenhuma.mudancaEur)
        assertNull(nenhuma.mudancaPct)
        assertEquals(10, nenhuma.semMudar)
        assertTrue(nenhuma.aSubir.isEmpty() && nenhuma.aDescer.isEmpty())
        assertNull(DiaDasAcoes.de(d.copy(posicoes = emptyList())))
    }

    @Test
    fun contraOSp500NoMesmoDia() {
        val dia = DiaDasAcoes.de(d)!!
        assertEquals(0.00312, dia.sp500Pct!!, 1e-9)
        // As ações subiram 0,445% e o índice 0,312%.
        assertEquals(0.00133, dia.contraSp500!!, 1e-5)
        // Uma folha sem a célula (ou com ela vazia) fica só com as ações.
        val sem = DiaDasAcoes.de(d.copy(indicadores = d.indicadores.filter { it.rotulo != DiaDasAcoes.INDICADOR_SP500 }))!!
        assertNull(sem.sp500Pct)
        assertNull(sem.contraSp500)
        assertEquals(dia.mudancaPct!!, sem.mudancaPct!!, 1e-12)
        // Sem a variação das ações há o índice, mas não há com que comparar.
        val semDia = DiaDasAcoes.de(d.copy(posicoes = d.posicoes.map { it.copy(varDiaPct = null) }))!!
        assertEquals(0.00312, semDia.sp500Pct!!, 1e-9)
        assertNull(semDia.contraSp500)
    }

    @Test
    fun aFraseDaDiferencaParaOSp500() {
        val nb = Formatos.NB
        assertEquals("As tuas ações estão 0,13${nb}pp acima", compararComSp500(dia = 0.00445, indice = 0.00312))
        assertEquals("As tuas ações estão 1,20${nb}pp abaixo", compararComSp500(dia = -0.004, indice = 0.008))
        // Um dia em que as duas quase coincidem não é ganhar nem perder.
        assertEquals("As tuas ações estão a par do índice", compararComSp500(dia = 0.0072, indice = 0.0071))
    }

    private fun compararComSp500(dia: Double, indice: Double) = app.carteira.ui.compararComSp500(dia - indice)

    @Test
    fun oValorSomaSeAFolhaNaoTrouxerOTotal() {
        assertEquals(12_550.76, DiaDasAcoes.de(d.copy(totaisAcoes = null))!!.valorEur, 0.01)
    }
}
