package app.carteira

import app.carteira.dados.Favoritos
import org.junit.Assert.assertEquals
import org.junit.Test

/** As estrelas da folha entram nos favoritos sem desfazer o que se muda no telemóvel. */
class FavoritosTest {
    @Test
    fun aPrimeiraVezJuntaTodas() =
        assertEquals(setOf("MONT", "RIOS", "KAPA"), Favoritos.juntar(setOf("MONT"), emptySet(), setOf("RIOS", "KAPA")))

    @Test
    fun oQueTirasteNoTelemovelNaoVolta() =
        assertEquals(setOf("KAPA"), Favoritos.juntar(setOf("KAPA"), setOf("RIOS", "KAPA"), setOf("RIOS", "KAPA")))

    @Test
    fun soContaOQueMudouNaFolha() =
        assertEquals(setOf("MONT", "VELA"), Favoritos.juntar(setOf("MONT", "KAPA"), setOf("RIOS", "KAPA"), setOf("RIOS", "VELA")))
}
