package app.carteira

import app.carteira.dados.Dados
import app.carteira.dados.DividendoMes
import app.carteira.dados.Leitor
import app.carteira.dados.MesReforco
import app.carteira.dados.MoedaComparacao
import app.carteira.dados.RegistoReforco
import app.carteira.ui.Afazeres
import app.carteira.ui.ItemAfazer
import app.carteira.ui.Preferencias
import app.carteira.ui.TipoAfazer
import app.carteira.widgets.ConteudoWidgets
import app.carteira.widgets.FormatoWidget
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** O que os widgets escrevem, com a amostra dos ecrãs (toda inventada). */
class WidgetsConteudoTest {

    private val d by lazy {
        Leitor.lerResposta(javaClass.classLoader!!.getResourceAsStream("amostra-ecras.json")!!.bufferedReader(Charsets.UTF_8).use { it.readText() })
    }
    private val hoje = LocalDate.of(2026, 11, 20)

    /** Os números levam espaços inquebráveis; nos testes compara-se com espaços normais. */
    private fun sem(s: String?) = s?.replace(' ', ' ')

    @Test
    fun patrimonio() {
        val c = ConteudoWidgets.patrimonio(d, FormatoWidget(false), hoje)
        assertEquals("Património", c.titulo)
        assertEquals("31 894 €", sem(c.valor))
        assertEquals("Ações 12 551 € · ETFs 5 344 € · Resto 14 000 €", sem(c.partes))
        assertEquals("16/11 às 09:40", c.quando)
        assertTrue(c.hoje!!.endsWith(" hoje"))
        assertTrue(c.hoje.startsWith(c.hojeCurto!!))
        // Modo privado: o dinheiro fica escondido; as percentagens ficam, como na app.
        val p = ConteudoWidgets.patrimonio(d, FormatoWidget(true), hoje)
        assertEquals("••• €", sem(p.valor))
        assertFalse(p.partes.any { it.isDigit() })
        assertFalse(Regex("\\d €").containsMatchIn(sem(p.hoje)!!))
        assertTrue(p.hoje!!.contains("%"))
    }

    /** Com a bolsa fechada, a variação é a da última sessão. */
    @Test
    fun patrimonioNumFeriado() {
        val c = ConteudoWidgets.patrimonio(d.copy(meta = d.meta.copy(hoje = "2027-01-01")), FormatoWidget(false), hoje)
        assertTrue(c.hoje!!.endsWith(" na última sessão"))
    }

    @Test
    fun ondeMeSituo() {
        val c = ConteudoWidgets.objetivos(d, MoedaComparacao.EUR)
        assertEquals("Onde me situo · em euros", c.titulo)
        assertEquals("+6,6%", c.valor)
        assertEquals("por ano desde set/2022", c.legenda)
        assertEquals("▼ 4,9 pp atrás do S&P 500", sem(c.vsSp))
        assertEquals("▼ 4,9 pp vs S&P 500", sem(c.vsSpCurto))
        assertEquals(false, c.vsSpAFrente)
        assertEquals(listOf("S&P 500", "Mundo", "Sem risco"), c.referencias.map { it.nome })
        assertEquals(listOf("11,5%", "11,0%", "2,7%"), c.referencias.map { it.valor })
        assertEquals(listOf("−4,9 pp", "−4,4 pp", "+4,0 pp"), c.referencias.map { sem(it.diferenca) })
        assertEquals(listOf(false, false, true), c.referencias.map { it.aFrente })
        assertEquals("3 de 7 objetivos no caminho · 2026: +5,4% (S&P +6,7%)", c.rodape)
        // Em dólares.
        val usd = ConteudoWidgets.objetivos(d, MoedaComparacao.USD)
        assertEquals("Onde me situo · em dólares", usd.titulo)
        assertEquals("+11,0%", usd.valor)
        assertEquals("▼ 5,1 pp atrás do S&P 500", sem(usd.vsSp))
        // Só as ações: os índices ficam iguais.
        val acoes = ConteudoWidgets.objetivos(d, MoedaComparacao.USD, querSoAcoes = true)
        assertEquals("Só ações · em dólares", acoes.titulo)
        assertEquals(usd.referencias.map { it.valor }, acoes.referencias.map { it.valor })
        // Ponte antiga (sem a tabela ano a ano): só os objetivos da folha.
        val antiga = ConteudoWidgets.objetivos(d.copy(anoAAno = null), MoedaComparacao.EUR)
        assertEquals("3 de 7", antiga.valor)
        assertEquals("objetivos no caminho", antiga.legenda)
        assertNull(antiga.vsSp)
        assertEquals(3, antiga.referencias.size)
    }

    /** Um dividendo que já está na folha sai da lista por registar; com todos registados, a linha desaparece. */
    @Test
    fun dividendosPorRegistar() {
        fun comRegistados(vararg tickers: String) =
            d.copy(dividendosPorMes = d.dividendosPorMes + tickers.map { DividendoMes(it, "2026-11", 1.0) })
        fun linha(x: Dados) = Afazeres.doMes(x, MesReforco("2026-11"), Preferencias(), hoje) { "$it" }
            .firstOrNull { it.tipo == TipoAfazer.DIVIDENDO }
        assertEquals("Por registar: CAST, HORT, LON:ESTR", linha(comRegistados("EMRG", "GIRA"))?.detalhe)
        assertNull(linha(comRegistados("EMRG", "CAST", "GIRA", "HORT", "LON:ESTR")))
    }

    @Test
    fun fazerAgora() {
        val c = ConteudoWidgets.fazerAgora(d, MesReforco("2026-11"), Preferencias(), hoje, FormatoWidget(false))
        val titulos = c.linhas.map { sem(it.titulo) }
        // O reforço (400 € do plano da folha: GIRA e MUND) e os dividendos do mês.
        assertEquals("Reforço de novembro: 400 € por investir", titulos[0])
        assertEquals("→ GIRA, MUND", c.linhas[0].detalhe)
        assertEquals("ECRA:Reforco", c.linhas[0].abrir)
        assertEquals("Dividendos de novembro", titulos[1])
        assertEquals("EMRG, CAST, GIRA, HORT, LON:ESTR · ≈ 42 € líquidos", sem(c.linhas[1].detalhe))
        assertEquals("ECRA:Dividendo", c.linhas[1].abrir)
        // O património de um mês por gravar abre o registo desse mês.
        assertEquals(
            "ECRA:AtualizarPatrimonio:2026-10",
            ConteudoWidgets.abrirDe(ItemAfazer(TipoAfazer.PATRIMONIO, "Gravar o património de outubro", null, mes = "2026-10")),
        )
        // O que as regras pedem: reduzir a BORE, sair da CAST, o setor acima do limite.
        assertTrue(c.linhas.any { it.abrir == "P:BORE" && it.tipo == TipoAfazer.REDUZIR })
        assertTrue(c.linhas.any { it.abrir == "P:CAST" && it.tipo == TipoAfazer.SAIR })
        assertTrue(c.linhas.any { it.tipo == TipoAfazer.SETOR && it.abrir == "ECRA:Posicoes" })
        // As regras com aviso e os sinais de compra numa linha cada (o widget tem pouco espaço).
        val regras = c.linhas.single { it.tipo == TipoAfazer.REGRA }
        assertEquals("4 regras com aviso", regras.titulo)
        assertEquals("ECRA:Regras", regras.abrir)
        val compras = c.linhas.last()
        assertEquals("Sinais de compra (3)", compras.titulo)
        assertEquals("ILHA, GIRA, DUNA", compras.detalhe)
        assertEquals("ECRA:Hoje", compras.abrir)
        assertEquals(8, c.linhas.size)
        assertEquals("16/11 às 09:40", c.quando)

        // Com o reforço do mês registado, diz que está feito.
        val feito = MesReforco("2026-11", 400.0, listOf(RegistoReforco("GIRA", 2.0, 400.0, 0.0)))
        val f = ConteudoWidgets.fazerAgora(d, feito, Preferencias(), hoje, FormatoWidget(false)).linhas.first()
        assertEquals("✓ Reforço de novembro registado", f.titulo)
        assertEquals(TipoAfazer.FEITO, f.tipo)

        // «Só o ETF global»: o reforço não sugere ações.
        val soEtf = ConteudoWidgets.fazerAgora(d, MesReforco("2026-11"), Preferencias(novoNoEtf = true), hoje, FormatoWidget(false))
        assertEquals("→ MUND", soEtf.linhas[0].detalhe)

        // Modo privado: sem valores em euros.
        val p = ConteudoWidgets.fazerAgora(d, MesReforco("2026-11"), Preferencias(), hoje, FormatoWidget(true))
        assertEquals("Reforço de novembro: ••• € por investir", sem(p.linhas[0].titulo))
        assertTrue(sem(p.linhas[1].detalhe)!!.endsWith("≈ ••• € líquidos"))
    }
}
