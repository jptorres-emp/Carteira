package app.carteira

import app.carteira.dados.DiaDasAcoes
import app.carteira.dados.Leitor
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
    fun oValorSomaSeAFolhaNaoTrouxerOTotal() {
        assertEquals(12_550.76, DiaDasAcoes.de(d.copy(totaisAcoes = null))!!.valorEur, 0.01)
    }
}
