package app.carteira

import app.carteira.dados.Procura
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Empresas inventadas: o repositório é público. */
class ProcuraTest {
    private data class Empresa(val ticker: String, val nome: String?, val nota: String? = null)

    private val davila = Empresa("DAVI", "D'Ávila Cafés Inc", "Cadeia de restaurantes e cafés")
    private val obras = Empresa("LUZI", "Obras Lúcidas SA")
    private val obra = Empresa("OBRA", "Pedra Branca Inc")
    private val telhados = Empresa("XTK:0042", "Telhados do Norte", "Obras e telhados")
    private val telhada = Empresa("TELH", "Telhada Lda")

    private fun pontos(termo: String, e: Empresa) = Procura.pontuar(termo, e.ticker, e.nome, e.nota)

    private fun procurar(termo: String, vararg lista: Empresa) =
        Procura.procurar(lista.toList(), termo, { it.ticker }, { it.nome }, { it.nota })

    @Test
    fun normalizaSemAcentosNemPontuacao() {
        assertEquals("davilacafesinc", Procura.normalizar("D'Ávila Cafés Inc"))
        assertEquals("xtk0042", Procura.normalizar("XTK:0042"))
        assertEquals("", Procura.normalizar(null))
        assertEquals(listOf("davila", "cafes", "inc"), Procura.palavras("D'Ávila Cafés, Inc"))
    }

    @Test
    fun tickerComOuSemBolsa() {
        assertEquals(Procura.TICKER_EXATO, pontos("davi", davila))
        assertEquals(Procura.TICKER_EXATO, pontos("DAVI", davila))
        // A bolsa é opcional: "0042" e "xtk:0042" acham "XTK:0042".
        assertEquals(Procura.TICKER_EXATO, pontos("0042", telhados))
        assertEquals(Procura.TICKER_EXATO, pontos("xtk:0042", telhados))
        assertEquals(Procura.TICKER_COMECA, pontos("da", davila))
        assertEquals(Procura.TICKER_COMECA, pontos("004", telhados))
    }

    @Test
    fun nomeSemAcentosEmQualquerPalavra() {
        assertEquals(Procura.NOME_COMECA, pontos("davila", davila))
        assertEquals(Procura.NOME_COMECA, pontos("d'ávila", davila))
        assertEquals(Procura.NOME_COMECA, pontos("d avila", davila))
        assertEquals(Procura.NOME_COMECA, pontos("cafes", davila))
        assertEquals(Procura.NOME_COMECA, pontos("lúcidas", obras))
        // No meio de uma palavra, ou com as palavras trocadas.
        assertEquals(Procura.CONTEM, pontos("vila", davila))
        assertEquals(Procura.CONTEM, pontos("cafés d'á", davila))
    }

    @Test
    fun notaSoComTresLetrasOuMais() {
        assertEquals(Procura.NOTA, pontos("restaura", davila))
        assertNull(pontos("re", davila))
    }

    @Test
    fun nomeComLetrasTrocadas() {
        // Seis letras aceitam uma troca; sete ou mais, duas; até três, nenhuma.
        assertEquals(Procura.PARECIDO, pontos("dabila", davila))
        assertEquals(Procura.PARECIDO, pontos("davilla", davila))
        assertEquals(Procura.PARECIDO, pontos("dabilla", davila))
        assertNull(pontos("dbvlla", davila))
        assertNull(pontos("dvi", obra))
        assertNull(pontos("xyzw", davila))
        assertEquals(2, Procura.distanciaAoInicio("dabilla", "davilacafesinc"))
        assertEquals(0, Procura.distanciaAoInicio("davi", "davilacafesinc"))
        assertEquals(0, Procura.distanciaAoInicio("", "davila"))
    }

    @Test
    fun ordenaDoMelhorParaOPior() {
        // OBRA pelo ticker, Obras Lúcidas pelo nome, Telhados do Norte pela nota.
        val r = procurar("obr", telhados, obras, davila, obra)
        assertEquals(listOf(obra, obras, telhados), r.itens)
        assertFalse(r.parecidos)
        // Empatadas, fica a ordem que veio (a da margem, na Watchlist).
        assertEquals(listOf(telhados, telhada), procurar("telha", telhados, telhada).itens)
    }

    @Test
    fun parecidosSoQuandoNadaBateALetra() {
        // "telhado" está em Telhados do Norte; Telhada (a uma letra) não aparece.
        val r = procurar("telhado", telhada, telhados)
        assertEquals(listOf(telhados), r.itens)
        assertFalse(r.parecidos)
        // Sem nada à letra, mostra a parecida e diz que é só parecida.
        val p = procurar("davilla", obras, davila)
        assertEquals(listOf(davila), p.itens)
        assertTrue(p.parecidos)
        // Nada de nada.
        val n = procurar("xyzw", obras, davila)
        assertTrue(n.itens.isEmpty())
        assertFalse(n.parecidos)
    }

    @Test
    fun semTermoDevolveTudo() {
        assertEquals(listOf(obras, davila), procurar("  ", obras, davila).itens)
        assertEquals(listOf(obras, davila), procurar("'.", obras, davila).itens)
    }
}
