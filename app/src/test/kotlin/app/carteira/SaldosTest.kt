package app.carteira

import app.carteira.dados.CampoSaldo
import app.carteira.dados.EdicaoSaldos
import app.carteira.dados.Saldo
import app.carteira.ui.Formatos
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SaldosTest {
    private val certificado = Saldo(null, "Certificado", 1_000.004, 900.0, 0.04, true, false, true, true)
    private val conta = Saldo("MISTA", "Dinheiro", 50.0, 50.0, 0.025, true, true, false, true)
    private val acoes = Saldo(null, "Ações", 5_000.0, 4_000.0, 0.02, false, false, false, false)

    private fun edicao(vararg textos: Pair<Triple<Saldo, CampoSaldo, Unit>, String>) =
        EdicaoSaldos(listOf(acoes, certificado, conta), textos.associate { (k, v) -> EdicaoSaldos.chave(k.first, k.second) to v }, Formatos::lerNumero)

    private fun k(s: Saldo, c: CampoSaldo) = Triple(s, c, Unit)

    @Test
    fun soContaOQueMudou() {
        // O campo mostra 1000,00: voltar a escrevê-lo não é uma mudança.
        assertTrue(edicao(k(certificado, CampoSaldo.VALOR) to "1000,00").alteracoes.isEmpty())
        val e = edicao(
            k(certificado, CampoSaldo.VALOR) to "1 010,50",
            k(certificado, CampoSaldo.TAXA) to "4,5",
            k(conta, CampoSaldo.VALOR) to "0",
            k(acoes, CampoSaldo.VALOR) to "1",
        )
        assertEquals(listOf(CampoSaldo.VALOR, CampoSaldo.TAXA, CampoSaldo.VALOR), e.alteracoes.map { it.campo })
        assertEquals(0.045, e.alteracoes[1].depois, 1e-12)
        // A taxa não mexe no património.
        assertEquals(10.496 - 50, e.diferencaEur, 1e-9)
    }

    @Test
    fun recusaOQueNaoENumero() {
        val e = edicao(k(certificado, CampoSaldo.VALOR) to "", k(conta, CampoSaldo.TAXA) to "250", k(certificado, CampoSaldo.INVESTIDO) to "-3")
        assertEquals(3, e.invalidos.size)
        assertTrue(e.alteracoes.isEmpty())
    }
}
