package app.carteira

import app.carteira.dados.AnoDividendos
import app.carteira.dados.Cambio
import app.carteira.dados.ClassePatrimonio
import app.carteira.dados.Comparacao
import app.carteira.dados.Dados
import app.carteira.dados.Desempenho
import app.carteira.dados.DividendoMes
import app.carteira.dados.Dividendos
import app.carteira.dados.Etf
import app.carteira.dados.Historico
import app.carteira.dados.IndiceHoje
import app.carteira.dados.Meta
import app.carteira.dados.Movimento
import app.carteira.dados.Parte
import app.carteira.dados.Patrimonio
import app.carteira.dados.Posicao
import app.carteira.dados.ValorHoje
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** O desempenho por parte (só ações, só ETFs, carteira toda), com uma carteira inventada. */
class DesempenhoTest {

    // Todas as transações com o índice a 100 € (125 € nas de 2024 e na das obrigações) e sem comissões; hoje 150 €.
    private fun acao(linha: Int, data: String, tipo: String, ticker: String, un: Double, preco: Double, indice: Double = 100.0) =
        Movimento(linha, data, tipo, "Ação", ticker, un, preco, "USD", un * preco, 0.9, un * preco * 0.9, 0.0, precoIndiceEur = indice)

    private fun etf(linha: Int, data: String, ticker: String, un: Double, preco: Double, indice: Double = 100.0) =
        Movimento(linha, data, "Compra", "ETF", ticker, un, preco, "EUR", un * preco, null, un * preco, 0.0, precoIndiceEur = indice)

    private val movimentos = listOf(
        acao(1, "2023-01-02", "Compra", "AAA", 10.0, 100.0),          // 900 €
        acao(2, "2023-06-01", "Compra", "BBB", 5.0, 200.0, 120.0),    // 900 €
        acao(3, "2023-03-01", "Compra", "CCC", 4.0, 50.0),            // 180 €
        acao(4, "2024-03-01", "Venda", "CCC", 4.0, 40.0, 125.0),      // 144 €: vendida
        etf(5, "2023-02-01", "GLOB", 10.0, 100.0),                    // 1 000 €
        etf(6, "2023-08-01", "OBRX", 20.0, 50.0, 125.0),              // 1 000 €
    )

    private fun posicao(ticker: String, camada: String, valorEur: Double) = Posicao(
        ticker = ticker, empresa = "$ticker Inc", setor = null, camada = camada, quantidade = 10.0, precoCompraUsd = null,
        precoUsd = null, varDiaPct = null, pe = null, custoUsd = null, valorUsd = valorEur / 0.9, ganhoUsd = null, ganhoPct = null,
        pesoAcoes = null, divAnualPorAcaoUsd = null, yieldPct = null, yieldCustoPct = null, frequencia = null, risco = null,
        rating = null, custoEur = null, valorEur = valorEur, ganhoEur = null, pesoTotal = null, pesoAlvo = null,
        pesoMaximo = null, zona = null, sinal = null, ajusteSugeridoEur = null, avaliacao = null,
    )

    private fun etfHoje(ticker: String, nome: String, un: Double, valorEur: Double) =
        Etf(ticker, nome, un, null, valorEur / un, null, null, valorEur, null, null, null)

    // A tabela dos dividendos de cada mês (dólares): dez/2022 é de antes do detalhe por empresa; jun/2024 é de uma
    // empresa sem transações (ZZZ). Por empresa: AAA 3 $ em set/2023, OBRX 2 $ em set/2023 e 4 $ em mar/2024.
    private fun meses(vararg m: Pair<Int, Double>) = List(12) { k -> m.firstOrNull { it.first == k + 1 }?.second ?: 0.0 }

    private fun dados(comparacoes: List<Comparacao> = emptyList(), classes: List<ClassePatrimonio> = emptyList()) = Dados(
        meta = Meta("Teste", "2026-11-20T10:00:00", "2026-11-20"),
        cambio = Cambio(0.9, null),
        totaisAcoes = null, totaisEtfs = null, camadas = emptyList(), indicadores = emptyList(), regras = emptyList(),
        posicoes = listOf(posicao("AAA", "Core A", 1500.0), posicao("BBB", "Satélite", 700.0)),
        etfs = listOf(etfHoje("GLOB", "Global Ações Acumulação", 10.0, 1300.0), etfHoje("OBRX", "Obrigações do Tesouro 7-10 Dist", 20.0, 950.0)),
        tickers = emptyList(),
        dividendos = Dividendos(
            emptyList(), null, emptyList(),
            listOf(
                AnoDividendos(2022, meses(12 to 10.0), 10.0),
                AnoDividendos(2023, meses(9 to 5.0), 5.0),
                AnoDividendos(2024, meses(3 to 4.0, 6 to 1.0), 5.0),
            ),
            null,
        ),
        watchlist = emptyList(), transacoes = emptyList(),
        versaoPonte = 6,
        movimentos = movimentos,
        indice = IndiceHoje("2026-11-20", 150.0, null),
        dividendosPorMes = listOf(
            DividendoMes("AAA", "2023-09", 3.0),
            DividendoMes("OBRX", "2023-09", 2.0),
            DividendoMes("OBRX", "2024-03", 4.0),
            DividendoMes("ZZZ", "2024-06", 1.0),
        ),
        cambioMensal = mapOf("2022-12" to 0.9, "2023-09" to 0.9, "2024-03" to 0.9, "2024-06" to 0.9),
        comparacoes = comparacoes,
        patrimonio = Patrimonio(10_000.0, classes),
    )

    @Test
    fun soAsAcoesComOsDividendosSemEmpresa() {
        val a = Desempenho.de(dados())!!.acoes!!
        assertEquals(listOf("AAA", "BBB", "CCC"), a.posicoes.map { it.ticker }.sorted())
        assertEquals(2, a.abertas)
        assertEquals(1, a.fechadas)
        assertEquals(1980.0, a.compradoEur, 1e-9)
        assertEquals(144.0, a.vendidoEur, 1e-9)
        assertEquals(2200.0, a.valorEur, 1e-9)
        // Os 10 $ de dez/2022 e o 1 $ da ZZZ não têm empresa com transações: 9,90 € que contam nas ações.
        assertEquals(9.9, a.dividendosSemEmpresaEur, 1e-9)
        assertEquals(2.7 + 9.9, a.dividendosEur, 1e-9)
        assertEquals(376.6, a.lucroEur, 1e-9)                       // 2 200 + 144 + 12,60 − 1 980
        assertEquals(376.6 / 1980.0, a.lucroPct!!, 1e-12)
        // O mesmo dinheiro no VUAA: AAA 9 un. (1 350 €), BBB 7,5 (1 125 €), CCC 1,8 − 1,152 (97,20 €).
        assertEquals(2572.2, a.indiceEur!!, 1e-9)
        // AAA +152,70; BBB −425; CCC −97,20; e os 9,90 € sem empresa.
        assertEquals(152.7 - 425.0 - 97.2 + 9.9, a.vsIndiceEur!!, 1e-9)
        assertEquals(a.vsIndiceEur / 2572.2, a.vsIndicePct!!, 1e-12)
        assertTrue(a.semIndice.isEmpty())
        assertEquals(listOf("AAA", "CCC", "BBB"), a.contraIndice.map { it.ticker })
    }

    @Test
    fun aDiferencaPorCamada() {
        val g = Desempenho.de(dados())!!.acoes!!.grupos
        // Da que mais ajudou para a que mais pesou; os dividendos sem empresa no fim.
        assertEquals(listOf("Core A", "Vendidas", "Satélite", "Dividendos sem empresa"), g.map { it.nome })
        assertEquals(152.7, g[0].vsIndiceEur, 1e-9)
        assertEquals(-97.2, g[1].vsIndiceEur, 1e-9)
        assertEquals(-425.0, g[2].vsIndiceEur, 1e-9)
        assertEquals(9.9, g[3].vsIndiceEur, 1e-9)
        assertEquals(9.9, g[3].lucroEur, 1e-9)
        assertTrue(g[3].posicoes.isEmpty())
        // A soma dos grupos é a diferença das ações.
        assertEquals(Desempenho.de(dados())!!.acoes!!.vsIndiceEur!!, g.sumOf { it.vsIndiceEur }, 1e-9)
    }

    @Test
    fun soOsEtfsECarteiraToda() {
        val d = Desempenho.de(dados())!!
        val e = d.etfs!!
        assertEquals(2000.0, e.compradoEur, 1e-9)
        assertEquals(2250.0, e.valorEur, 1e-9)
        assertEquals(5.4, e.dividendosEur, 1e-9)                    // 6 $ da OBRX
        assertEquals(0.0, e.dividendosSemEmpresaEur, 1e-9)
        assertEquals(255.4, e.lucroEur, 1e-9)
        // GLOB 10 un. de VUAA (1 500 €, −200 €); OBRX 8 un. (1 200 €, −244,60 €).
        assertEquals(-444.6, e.vsIndiceEur!!, 1e-9)
        assertEquals(listOf("ETFs de ações", "ETFs de obrigações"), e.grupos.map { it.nome })
        val c = d.carteira
        assertEquals(632.0, c.lucroEur, 1e-9)                       // ações + ETFs
        assertEquals(-359.6 - 444.6, c.vsIndiceEur!!, 1e-9)
        assertEquals(9.9, c.dividendosSemEmpresaEur, 1e-9)
        assertEquals(listOf("ETFs de ações", "ETFs de obrigações", "Ações"), c.grupos.map { it.nome })
        assertEquals(c.vsIndiceEur, c.grupos.sumOf { it.vsIndiceEur }, 1e-9)
        assertEquals(listOf(Parte.ACOES, Parte.ETFS, Parte.CARTEIRA), d.partes)
        // A TIR da carteira é a do histórico (com a tabela da folha).
        assertEquals(dados().historico.carteira!!.tir!!, c.tir!!, 1e-12)
    }

    @Test
    fun aTirDeCadaParteUsaOsSeusFluxosEDividendos() {
        val dd = dados()
        val a = Desempenho.de(dd)!!.acoes!!
        val hoje = mapOf(
            "AAA" to ValorHoje(10.0, 1500.0, 1500.0 / 0.9),
            "BBB" to ValorHoje(10.0, 700.0, 700.0 / 0.9),
        )
        // Os mesmos fluxos e os dividendos da tabela menos os dos ETFs (set/2023: 5 − 2 $).
        val esperada = Historico.calcular(
            movimentos.filter { !it.etf }, hoje, emptyMap(), 0.9, indiceHojeEur = 150.0,
            dividendosPorMes = mapOf("AAA" to listOf("2023-09" to 3.0)), cambioMensal = dd.cambioMensal,
            dia = java.time.LocalDate.parse("2026-11-20"),
            dividendosMensaisUsd = mapOf("2022-12" to 10.0, "2023-09" to 3.0, "2024-06" to 1.0),
        ).carteira!!
        assertEquals(esperada.tir!!, a.tir!!, 1e-12)
        assertEquals(esperada.tirIndice!!, a.tirIndice!!, 1e-12)
        assertEquals(java.time.LocalDate.parse("2023-01-02"), a.desde)
        assertNotNull(Desempenho.de(dd)!!.etfs!!.tir)
    }

    @Test
    fun contraOMundoVemDaFolha() {
        val c = listOf(
            Comparacao("Só ações vs VWCE (mundo em €, acumula)", 2212.6, 2500.0, -300.0, "🔴 atrás 12%", false),
            Comparacao("Carteira toda vs VWCE — com dividendos", 4467.6, 4700.0, -700.0, "🔴 atrás 15%", false),
        )
        val d = Desempenho.de(dados(comparacoes = c))!!
        val acoes = d.acoes!!
        val etfs = d.etfs!!
        assertEquals(-300.0, acoes.vsMundoEur!!, 1e-9)
        assertEquals(-300.0 / 2500.0, acoes.vsMundoPct!!, 1e-12)
        assertEquals(-700.0, d.carteira.vsMundoEur!!, 1e-9)
        // Os ETFs: a carteira menos as ações (o mesmo dinheiro no VWCE soma-se).
        assertEquals(-400.0, etfs.vsMundoEur!!, 1e-9)
        assertEquals(-400.0 / 2200.0, etfs.vsMundoPct!!, 1e-12)
        // Sem as linhas do VWCE na folha, não há comparação com o mundo.
        assertNull(Desempenho.de(dados())!!.acoes!!.vsMundoEur)
        assertNull(Desempenho.de(dados())!!.etfs!!.vsMundoEur)
    }

    @Test
    fun obrigacoesContraODinheiroSemRisco() {
        val classes = listOf(
            ClassePatrimonio("Certificado de Aforro F", 4000.0, 4000.0, 0.0, 110.0),
            ClassePatrimonio("Certificado de Aforro E (subs. 01/02/2021)", 10_000.0, 10_000.0, 0.0, 400.0),
            ClassePatrimonio("Depósito a prazo", 3000.0, 3000.0, 0.0, 60.0),
            ClassePatrimonio("PPR", 2000.0, 2000.0, 0.0, 0.0),
            ClassePatrimonio("Ações", 2000.0, 2200.0, 0.1, 30.0),
        )
        val o = Desempenho.de(dados(classes = classes))!!.obrigacoes!!
        assertEquals(listOf("OBRX"), o.posicoes.map { it.ticker })
        assertEquals(950.0, o.valorEur, 1e-9)
        assertEquals(-44.6, o.lucroEur, 1e-9)
        assertNotNull(o.tir)
        assertTrue("perdeu dinheiro: TIR negativa", o.tir!! < 0)
        assertEquals(
            listOf("Certificado de Aforro E" to 0.04, "Certificado de Aforro F" to 0.0275, "Depósito a prazo" to 0.02),
            o.semRisco,
        )
    }

    @Test
    fun etfsDeObrigacoesPeloNome() {
        listOf(
            "Alfa Emerging Markets Bond UCITS ETF Dist", "Beta US Treasury 20+ UCITS ETF Acc",
            "Obrigações do Tesouro 7-10 UCITS ETF", "Emergentes Obrigações em Dólares", "Gama Euro Government 1-3",
            "Delta Global Aggregate UCITS ETF",
        ).forEach { assertTrue(it, Desempenho.obrigacao(it)) }
        listOf(
            "Alfa Todo o Mundo UCITS ETF (USD) Acc", "Beta Índia Ações UCITS ETF Acc", "Mundo Ações Acumulação UCITS ETF",
            "Gama Energia Mundo UCITS ETF", null,
        ).forEach { assertFalse(it.toString(), Desempenho.obrigacao(it)) }
    }

    @Test
    fun semIndiceNaoHaComparacao() {
        val semPrecos = dados().copy(indice = null, versaoPonte = 4)
        val acoes = Desempenho.de(semPrecos)!!.acoes!!
        assertNull(acoes.vsIndiceEur)
        assertNull(acoes.indiceEur)
        assertNull(acoes.tir)
        // Sem a ponte v5 os dividendos não têm meses: sem dividendos sem empresa; os grupos pela ordem das camadas.
        assertEquals(0.0, acoes.dividendosSemEmpresaEur, 1e-9)
        assertEquals(listOf("Core A", "Satélite", "Vendidas"), acoes.grupos.map { it.nome })
        // Sem transações não há desempenho.
        assertNull(Desempenho.de(dados().copy(movimentos = emptyList())))
    }
}
