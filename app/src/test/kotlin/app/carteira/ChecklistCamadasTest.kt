package app.carteira

import app.carteira.dados.ChecklistCamadas
import app.carteira.dados.ChecklistCamadas.Chave
import app.carteira.dados.ChecklistCamadas.Situacao
import app.carteira.dados.ChecklistPosicao
import app.carteira.dados.ChecklistCamadas.Teste
import app.carteira.dados.CriteriosCamadas
import app.carteira.dados.ItemWatchlist
import app.carteira.dados.LimiteCamada
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Empresas inventadas (o repositório é público); os limites são os da folha: 20/15%, 70%, 1,5/2,5x, 8/5%, 7/4%. */
class ChecklistCamadasTest {
    private fun empresa(
        roic: Double? = 0.25,
        semGoodwill: Double? = null,
        fcf: Double? = 0.90,
        divida: Double? = 0.5,
        receitas: Double? = 0.10,
        crescimento: Double? = 0.09,
        moat: String? = "Larga",
        ameaca: String? = "Não",
        tendencia: String? = "→",
        mantida: String? = null,
    ) = ItemWatchlist(
        tabela = "POTENCIAL CORE A", ticker = "XPTO", empresa = "Xpto Inc", nota = null, preco = 10.0,
        intervalo52s = null, pe = 20.0, peJusto = 22.0, valorJusto = 11.0, margem = 0.1, sinal = null,
        prioridade = null, moat = moat, camadaPotencial = null, crescimento = crescimento, fcfYield = 0.03,
        ameaca = ameaca, tendenciaMoat = tendencia, roic5a = roic, roicSemGoodwill = semGoodwill,
        conversaoFcf = fcf, dividaEbitda = divida, receitas5a = receitas, camadaMantida = mantida,
    )

    private fun ChecklistCamadas.Resultado.de(chave: Chave) = criterios.first { it.chave == chave }

    @Test
    fun passaTudoECoreA() {
        val r = ChecklistCamadas.de(empresa())
        assertEquals("Core A", r.camada)
        assertTrue(r.passaA)
        assertTrue(r.passaB)
        assertTrue(r.falhasA.isEmpty())
        assertFalse(r.mantidaPelaRegra14)
        assertEquals(8, r.criterios.size)
        // A ameaça só conta para Core A.
        assertEquals(Teste.NAO_CONTA, r.de(Chave.AMEACA).coreB)
    }

    @Test
    fun dividaAltaEReceitasFracasDaoSatelite() {
        val r = ChecklistCamadas.de(empresa(roic = 0.18, fcf = 0.86, divida = 3.7, receitas = 0.037, crescimento = null))
        assertEquals("Satélite", r.camada)
        assertEquals(listOf(Chave.ROIC, Chave.DIVIDA, Chave.RECEITAS), r.falhasA.map { it.chave })
        assertEquals(listOf(Chave.DIVIDA, Chave.RECEITAS), r.falhasB.map { it.chave })
        // Sem previsão, o crescimento esperado não conta (nem para o bem nem para o mal).
        assertEquals(Teste.NAO_CONTA, r.de(Chave.CRESCIMENTO).coreA)
    }

    @Test
    fun excecaoDoGoodwillUsaORoicSemEle() {
        val r = ChecklistCamadas.de(empresa(roic = 0.08, semGoodwill = 0.30))
        val roic = r.de(Chave.ROIC)
        assertEquals(0.30, roic.valor!!, 1e-9)
        assertEquals(0.08, roic.comGoodwill!!, 1e-9)
        assertEquals(Teste.PASSA, roic.coreA)
        assertEquals("Core A", r.camada)
        // Sem a exceção, não há valor "com goodwill" à parte.
        assertNull(ChecklistCamadas.de(empresa()).de(Chave.ROIC).comGoodwill)
    }

    @Test
    fun crescimentoEntreOsDoisMinimosFicaAVigiar() {
        // 7,5%: passa os 7% de Core A, mas fica abaixo dos 8% dos 5 anos.
        val r = ChecklistCamadas.de(empresa(crescimento = 0.075))
        assertEquals(Teste.VIGIAR, r.de(Chave.CRESCIMENTO).coreA)
        assertEquals(Teste.PASSA, r.de(Chave.CRESCIMENTO).coreB)
        assertEquals("Core A", r.camada)
        assertEquals(listOf(Chave.CRESCIMENTO), r.aVigiar.map { it.chave })
    }

    @Test
    fun regra14MantemCoreAQuandoSoFalhaOCrescimento() {
        val semMantida = ChecklistCamadas.de(empresa(crescimento = 0.065))
        assertEquals("Core B", semMantida.camada)
        assertEquals(listOf(Chave.CRESCIMENTO), semMantida.falhasA.map { it.chave })
        val mantida = ChecklistCamadas.de(empresa(crescimento = 0.065, mantida = "Core A"))
        assertEquals("Core A", mantida.camada)
        assertTrue(mantida.mantidaPelaRegra14)
        // Uma que falha as duas fica na camada mantida.
        val b = ChecklistCamadas.de(empresa(crescimento = 0.03, mantida = "Core B"))
        assertEquals("Core B", b.camada)
        assertTrue(b.mantidaPelaRegra14)
    }

    @Test
    fun moatAmeacaETendencia() {
        assertEquals("Core B", ChecklistCamadas.de(empresa(moat = "Média")).camada)
        assertEquals("Core B", ChecklistCamadas.de(empresa(ameaca = "Sim")).camada)
        // Como o "=" da folha, sem diferença entre maiúsculas e minúsculas.
        assertEquals("Core A", ChecklistCamadas.de(empresa(moat = "larga", ameaca = "não")).camada)
        assertEquals("Satélite", ChecklistCamadas.de(empresa(moat = "Estreita")).camada)
        val aEstreitar = ChecklistCamadas.de(empresa(tendencia = "↓"))
        assertEquals("Satélite", aEstreitar.camada)
        assertEquals(Teste.FALHA, aEstreitar.de(Chave.TENDENCIA).coreB)
    }

    @Test
    fun dividaSemNumeroFalhaECaixaLiquidaPassa() {
        val sem = ChecklistCamadas.de(empresa(divida = null))
        assertEquals(Teste.FALHA, sem.de(Chave.DIVIDA).coreA)
        assertEquals(Teste.FALHA, sem.de(Chave.DIVIDA).coreB)
        assertEquals("Satélite", sem.camada)
        assertEquals("Core A", ChecklistCamadas.de(empresa(divida = -2.18)).camada)
        // Sem ROIC, FCF ou receitas conta 0, como o N() da folha.
        assertEquals("Satélite", ChecklistCamadas.de(empresa(roic = null, fcf = null, receitas = null, divida = null, crescimento = null)).camada)
    }

    @Test
    fun usaOsLimitesDaFolha() {
        val c = CriteriosCamadas(roic = LimiteCamada(0.30, 0.20, "porque sim"))
        val r = ChecklistCamadas.de(empresa(roic = 0.25), c)
        assertEquals(Teste.FALHA, r.de(Chave.ROIC).coreA)
        assertEquals(Teste.PASSA, r.de(Chave.ROIC).coreB)
        assertEquals("porque sim", r.de(Chave.ROIC).porque)
        assertEquals(0.30, r.de(Chave.ROIC).limiteA!!, 1e-9)
        assertEquals("Core B", r.camada)
    }

    // ── Posições (secção 4 das Regras) ──

    private fun posicao(
        numeros: String?,
        atribuida: String?,
        revisoes: Int = 0,
        roic: Double? = 0.25,
        fcf: Double? = 0.9,
        ameaca: String? = "Não",
        tendencia: String? = "→",
    ) = ChecklistPosicao(
        roic5a = roic, conversaoFcf = fcf, dividaEbitda = 0.5, receitas5a = 0.10, moat = "Larga", ameaca = ameaca,
        tendenciaMoat = tendencia, crescimento = 0.09, camadaNumeros = numeros, camadaAtribuida = atribuida, revisoesAFalhar = revisoes,
    )

    @Test
    fun posicaoUsaAMesmaConta() {
        assertEquals("Core A", ChecklistCamadas.de(posicao("Core A", "Core A")).camada)
        // Sem FCF (n/s) conta 0, como o N() da folha: falha as duas camadas.
        val semFcf = ChecklistCamadas.de(posicao("Satélite", "Core B", fcf = null))
        assertEquals("Satélite", semFcf.camada)
        assertEquals(listOf(Chave.FCF), semFcf.falhasB.map { it.chave })
        // Menos de 5 anos de lucros: aposta, seja qual for o resto.
        assertEquals("Aposta", ChecklistCamadas.de(posicao("Aposta", "Aposta", roic = null, fcf = null, ameaca = "Sem histórico")).camada)
    }

    @Test
    fun situacaoDaCamadaAtribuida() {
        assertEquals(Situacao.IGUAL, ChecklistCamadas.situacao(posicao("Core A", "Core A")))
        // Os números dão Satélite, mas é a 1.ª revisão a falhar: fica Core A, a vigiar.
        assertEquals(Situacao.VIGIAR, ChecklistCamadas.situacao(posicao("Satélite", "Core A", revisoes = 1)))
        assertEquals(Situacao.DESCE, ChecklistCamadas.situacao(posicao("Satélite", "Core B", revisoes = 2)))
        assertEquals(Situacao.SOBE, ChecklistCamadas.situacao(posicao("Core B", "Satélite")))
        assertEquals(Situacao.RESIDUAL, ChecklistCamadas.situacao(posicao("Aposta", "Residual")))
        assertEquals(Situacao.SAIR, ChecklistCamadas.situacao(posicao("Satélite", "Sair 2026")))
        assertEquals(Situacao.DIFERENTE, ChecklistCamadas.situacao(posicao(null, "Core A")))
        // Com o moat a estreitar não espera pela 2.ª revisão (regra 14); em Satélite já não desce por isso.
        assertEquals(Situacao.DESCE, ChecklistCamadas.situacao(posicao("Satélite", "Core A", revisoes = 1, tendencia = "↓")))
        assertEquals(Situacao.IGUAL, ChecklistCamadas.situacao(posicao("Satélite", "Satélite", tendencia = "↓")))
        // A atribuída pode vir da Carteira, quando a secção 4 não a tem.
        assertEquals(Situacao.IGUAL, ChecklistCamadas.situacao(posicao("Core B", null), atribuida = "Core B"))
    }

    @Test
    fun desceUmaCamadaDeCadaVez() {
        // Os números dão Satélite, mas de Core A desce só para Core B (regra 9).
        assertEquals("Core B", ChecklistCamadas.camadaAoDescer(posicao("Satélite", "Core A", revisoes = 2)))
        assertEquals("Satélite", ChecklistCamadas.camadaAoDescer(posicao("Satélite", "Core B", revisoes = 2)))
        assertEquals("Aposta", ChecklistCamadas.camadaAoDescer(posicao("Aposta", "Satélite", revisoes = 2)))
        // O moat a estreitar é a exceção: vai logo para Satélite (regra 14).
        assertEquals("Satélite", ChecklistCamadas.camadaAoDescer(posicao("Satélite", "Core A", tendencia = "↓")))
        // Sem nada abaixo, ou com uma camada que a folha não ordena, não há para onde descer.
        assertNull(ChecklistCamadas.camadaAoDescer(posicao("Aposta", "Aposta")))
        assertNull(ChecklistCamadas.camadaAoDescer(posicao("Satélite", "Sair 2026")))
    }
}
