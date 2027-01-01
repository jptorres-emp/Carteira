package app.carteira

import app.carteira.alertas.AlertasPreco
import app.carteira.dados.Bolsa
import app.carteira.ui.Formatos
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class HorasEBolsaTest {

    @Test
    fun aHoraDaFolhaPassaParaADoTelemovel() {
        val lisboa = ZoneId.of("Europe/Lisbon")
        assertEquals("2026-12-31T23:00", Formatos.horaLocal("2026-12-31T15:00:00-08:00", lisboa).take(16))
        // Depois da meia-noite em Lisboa a folha ainda está no dia anterior.
        assertEquals("2027-01-01T00:05", Formatos.horaLocal("2026-12-31T16:05:00-08:00", lisboa).take(16))
        // Sem fuso, fica como está.
        assertEquals("2026-11-16T15:42", Formatos.horaLocal("2026-11-16T15:42", lisboa))
    }

    @Test
    fun nosFeriadosAVariacaoEDaUltimaSessao() {
        assertTrue(Bolsa.fechada(LocalDate.of(2027, 1, 1)))
        assertTrue(Bolsa.fechada(LocalDate.of(2026, 12, 25)))
        assertTrue(Bolsa.fechada(LocalDate.of(2027, 1, 2)))
        assertFalse(Bolsa.fechada(LocalDate.of(2027, 1, 4)))
        assertEquals("na última sessão", Bolsa.quando("2027-01-01"))
        assertEquals("hoje", Bolsa.quando("2027-01-04"))
        assertEquals("hoje", Bolsa.quando(""))
    }

    @Test
    fun umAdrDeDuasAcoesEOutraUnidade() {
        assertTrue(AlertasPreco.outraUnidade(local = 80.0, usd = 40.0))
        assertFalse(AlertasPreco.outraUnidade(local = 40.2, usd = 40.0))
    }
}
