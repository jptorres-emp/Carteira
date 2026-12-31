package app.carteira

import app.carteira.alertas.AlertaPreco
import app.carteira.alertas.AlertasPreco
import app.carteira.alertas.PrecoAgora
import app.carteira.alertas.TipoAlerta
import app.carteira.dados.Cotacao
import app.carteira.dados.Mercado
import app.carteira.dados.TipoCotacao
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Os preços escolhidos: o sentido, quando avisam, que só avisam uma vez e o câmbio. */
class AlertasPrecoTest {
    private val agora = LocalDateTime.of(2026, 11, 16, 15, 0)

    private fun mercado(ticker: String, preco: Double?, tipo: TipoCotacao = TipoCotacao.POSICAO) = Mercado(
        "2026-11-16", "2026-11-16T15:00:00Z",
        listOf(Cotacao(tipo, ticker, "Empresa $ticker", preco, "USD", 0.01, null, null, null)),
    )

    private fun criar(nivel: Double, preco: Double = 100.0, moeda: String = "USD", fator: Double = 1.0) =
        AlertasPreco.criar(1, "P:ALFA", nivel, PrecoAgora("Alfa", preco, moeda, fator))

    @Test
    fun oSentidoSaiDoPrecoDeAgora() {
        assertTrue(criar(110.0)!!.acima)
        assertFalse(criar(90.0)!!.acima)
        assertNull(criar(100.0))
        assertNull(criar(0.0))
    }

    @Test
    fun avisaUmaVezQuandoChega() {
        val lista = listOf(criar(90.0)!!)
        val (nada, igual) = AlertasPreco.verificar(lista, mercado("ALFA", 90.01), agora)
        assertTrue(nada.isEmpty())
        assertEquals(lista, igual)
        val (novos, depois) = AlertasPreco.verificar(lista, mercado("ALFA", 90.0), agora)
        assertEquals(TipoAlerta.ALVO, novos.single().tipo)
        assertTrue(novos.single().titulo, novos.single().titulo.startsWith("ALFA desceu a 90,00"))
        assertEquals("2026-11-16T15:00", depois.single().avisouEm)
        assertTrue(AlertasPreco.verificar(depois, mercado("ALFA", 80.0), agora).first.isEmpty())
    }

    @Test
    fun aSubirSoAvisaAcima() {
        val lista = listOf(criar(110.0)!!)
        assertTrue(AlertasPreco.verificar(lista, mercado("ALFA", 95.0), agora).first.isEmpty())
        assertEquals(1, AlertasPreco.verificar(lista, mercado("ALFA", 111.0), agora).first.size)
    }

    @Test
    fun precoEmEurosComparaComOCambio() {
        // 100 € = 125 $: descer a 90 € são 112,50 $.
        val lista = listOf(criar(90.0, 100.0, "EUR", 1.25)!!)
        assertTrue(AlertasPreco.verificar(lista, mercado("ALFA", 113.0), agora).first.isEmpty())
        val novo = AlertasPreco.verificar(lista, mercado("ALFA", 112.0), agora).first.single()
        assertTrue(novo.titulo, novo.titulo.contains("€"))
    }

    @Test
    fun semPrecoOuForaDaCarteiraFicaAEspera() {
        val lista = listOf(criar(90.0)!!)
        assertTrue(AlertasPreco.verificar(lista, mercado("ALFA", null), agora).first.isEmpty())
        assertEquals(lista, AlertasPreco.verificar(lista, mercado("BETA", 50.0), agora).second)
        // O mesmo ticker na watchlist não conta para a posição.
        assertTrue(AlertasPreco.verificar(lista, mercado("ALFA", 50.0, TipoCotacao.WATCHLIST), agora).first.isEmpty())
    }

    @Test
    fun naWatchlistComparaSemCambioNemMoeda() {
        val lista = listOf(AlertasPreco.criar(3, "W:KAPA", 140.0, PrecoAgora("Kapa", 152.3, "", 1.0))!!)
        assertTrue(AlertasPreco.verificar(lista, mercado("KAPA", 139.0), agora).first.isEmpty())
        val novo = AlertasPreco.verificar(lista, mercado("KAPA", 139.0, TipoCotacao.WATCHLIST), agora).first.single()
        assertEquals("KAPA desceu a 140,00", novo.titulo)
        assertEquals("W:KAPA", novo.chave)
    }

    @Test
    fun guardaELe() {
        val lista = listOf(criar(90.0)!!, AlertaPreco(2, "E:MUND", 140.5, true, "EUR", 1.0, "2026-11-16T15:00"))
        assertEquals(lista, AlertasPreco.deJson(AlertasPreco.paraJson(lista)))
        assertTrue(AlertasPreco.deJson("lixo").isEmpty())
        assertTrue(AlertasPreco.deJson(null).isEmpty())
    }
}
