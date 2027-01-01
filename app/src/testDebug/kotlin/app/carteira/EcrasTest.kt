package app.carteira

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.WindowManager
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalCursorBlinkEnabled
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.printToString
import androidx.compose.ui.unit.Density
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.workDataOf
import app.carteira.alertas.VerificadorAlertas
import app.carteira.atualizacao.ErroAtualizacao
import app.carteira.atualizacao.FonteAtualizacoes
import app.carteira.atualizacao.Instalador
import app.carteira.atualizacao.InstaladorAndroid
import app.carteira.atualizacao.Novidade
import app.carteira.atualizacao.RecetorAtualizada
import app.carteira.atualizacao.RecetorInstalacao
import app.carteira.atualizacao.VersaoPublicada
import app.carteira.atualizacao.sha256De
import app.carteira.dados.Ganhos
import app.carteira.dados.OrigemGanho
import app.carteira.dados.EstadoLucro
import app.carteira.dados.FonteDados
import app.carteira.dados.LucroComDividendos
import app.carteira.dados.Ponte
import app.carteira.dados.Repositorio
import app.carteira.ui.AppCarteira
import app.carteira.ui.CarteiraViewModel
import app.carteira.ui.Ecra
import app.carteira.ui.Formatos
import app.carteira.ui.IDADE_MAXIMA_MS
import app.carteira.ui.TemaCarteira
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Resposta da "ponte" para os ecrãs abrirem sem rede (dados inventados). Guarda o último pedido enviado. */
private class FonteFalsa(var dados: String) : FonteDados {
    var ultimoPedido: JSONObject? = null
    override suspend fun dados(): String = dados
    override suspend fun ping(): String = """{"ok":true,"versaoPonte":6,"folha":"Carteira de teste"}"""
    override suspend fun enviar(pedido: JSONObject): String {
        ultimoPedido = pedido
        return """{"ok":true,"mensagem":"Compra registada na linha 141 de Transações: 2 ALFA a 300,50 $.","aviso":null}"""
    }
}

private const val VERSAO_NOVA = "99.0"

/** As versões publicadas, sem rede: por omissão, a instalada é a mais recente. [porta] segura a descarga a meio. */
private class AtualizacoesFalsas(var versao: VersaoPublicada = versaoInstalada, private val apk: ByteArray = ByteArray(0)) : FonteAtualizacoes {
    var erro: Exception? = null
    var estragar = false
    val porta = CompletableDeferred<Unit>()
    override suspend fun maisRecente(): VersaoPublicada = erro?.let { throw it } ?: versao
    override suspend fun descarregar(versao: VersaoPublicada, destino: File, aoReceber: (Long) -> Unit) {
        aoReceber(apk.size / 2L)
        porta.await()
        destino.writeBytes(if (estragar) apk.reversedArray() else apk)
        aoReceber(apk.size.toLong())
    }

    companion object {
        val versaoInstalada =
            VersaoPublicada(BuildConfig.VERSION_CODE, BuildConfig.VERSION_NAME, "carteira-${BuildConfig.VERSION_NAME}.apk", 1, "0".repeat(64))
    }
}

/** Em vez do Android: guarda o que lhe mandam instalar. */
private class InstaladorFalso(private val pasta: File, var deixa: Boolean = true) : Instalador {
    var instalado: ByteArray? = null
    override fun autorizado() = deixa
    override fun autorizacao() = Intent("autorizar.teste")
    override fun preparar(versao: VersaoPublicada) = File(pasta, versao.ficheiro)
    override fun instalar(apk: File) {
        instalado = apk.readBytes()
    }
}

/**
 * Percorre a app como um utilizador, com dados de exemplo, e guarda capturas de cada ecrã em
 * app/build/screenshots. Também é um teste de fumo: se um ecrã rebentar ao abrir, o teste falha.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "pt-rPT-w411dp-h891dp-xhdpi")
class EcrasTest {

    // A versão "v2" da regra muda o despacho das corrotinas; fica a mesma da Empate, que já está provada.
    @Suppress("DEPRECATION")
    @get:Rule
    val compose = createComposeRule()

    private val app get() = RuntimeEnvironment.getApplication()
    private lateinit var vm: CarteiraViewModel

    private val amostra: String by lazy {
        javaClass.classLoader!!.getResourceAsStream("amostra-ecras.json")!!.bufferedReader(Charsets.UTF_8).use { it.readText() }
    }

    @After
    fun repor() {
        VerificadorAlertas.criarFonte = { url, chave -> Ponte(url, chave) }
        Formatos.privado = false
    }

    /** escalaLetra: como o tamanho do texto nas definições do telemóvel (1,3 = letra grande). */
    private fun abrir(
        configurado: Boolean = true,
        escalaLetra: Float = 1f,
        dados: String = amostra,
        atualizacoes: FonteAtualizacoes = AtualizacoesFalsas(),
        instalador: Instalador = InstaladorFalso(app.cacheDir),
    ): FonteFalsa {
        val preferencias = app.getSharedPreferences("carteira", Context.MODE_PRIVATE)
        if (configurado) {
            preferencias.edit()
                .putString("url", "https://script.google.com/macros/s/teste/exec")
                .putString("chave", "chave-de-teste")
                // Os testes partem da carteira toda; a app parte de só ações.
                .putBoolean("comparar_so_acoes", preferencias.getBoolean("comparar_so_acoes", false))
                // E do dinheiro novo pelas metas; a app parte do ETF global (ver separadorPatrimonio e soOEtfGlobal).
                .putBoolean("novo_no_etf", preferencias.getBoolean("novo_no_etf", false))
                .commit()
        } else {
            preferencias.edit().clear().commit()
            File(app.filesDir, "dados.json").delete()
        }
        val fonte = FonteFalsa(dados)
        vm = CarteiraViewModel(app, atualizacoes, instalador) { _, _ -> fonte }
        // Relógio à mão: os indicadores de progresso são animações sem fim.
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val densidade = LocalDensity.current
            CompositionLocalProvider(
                LocalCursorBlinkEnabled provides false,
                LocalDensity provides Density(densidade.density, densidade.fontScale * escalaLetra),
            ) {
                TemaCarteira { AppCarteira(vm) }
            }
        }
        assentar()
        return fonte
    }

    private fun assentar() {
        repeat(10) { compose.mainClock.advanceTimeBy(100) }
        compose.waitForIdle()
    }

    /** Um texto no ecrã ou a descrição de um ícone (os botões só com ícone não têm texto). */
    private fun comTexto(texto: String, parcial: Boolean = false) =
        hasText(texto, substring = parcial) or hasContentDescription(texto, substring = parcial)

    private fun esperar(texto: String) = esperarQue("Não apareceu no ecrã: \"$texto\"") {
        compose.onAllNodes(comTexto(texto, parcial = true)).fetchSemanticsNodes().isNotEmpty()
    }

    private fun esperarQue(mensagem: String, condicao: () -> Boolean) {
        val limite = System.currentTimeMillis() + 15_000
        while (!condicao()) {
            check(System.currentTimeMillis() < limite) { mensagem }
            compose.mainClock.advanceTimeBy(100)
            Thread.sleep(20)
        }
    }

    private fun tocar(texto: String) {
        esperar(texto)
        compose.onAllNodes(comTexto(texto) and hasClickAction()).onFirst().performClick()
        assentar()
    }

    private fun tocarParcial(texto: String) {
        esperar(texto)
        compose.onAllNodes(comTexto(texto, parcial = true) and hasClickAction()).onFirst().performClick()
        assentar()
    }

    /** Um separador de baixo (há outros textos iguais, como o filtro "Carteira" do Desempenho). */
    private fun tocarSeparador(nome: String) {
        compose.onNode(hasText(nome) and eSeparador).performClick()
        assentar()
    }

    private val eSeparador = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)

    /** Um filtro (ou outro botão) com este texto que não é um separador de baixo. */
    private fun tocarFiltro(nome: String) {
        esperar(nome)
        compose.onAllNodes(hasText(nome) and hasClickAction() and !eSeparador).onFirst().performClick()
        assentar()
    }

    /** Nenhum valor em euros à vista no ecrã (só os escondidos do modo privado). */
    private fun semValoresAVista() {
        val emEuros = compose.onAllNodes(hasText("€", substring = true)).fetchSemanticsNodes()
            .flatMap { n -> n.config.getOrElse(androidx.compose.ui.semantics.SemanticsProperties.Text) { emptyList() }.map { it.text } }
            .filter { it.contains("€") && !it.contains("•••") }
        assertEquals("valores em euros à vista: $emEuros", emptyList<String>(), emEuros)
    }

    /** Toca num mês do gráfico mês a mês dos dividendos (cada mês tem a descrição "Março: …"). */
    private fun tocarMes(mes: String) {
        val nos = compose.onAllNodes(hasContentDescription(mes, substring = true) and isSelectable())
        assertEquals("meses com a descrição \"$mes\"", 1, nos.fetchSemanticsNodes().size)
        nos.onFirst().performClick()
        assentar()
    }

    /** Desliza a lista até ao nó ficar a meio do ecrã (o performScrollTo não acaba com o relógio parado). */
    private fun rolarAte(no: androidx.compose.ui.test.SemanticsMatcher) {
        val lista = compose.onNode(hasScrollToIndexAction())
        val quadro = lista.fetchSemanticsNode().boundsInRoot
        val y = compose.onAllNodes(no).onFirst().fetchSemanticsNode().positionInRoot.y
        lista.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.ScrollBy) { it(0f, y - quadro.center.y) }
        assentar()
    }

    /** Num cartão mais alto do que o ecrã: traz [texto] à vista e toca-lhe. */
    private fun rolarEtocar(texto: String) {
        rolarAte(hasText(texto) and hasClickAction())
        tocar(texto)
    }

    /** Escolhe uma vista do Património e espera pelo 1.º cartão dela (a lista só muda de tamanho no quadro seguinte). */
    private fun verPatrimonio(vista: String) {
        deslizarPara(1)
        tocar(vista)
        val primeiro = mapOf(
            "Evolução" to "Mês a mês", "Plano" to "Face ao plano", "Ativos" to "Composição hoje", "Rendimento" to "Ganhos e perdas até agora",
        ).getValue(vista)
        esperarQue("a vista $vista não abriu") { compose.onAllNodes(hasText(primeiro)).fetchSemanticsNodes().isNotEmpty() }
        assentar()
    }

    /** Fotografa a lista do ecrã item a item, do primeiro ao último (para rever o layout). */
    private fun percorrer(prefixo: String, maximo: Int = 20) {
        for (k in 0 until maximo) {
            try {
                compose.onNode(hasScrollToIndexAction()).performScrollToIndex(k)
            } catch (e: IllegalArgumentException) {
                break // passou do último item
            }
            assentar()
            foto("$prefixo-${k.toString().padStart(2, '0')}")
        }
    }

    /** Junta a vistas os textos que estão no ecrã (inteiros). */
    private fun registar(marcas: List<String>, vistas: MutableSet<String>) {
        marcas.filterTo(vistas) { compose.onAllNodes(hasText(it)).fetchSemanticsNodes().isNotEmpty() }
    }

    /**
     * Abre uma posição pela caixa de pesquisa da Carteira: com o resumo das ações e dos ETFs no topo, uma linha a
     * meio do ecrã pode ficar por baixo da barra dos separadores.
     */
    private fun abrirPosicao(ticker: String) {
        compose.onAllNodes(hasSetTextAction())[0].performTextReplacement(ticker)
        assentar()
        compose.onAllNodes(hasText(ticker) and hasClickAction() and !hasSetTextAction()).onFirst().performClick()
        assentar()
    }

    /** Fecha a caixa de um ⓘ tocando nela (o texto tem de ter [parte]). */
    private fun fecharDica(parte: String) {
        compose.onAllNodes(hasText(parte, substring = true) and hasClickAction()).onFirst().performClick()
        assentar()
    }

    /**
     * Fotografa o ecrã com a caixa de um ⓘ aberta. A caixa é uma janela à parte (um popup) e o captureToImage só
     * apanha a janela da atividade; por isso desenha-se a janela do popup por cima, no sítio onde o Compose a pôs.
     */
    private fun fotoDaDica(nome: String) {
        assentar()
        val pasta = File("build/screenshots").apply { mkdirs() }
        val ecra = compose.onAllNodes(isRoot())[0].captureToImage().asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, true)
        val global = Class.forName("android.view.WindowManagerGlobal")
        val instancia = global.getMethod("getInstance").invoke(null)
        @Suppress("UNCHECKED_CAST")
        val janelas = global.getDeclaredField("mViews").apply { isAccessible = true }.get(instancia) as List<View>
        val popup = janelas.last { it.javaClass.name.contains("Popup") }
        val sitio = popup.layoutParams as WindowManager.LayoutParams
        Canvas(ecra).run {
            translate(sitio.x.toFloat(), sitio.y.toFloat())
            popup.draw(this)
        }
        File(pasta, "$nome.png").outputStream().use { ecra.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun tocarDescricao(descricao: String) {
        compose.onNodeWithContentDescription(descricao).performClick()
        assentar()
    }

    /** Desliza a lista do ecrã até ao item n (o item fica no topo). */
    private fun deslizarPara(indice: Int) {
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(indice)
        assentar()
    }

    /**
     * Desliza item a item, sem animação (o performScrollTo anima a lista e, com o relógio à mão, não acaba), até
     * o [texto] ficar no quarto de cima do ecrã.
     */
    private fun deslizarAte(texto: String, maximo: Int = 20) {
        val altura = compose.onRoot().fetchSemanticsNode().boundsInRoot.height
        for (k in 0 until maximo) {
            try {
                compose.onNode(hasScrollToIndexAction()).performScrollToIndex(k)
            } catch (e: IllegalArgumentException) {
                break
            }
            assentar()
            // Só os que estão mesmo no ecrã: a lista compõe o item seguinte antes de o mostrar (sem posição).
            val noEcra = compose.onAllNodes(hasText(texto)).fetchSemanticsNodes().filter {
                it.layoutInfo.isPlaced && it.boundsInRoot.height > 0f && it.boundsInRoot.top > 0f
            }
            if (noEcra.any { it.boundsInRoot.top < altura / 4 }) return
        }
        fail("Não encontrei \"$texto\" ao deslizar")
    }

    /** Quantos itens tem a lista do ecrã (fica no último). */
    private fun contarItens(maximo: Int = 40): Int {
        for (k in 0 until maximo) {
            try {
                compose.onNode(hasScrollToIndexAction()).performScrollToIndex(k)
            } catch (e: IllegalArgumentException) {
                return k
            }
        }
        return maximo
    }

    /** Os meses (nomes inteiros) que estão no ecrã. */
    private fun mesesNoEcra(vararg meses: String) =
        meses.filter { compose.onAllNodes(hasText(it)).fetchSemanticsNodes().isNotEmpty() }

    private fun foto(nome: String) {
        assentar()
        val pasta = File("build/screenshots").apply { mkdirs() }
        val imagem = compose.onRoot().captureToImage().asAndroidBitmap()
        File(pasta, "$nome.png").outputStream().use { imagem.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun primeiraVezPedeALigacao() {
        abrir(configurado = false)
        esperar("Ligação à folha")
        foto("00-primeira-vez")
        val campos = compose.onAllNodes(hasSetTextAction())
        campos[0].performTextInput("https://script.google.com/macros/s/teste/exec")
        campos[1].performTextInput("chave-de-teste")
        assentar()
        tocar("Testar e guardar")
        // A ligação fica guardada, a app volta ao Hoje e mostra os dados da folha.
        esperar("Ligada à folha")
        esperar("Ações hoje")
        foto("00b-ligada")
    }

    /** Hoje: o património e o dia, as ações hoje, o que fazer agora, os sinais de compra e as partes contra o S&P 500. */
    @Test
    fun separadorHoje() {
        abrir()
        esperar("Ações hoje")
        foto("01-hoje")
        // O número grande é o património; por baixo, as ações, os ETFs e o resto (31 894 − 12 551 − 5 344).
        esperar("Resto ›")
        esperar(Formatos.eur(14_000.0, 0))
        val marcas = listOf("Ações hoje", "Ativar alertas", "Fazer agora", "Sinais de compra (3)", "Só pelo preço (1)", "Contra o S&P 500, desde o início", "Sobem mais")
        val vistas = mutableSetOf<String>()
        // Itens: 0 principal, 1 ações hoje, 2 fazer agora, 3 sinais de compra, 4 só pelo preço, 5 convite dos alertas,
        // 6 contra o S&P 500, 7 hoje, 8 rodapé. (Desliza por índice: o deslizar "até um texto" anima e, com o relógio parado, não acaba.)
        for (k in 0..8) {
            deslizarPara(k)
            registar(marcas, vistas)
            when (k) {
                1 -> {
                    // Só as ações: 12 551 €, +56 € hoje (as que sobem dão 89 € e as que descem tiram 33 €).
                    listOf(
                        Formatos.eur(12_551.0, 0), "▲ ${Formatos.eurSinal(56.0)}", "+0,45%",
                        "6 sobem", Formatos.eurSinal(89.0), "4 descem", Formatos.eurSinal(-33.0),
                        // O S&P 500 no mesmo dia: +0,31%, 0,13 pontos abaixo das ações.
                        "S&P 500 hoje", "▲ +0,31%", "As tuas ações estão 0,13${Formatos.NB}pp acima",
                    ).forEach { esperar(it) }
                    foto("01f-hoje-acoes")
                }
                2 -> {
                    // O reforço do mês (400 € do plano: GIRA e MUND), quem paga dividendos em novembro e o que as
                    // regras pedem: 7 coisas (as 4 regras com aviso numa linha), 5 à vista.
                    esperar("${Formatos.eur(400.0, 0)} por investir")
                    esperar("→ GIRA, MUND")
                    esperar("Dividendos de novembro")
                    esperar("EMRG, CAST, GIRA, HORT, LON:ESTR")
                    esperar("BORE · Reduzir até ao alvo")
                    esperar("Ver todos (7)")
                    foto("01b-hoje-fazer-agora")
                }
                3 -> {
                    esperar("ILHA · Comprar até ao alvo")
                    foto("01c-hoje-sinais")
                }
                4 -> {
                    // A JADE está em preço de venda, mas é Core A: as regras não a vendem por estar cara.
                    esperar("JADE · preço de venda")
                    esperar("Não vender: o core não se vende só por estar caro")
                    foto("01j-hoje-so-preco")
                }
                6 -> {
                    // Desde a primeira compra: as ações à frente, os ETFs (com as obrigações) atrás.
                    esperar("▲ ${Formatos.eurSinal(1_119.0)}")
                    esperar("▼ ${Formatos.eurSinal(-937.0)}")
                    esperar("▲ ${Formatos.eurSinal(182.0)}")
                    // Este ano, em dólares: as ações sozinhas (tab Ações Histórico), a carteira e o S&P 500.
                    esperar("em dólares): ações ")
                    foto("01d-hoje-contra-indice")
                }
                7 -> foto("01e-hoje-dia")
            }
        }
        assertEquals(marcas.toSet(), vistas)
        // As ações hoje: a lista abre num toque, da que mais deu para a que mais tirou, com o valor de cada uma.
        deslizarPara(1)
        tocar("Ver todas")
        listOf("JADE", Formatos.eur(1_795.0, 0), "+2,31%", Formatos.eurSinal(41.0), "DUNA", "−1,84%", Formatos.eurSinal(-16.0)).forEach { esperar(it) }
        val alturaDe = { t: String -> compose.onAllNodes(hasText(t) and hasClickAction()).onFirst().fetchSemanticsNode().boundsInRoot.top }
        assertTrue("JADE antes da DUNA", alturaDe("JADE") < alturaDe("DUNA"))
        foto("01g-hoje-acoes-lista")
        tocarDescricao("Explicação: Ações hoje")
        assertTrue("sem \"−0\": a FARO perdeu cêntimos", compose.onAllNodes(hasText("−0${Formatos.NB}€")).fetchSemanticsNodes().isEmpty())
        esperar("O câmbio do dia não conta")
        fotoDaDica("01h-hoje-acoes-dica")
        fecharDica("O câmbio do dia não conta")
        // Tocar numa ação abre o detalhe; o Voltar traz a lista ainda aberta.
        tocar("JADE")
        esperar("Quando comprar e vender")
        assertEquals(Ecra.Posicao("JADE"), vm.estado.value.ecra)
        tocarDescricao("Voltar")
        tocar("Mostrar menos")
        // O Fazer agora mostra o resto num toque.
        deslizarPara(2)
        tocar("Ver todos (7)")
        esperar("Mostrar menos")
        esperar("Setor acima do limite")
        // Tocar nas ações do topo abre o Desempenho nas ações.
        deslizarPara(0)
        tocar("ETFs ›")
        esperar("Só ETFs")
        assertEquals(Ecra.Desempenho, vm.estado.value.ecra)
    }

    @Test
    fun percorreOsSeparadores() {
        abrir()
        esperar("Ações hoje")
        tocarSeparador("Carteira")
        esperar("ALFA")
        // Cada posição mostra os preços de compra e venda que contam para a camada (ALFA é Core A: só compra).
        foto("02-carteira")
        compose.onAllNodes(hasSetTextAction())[0].performTextReplacement("ALFA")
        assentar()
        esperar("compra ≤ 212,50")
        compose.onAllNodes(hasText("ALFA") and hasClickAction() and !hasSetTextAction()).onFirst().performClick()
        assentar()
        esperar("Quando comprar e vender")
        esperar("Não vende pelo preço")
        foto("03-posicao")
        tocarDescricao("Voltar")
        // Um satélite: só compra em 🟢🟢; reduz e vende pelos preços da folha (BORE já passou o de reduzir).
        // Procura-se pela caixa de pesquisa (deslizar até ao nó usa animações, que o relógio à mão não avança).
        // A pesquisa ainda tem "ALFA" (cada ecrã guarda o seu estado): substitui-se.
        compose.onAllNodes(hasSetTextAction())[0].performTextReplacement("BORE")
        assentar()
        esperar("vende ≥ 147,00")
        compose.onAllNodes(hasText("BORE") and hasClickAction() and !hasSetTextAction()).onFirst().performClick()
        assentar()
        esperar("Quando comprar e vender")
        esperar("Reduzir acima de")
        foto("03b-posicao-satelite")
        tocarDescricao("Voltar")
        tocarSeparador("Desempenho")
        esperar("Só ações")
        tocarSeparador("Património")
        esperar("Património total")
        tocarSeparador("Mais")
        esperar("Regras da carteira")
        tocar("Dividendos")
        esperar("Mês a mês em 2027")
        foto("04-dividendos")
        tocarDescricao("Voltar")
        tocar("Watchlist")
        esperar("Core A")
        esperar("Oportunidades agora")
        foto("05-watchlist")
        tocarDescricao("Voltar")
        tocar("Definições")
        esperar("Ligação à folha")
        foto("09-definicoes")
        // Num separador que não é o de abrir, o Voltar leva ao Hoje antes de sair da app.
        tocarDescricao("Voltar")
        compose.runOnIdle { assertTrue(vm.voltar()) }
        assentar()
        esperar("Ações hoje")
        compose.runOnIdle { assertTrue("no Hoje, o Voltar sai da app", !vm.voltar()) }
    }

    @Test
    fun ecraDosDividendos() {
        abrir()
        esperar("Ações hoje")
        tocarSeparador("Mais")
        tocar("Dividendos")
        esperar("Mês a mês em 2027")
        val marcas = listOf("Recebido em 2026", "Previsão 2027 (líquido)", "Mês a mês em 2027", "Quem paga", "Por ano",
            "Recebido em 2026, por empresa")
        val vistas = mutableSetOf<String>()
        registar(marcas, vistas)
        // O mês a mês abre no mês de hoje (novembro); tocar em março mostra março.
        deslizarPara(2)
        assertTrue(compose.onAllNodes(hasText("Novembro")).fetchSemanticsNodes().isNotEmpty())
        tocarMes("Março")
        esperar("Previsto (bruto)")
        foto("04b-dividendos-mes")
        val titulos = listOf("Janeiro", "Fevereiro", "Março", "Novembro").filter {
            compose.onAllNodes(hasText(it)).fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals("mês mostrado depois de tocar em março", listOf("Março"), titulos)
        registar(marcas, vistas)
        deslizarPara(3)
        registar(marcas, vistas)
        foto("04c-dividendos-anos")
        deslizarPara(4)
        registar(marcas, vistas)
        foto("04d-dividendos-empresas")
        // 23 empresas: mostra 10 e o botão abre as outras.
        tocar("Ver todas (23)")
        esperar("Mostrar menos")
        assertEquals(marcas.toSet(), vistas)
    }

    /** Com o dinheiro novo todo no ETF global, o Hoje e o Reforço não sugerem ações, nem em 🟢. */
    @Test
    fun soOEtfGlobal() {
        app.getSharedPreferences("carteira", Context.MODE_PRIVATE).edit().putBoolean("novo_no_etf", true).commit()
        abrir()
        esperar("→ MUND")
        vm.irPara(Ecra.Reforco)
        esperar("Vai tudo para o ETF global, como escolheste em cima.")
        foto("62-reforco-so-etf")
        // Desligado, voltam as ações core em 🟢.
        vm.escolherNovoNoEtf(false)
        esperar("Primeiro as ações core em 🟢 abaixo do alvo; o resto no ETF.")
        assertFalse(app.getSharedPreferences("carteira", Context.MODE_PRIVATE).getBoolean("novo_no_etf", true))
    }

    /** De volta à app passado um quarto de hora, pedem-se dados novos; antes disso, não. */
    @Test
    fun deVoltaAAppPedeDadosNovos() {
        val fonte = abrir()
        esperar("Ações hoje")
        fonte.dados = amostra.replaceFirst("2026-11-16", "2026-11-17").replaceFirst("Carteira de exemplo", "Carteira nova")
        val agora = System.currentTimeMillis()
        vm.aoVoltar(agora + 60_000)
        assertFalse(vm.estado.value.aCarregar)
        vm.aoVoltar(agora + IDADE_MAXIMA_MS + 60_000)
        esperarQue("não pediu dados novos") { vm.estado.value.dados?.meta?.folha == "Carteira nova" }
    }

    @Test
    fun separadorPatrimonio() {
        app.getSharedPreferences("carteira", Context.MODE_PRIVATE).edit().putBoolean("novo_no_etf", true).commit()
        abrir()
        esperar("Ações hoje")
        tocarSeparador("Património")
        esperar("Património total")
        val marcas = listOf("Património total", "Acima da meta base", "Registo na folha", "Mês a mês", "Face ao plano",
            "Onde o plano te leva (dez/30)", "da meta base para hoje", "Marcos", "Próximo marco", "Ano a ano", "Composição hoje", "Alocação: hoje e ideal",
            "Segurança", "Quanto rende hoje", "Rendimentos no futuro", "Rentabilidade da carteira por ano")
        val vistas = mutableSetOf<String>()
        registar(marcas, vistas)
        // O topo: o total e, em três colunas, o ano, desde o início e o ritmo.
        listOf("Em 2026", "+24,2%", "Desde set/22", "×4,5", "Por mês", Formatos.eurSinal(543.0)).forEach { esperar(it) }
        foto("11-patrimonio")
        // Em cada vista: 0 topo, 1 seletor e, a partir do 2, os cartões.
        val sitios = listOf(
            "Evolução" to 5, "Evolução" to 2, "Plano" to 2, "Plano" to 3, "Evolução" to 3,
            "Ativos" to 2, "Ativos" to 3, "Rendimento" to 3, "Rendimento" to 4, "Evolução" to 4,
        )
        for (k in 1..10) {
            val (vista, indice) = sitios[k - 1]
            verPatrimonio(vista)
            deslizarPara(indice)
            registar(marcas, vistas)
            when (k) {
                1 -> foto("11b-patrimonio-registo")
                2 -> {
                    foto("11c-patrimonio-grafico")
                    // O mês corrente: quanto mudou e a meta de hoje, a mesma do «Face ao plano».
                    esperar("Novembro de 2026, até agora")
                    esperar("${Formatos.eurSinal(771.0)} no mês")
                    esperar("${Formatos.eur(139.0, 0)} acima da meta base para hoje")
                    esperar("Quanto mudou em cada mês")
                    esperar("em média ${Formatos.eurSinal(543.0)} por mês")
                    // Tocar numa barra escolhe esse mês no gráfico.
                    tocarMes("Março de 2026")
                    esperar("Março de 2026")
                    foto("11c2-patrimonio-mes-escolhido")
                    tocar("Até 2030")
                    foto("11d-patrimonio-ate-2030")
                }
                3 -> foto("11e-patrimonio-plano")
                4 -> foto("11f-patrimonio-marcos")
                5 -> {
                    foto("11g-patrimonio-anos")
                    esperar("Ver os 5 anos")
                }
                6 -> foto("11h-patrimonio-composicao")
                7 -> {
                    esperar("faltam ${Formatos.eur(2_837.0, 0)} para o ideal")
                    foto("11h2-patrimonio-alocacao")
                    tocar("PPR ▾")
                    esperar("Reforço só no fim do ano.")
                    // A reserva (cash e certificados, 34,3%) acima do mínimo e a queda num crash como o de 2008 (−27%)
                    // dentro da que aceitas (−40%).
                    deslizarPara(4)
                    registar(marcas, vistas)
                    esperar("Dentro dos teus limites.")
                    esperar("Reserva (cash e certificados)")
                    esperar("34,3% · mínimo 20%")
                    esperar("−27,0% · aceitas −40%")
                    foto("11h3-patrimonio-seguranca")
                }
                8 -> {
                    foto("11i-patrimonio-rendimentos")
                    // O líquido primeiro, como em «Rendimentos no futuro»; o bruto por baixo.
                    esperar("${Formatos.eur(35.0, 0)} por mês")
                    esperar("Depois de 28% de IRS · ${Formatos.eur(415.0, 0)} por ano")
                    esperar("Bruto: ${Formatos.eur(48.0, 0)} por mês · ${Formatos.eur(577.0, 0)} por ano · ${Formatos.eur(1.58, 2)} por dia · 1,8% do património")
                    // Os ETFs estão a 0% na folha: contam pelo que o EMRG pagou nos últimos 12 meses.
                    esperar("ETFs 61")
                    esperar("pagos em 12 meses")
                    esperar("Certificados de Aforro 180")
                    esperar("351")
                    esperar("De onde vem, por ano (bruto)")
                }
                9 -> {
                    foto("11j-patrimonio-futuro")
                    // Por omissão, o dinheiro novo vai todo para o ETF global, que não paga dividendos.
                    esperar("euros de hoje · depois de 28% de IRS · dinheiro novo no ETF global")
                    esperar("Depois de 28% de IRS. Bruto: ")
                    tocarDescricao("Explicação: Rendimentos no futuro")
                    esperar("o dinheiro novo vai todo para o ETF global de acumulação, que não paga dividendos")
                    fecharDica("Mediana de")
                    // Os pressupostos só abrem quando se pedem.
                    assertTrue(
                        "as escolhas estão fechadas",
                        compose.onAllNodes(hasText("Com 28%")).fetchSemanticsNodes().isEmpty(),
                    )
                    // Pelas metas, com as contas de sempre.
                    rolarEtocar("Mudar")
                    foto("11j0-patrimonio-futuro-dinheiro-novo")
                    rolarEtocar("Pelas metas")
                    esperar("depois de 28% de IRS · dinheiro novo pelas metas")
                    // Monte Carlo (2 000 simulações) com o teu reforço real (446 €, a média dos últimos 12 meses
                    // fechados), a taxa base do plano (6,5%), a volatilidade da carteira (14,3%), euros de hoje e
                    // depois dos 28% de IRS. Primeiro a resposta: daqui a 10 anos, 1 124 € por ano.
                    esperar("Daqui a 10 anos, em 2036")
                    esperar("${Formatos.eur(94.0, 0)} por mês")
                    esperar("${Formatos.eur(1_124.0, 0)} por ano · 2,7 vezes os ${Formatos.eur(35.0, 0)} de hoje")
                    esperar("Mercados maus")
                    esperar("Quando chegas a")
                    esperar("${Formatos.eur(446.0, 0)} por mês · euros de hoje · depois de 28% de IRS")
                    // Tocar num ano muda a resposta toda.
                    rolarEtocar("30 anos")
                    esperar("Daqui a 30 anos, em 2056")
                    esperar("${Formatos.eur(3_405.0, 0)} por ano")
                    esperar(Formatos.eur(326_220.0, 0))
                    esperar("${Formatos.eur(951.0, 0)} a ${Formatos.eur(1_087.0, 0)} por mês")
                    foto("11j2-patrimonio-futuro-30-anos")
                    // O ⓘ do título: o método, o intervalo e os pressupostos que vêm da folha.
                    rolarAte(hasContentDescription("Explicação: Rendimentos no futuro"))
                    tocarDescricao("Explicação: Rendimentos no futuro")
                    esperar("Mediana de ${Formatos.numero(2_000.0, 0)} simulações de mercado")
                    esperar("com volatilidade de 14,3%, a da tua carteira")
                    esperar("O que já tens rende 1,8%")
                    esperar("o dinheiro novo rende 1,3% (as tuas metas: 65% em ações")
                    esperar("IRS: com 28%")
                    fotoDaDica("11l-patrimonio-futuro-dica")
                    fecharDica("Mediana de")
                    esperar("Investes ${Formatos.eur(446.0, 0)}/mês (plano ${Formatos.eur(400.0, 0)}) · a carteira rendeu 8,3%/ano (plano 6,5%)")
                    foto("11k2-patrimonio-futuro-pressupostos")
                    // O ⓘ da tua evolução: porque a projeção usa a taxa do plano.
                    rolarAte(hasContentDescription("Explicação: A tua evolução"))
                    tocarDescricao("Explicação: A tua evolução")
                    esperar("11,2% nos últimos 12 meses")
                    esperar("A projeção usa os 6,5% do plano e não o teu passado")
                    fotoDaDica("11m-patrimonio-tua-evolucao-dica")
                    fecharDica("Investes: a média")
                    // Em euros de 2056: 6 168 €; com o reforço do plano (400 €), 5 709 €; em euros de hoje, 3 152 €.
                    rolarEtocar("Euros desse ano")
                    esperar("${Formatos.eur(6_168.0, 0)} por ano")
                    rolarEtocar("Plano ${Formatos.eur(400.0, 0)}")
                    esperar("${Formatos.eur(5_709.0, 0)} por ano")
                    foto("11k-patrimonio-futuro-plano-nominal")
                    rolarEtocar("Euros de hoje")
                    esperar("${Formatos.eur(3_152.0, 0)} por ano")
                    rolarEtocar("O teu ${Formatos.eur(446.0, 0)}")
                    esperar("${Formatos.eur(3_405.0, 0)} por ano")
                    // Sem IRS: tudo bruto e os dividendos reinvestidos por inteiro (5 181 € em 2056, 432 €/mês, mais
                    // património); o «Quanto rende hoje» deixa de mostrar o líquido.
                    rolarEtocar("Sem")
                    esperar("${Formatos.eur(5_181.0, 0)} por ano")
                    esperar("${Formatos.eur(432.0, 0)} por mês")
                    esperar(Formatos.eur(354_837.0, 0))
                    esperar("euros de hoje · sem IRS")
                    assertTrue(
                        "sem IRS, nada \"depois de 28%\"",
                        compose.onAllNodes(hasText("Depois de 28% de IRS", substring = true)).fetchSemanticsNodes().isEmpty(),
                    )
                    foto("11n-patrimonio-futuro-sem-irs")
                    // A escolha fica guardada no telemóvel; volta-se a ligar no mesmo sítio.
                    rolarEtocar("Com 28%")
                    esperar("${Formatos.eur(3_405.0, 0)} por ano")
                }
                10 -> {
                    // De 1 de janeiro a 31 de dezembro, do ano corrente para trás: a percentagem da folha e o que deu.
                    listOf(
                        "2026", "jan–16/11", "+5,4%", Formatos.eurSinal(166.0), "2023", "+10,6%", Formatos.eurSinal(-1_932.0), "2022", "out–dez", "−5,0%",
                        "Por ano, desde set/2022", "+6,6%", "Ganho desde set/2022", Formatos.eurSinal(-3_575.0),
                    ).forEach { esperar(it) }
                    assertTrue(
                        "os anos inteiros não levam período",
                        compose.onAllNodes(hasText("jan–dez", substring = true)).fetchSemanticsNodes().isEmpty(),
                    )
                    foto("11o-patrimonio-rentabilidade-anual")
                    tocarDescricao("Explicação: Rentabilidade da carteira por ano")
                    esperar("conta também o que o dólar subiu ou desceu")
                    fotoDaDica("11p-patrimonio-rentabilidade-anual-dica")
                    fecharDica("conta também o que o dólar")
                    // Em dólares, com as contas da folha; a escolha é a mesma do ecrã Objetivos.
                    tocar("Em dólares")
                    esperar(Formatos.usdSinal(1_357.0))
                    esperar("+11,0%")
                    foto("11q-patrimonio-rentabilidade-anual-dolares")
                    tocar("Só ações")
                    esperar("S&P 500 por ano")
                    foto("11r-patrimonio-rentabilidade-so-acoes")
                    tocar("Carteira toda")
                    assertEquals("Em dólares", vm.estado.value.prefs.moedaObjetivos)
                    tocar("Comparar")
                    esperar("Onde me situo")
                    assertEquals(Ecra.Objetivos, vm.estado.value.ecra)
                    tocarDescricao("Voltar")
                    tocar("Em euros")
                    esperar(Formatos.eurSinal(166.0))
                }
            }
        }
        assertEquals(marcas.toSet(), vistas)
    }

    /**
     * Desempenho: só as ações, só os ETFs e a carteira toda, cada um contra o mesmo dinheiro no S&P 500 e no mundo; por
     * camada; as obrigações contra o dinheiro sem risco; e, na carteira, o mês a mês, o risco e os objetivos da folha.
     */
    @Test
    fun separadorDesempenho() {
        abrir()
        esperar("Ações hoje")
        tocarSeparador("Desempenho")
        // Só as ações: 13 (10 que tens e 3 vendidas), com os dividendos sem empresa da tabela mensal.
        esperar("Só ações")
        esperar("10 que tens · 3 já vendidas")
        esperar("Lucro ${Formatos.eurSinal(4_967.0)} (+38,8%)")
        esperar("${Formatos.eur(1_119.0, 0)} à frente do S&P 500 (9,1%)")
        esperar("Por ano (TIR)")
        esperar("17,3%")
        // Contra o mundo vem da tab Validação S&P 500.
        esperar("Contra o mundo (VWCE)")
        esperar(Formatos.eurSinal(663.0))
        esperar("à frente 5,2%")
        foto("15-desempenho-acoes")
        // Itens: 0 partes, 1 resposta, 2 mosaicos, 3 por camada, 4 das que tens, 5 mês a mês, 6 cada posição, 7 vendas.
        deslizarPara(3)
        esperar("Contra o S&P 500, por camada")
        esperar("Core A · 3 ▾")
        esperar("Dividendos sem empresa")
        esperar(Formatos.eurSinal(2_323.0))
        foto("15b-desempenho-camadas")
        // Tocar numa camada mostra as posições dela.
        tocar("Core A · 3 ▾")
        esperar("Core A · 3 ▴")
        esperar("ALFA")
        foto("15c-desempenho-core-a")
        deslizarPara(4)
        esperar("Das ações que tens")
        esperar("Mais à frente")
        foto("15d-desempenho-das-que-tens")
        // As ações sozinhas mês a mês (tab Ações Histórico): o gráfico contra o S&P 500 e o risco ao lado do da carteira.
        deslizarPara(5)
        esperar("Mês a mês, só ações")
        esperar("Maior queda")
        esperar("Volatilidade por ano")
        esperar("Beta vs S&P 500")
        foto("15e-desempenho-mes-a-mes")
        tocar("YTD")
        esperar("Desde o fim de 2025, as ações estão")
        foto("15f-desempenho-mes-a-mes-ytd")
        deslizarPara(6)
        esperar("4 de 13 ações à frente do VUAA")
        esperar("Vendas e mais-valias")
        foto("15g-desempenho-entradas")

        // Só os ETFs: as obrigações contra os certificados e depósitos que tens.
        deslizarPara(0)
        tocarFiltro("ETFs")
        esperar("Só ETFs")
        esperar("3 que tens · 0 já vendidos")
        esperar("${Formatos.eur(937.0, 0)} atrás do S&P 500 (14,7%)")
        esperar(Formatos.eurSinal(-898.0))
        foto("16-desempenho-etfs")
        // Itens: 0 partes, 1 resposta, 2 mosaicos, 3 por tipo, 4 obrigações, 5 cada posição, 6 vendas.
        deslizarPara(3)
        esperar("ETFs de obrigações · 2")
        deslizarPara(4)
        esperar("Obrigações contra o dinheiro sem risco")
        esperar("OBRG, EMRG")
        esperar("Certificado de Aforro")
        esperar("Depósito a prazo")
        esperar("As obrigações renderam menos do que todos.")
        foto("16b-desempenho-obrigacoes")

        // A carteira toda e o que era a Evolução › Carteira: o mês a mês, o risco, os objetivos e os movimentos.
        deslizarPara(0)
        tocarFiltro("Carteira")
        esperar("Carteira toda (ações e ETFs)")
        esperar("${Formatos.eur(182.0, 0)} à frente do S&P 500 (1,0%)")
        foto("17-desempenho-carteira")
        val marcas = listOf("Contra o S&P 500, por parte", "Mês a mês contra o S&P 500", "Últimos 12 meses", "Objetivos e onde me situo",
            "Risco e indicadores da folha", "Últimos movimentos")
        val vistas = mutableSetOf<String>()
        // Itens: 0 partes, 1 resposta, 2 mosaicos, 3 por parte, 4 cada posição, 5 vendas, 6 mês a mês, 7 risco,
        // 8 objetivos (abre o ecrã Objetivos), 9 indicadores, 10 movimentos.
        for (k in 3..10) {
            deslizarPara(k)
            registar(marcas, vistas)
            when (k) {
                6 -> foto("17b-desempenho-mes-a-mes")
                8 -> foto("17c-desempenho-objetivos")
                10 -> foto("17d-desempenho-indicadores")
            }
        }
        assertEquals(marcas.toSet(), vistas)
        // YTD, como no Google Finance: este ano a partir de 0%, sem contar o dinheiro que entrou ou saiu.
        deslizarPara(6)
        tocar("YTD")
        esperar("novembro de 2026 (até agora)")
        esperar("Desde o fim de 2025: a carteira está")
        esperar("atrás do S&P 500")
        foto("17e-desempenho-ytd")
        tocar("Tudo")
        esperar("Sobre o que investiste")
        // A parte escolhida fica ao mudar de separador (e a lista onde estava: volta-se ao topo).
        tocarSeparador("Hoje")
        tocarSeparador("Desempenho")
        deslizarPara(0)
        esperar("Carteira toda (ações e ETFs)")
    }

    /** Carteira, vista Pesos: o peso de cada uma numa barra, o alvo ao lado; a escolha fica guardada. */
    @Test
    fun pesosDasPosicoes() {
        abrir()
        esperar("Ações hoje")
        tocarSeparador("Carteira")
        esperar("ALFA")
        tocar("Pesos")
        // A concentração: o ETF MUND e as quatro maiores ações; as dez maiores.
        esperar("As 5 maiores: 55,0%")
        esperar("as 10 maiores: 89,1%")
        // A JADE (10,0%, acima do máximo de 10%) e a ALFA com o alvo ao lado.
        esperar("10,0%")
        esperar("alvo 9,0%")
        foto("02c-carteira-pesos")
        assertEquals("Pesos", app.getSharedPreferences("carteira", Context.MODE_PRIVATE).getString("vista_posicoes", null))
        // Fica escolhida ao voltar ao separador.
        tocarSeparador("Hoje")
        tocarSeparador("Carteira")
        esperar("As 5 maiores")
        // Tocar numa linha abre a posição (procura-se: a BORE fica por baixo da barra dos separadores).
        abrirPosicao("BORE")
        esperar("Quando comprar e vender")
        tocarDescricao("Voltar")
        compose.onAllNodes(hasSetTextAction())[0].performTextReplacement("")
        assentar()
        esperar("As 5 maiores")
        // As camadas e os setores (o que era a Alocação do Início).
        deslizarPara(1)
        tocar("Camadas")
        esperar("Por camada")
        esperar("Core A · 3/5")
        foto("02f-carteira-camadas")
        deslizarPara(3)
        esperar("acima do limite.")
        foto("02g-carteira-setores")
        assertEquals("Camadas", app.getSharedPreferences("carteira", Context.MODE_PRIVATE).getString("vista_posicoes", null))
        deslizarPara(1)
        tocarFiltro("Lista")
        esperar("peso 18,3%")
        assertEquals("Lista", app.getSharedPreferences("carteira", Context.MODE_PRIVATE).getString("vista_posicoes", null))
        // O topo resume as ações e os ETFs; tocar abre o Desempenho.
        deslizarPara(0)
        esperar("vs S&P 500")
        tocar("Ações")
        esperar("Só ações")
    }

    /**
     * Vista Pesos nas três bases: só as ações (os ETFs saem; os pesos, alvos e máximos sobem pelo mesmo fator),
     * ações + ETFs (a base das regras) e o património todo, com o resto no fim. A base fica guardada.
     */
    @Test
    fun pesosNasTresBases() {
        abrir()
        esperar("Ações hoje")
        tocarSeparador("Carteira")
        esperar("ALFA")
        tocar("Pesos")
        // Por omissão, a base das regras: ações + ETFs, como antes.
        esperar("Ações 70,1% · ETFs 29,9%")
        esperar("As 5 maiores: 55,0% · as 10 maiores: 89,1% da carteira")
        // Só as ações: o alvo de 9% da carteira da ALFA passa a 12,8% das ações.
        // O 1.º "Ações" é o cartão do topo; a base é o 2.º.
        compose.onAllNodes(hasText("Ações") and hasClickAction())[1].performClick()
        assentar()
        esperar("Core A 41,0% · Core B 32,6% · Satélite 24,9% · Residual 1,5%")
        esperar("As 5 maiores: 63,3% das ações")
        esperar("10 posições")
        esperar("100,0% das ações")
        esperar("alvo 12,8%")
        assertTrue("os ETFs saem da base Ações", compose.onAllNodes(hasText("MUND")).fetchSemanticsNodes().isEmpty())
        foto("02d-carteira-pesos-acoes")
        val preferencias = app.getSharedPreferences("carteira", Context.MODE_PRIVATE)
        assertEquals("Ações", preferencias.getString("base_pesos", null))
        // Tudo: o património inteiro; o resto (certificados, PPR, depósito) no fim, sem barra.
        tocar("Tudo")
        esperar("Ações 39,4% · ETFs 16,8% · resto do património 43,9%")
        esperar("As 5 maiores: 30,9% · as 10 maiores: 50,0% do património")
        esperar("Resto do património")
        esperar("Certificados de Aforro")
        esperar("23,0%")
        // Itens: 0 resumo, 1 ver, 2 procura, 3 filtros, 4 base e ordem, 5 pesos.
        deslizarPara(5)
        foto("02e-carteira-pesos-tudo")
        assertEquals("Tudo", preferencias.getString("base_pesos", null))
        // Fica escolhida ao voltar ao separador.
        tocarSeparador("Hoje")
        tocarSeparador("Carteira")
        esperar("Resto do património")
        // A Lista continua com o peso na carteira (o MUND, um ETF, pesa 18,3%). Volta ao topo antes de tocar:
        // com a lista deslizada, o seletor fica por baixo da barra de cima e o toque não lhe chega.
        deslizarPara(0)
        tocar("Lista")
        esperar("peso 18,3%")
        tocar("Pesos")
        tocar("Ações + ETFs")
        esperar("As 5 maiores: 55,0%")
        assertEquals("Ações + ETFs", preferencias.getString("base_pesos", null))
    }

    @Test
    fun atualizaOPatrimonioDoMes() {
        val fonte = abrir()
        esperar("Ações hoje")
        tocarSeparador("Património")
        deslizarPara(5)
        esperar("Novembro de 2026: por gravar")
        tocar("Registo na folha")
        esperar("Gravar na folha")
        foto("13-atualizar-patrimonio")
        // Novembro ainda não está na folha: o campo vem com o valor de agora.
        assertTrue(compose.onAllNodes(hasText("31894,41")).fetchSemanticsNodes().isNotEmpty())
        tocar("Gravar na folha")
        val pedido = fonte.ultimoPedido!!
        assertEquals("patrimonio", pedido.getString("acao"))
        assertEquals("2026-11", pedido.getString("mes"))
        assertEquals(31_894.41, pedido.getDouble("valor"), 1e-6)
        // Outubro já tem valor na folha: o campo mostra-o para o corrigir.
        deslizarPara(5)
        tocar("Registo na folha")
        tocar("out/26")
        esperar("31123,37")
        foto("13b-atualizar-outubro")
    }

    /** A amostra com os saldos da ponte v12: duas contas, um certificado e uma conta repartida, tudo inventado. */
    private fun comSaldos(): String {
        val raiz = JSONObject(amostra).put("versaoPonte", 12)
        fun saldo(grupo: String?, nome: String, valor: Double, investido: Double, taxa: Double, ligado: Boolean = false, livre: Boolean = true) =
            JSONObject().put("grupo", grupo ?: JSONObject.NULL).put("nome", nome).put("valorEur", valor).put("investidoEur", investido)
                .put("taxa", taxa).put("valorEditavel", livre).put("ligado", ligado)
                .put("investidoEditavel", livre && !ligado).put("taxaEditavel", livre)
        val saldos = org.json.JSONArray()
            .put(saldo(null, "Ações", 12_550.76, 10_164.34, 0.021, livre = false))
            .put(saldo(null, "ETFs", 5_343.65, 4_543.0, 0.0, livre = false))
            .put(saldo(null, "Certificado de Aforro (exemplo)", 7_350.0, 6_900.0, 0.025))
            .put(saldo(null, "PPR (exemplo)", 3_050.0, 2_800.0, 0.0))
            .put(saldo(null, "Conta mista (exemplo)", 3_600.0, 3_600.0, 0.02, livre = false))
            .put(saldo("CONTA MISTA", "Cripto (exemplo)", 600.0, 500.0, 0.0))
            .put(saldo("CONTA MISTA", "Dinheiro por investir", 3_000.0, 3_000.0, 0.02, ligado = true))
        fun tipos(vararg v: Pair<String, Double>) =
            org.json.JSONArray(v.map { (t, x) -> JSONObject().put("tipo", t).put("valorEur", x).put("investidoEur", x) })
        val agora = tipos("Ações (Carteira)" to 12_550.76, "ETFs (Carteira)" to 5_343.65, "Certificados" to 7_350.0, "PPR" to 3_050.0, "Cripto" to 600.0, "Contas" to 3_000.0)
        val outubro = tipos("Ações (Carteira)" to 12_100.0, "ETFs (Carteira)" to 5_200.0, "Certificados" to 7_335.0, "PPR" to 3_050.0, "Cripto" to 638.37, "Contas" to 2_800.0)
        raiz.getJSONObject("dados").put("saldos", saldos)
            .put("patrimonioPorTipo", JSONObject().put("totalEur", 31_894.41).put("tipos", agora))
            .put("fechos", org.json.JSONArray().put(JSONObject().put("mes", "2026-10").put("tipos", outubro)))
        return raiz.toString()
    }

    /** Edita os saldos e fecha o mês com eles; só vai para a ponte o que mudou, com o valor que lá estava. */
    @Test
    fun editaOsSaldosEFechaOMes() {
        val fonte = abrir(dados = comSaldos())
        esperar("Ações hoje")
        tocarDescricao("Registar")
        tocar("Saldos e fecho do mês")
        esperar("Património com estes saldos")
        esperar(Formatos.eur(31_894.41, 2))
        esperar("Conta Mista")
        foto("13c-fechar-mes")
        compose.onNodeWithText("Rende/ano").performSemanticsAction(SemanticsActions.OnClick)
        esperar("≈ ${Formatos.eur(12_550.76 * 0.021, 0)} por ano em dividendos")
        esperar("≈ ${Formatos.eur(7_350.0 * 0.025, 0)} por ano em juros")
        foto("13c2-fechar-mes-rende")
        compose.onNodeWithText("Valor atual").performSemanticsAction(SemanticsActions.OnClick)
        esperar(Formatos.eur(12_550.76, 2))
        // Outubro já tem valor na folha: vê-se, mas não se pode fechar com os saldos de hoje.
        esperar("Outubro de 2026 · já fechado")
        assertTrue(compose.onAllNodes(hasText("out/26")).fetchSemanticsNodes().isEmpty())
        escrever("Valor atual: Certificado de Aforro (exemplo)", "7400,50")
        escrever("Valor atual: Dinheiro por investir", "2900")
        esperar("antes " + Formatos.eur(7_350.0, 2))
        esperar(Formatos.eur(31_844.91, 2))
        foto("13d-fechar-mes-mudado")
        // Um texto que não é número não deixa gravar.
        escrever("Valor atual: PPR (exemplo)", "abc")
        esperar("Há um valor inválido.")
        compose.onNodeWithText("Guardar só os saldos").assertIsNotEnabled()
        escrever("Valor atual: PPR (exemplo)", "3050")
        compose.onNodeWithText("Guardar só os saldos").assertIsEnabled()
        // A revisão mostra o antes e o depois, e nada foi gravado até confirmar.
        compose.onNodeWithText("Rever e fechar novembro").performSemanticsAction(SemanticsActions.OnClick)
        esperar("Ainda nada foi gravado.")
        esperar("Saldos que mudam")
        esperar(Formatos.eurSinal(50.5, 2))
        esperar("Ficam na mesma")
        foto("13e-fechar-mes-revisao")
        assertNull(fonte.ultimoPedido)
        // Voltar a editar mantém o que escreveste.
        compose.onNodeWithText("Voltar a editar").performSemanticsAction(SemanticsActions.OnClick)
        esperar("Guardar só os saldos")
        esperar(Formatos.eur(31_844.91, 2))
        compose.onNodeWithText("Rever e fechar novembro").performSemanticsAction(SemanticsActions.OnClick)
        esperar("Ainda nada foi gravado.")
        compose.onNodeWithText("Confirmar e fechar novembro").performSemanticsAction(SemanticsActions.OnClick)
        esperarQue("o fecho não foi enviado") { fonte.ultimoPedido != null }
        val pedido = fonte.ultimoPedido!!
        assertEquals("fecharMes", pedido.getString("acao"))
        assertEquals("2026-11", pedido.getString("mes"))
        val mudancas = pedido.getJSONArray("alteracoes")
        assertEquals(2, mudancas.length())
        assertEquals(7_350.0, mudancas.getJSONObject(0).getDouble("antes"), 1e-9)
        assertEquals(7_400.5, mudancas.getJSONObject(0).getDouble("depois"), 1e-9)
        assertEquals("CONTA MISTA", mudancas.getJSONObject(1).getString("grupo"))
        assertEquals("valor", mudancas.getJSONObject(1).getString("campo"))
    }

    /** Se o mês anterior ficou por fechar, ainda se pode escolher. */
    @Test
    fun oMesAnteriorPorFecharPodeSerEscolhido() {
        val raiz = JSONObject(comSaldos())
        val evolucao = raiz.getJSONObject("dados").getJSONArray("evolucao")
        (0 until evolucao.length()).map { evolucao.getJSONObject(it) }.first { it.getString("mes") == "2026-10" }.put("netWorthFolhaEur", JSONObject.NULL)
        val fonte = abrir(dados = raiz.toString())
        esperar("Ações hoje")
        tocarDescricao("Registar")
        tocar("Saldos e fecho do mês")
        esperar("Património com estes saldos")
        compose.onNodeWithText("out/26").performSemanticsAction(SemanticsActions.OnClick)
        esperar("Rever e fechar outubro")
        compose.onNodeWithText("Rever e fechar outubro").performSemanticsAction(SemanticsActions.OnClick)
        esperar("Confirmar e fechar outubro")
        compose.onNodeWithText("Confirmar e fechar outubro").performSemanticsAction(SemanticsActions.OnClick)
        esperarQue("o fecho não foi enviado") { fonte.ultimoPedido != null }
        assertEquals("2026-10", fonte.ultimoPedido!!.getString("mes"))
    }

    /** Com os fechos do mês (ponte v12), a Evolução diz o que mudou em cada tipo de ativo desde o último. */
    @Test
    fun oQueMudouDesdeOUltimoFecho() {
        abrir(dados = comSaldos())
        esperar("Ações hoje")
        tocarSeparador("Património")
        verPatrimonio("Evolução")
        deslizarPara(3)
        esperar("O que mudou")
        esperar("Desde o fecho de outubro de 2026, até agora")
        esperar(Formatos.eurSinal(450.76, 0))
        esperar("Sem mudança: PPR.")
        esperar(Formatos.eurSinal(771.04, 0))
        foto("13f-o-que-mudou")
        // Com os saldos na app, a linha "Registo na folha" deixa de fazer falta.
        deslizarPara(5)
        assertTrue(compose.onAllNodes(hasText("Registo na folha")).fetchSemanticsNodes().isEmpty())
    }

    /** Todo o dinheiro ganho e perdido: por ativo, com o detalhe a um toque, e por origem; as duas somas batem certo. */
    @Test
    fun ganhosEPerdas() {
        abrir(dados = comSaldos())
        esperar("Ações hoje")
        tocarSeparador("Património")
        verPatrimonio("Rendimento")
        deslizarPara(2)
        esperar("Ganhos e perdas até agora")
        foto("13g-ganhos")
        tocar("Ações")
        esperar("Puseste ao todo")
        foto("13h-ganhos-acoes")
        tocar("Por origem")
        esperar("Já realizado")
        esperar("Ainda muda com o mercado")
        foto("13i-ganhos-origem")
        val g = Ganhos.de(vm.estado.value.dados!!)!!
        val vendas = g.partesDe(OrigemGanho.VENDAS)
        assertEquals(setOf("Ações", "ETFs"), vendas.map { it.first }.toSet())
        assertEquals(g.porOrigem.first { it.first == OrigemGanho.VENDAS }.second, vendas.sumOf { it.second }, 0.01)
        assertEquals(g.totalEur, g.soGanhosEur + g.soPerdasEur, 0.01)
        // O certificado: 7350 − 6900; a conta repartida entra pelas partes (100 de cripto), não pelo total.
        assertEquals(450.0, g.grupos.first { it.nome.startsWith("Certificados") }.totalEur, 1e-9)
        assertEquals(100.0, g.grupos.first { it.nome == "Cripto" }.totalEur, 1e-9)
        assertTrue(g.grupos.none { "mista" in it.nome })
        assertEquals(listOf("Dinheiro por investir"), g.semRegisto)
    }

    private fun escrever(descricao: String, texto: String) {
        compose.onNodeWithContentDescription(descricao).performTextReplacement(texto)
        repeat(5) { compose.mainClock.advanceTimeByFrame() }
        compose.waitForIdle()
    }

    @Test
    fun modoPrivadoEscondeOsValores() {
        abrir()
        esperar("Ações hoje")
        val total = compose.onAllNodes(hasText("€", substring = true)).fetchSemanticsNodes().size
        tocarDescricao("Esconder valores")
        assertTrue(Formatos.privado)
        esperar("•••")
        // Nenhum valor em euros fica à vista (só os escondidos), no Hoje e no Desempenho.
        semValoresAVista()
        assertTrue(total > 0)
        foto("14-privado-hoje")
        tocarSeparador("Desempenho")
        esperar("Só ações")
        semValoresAVista()
        foto("14b-privado-desempenho")
        tocarSeparador("Património")
        esperar("Património total")
        foto("14c-privado-patrimonio")
        tocarSeparador("Carteira")
        esperar("ALFA")
        foto("14d-privado-carteira")
        // Volta a mostrar e fica guardado.
        tocarDescricao("Mostrar valores")
        assertTrue(!Formatos.privado)
        esperar("ALFA")
    }

    /** Vendas (ponte v4): a rentabilidade total na lista e no detalhe, e o ecrã das vendas e posições fechadas. */
    @Test
    fun vendasERentabilidade() {
        abrir()
        esperar("Ações hoje")
        tocarSeparador("Carteira")
        esperar("ALFA")
        foto("07-carteira")
        // A JADE já está de borla: aparece, só informativo, no detalhe e na opção das Vendas.
        abrirPosicao("JADE")
        esperar("Quando comprar e vender")
        // Itens do detalhe: 0 cabeçalho, 1 botões, 2 comprar e vender, 3 a tua posição, 4 rentabilidade total.
        deslizarPara(4)
        esperar("Rentabilidade total")
        esperar("🎁 de borla")
        foto("07b-posicao-de-borla")
        tocarDescricao("Voltar")
        abrirPosicao("ALFA")
        esperar("Quando comprar e vender")
        deslizarPara(4)
        esperar("Pago pelo lucro")
        esperar("Recebeste nas vendas")
        esperar("Mais-valias das vendas")
        foto("07b2-posicao-rentabilidade")
        tocarDescricao("Voltar")
        // As vendas estão no Desempenho (itens das ações: … 6 cada posição, 7 vendas).
        tocarSeparador("Desempenho")
        deslizarPara(7)
        tocar("Vendas e mais-valias")
        esperar("Mais-valias em 2026")
        foto("07c-vendas")
        // Itens: 0 opções (Vendas / De borla), 1 mais-valias, 2 por ano, 3 filtros dos anos.
        deslizarPara(3)
        tocar("2025")
        esperar("MARE")
        foto("07d-vendas-2025")
        tocar("Todas")
        val marcas = listOf(
            "Mais-valias por ano", "Posições fechadas", "ZETA", "MARE", "NORA", "Vendeste bem", "Devias ter mantido",
            "hoje davam lucro", "continuavam em prejuízo", "Vendeste por", "Hoje valeriam",
        )
        val vistas = mutableSetOf<String>()
        for (k in 0 until 30) {
            try {
                compose.onNode(hasScrollToIndexAction()).performScrollToIndex(k)
            } catch (e: IllegalArgumentException) {
                break // passou do último item
            }
            assentar()
            marcas.filterTo(vistas) { compose.onAllNodes(hasText(it, substring = true)).fetchSemanticsNodes().isNotEmpty() }
            foto("07e-vendas-${k.toString().padStart(2, '0')}")
        }
        assertEquals(marcas.toSet(), vistas)
        // Separadas pelo que dariam hoje se as tivesses mantido (em euros, face ao custo). Itens: 4 texto de ajuda,
        // 5 "davam lucro" (5 empresas: JADE, ALFA, ZETA, BORE e NORA, da que mais dava para a que menos),
        // 11 "continuavam em prejuízo" (2: MARE e OBRG).
        deslizarPara(5)
        esperar("Se as tivesses mantido, hoje davam lucro")
        esperar("5 empresas, somadas:")
        esperar("JADE")
        foto("07e3-vendas-davam-lucro")
        deslizarPara(11)
        esperar("Se as tivesses mantido, continuavam em prejuízo")
        esperar("2 empresas, somadas:")
        esperar("MARE")
        foto("07e4-vendas-em-prejuizo")
        // Sem tickers repetidos: a NORA, vendida duas vezes, é uma linha só, com o preço médio e as duas juntas.
        deslizarPara(10)
        esperar("2 vendas · última 12/08/2026")
        esperar("(preço médio)")
        assertEquals(1, compose.onAllNodes(hasText("▾ Ver as 2 vendas")).fetchSemanticsNodes().size)
        tocar("▾ Ver as 2 vendas")
        esperar("12/08/2026 · 3 × ")
        esperar("30/06/2025 · 3 × ")
        foto("07e2-vendas-nora-juntas")
        tocar("▴ Esconder as vendas")
        // Num ano só, a NORA tem uma venda: sem "Ver as vendas".
        deslizarPara(3)
        tocar("2025")
        esperar("NORA")
        assertEquals(0, compose.onAllNodes(hasText("▾ Ver as", substring = true)).fetchSemanticsNodes().size)
        tocar("Todas")
        // A opção "De borla": que posições já se pagaram e quanto falta às outras.
        deslizarPara(0)
        tocar("🎁 De borla")
        esperar("1 posição já está de borla")
        esperar("faltam ")
        foto("07f-de-borla")
        // A regra está no ⓘ do título. Só conta o lucro: a ALFA vendeu 997 €, mas o lucro (mais-valias e
        // dividendos) paga só uma parte das que tem.
        tocarDescricao("Explicação: De borla?")
        esperar("Só conta o lucro")
        fotoDaDica("07f2-de-borla-dica")
        fecharDica("Só conta o lucro")
        // Ao tocar numa posição: de onde vem o lucro (vendas e dividendos) e o que ele tem de pagar.
        tocar("ALFA ▾")
        esperar("De onde vem o lucro")
        esperar("Venda de ")
        esperar("o teu dinheiro a voltar")
        esperar("O que tem de pagar")
        esperar("Compra de ")
        esperar("Ainda falta")
        foto("07g-de-borla-alfa")
        // O botão fica abaixo do detalhe aberto, fora do ecrã: toca-se pela ação (deslizar até ele anima e, com o
        // relógio parado, não acaba).
        compose.onAllNodes(hasText("Abrir a ALFA") and hasClickAction()).onFirst().performSemanticsAction(SemanticsActions.OnClick)
        assentar()
        esperar("Quando comprar e vender")
        deslizarPara(4)
        tocar("Pago pelo lucro ▾")
        esperar("De onde vem o lucro")
        esperar("Ainda falta")
        foto("07h-posicao-de-onde-vem")
    }

    /**
     * O ganho de cada posição é só o preço. O lucro com dividendos (o real: o que vale + vendas + dividendos −
     * compras, o Lucro total da Rentabilidade) aparece na lista e numa ordem própria; no detalhe, o ganho + dividendos
     * e, se já vendeste, o lucro total (com vendas e dividendos). Só nas que já receberam dividendos.
     */
    @Test
    fun lucroComDividendos() {
        abrir()
        esperar("Ações hoje")
        tocarSeparador("Carteira")
        esperar("JADE")
        val d = vm.estado.value.dados!!
        val jade = d.historico.de("JADE")!!
        assertTrue(jade.dividendosEur >= 0.5)
        esperar("c/ div. ${Formatos.pctSinal(jade.pctEur)}")
        // O MUND (acumulação) não teve dividendos: sem a linha.
        val textosMund = compose.onAllNodes(hasText("MUND") and hasClickAction() and !hasSetTextAction()).onFirst()
            .fetchSemanticsNode().config.getOrElse(SemanticsProperties.Text) { emptyList() }.map { it.text }
        assertTrue("MUND sem dividendos: $textosMund", textosMund.none { it.startsWith("c/ div.") })
        foto("02h-carteira-com-dividendos")

        // A ordem "Ganho c/ div.": primeiro a que mais deu com os dividendos (sem eles, pelo ganho).
        tocar("Ordenar: Valor ▾")
        fotoDaDica("02i-carteira-ordens")
        tocar("Ganho c/ div.")
        esperar("Ordenar: Ganho c/ div.")
        assertEquals("Ganho c/ div.", app.getSharedPreferences("carteira", Context.MODE_PRIVATE).getString("ordem_posicoes", null))
        val chave = { t: String, ganho: Double? ->
            d.historico.de(t)?.takeIf { it.dividendosEur >= 0.5 }?.pctEur ?: ganho ?: Double.NEGATIVE_INFINITY
        }
        val primeira = (d.posicoes.map { it.ticker to chave(it.ticker, it.ganhoPctEur ?: it.ganhoPct) } +
            d.etfs.map { it.ticker to chave(it.ticker, it.ganhoPct) }).maxBy { it.second }.first
        // Só as linhas já postas no ecrã (a lista compõe a seguinte antes de a mostrar, sem posição).
        val noEcra = (d.posicoes.map { it.ticker } + d.etfs.map { it.ticker }).mapNotNull { t ->
            compose.onAllNodes(hasText(t) and hasClickAction() and !hasSetTextAction()).fetchSemanticsNodes()
                .firstOrNull { it.layoutInfo.isPlaced && it.boundsInRoot.height > 0f }?.let { t to it.boundsInRoot.top }
        }
        assertEquals(primeira, noEcra.minBy { it.second }.first)
        foto("02j-carteira-ordem-com-dividendos")

        // No detalhe, logo a seguir ao ganho em euros e em dólares: o ganho + dividendos e, como a ALFA já teve
        // vendas, o lucro total (com vendas e dividendos), igual ao Lucro total.
        val alfa = d.historico.de("ALFA")!!
        assertTrue(alfa.vendas > 0)
        val pAlfa = d.posicoes.first { it.ticker == "ALFA" }
        val ganhoDiv = Formatos.eurSinal(pAlfa.ganhoEur!! + alfa.dividendosEur)
        val lucro = "${Formatos.eurSinal(alfa.lucroEur)} (${Formatos.pctSinal(alfa.pctEur)})"
        abrirPosicao("ALFA")
        esperar("Quando comprar e vender")
        // Itens do detalhe: 0 cabeçalho, 1 botões, 2 comprar e vender, 3 a tua posição, 4 rentabilidade total.
        deslizarPara(3)
        esperar("Ganho em dólares")
        esperar("Ganho + dividendos")
        esperar(ganhoDiv)
        esperar("de dividendos brutos.")
        esperar("Lucro total (com vendas e dividendos)")
        esperar(lucro)
        esperar("Conta também o que já recebeste nas vendas")
        foto("03c-posicao-lucro-com-dividendos")
        deslizarPara(4)
        esperar("Lucro total")
        esperar(lucro)
        tocarDescricao("Voltar")

        // Nos ETFs também: o EMRG distribui, o MUND não (sem a linha).
        abrirPosicao("EMRG")
        esperar("Peso nos ETF")
        esperar("Ganho + dividendos")
        esperar("de dividendos brutos.")
        foto("03d-etf-lucro-com-dividendos")
        tocarDescricao("Voltar")
        abrirPosicao("MUND")
        esperar("Peso nos ETF")
        assertEquals(0, compose.onAllNodes(hasText("Ganho + dividendos")).fetchSemanticsNodes().size)
    }

    /** Nas Vendas, a procura filtra as vendas, as posições fechadas e a opção De borla, pelo ticker ou pelo nome. */
    @Test
    fun procurarNasVendas() {
        abrir()
        esperar("Ações hoje")
        tocarSeparador("Mais")
        tocar("Vendas")
        esperar("Mais-valias em 2026")
        val procurar = { termo: String ->
            compose.onAllNodes(hasSetTextAction())[0].performTextReplacement(termo)
            assentar()
        }
        // Pelo nome, sem acentos: "farmac" acha a Nora Farmacêutica; os totais de cima saem.
        procurar("farmac")
        esperar("1 empresa com «farmac».")
        esperar("NORA")
        assertEquals(0, compose.onAllNodes(hasText("Mais-valias em 2026")).fetchSemanticsNodes().size)
        assertEquals(0, compose.onAllNodes(hasText("JADE")).fetchSemanticsNodes().size)
        foto("07i-vendas-procura")
        // Uma posição fechada também aparece na procura.
        procurar("zeta")
        esperar("1 empresa com «zeta».")
        esperar("Posições fechadas")
        // Nada: diz que não há.
        procurar("xyzw")
        esperar("Nenhuma venda nem posição fechada com «xyzw».")
        // Na opção De borla, a mesma procura filtra as posições.
        procurar("alfa")
        tocar("🎁 De borla")
        esperar("ALFA ▾")
        assertEquals(0, compose.onAllNodes(hasText("JADE ▾")).fetchSemanticsNodes().size)
        foto("07j-de-borla-procura")
        // O × limpa e volta tudo.
        tocarDescricao("Limpar a procura")
        esperar("JADE ▾")
        tocar("Vendas")
        esperar("Mais-valias em 2026")
    }

    /**
     * A vista Lucro da Carteira: em lucro sem e com os dividendos, por camada e posição a posição, em três grupos
     * pela resposta. As duas colunas diferem só nos dividendos.
     */
    @Test
    fun lucroSemEComDividendos() {
        abrir()
        esperar("Ações hoje")
        tocarSeparador("Carteira")
        esperar("vs S&P 500")
        tocarFiltro("Lucro")
        esperar("Em lucro sem e com dividendos?")
        val d = vm.estado.value.dados!!
        val lucros = LucroComDividendos.de(d)
        // "Com" é o Lucro total de cada posição; a diferença para "sem" são os dividendos dela.
        lucros.forEach { l ->
            val r = d.historico.de(l.ticker)!!
            assertEquals(l.ticker, r.lucroEur, l.comDividendosEur, 0.01)
            assertEquals(l.ticker, r.dividendosEur, l.comDividendosEur - l.semDividendosEur, 0.01)
        }
        val porTicker = lucros.associateBy { it.ticker }
        assertEquals(EstadoLucro.MESMO_SEM_DIVIDENDOS, porTicker.getValue("JADE").estado)
        assertEquals(EstadoLucro.SO_COM_DIVIDENDOS, porTicker.getValue("CAST").estado)
        assertEquals(EstadoLucro.PREJUIZO, porTicker.getValue("DUNA").estado)
        val sem = lucros.count { it.emLucroSemDividendos }
        val com = lucros.count { it.emLucroComDividendos }
        esperar("Em lucro: $sem de ${lucros.size} sem dividendos · $com de ${lucros.size} com dividendos")
        esperar("Total do que tens")
        esperar("Já vendidas: ")
        foto("02k-carteira-lucro")
        // Os três grupos; a CAST no do meio, com as duas colunas.
        val nMesmo = lucros.count { it.estado == EstadoLucro.MESMO_SEM_DIVIDENDOS }
        val nSo = lucros.count { it.estado == EstadoLucro.SO_COM_DIVIDENDOS }
        val nPrejuizo = lucros.count { it.estado == EstadoLucro.PREJUIZO }
        // Itens: 0 resumo das partes, 1 vistas, 2 procura, 3 filtros, 4 cartão por camada, 5 contagem, 6 grupo 🟢 e
        // as suas linhas, depois o grupo 🟡 e o 🔴 (perto do fim a lista já não sobe mais: basta estarem no ecrã).
        deslizarPara(7 + nMesmo)
        esperar("🟡 Em lucro só com os dividendos · $nSo")
        val cast = porTicker.getValue("CAST")
        esperar(Formatos.eurSinal(cast.semDividendosEur))
        esperar(Formatos.eurSinal(cast.comDividendosEur))
        foto("02l-carteira-lucro-so-com-dividendos")
        deslizarPara(8 + nMesmo + nSo)
        esperar("🔴 Em prejuízo, mesmo com dividendos · $nPrejuizo")
        esperar("DUNA")
        foto("02m-carteira-lucro-prejuizo")
        // Tocar numa posição abre o detalhe.
        compose.onAllNodes(hasText("DUNA") and hasClickAction()).onFirst().performClick()
        assentar()
        assertEquals(Ecra.Posicao("DUNA"), vm.estado.value.ecra)
        tocarDescricao("Voltar")
        // O filtro também vale aqui (o resumo fica com tudo): só os ETFs.
        deslizarPara(3)
        tocarFiltro("ETFs")
        esperar("Em lucro: $sem de ${lucros.size} sem dividendos")
        // A OBRG fica no grupo 🔴, abaixo do resumo: desliza até ela (a lista é curta).
        var achou = false
        for (k in 4 until 30) {
            try {
                compose.onNode(hasScrollToIndexAction()).performScrollToIndex(k)
            } catch (e: IllegalArgumentException) {
                break // passou do último item
            }
            assentar()
            if (compose.onAllNodes(hasText("OBRG")).fetchSemanticsNodes().isNotEmpty()) {
                achou = true
                break
            }
        }
        assertTrue("A OBRG devia aparecer no filtro ETFs", achou)
        assertEquals(0, compose.onAllNodes(hasText("JADE")).fetchSemanticsNodes().size)
        foto("02n-carteira-lucro-etfs")
    }

    @Test
    fun contraOIndiceESimularVenda() {
        abrir()
        esperar("Ações hoje")
        tocarSeparador("Carteira")
        abrirPosicao("ALFA")
        esperar("Quando comprar e vender")
        // Itens do detalhe: 0 cabeçalho, 1 botões, 2 comprar e vender, 3 a tua posição, 4 rentabilidade total, …,
        // simular uma venda (a penúltima) e outros dados.
        deslizarPara(4)
        esperar("Por ano (TIR)")
        esperar("+26,2%")
        esperar("Contra o S&P 500 (VUAA)")
        esperar("O mesmo dinheiro no VUAA")
        esperar("bateste o índice")
        foto("30-rentabilidade-indice")
        // A simulação é o penúltimo cartão: a seguir só há os outros dados.
        deslizarPara(contarItens() - 2)
        esperar("Simular uma venda")
        esperar("Outros dados")
        val altura = { t: String -> compose.onAllNodes(hasText(t)).onFirst().fetchSemanticsNode().boundsInRoot.top }
        assertTrue("simular antes dos outros dados", altura("Simular uma venda") < altura("Outros dados"))
        esperar("Recebes, ao preço de agora")
        esperar("Custo dessas ações (FIFO)")
        esperar("IRS estimado (28%)")
        esperar("Fica para ti")
        foto("30b-simular-1")
        tocar("+")
        esperar("Saldo de mais-valias de 2026")
        foto("30c-simular-2")
        tocar("Tudo")
        foto("30d-simular-tudo")
        tocarDescricao("Voltar")
        // A BORE tem sinal de reduzir: o simulador começa na sugestão da folha (470 € ≈ 4 ações).
        abrirPosicao("BORE")
        esperar("Quando comprar e vender")
        deslizarPara(contarItens() - 2)
        esperar("Sugestão da folha")
        esperar("de 13 ações")
        esperar("Peso na carteira")
        foto("30e-simular-sugestao")
        tocarDescricao("Voltar")
        // A lista de todas, a partir do Desempenho (itens das ações: … 6 cada posição).
        tocarSeparador("Desempenho")
        deslizarPara(6)
        tocar("Cada posição contra o S&P 500")
        esperar("4 de 13 ações à frente do VUAA")
        esperar("Tab Validação S&P 500")
        foto("31-indice")
        val marcas = listOf("JADE", "ALFA", "ILHA", "HORT", "MARE", "vendida")
        val vistas = mutableSetOf<String>()
        for (k in 0 until 20) {
            try {
                compose.onNode(hasScrollToIndexAction()).performScrollToIndex(k)
            } catch (e: IllegalArgumentException) {
                break // passou do último item
            }
            assentar()
            marcas.filterTo(vistas) { compose.onAllNodes(hasText(it, substring = true)).fetchSemanticsNodes().isNotEmpty() }
            foto("31b-indice-${k.toString().padStart(2, '0')}")
        }
        assertEquals(marcas.toSet(), vistas)
        deslizarPara(0)
        tocar("Só as que tens")
        esperar("4 de 10 ações à frente do VUAA")
        foto("31c-indice-tens")
        tocar("ETFs")
        esperar("0 de 3 ETF à frente do VUAA")
        foto("31d-indice-etfs")
    }

    /** Tema escuro (a app segue o do telemóvel): os ecrãs principais, para rever cores e contraste. */
    @Test
    @Config(qualifiers = "+night")
    fun temaEscuro() {
        abrir()
        esperar("Ações hoje")
        percorrer("30-escuro-hoje", maximo = 8)
        deslizarPara(1)
        tocar("Ver todas")
        foto("30b-escuro-hoje-acoes-lista")
        tocar("Fechar a lista")
        deslizarPara(2)
        tocar("Reforço")
        esperar("Quanto investes este mês")
        percorrer("35-escuro-reforco", maximo = 6)
        tocarDescricao("Voltar")
        tocarSeparador("Desempenho")
        esperar("Só ações")
        percorrer("36-escuro-desempenho", maximo = 7)
        deslizarPara(3)
        tocar("Core A · 3 ▾")
        foto("36b-escuro-camada-aberta")
        deslizarPara(0)
        tocarFiltro("ETFs")
        esperar("Só ETFs")
        percorrer("36c-escuro-desempenho-etfs", maximo = 7)
        tocarSeparador("Património")
        esperar("Património total")
        percorrer("31-escuro-patrimonio", maximo = 4)
        verPatrimonio("Ativos")
        deslizarPara(3)
        esperar("Alocação: hoje e ideal")
        foto("31a-escuro-alocacao")
        verPatrimonio("Rendimento")
        deslizarPara(3)
        esperar("Quanto rende hoje")
        foto("31b-escuro-rendimentos")
        // A caixa de um ⓘ no tema escuro tem de se distinguir dos cartões.
        tocarDescricao("Explicação: Quanto rende hoje")
        esperar("taxa liberatória")
        fotoDaDica("31c-escuro-dica")
        fecharDica("taxa liberatória")
        tocarSeparador("Carteira")
        esperar("ALFA")
        foto("32-escuro-carteira")
        tocar("Pesos")
        esperar("As 5 maiores")
        foto("32b-escuro-pesos")
        tocar("Camadas")
        esperar("Por camada")
        foto("32c-escuro-camadas")
        tocarFiltro("Lista")
        tocarSeparador("Mais")
        esperar("Regras da carteira")
        foto("37-escuro-mais")
        tocar("Regras da carteira")
        esperar("Com aviso")
        foto("37b-escuro-regras")
        tocarDescricao("Voltar")
        tocar("Objetivos")
        esperar("Onde me situo")
        percorrer("38-escuro-objetivos", maximo = 7)
        tocarDescricao("Voltar")
        tocar("Dividendos")
        esperar("Mês a mês em 2027")
        deslizarPara(2)
        // As setas mudam de mês: de novembro para outubro.
        val seta = compose.onNodeWithContentDescription("Mês anterior")
        val limites = seta.fetchSemanticsNode().boundsInRoot
        seta.performClick()
        assentar()
        foto("33-escuro-dividendos")
        val depoisDoToque = mesesNoEcra("Outubro", "Novembro")
        if (depoisDoToque != listOf("Outubro")) {
            // Diagnóstico: o toque não mudou o mês. A ação de clique (sem toque) muda?
            seta.performSemanticsAction(SemanticsActions.OnClick)
            assentar()
            fail(
                "Depois do toque: $depoisDoToque; depois da ação: ${mesesNoEcra("Setembro", "Outubro", "Novembro")}; " +
                    "seta em $limites\n" + compose.onRoot().printToString(),
            )
        }
        tocarDescricao("Voltar")
        compose.runOnIdle { listOf("RIOS", "KAPA").forEach { vm.alternarFavorito(it) } }
        tocar("Watchlist")
        esperar("Core A")
        foto("34-escuro-watchlist")
        // Os detalhes de uma empresa e a checklist de uma posição, no escuro (as marcas ✓ ✗ ! e os selos).
        compose.runOnIdle { vm.irPara(Ecra.EmpresaWatchlist("KAPA")) }
        assentar()
        esperar("Checklist das camadas")
        deslizarPara(1)
        foto("34b-escuro-watchlist-detalhes")
        compose.runOnIdle { vm.irPara(Ecra.Posicao("JADE")) }
        assentar()
        esperar("Quando comprar e vender")
        deslizarAte("Checklist das camadas")
        foto("34c-escuro-posicao-checklist")
    }

    /** Telemóvel estreito (360 dp) com letra grande (1,3): todos os ecrãs, item a item, para rever o layout. */
    @Test
    @Config(qualifiers = "pt-rPT-w360dp-h780dp-xhdpi")
    fun ecraEstreitoELetraGrande() {
        abrir(escalaLetra = 1.3f)
        esperar("Ações hoje")
        // Os cinco separadores cabem numa linha (a letra encolhe se for preciso).
        listOf("Hoje", "Carteira", "Desempenho", "Património", "Mais").forEach {
            assertEquals(it, 1, compose.onAllNodes(hasText(it) and eSeparador).fetchSemanticsNodes().size)
        }
        percorrer("20-hoje")
        tocarSeparador("Património")
        esperar("Património total")
        percorrer("21-patrimonio")
        listOf("Plano", "Ativos", "Rendimento").forEach { vista ->
            verPatrimonio(vista)
            percorrer("21-patrimonio-${vista.lowercase()}")
        }
        esperar("Mercados maus")
        tocarSeparador("Desempenho")
        esperar("Só ações")
        percorrer("22-desempenho")
        deslizarPara(0)
        tocarFiltro("ETFs")
        esperar("Só ETFs")
        percorrer("22b-desempenho-etfs", maximo = 8)
        deslizarPara(0)
        tocarFiltro("Carteira")
        esperar("Carteira toda")
        percorrer("22c-desempenho-carteira")
        deslizarPara(6)
        tocar("YTD")
        esperar("(até agora)")
        foto("22d-desempenho-ytd")
        tocarSeparador("Carteira")
        esperar("vs S&P 500")
        foto("23-carteira")
        deslizarPara(1)
        tocar("Pesos")
        deslizarPara(5)
        esperar("As 5 maiores")
        percorrer("23b-carteira-pesos", maximo = 7)
        deslizarPara(1)
        tocar("Camadas")
        esperar("Por camada")
        percorrer("23c-carteira-camadas", maximo = 3)
        // A vista Lucro: o chip pode ficar fora do ecrã, à direita; toca-se pela ação (deslizar até ele anima e, com o
        // relógio parado, não acaba).
        deslizarPara(1)
        compose.onAllNodes(hasText("Lucro") and hasClickAction() and !eSeparador).onFirst()
            .performSemanticsAction(SemanticsActions.OnClick)
        assentar()
        esperar("Em lucro sem e com dividendos?")
        percorrer("23d-carteira-lucro", maximo = 8)
        deslizarPara(1)
        compose.onAllNodes(hasText("Lista") and hasClickAction() and !eSeparador).onFirst()
            .performSemanticsAction(SemanticsActions.OnClick)
        assentar()
        deslizarPara(0)
        // Com letra grande, a ALFA fica abaixo do ecrã: procura-se pela caixa de pesquisa.
        abrirPosicao("ALFA")
        esperar("Quando comprar e vender")
        percorrer("24-posicao", maximo = 12)
        tocarDescricao("Voltar")
        // Na carteira toda: … 4 cada posição, 5 vendas.
        tocarSeparador("Desempenho")
        deslizarPara(5)
        tocar("Vendas e mais-valias")
        esperar("Mais-valias em")
        percorrer("24b-vendas", maximo = 30)
        deslizarPara(0)
        tocar("🎁 De borla")
        esperar("De borla?")
        percorrer("24c-de-borla", maximo = 3)
        tocarDescricao("Voltar")
        deslizarPara(4)
        tocar("Cada posição contra o S&P 500")
        esperar("à frente do VUAA")
        percorrer("24d-indice", maximo = 20)
        tocarDescricao("Voltar")
        tocarSeparador("Mais")
        esperar("Regras da carteira")
        foto("25-mais")
        tocar("Objetivos")
        esperar("Onde me situo")
        percorrer("25c-objetivos", maximo = 7)
        tocarDescricao("Voltar")
        tocar("Dividendos")
        esperar("Mês a mês em 2027")
        percorrer("25b-dividendos")
        tocarDescricao("Voltar")
        compose.runOnIdle { listOf("RIOS", "KAPA").forEach { vm.alternarFavorito(it) } }
        tocar("Watchlist")
        esperar("Core A")
        foto("26-watchlist")
        // Os cartões com a estrela, e a barra dos filtros: o preço e o nome têm de caber ao lado dela.
        percorrer("26d-watchlist-cartoes", maximo = 6)
        deslizarPara(0)
        // Os detalhes com letra grande: a tabela da checklist (critério, valor, A e B) tem de caber.
        compose.onAllNodes(hasSetTextAction())[0].performTextInput("kapa")
        assentar()
        tocar("Ver detalhes e checklist")
        esperar("Checklist das camadas")
        percorrer("26c-watchlist-detalhes", maximo = 6)
        tocarDescricao("Voltar")
        tocarDescricao("Voltar")
        tocar("Regras da carteira")
        esperar("Com aviso")
        percorrer("26b-regras", maximo = 4)
        tocarDescricao("Voltar")
        tocarSeparador("Património")
        verPatrimonio("Evolução")
        deslizarPara(5)
        tocar("Registo na folha")
        esperar("Gravar na folha")
        foto("27-atualizar-patrimonio")
        tocarDescricao("Voltar")
        tocarSeparador("Hoje")
        tocarDescricao("Registar")
        fotoDaDica("28-registar-menu")
        tocar("Compra ou venda")
        esperar("Registar compra")
        foto("28b-registar")
        tocarDescricao("Voltar")
        tocarSeparador("Mais")
        // Com a letra grande, as Definições (item 6, depois das Vendas) ficam abaixo do ecrã.
        deslizarPara(2)
        tocar("Definições")
        esperar("Ligação à folha")
        foto("29-definicoes")
        tocarDescricao("Voltar")
        tocarSeparador("Hoje")
        deslizarPara(1)
        tocar("Ver todas")
        foto("20b-hoje-acoes-lista")
        tocar("Mostrar menos")
        deslizarPara(2)
        tocar("Reforço")
        esperar("Quanto investes este mês")
        percorrer("29b-reforco", maximo = 8)
        tocarDescricao("Voltar")
        tocarSeparador("Carteira")
        deslizarPara(4)
        tocar("Ordenar: Valor ▾")
        fotoDaDica("29c-carteira-ordem")
    }

    /**
     * Objetivos (ponte v10): onde me situo desde set/2022, os objetivos da folha, cada ano contra o S&P 500, o mundo e
     * a taxa sem risco, a diferença de cada ano e quanto valem 100 investidos no início; em euros ou em dólares.
     */
    @Test
    fun ecraDosObjetivos() {
        abrir()
        esperar("Ações hoje")
        tocarSeparador("Mais")
        esperar("3 de 7 objetivos no caminho · à frente do S&P 500 em 1 de 5 anos")
        tocar("Objetivos")
        // No cartão do topo, "S&P 500" não parte a linha (espaço inquebrável).
        val sp = "S&P${Formatos.NB}500"
        esperar("Onde me situo · em euros")
        esperar("+6,6%")
        esperar("por ano desde set/2022")
        esperar("4,9${Formatos.NB}pp atrás do $sp")
        esperar("À frente do $sp em 1 de 5 anos")
        esperar("2026 até agora: carteira +5,4% · $sp +6,7%")
        foto("60-objetivos")
        // Itens: 0 moeda, 1 onde me situo, 2 objetivos, 3 ano a ano, 4 diferença em cada ano, 5 crescimento, 6 rodapé.
        deslizarPara(2)
        esperar("3 de 7 no caminho")
        esperar("Bater o S&P 500 ajustado ao risco (beta 0,94)")
        foto("60b-objetivos-da-folha")
        deslizarPara(3)
        esperar("Ano a ano · em euros")
        esperar("Acumulado")
        esperar("* 2022: out–dez · 2026: jan–16/11")
        foto("60c-objetivos-ano-a-ano")
        // A explicação da tabela traz a nota da folha.
        tocarDescricao("Explicação: Ano a ano · em euros")
        esperar("Como se lê, na folha:")
        fotoDaDica("60d-objetivos-dica")
        fecharDica("Como se lê, na folha:")
        deslizarPara(4)
        esperar("À frente do S&P 500 em 1 de 5 anos")
        tocarFiltro("Sem risco")
        esperar("À frente da taxa sem risco em 4 de 5 anos")
        tocarFiltro("Mundo")
        esperar("À frente do mundo em 0 de 5 anos")
        foto("60e-objetivos-diferencas")
        deslizarPara(5)
        esperar("100 investidos em set/2022")
        esperar("Hoje valem 130 na carteira, 157 no S&P 500, 154 no mundo e 111 sem risco.")
        foto("60f-objetivos-crescimento")

        // Em dólares: fica guardado.
        deslizarPara(0)
        tocarFiltro("Em dólares")
        esperar("Onde me situo · em dólares")
        esperar("+11,0%")
        esperar("5,1${Formatos.NB}pp atrás do $sp")
        assertEquals("Em dólares", app.getSharedPreferences("carteira", Context.MODE_PRIVATE).getString("moeda_objetivos", null))
        foto("60g-objetivos-dolares")
        deslizarPara(5)
        esperar("Hoje valem 154 na carteira, 185 no S&P 500, 182 no mundo e 120 sem risco.")

        // Só as ações: os índices ficam iguais e a carteira dá lugar às ações, também na Rentabilidade por ano.
        deslizarPara(0)
        tocar("Só ações")
        esperar("Onde me situo · em dólares · só ações")
        esperar("do que com as mesmas compras no")
        foto("60h-objetivos-so-acoes")
        deslizarPara(3)
        foto("60i-objetivos-so-acoes-ano-a-ano")
        deslizarPara(5)
        esperar("nas ações, 185 no S&P 500, 182 no mundo e 120 sem risco.")
        assertTrue(app.getSharedPreferences("carteira", Context.MODE_PRIVATE).getBoolean("comparar_so_acoes", false))
        // O objetivo de bater o S&P 500 mostra também as ações sozinhas, e a entrada do Mais segue a escolha.
        deslizarPara(2)
        esperar("Só as ações: ")
        foto("60j-objetivos-da-folha-so-acoes")
        tocarDescricao("Voltar")
        esperar("ações à frente do S&P 500 em ")
        foto("60k-mais-so-acoes")
        tocar("Objetivos")
        esperar("só ações")
        deslizarPara(0)
        tocar("Carteira toda")
        esperar("+11,0%")

        // Voltar leva ao Mais; o atalho dos widgets abre o ecrã por cima do Mais.
        tocarDescricao("Voltar")
        esperar("Regras da carteira")
        compose.runOnIdle { vm.abrir("ECRA:Objetivos") }
        assentar()
        esperar("Onde me situo")
        assertEquals(listOf(Ecra.Mais, Ecra.Objetivos), vm.estado.value.pilha)

        // No modo privado, o património do plano fica escondido.
        tocarDescricao("Voltar")
        tocarDescricao("Esconder valores")
        tocar("Objetivos")
        deslizarPara(2)
        esperar("Património no fim do plano (dez/2030)")
        semValoresAVista()
    }

    /** Uma ponte antiga (sem a tabela ano a ano): só os objetivos e o aviso para a atualizar. */
    @Test
    fun objetivosComPonteAntiga() {
        abrir(dados = JSONObject(amostra).apply { getJSONObject("dados").remove("anoAAno") }.toString())
        esperar("Ações hoje")
        compose.runOnIdle { vm.abrir("ECRA:Objetivos") }
        assentar()
        esperar("Os teus objetivos")
        esperar("Falta a comparação ano a ano")
        foto("61-objetivos-ponte-antiga")
    }

    @Test
    fun registaUmaCompra() {
        val fonte = abrir()
        esperar("Ações hoje")
        // O "+" da barra de cima: compra ou venda, dividendo ou o património do mês.
        tocarDescricao("Registar")
        esperar("Património do mês")
        fotoDaDica("06-registar-menu")
        tocar("Compra ou venda")
        esperar("Registar compra")
        compose.onAllNodes(hasSetTextAction())[0].performTextInput("ALF")
        assentar()
        foto("06b-registar-sugestoes")
        tocar("ALFA")
        val campos = compose.onAllNodes(hasSetTextAction())
        // Ticker, data, unidades, preço, comissão e câmbio.
        campos[2].performTextInput("2")
        campos[3].performTextInput("300,5")
        assentar()
        foto("07-registar-compra")
        tocar("Registar compra")
        esperar("Compra registada")
        val pedido = fonte.ultimoPedido!!
        assertEquals("transacao", pedido.getString("acao"))
        assertEquals("ALFA", pedido.getString("ticker"))
        assertEquals(2.0, pedido.getDouble("unidades"), 1e-9)
        assertEquals(300.5, pedido.getDouble("preco"), 1e-9)
        // Depois de gravar, volta ao Hoje.
        esperar("Ações hoje")
    }

    @Test
    fun formularioDeDividendo() {
        abrir()
        esperar("Ações hoje")
        tocarSeparador("Mais")
        tocar("Dividendos")
        tocarDescricao("Registar dividendo")
        esperar("Valor bruto recebido")
        foto("08-registar-dividendo")
        tocarDescricao("Voltar")
        tocarDescricao("Voltar")
        // Também pelo "+" do Hoje.
        tocarSeparador("Hoje")
        tocarDescricao("Registar")
        esperar("Património do mês")
        // O último é o do menu, que abre por cima: o Fazer agora também tem um "Dividendo", já fora do ecrã.
        compose.onAllNodes(hasText("Dividendo") and hasClickAction()).onLast().performClick()
        assentar()
        esperar("Valor bruto recebido")
    }

    /** Watchlist: a procura acha pelo nome sem acentos e com letras trocadas, e diz quando a empresa está na carteira. */
    @Test
    fun procuraNaWatchlist() {
        abrir()
        esperar("Ações hoje")
        tocarSeparador("Mais")
        tocar("Watchlist")
        esperar("Oportunidades agora")
        val campo = { compose.onAllNodes(hasSetTextAction())[0] }
        // Sem acento, por uma palavra do nome: só a Ursa, já aberta, e sem as oportunidades por cima.
        campo().performTextInput("farmaceutica")
        assentar()
        esperar("1 empresa com «farmaceutica».")
        esperar("Ursa Farmacêutica Inc")
        esperar("P/E atual / justo")
        assertTrue(compose.onAllNodes(hasText("Oportunidades agora")).fetchSemanticsNodes().isEmpty())
        foto("05b-watchlist-procura")
        // Com uma letra a menos, mostra a parecida e avisa.
        campo().performTextReplacement("montanha sofware")
        assentar()
        esperar("Nada com «montanha sofware» à letra. Parecidas:")
        esperar("Montanha Software Inc")
        foto("05c-watchlist-parecidas")
        // Uma posição que não está na watchlist: diz que está na carteira e abre-a.
        campo().performTextReplacement("duna")
        assentar()
        esperar("Nenhuma empresa da watchlist com «duna».")
        foto("05d-watchlist-na-carteira")
        tocar("DUNA está na tua carteira")
        compose.runOnIdle { assertEquals(Ecra.Posicao("DUNA"), vm.estado.value.pilha.last()) }
        tocarDescricao("Voltar")
        // A procura fica ao voltar; o × limpa-a e volta a lista toda.
        esperar("Nenhuma empresa da watchlist com «duna».")
        tocarDescricao("Limpar a procura")
        esperar("Oportunidades agora")
        esperar("12 empresas, das mais baratas")
    }

    /** Hoje: as favoritas da Watchlist, das mais baratas para as mais caras; tocar abre os detalhes. */
    @Test
    fun aSeguirNoHoje() {
        RuntimeEnvironment.getApplication().getSharedPreferences("carteira", Context.MODE_PRIVATE)
            .edit().putStringSet("favoritos_watchlist", setOf("RIOS", "MONT", "KAPA")).commit()
        abrir()
        esperar("Ações hoje")
        deslizarPara(5)
        esperar("A seguir na Watchlist")
        esperar("Rios Infraestruturas Inc")
        foto("01i-hoje-a-seguir")
        tocar("Rios Infraestruturas Inc")
        esperar("76,20")
    }

    /** Watchlist: a estrela guarda favoritos no telemóvel, o filtro mostra só esses e os detalhes têm a mesma estrela. */
    @Test
    fun favoritosDaWatchlist() {
        abrir()
        esperar("Ações hoje")
        val guardados = { app.getSharedPreferences("carteira", Context.MODE_PRIVATE).getStringSet("favoritos_watchlist", null) }
        val haEstrela = { d: String -> compose.onAllNodes(hasContentDescription(d)).fetchSemanticsNodes().isNotEmpty() }
        tocarSeparador("Mais")
        tocar("Watchlist")
        esperar("Oportunidades agora")
        // Sem favoritos, o filtro diz como os juntar.
        tocar("★ Favoritos")
        esperar("Ainda não tens favoritos. Toca na estrela")
        foto("05h-watchlist-sem-favoritos")
        tocar("Todas")
        esperar("12 empresas, das mais baratas")
        // A estrela marca sem abrir o cartão; aqui, com a procura, uma empresa de cada vez.
        val campo = { compose.onAllNodes(hasSetTextAction())[0] }
        listOf("RIOS", "KAPA", "VELA").forEach { t ->
            campo().performTextReplacement(t)
            assentar()
            tocarDescricao("Juntar $t aos favoritos")
            assertTrue("$t ficou nos favoritos", haEstrela("Tirar $t dos favoritos"))
        }
        assertEquals(setOf("RIOS", "KAPA", "VELA"), guardados())
        tocarDescricao("Limpar a procura")
        tocar("★ Favoritos")
        esperar("3 empresas, das mais baratas")
        assertFalse("a MONT não é favorita", haEstrela("Juntar MONT aos favoritos"))
        assertTrue("nos favoritos não há oportunidades", compose.onAllNodes(hasText("Oportunidades agora")).fetchSemanticsNodes().isEmpty())
        foto("05h2-watchlist-favoritos")
        // Tirar na lista: sai logo do filtro.
        tocarDescricao("Tirar RIOS dos favoritos")
        esperar("2 empresas, das mais baratas")
        // Nos detalhes, a mesma estrela na barra de cima.
        compose.runOnIdle { vm.irPara(Ecra.EmpresaWatchlist("KAPA")) }
        assentar()
        esperar("Checklist das camadas")
        foto("05h3-watchlist-detalhes-favorito")
        tocarDescricao("Tirar KAPA dos favoritos")
        assertTrue("a KAPA saiu dos favoritos", haEstrela("Juntar KAPA aos favoritos"))
        tocarDescricao("Voltar")
        esperar("1 empresa. Toca nela para ver a nota.")
        // Fica guardado para a próxima vez que a app abrir.
        assertEquals(setOf("VELA"), guardados())
        assertEquals(setOf("VELA"), CarteiraViewModel(app) { _, _ -> FonteFalsa(amostra) }.estado.value.favoritos)
    }

    /** Watchlist: os detalhes de uma empresa, com a checklist das camadas e a classificação no fim. */
    @Test
    fun detalhesDaWatchlist() {
        abrir()
        esperar("Ações hoje")
        tocarSeparador("Mais")
        tocar("Watchlist")
        esperar("Oportunidades agora")
        compose.onAllNodes(hasSetTextAction())[0].performTextInput("kapa")
        assentar()
        tocar("Ver detalhes e checklist")
        compose.runOnIdle { assertEquals(Ecra.EmpresaWatchlist("KAPA"), vm.estado.value.pilha.last()) }
        esperar("Checklist das camadas")
        // A KAPA passa Core B e falha Core A só no crescimento: a regra 14 mantém-na em Core A.
        esperar("Falha em Core A: crescimento esperado 4,0% (mín. 7%).")
        esperar("Passa todos os critérios de Core B.")
        esperar("Fica Core A pela regra 14")
        esperar("passa o mínimo de Core B (4%), mas fica abaixo do dos 5 anos (5%)")
        assertEquals(1, compose.onAllNodes(hasContentDescription("Core A: falha")).fetchSemanticsNodes().size)
        assertEquals(0, compose.onAllNodes(hasContentDescription("Core B: falha")).fetchSemanticsNodes().size)
        foto("05e-watchlist-detalhes")
        // O cartão da checklist no topo: cabe inteiro, com a classificação no fim. (O performScrollTo anima a
        // lista e, com o relógio à mão, não acaba.)
        deslizarPara(1)
        foto("05e2-watchlist-detalhes-classificacao")
        // Tocar num critério mostra o porquê do limite (da tab Regras da Carteira).
        tocar("ROIC médio (5 anos)")
        esperar("Exemplo: o mínimo de Core A fica acima da média do mercado.")
        // Mais abaixo: o valor justo; o teste de troca já não aparece.
        deslizarPara(3)
        assertEquals(0, compose.onAllNodes(hasText("Retorno e teste de troca")).fetchSemanticsNodes().size)
        foto("05f-watchlist-detalhes-valor")
    }

    /** Um banco não tem ROIC, FCF nem dívida: vale a camada da folha, sem dizer que falha nos números. */
    @Test
    fun detalhesDeUmBanco() {
        val raiz = JSONObject(amostra)
        val lista = raiz.getJSONObject("dados").getJSONArray("watchlist")
        for (i in 0 until lista.length()) lista.getJSONObject(i).takeIf { it.getString("ticker") == "KAPA" }?.apply {
            listOf("roic5a", "roicSemGoodwill", "conversaoFcf", "dividaEbitda", "camadaMantida").forEach { put(it, JSONObject.NULL) }
            put("camadaPotencial", "Core B")
        }
        abrir(dados = raiz.toString())
        esperar("Ações hoje")
        compose.runOnIdle { vm.irPara(Ecra.EmpresaWatchlist("KAPA")) }
        assentar()
        esperar("Camada na folha")
        esperar("Os bancos têm critérios próprios")
        assertEquals(0, compose.onAllNodes(hasText("Classificação")).fetchSemanticsNodes().size)
    }

    /** Posições: a checklist da secção 4 das Regras, com a camada pelos números e a atribuída. */
    @Test
    fun checklistDasPosicoes() {
        abrir()
        esperar("Ações hoje")
        // JADE: os números dão Satélite, mas é a 1.ª revisão a falhar — fica Core A, a vigiar.
        compose.runOnIdle { vm.irPara(Ecra.Posicao("JADE")) }
        assentar()
        esperar("Quando comprar e vender")
        deslizarAte("Checklist das camadas")
        esperar("Falha em Core A: ROIC 14,0% (mín. 20%), conversão de FCF 25% (mín. 70%).")
        esperar("Falha em Core B: ROIC 14,0% (mín. 15%), conversão de FCF 25% (mín. 70%).")
        esperar(
            "Os números dão Satélite, mas é a 1.ª revisão a falhar: fica Core A, a vigiar e sem compras. " +
                "Se a próxima revisão também falhar, desce para Core B, uma camada de cada vez (regra 9).",
        )
        esperar("Pelos números")
        esperar("Atribuída (a que conta)")
        foto("07c-posicao-checklist")
        deslizarAte("Notas e perspetiva")
        esperar("Exemplo: o investimento em centros de dados baixou a conversão de FCF.")
        foto("07d-posicao-notas")
        tocarDescricao("Voltar")
        // GIRA desce (2 revisões seguidas a falhar) e LON:ESTR já tem números de Core A.
        compose.runOnIdle { vm.irPara(Ecra.Posicao("GIRA")) }
        assentar()
        deslizarAte("Checklist das camadas")
        esperar("2 revisões seguidas a falhar: desce para Satélite (regra 9).")
        tocarDescricao("Voltar")
        compose.runOnIdle { vm.irPara(Ecra.Posicao("LON:ESTR")) }
        assentar()
        deslizarAte("Checklist das camadas")
        esperar("Os números já dão Core A: sobe com 2 revisões seguidas a passar (regra 9).")
        tocarDescricao("Voltar")
        // DUNA não está na secção 4: diz isso em vez da checklist.
        compose.runOnIdle { vm.irPara(Ecra.Posicao("DUNA")) }
        assentar()
        deslizarAte("Checklist das camadas")
        esperar("Esta posição não está na validação das camadas da folha")
    }

    /**
     * As saídas e as residuais também mostram os preços da avaliação (a zona de compra apagada, porque não compram)
     * e, quando a folha a tem, a checklist das camadas.
     */
    @Test
    fun saidasEResiduaisComPrecosEChecklist() {
        abrir(dados = comSaidaEResidual(amostra))
        esperar("Ações hoje")
        compose.runOnIdle { vm.irPara(Ecra.Posicao("CAST")) }
        assentar()
        esperar("Quando comprar e vender")
        esperar("A sair: não se compra (o preço de compra é só a zona da avaliação).")
        esperar("Sai pela data da camada (Sair 2026), não pelo preço; os preços mostram em que zona está hoje.")
        esperar("Zona de compra")
        esperar("Reduzir acima de")
        foto("07e-posicao-a-sair")
        deslizarAte("Checklist das camadas")
        esperar("Está no plano de saída (tab Regras da Carteira, secção 7).")
        foto("07f-posicao-a-sair-checklist")
        tocarDescricao("Voltar")
        // A AMS:FARO está abaixo da zona de compra, mas é residual: não compra.
        compose.runOnIdle { vm.irPara(Ecra.Posicao("AMS:FARO")) }
        assentar()
        esperar("Residual: não conta nem se reforça (o preço de compra é só a zona da avaliação).")
        esperar("na zona · não compra")
        foto("07g-posicao-residual")
        deslizarAte("Checklist das camadas")
        esperar("Posição residual: não conta nem se reforça (regra 1).")
        foto("07h-posicao-residual-checklist")
    }

    /** A CAST passa a sair (camada «Sair 2026», como o sinal) e a AMS:FARO, residual, ganha a linha da secção 4. */
    private fun comSaidaEResidual(json: String): String {
        val raiz = JSONObject(json)
        val posicoes = raiz.getJSONObject("dados").getJSONArray("posicoes")
        for (k in 0 until posicoes.length()) {
            val p = posicoes.getJSONObject(k)
            when (p.getString("ticker")) {
                "CAST" -> {
                    p.put("camada", "Sair 2026")
                    p.getJSONObject("checklist").put("camadaAtribuida", "Sair 2026").put("coerente", "✓ sai")
                }
                "AMS:FARO" -> p.put(
                    "checklist",
                    JSONObject()
                        .put("roic5a", JSONObject.NULL)
                        .put("conversaoFcf", JSONObject.NULL)
                        .put("dividaEbitda", JSONObject.NULL)
                        .put("receitas5a", -0.06)
                        .put("moat", "Nenhuma")
                        .put("ameaca", "Não")
                        .put("tendenciaMoat", "→")
                        .put("crescimento", JSONObject.NULL)
                        .put("camadaNumeros", "Satélite")
                        .put("camadaAtribuida", "Residual")
                        .put("coerente", "✓ residual")
                        .put("revisoesAFalhar", 0)
                        .put("notas", "Exemplo: intermediário financeiro — ROIC, FCF e dívida não se aplicam."),
                )
            }
        }
        return raiz.toString()
    }

    /** Uma Core B que falha Core A em vários critérios, e a exceção do goodwill numa Core A. */
    @Test
    fun checklistDeOutrasEmpresas() {
        abrir()
        esperar("Ações hoje")
        compose.runOnIdle { vm.irPara(Ecra.EmpresaWatchlist("RIOS")) }
        assentar()
        esperar("Falha em Core A: ROIC 16,0% (mín. 20%), dívida 2,40x (máx. 1,50x), receitas 5,5%/ano (mín. 8%).")
        esperar("Passa todos os critérios de Core B.")
        tocarDescricao("Voltar")
        compose.runOnIdle { vm.irPara(Ecra.EmpresaWatchlist("NEVE")) }
        assentar()
        esperar("Passa todos os critérios de Core A.")
        esperar("Conta o ROIC sem goodwill (exceção da regra 2); com goodwill é 12,0%.")
        // Uma satélite com o moat a estreitar e a dívida alta.
        tocarDescricao("Voltar")
        compose.runOnIdle { vm.irPara(Ecra.EmpresaWatchlist("TEJO")) }
        assentar()
        esperar("Falha em Core B: ROIC 12,0% (mín. 15%), conversão de FCF 65% (mín. 70%), dívida 3,10x (máx. 2,50x), moat Estreita, moat a estreitar (↓).")
        foto("05g-watchlist-detalhes-satelite")
    }

    /** Com a ponte 8 (sem os números de 5 anos), os detalhes dizem como ter a checklist. */
    @Test
    fun detalhesComPonteAntiga() {
        val raiz = JSONObject(amostra)
        val dados = raiz.getJSONObject("dados")
        dados.remove("criteriosCamadas")
        val lista = dados.getJSONArray("watchlist")
        val novos = listOf(
            "eps", "dividendYield", "ameaca", "tendenciaMoat", "roic5a", "roicSemGoodwill", "conversaoFcf", "dividaEbitda",
            "receitas5a", "rendIndicativa", "substituiria", "rendIndicativaDela", "custoFiscalTroca", "porque", "comprarQuando",
            "camadaMantida",
        )
        for (i in 0 until lista.length()) novos.forEach { lista.getJSONObject(i).remove(it) }
        abrir(dados = raiz.toString())
        esperar("Ações hoje")
        compose.runOnIdle { vm.irPara(Ecra.EmpresaWatchlist("MONT")) }
        assentar()
        esperar("Camada na folha")
        esperar("publica a ponte 9")
        deslizarPara(2)
        esperar("Valor justo")
    }

    /** Mais: dividendos, watchlist, regras, alertas e definições; as regras todas num ecrã. */
    @Test
    fun separadorMaisERegras() {
        abrir()
        esperar("Ações hoje")
        tocarSeparador("Mais")
        esperar("4 com aviso · 7 cumpridas")
        esperar("12 empresas · 3 com sinal de compra")
        esperar("Versão ")
        // As Vendas do Desempenho também estão no Mais, com o mesmo resumo; o Voltar regressa ao Mais.
        esperar("mais-valias em 2026: ")
        foto("16-mais")
        tocar("Vendas")
        esperar("Mais-valias em 2026")
        assertEquals(Ecra.Vendas, vm.estado.value.ecra)
        foto("16d-mais-vendas")
        tocarDescricao("Voltar")
        esperar("Regras da carteira")
        assertEquals(Ecra.Mais, vm.estado.value.ecra)
        tocar("Regras da carteira")
        esperar("4 com aviso")
        esperar("Com aviso")
        esperar("As outras")
        esperar("✓ Cumpre")
        foto("16b-regras")
        deslizarPara(2)
        foto("16c-regras-outras")
        tocarDescricao("Voltar")
        esperar("Definições")
        // O Hoje leva às regras com aviso.
        tocarSeparador("Hoje")
        deslizarPara(2)
        tocar("Ver todos (7)")
        tocar("4 regras com aviso")
        esperar("As outras")
        assertEquals(Ecra.Regras, vm.estado.value.ecra)
    }

    /** Liga os alertas, a verificação em segundo plano encontra mudanças, avisa e a app mostra-as. */
    @Test
    fun alertasDoInicioAoFim() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val fonte = abrir()
        esperar("Ações hoje")
        deslizarPara(5)
        tocar("Ativar alertas")
        // Ao ligar, a app regista o ponto de partida.
        esperarQue("Não guardou o estado dos alertas") { File(app.filesDir, "alertas-estado.json").exists() }
        tocarSeparador("Mais")
        tocar("Definições")
        esperar("Sinal de compra nas posições")
        foto("09b-definicoes-alertas")

        // Na folha: ALFA passa a sinal de compra, KAPA fica subvalorizada e GIRA cai 7,2%.
        fonte.dados = comMudancas(amostra)
        VerificadorAlertas.criarFonte = { _, _ -> fonte }
        val trabalhador = TestListenableWorkerBuilder<VerificadorAlertas>(app)
            .setInputData(workDataOf(VerificadorAlertas.FORCAR to true))
            .build()
        assertEquals(ListenableWorker.Result.success(), runBlocking { trabalhador.doWork() })

        // Três avisos de uma vez: uma só notificação, com a lista.
        val avisos = shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications
        assertEquals("3 alertas na carteira", avisos.single().extras.getCharSequence("android.title")?.toString())
        val titulos = avisos.single().extras.getCharSequenceArray("android.textLines").orEmpty().map { it.toString() }
        assertTrue(titulos.toString(), titulos.contains("ALFA · Reforçar até ao alvo"))
        assertTrue(titulos.toString(), titulos.contains("KAPA · abaixo do valor justo"))
        assertTrue(titulos.toString(), titulos.contains("GIRA −7,2% hoje"))

        // Tocar na notificação de resumo abre a lista de alertas.
        compose.runOnIdle { vm.abrir(MainActivity.ABRIR_ALERTAS) }
        assentar()
        esperar("KAPA · abaixo do valor justo")
        foto("10-alertas")
        tocar("ALFA · Reforçar até ao alvo")
        esperar("Quando comprar e vender")
        // Uma empresa da watchlist abre a Watchlist por cima do Mais.
        compose.runOnIdle { vm.abrir("W:KAPA") }
        assentar()
        esperar("KAPA")
        assertEquals(listOf(Ecra.Mais, Ecra.Watchlist), vm.estado.value.pilha)
    }

    /** Um alerta de preço numa posição: cria-se com um atalho, avisa em segundo plano (com os outros desligados) e repete-se. */
    @Test
    fun alertasDePreco() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val fonte = abrir()
        esperar("Ações hoje")
        compose.runOnIdle { vm.irPara(Ecra.Posicao("ALFA")) }
        assentar()
        deslizarAte("Alertas de preço")
        tocar("Criar alerta de preço")
        esperar("Avisar quando chegar a")
        // Mais 5% de 268,15 $ (o atalho enche o campo).
        tocar("+5%")
        esperar("avisa quando subir")
        foto("41-alerta-preco-criar")
        tocar("Guardar alerta")
        esperar("Sobe a 281,56")
        esperar("falta +5,0%")
        foto("41b-alerta-preco-guardado")
        assertTrue("os outros alertas continuam desligados", !vm.estado.value.defAlertas.ativo)

        // Na folha, a ALFA sobe para 290 $.
        fonte.dados = amostra.replace("268.15", "290.0")
        VerificadorAlertas.criarFonte = { _, _ -> fonte }
        val trabalhador = TestListenableWorkerBuilder<VerificadorAlertas>(app)
            .setInputData(workDataOf(VerificadorAlertas.FORCAR to true))
            .build()
        assertEquals(ListenableWorker.Result.success(), runBlocking { trabalhador.doWork() })
        val aviso = shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications.single()
        val titulo = aviso.extras.getCharSequence("android.title").toString()
        assertTrue(titulo, titulo.startsWith("ALFA subiu a 281,56"))

        compose.runOnIdle { vm.abrir(MainActivity.ABRIR_ALERTAS) }
        assentar()
        esperar("Últimos avisos")
        esperar("Avisou")
        foto("41c-alertas-de-preco")
        tocarParcial("Repetir o alerta de ALFA")
        esperar("falta +5,0%")
        tocarParcial("Apagar o alerta de ALFA")
        esperar("Abre uma posição, um ETF ou")
        assertTrue(vm.estado.value.alertasPreco.isEmpty())
    }

    /** O mesmo na Watchlist: com o atalho do valor justo, e o sino leva à página da empresa. */
    @Test
    fun alertasDePrecoNaWatchlist() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val fonte = abrir()
        esperar("Ações hoje")
        compose.runOnIdle { vm.irPara(Ecra.EmpresaWatchlist("KAPA")) }
        assentar()
        // Sem o teste de troca, a lista é curta e o cartão já não chega ao topo do ecrã.
        deslizarPara(3)
        esperar("Alertas de preço")
        tocar("Criar alerta de preço")
        esperar("Avisar quando chegar a")
        tocar("Valor justo")
        esperar("avisa quando subir")
        foto("41d-alerta-watchlist-criar")
        tocar("Guardar alerta")
        esperar("Sobe a 175,00")

        fonte.dados = amostra.replace("152.3", "176.0")
        VerificadorAlertas.criarFonte = { _, _ -> fonte }
        val trabalhador = TestListenableWorkerBuilder<VerificadorAlertas>(app)
            .setInputData(workDataOf(VerificadorAlertas.FORCAR to true))
            .build()
        assertEquals(ListenableWorker.Result.success(), runBlocking { trabalhador.doWork() })
        val aviso = shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications.single()
        assertEquals("KAPA subiu a 175,00", aviso.extras.getCharSequence("android.title").toString())

        compose.runOnIdle { vm.abrir(MainActivity.ABRIR_ALERTAS) }
        assentar()
        esperar("Avisou")
        foto("41e-alertas-watchlist")
        tocarParcial("KAPA · Sobe a 175,00")
        compose.runOnIdle { assertEquals(Ecra.EmpresaWatchlist("KAPA"), vm.estado.value.pilha.last()) }
    }

    /** Reforço do mês (regra 10): o plano com a amostra, registar uma compra a partir dele e as frações. */
    @Test
    fun reforcoDoMes() {
        val fonte = abrir()
        esperar("Ações hoje")
        // O Fazer agora vem logo a seguir ao património e às ações hoje.
        deslizarPara(2)
        tocar("Reforço")
        esperar("Quanto investes este mês")
        // 400 € do plano da folha: 2 GIRA (Core B em 🟢, até ao Ajuste sugerido) e 2 MUND (o ETF global).
        esperar("Investe 391,56")
        esperar("o reforço mensal do plano da folha")
        esperar("Sobram 8,44")
        foto("40-reforco")
        val marcas = listOf("GIRA", "MUND", "ETF global (regra 10)", "Em 🟢, mas ficaram de fora", "ILHA: 1 ação custa",
            "Como a app escolhe", "Peso das ações")
        val vistas = mutableSetOf<String>()
        for (k in 0..5) {
            deslizarPara(k)
            marcas.filterTo(vistas) { compose.onAllNodes(hasText(it, substring = true)).fetchSemanticsNodes().isNotEmpty() }
            foto("40b-reforco-${k.toString().padStart(2, '0')}")
        }
        assertEquals(marcas.toSet(), vistas)

        // Registar a 1.ª compra: o formulário vem preenchido com as unidades e o preço de agora.
        deslizarPara(2)
        tocar("Registar")
        esperar("Do reforço do mês")
        assertTrue(compose.onAllNodes(hasText("GIRA")).fetchSemanticsNodes().isNotEmpty())
        assertTrue(compose.onAllNodes(hasText("74,6")).fetchSemanticsNodes().isNotEmpty())
        foto("40c-reforco-registar")
        tocar("Registar compra")
        val pedido = fonte.ultimoPedido!!
        assertEquals("GIRA", pedido.getString("ticker"))
        assertEquals("Compra", pedido.getString("tipo"))
        assertEquals(2.0, pedido.getDouble("unidades"), 1e-9)
        assertEquals(74.6, pedido.getDouble("preco"), 1e-9)
        // De volta ao reforço (a lista volta onde estava): a compra sai do que falta e o GIRA não volta a aparecer.
        esperar("Reforço do mês")
        deslizarPara(0)
        esperar("Já registaste em")
        esperar("✓ GIRA")
        foto("40d-reforco-registado")
        deslizarPara(2)
        esperar("Investe 262,50")
        foto("40e-reforco-falta")
        assertTrue(app.getSharedPreferences("carteira", Context.MODE_PRIVATE).getString("reforco_mes", "")!!.contains("|GIRA;2.0;"))
        // No Hoje, o reforço mostra o que falta (já sem o GIRA).
        tocarDescricao("Voltar")
        esperar("por investir")
        assertTrue(compose.onAllNodes(hasText("${Formatos.eur(400.0, 0)} por investir", substring = true)).fetchSemanticsNodes().isEmpty())
        tocar("Reforço")
        deslizarPara(1)
        tocar("Recomeçar")
        deslizarPara(0)
        esperar("Investe 391,56")

        // Com frações, o dinheiro vai quase todo: até a ILHA leva uma parte (o ajuste dela é menor do que uma ação).
        compose.onAllNodes(isToggleable())[1].performClick()
        assentar()
        esperar("Investe 399,99")
        esperar("0,2348")
        foto("40f-reforco-fracoes")
    }

    /** Definições: há uma versão nova. Autoriza-se uma vez, descarrega-se, confirma-se e entrega-se ao Android. */
    @Test
    fun atualizarAAppNasDefinicoes() {
        val apk = ByteArray(1_400_000) { (it % 251).toByte() }
        val nova = VersaoPublicada(
            BuildConfig.VERSION_CODE + 1, VERSAO_NOVA, "carteira-$VERSAO_NOVA.apk", apk.size.toLong(),
            File(app.cacheDir, "certo").run { writeBytes(apk); sha256De(this) },
            listOf(
                Novidade(VERSAO_NOVA, listOf("Exemplo: um cartão novo no Hoje.", "Exemplo: a lista abre mais depressa.")),
                Novidade(BuildConfig.VERSION_NAME, listOf("Já instalada: não aparece.")),
            ),
        )
        val versoes = AtualizacoesFalsas(nova, apk)
        val instalador = InstaladorFalso(app.cacheDir, deixa = false)
        abrir(atualizacoes = versoes, instalador = instalador)
        esperar("Ações hoje")
        tocarSeparador("Mais")
        tocar("Definições")
        // Procura sozinho ao abrir o ecrã e diz o que a versão nova traz.
        esperar("Versão $VERSAO_NOVA disponível")
        esperar("• Exemplo: um cartão novo no Hoje.")
        assertTrue(compose.onAllNodes(hasText("Já instalada", substring = true)).fetchSemanticsNodes().isEmpty())
        esperar("Da primeira vez, o Android pede que autorizes a Carteira")
        foto("09c-definicoes-versao-nova")
        // Sem autorização, o botão abre o ecrã do Android; de volta, já autorizado, segue logo.
        val botao = "Atualizar agora (1${Formatos.NB}MB)"
        tocar(botao)
        val abertos = generateSequence { shadowOf(app).nextStartedActivity }.map { it.action }.toList()
        assertTrue("$abertos", "autorizar.teste" in abertos)
        assertTrue(Repositorio(app).voltarAsDefinicoes)
        instalador.deixa = true
        compose.runOnIdle { vm.voltarDaAutorizacao() }
        esperar("A descarregar a versão $VERSAO_NOVA")
        esperar("50% de 1${Formatos.NB}MB")
        assertFalse(Repositorio(app).voltarAsDefinicoes)
        foto("09d-definicoes-a-descarregar")
        versoes.porta.complete(Unit)
        esperar("A instalar a versão $VERSAO_NOVA")
        esperarQue("O Android não recebeu o APK") { instalador.instalado != null }
        assertTrue(apk.contentEquals(instalador.instalado!!))
        assertTrue(Repositorio(app).atualizacaoPedida)
        foto("09e-definicoes-a-instalar")
        // Cancelar no aviso do Android: volta ao botão, com a razão.
        RecetorInstalacao().onReceive(app, Intent().putExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE_ABORTED))
        esperar("A instalação foi cancelada.")
        assertFalse(Repositorio(app).atualizacaoPedida)
        // Um ficheiro que não é o anunciado não chega ao Android.
        instalador.instalado = null
        versoes.estragar = true
        tocar(botao)
        esperar("O ficheiro chegou incompleto ou estragado.")
        assertNull(instalador.instalado)
        foto("09f-definicoes-atualizacao-falhou")
        // Sem rede, e depois já na mais recente.
        versoes.erro = java.net.UnknownHostException()
        tocarDescricao("Voltar")
        tocar("Definições")
        esperar("Sem ligação à internet.")
        versoes.erro = null
        versoes.versao = AtualizacoesFalsas.versaoInstalada
        tocar("Procurar")
        esperar("✓ É a mais recente.")
        foto("09g-definicoes-em-dia")
    }

    /** O que o Android manda à app: confirmar, falhar e, já trocada, o aviso para a voltar a abrir. */
    @Test
    fun respostasDoAndroidAAtualizacao() {
        // Pede para confirmar: a app abre o ecrã que o Android mandou.
        RecetorInstalacao().onReceive(
            app,
            Intent().putExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_PENDING_USER_ACTION)
                .putExtra(Intent.EXTRA_INTENT, Intent("confirmar.teste")),
        )
        assertEquals("confirmar.teste", shadowOf(app).nextStartedActivity?.action)
        assertEquals("A instalação foi cancelada.", RecetorInstalacao.explicar(PackageInstaller.STATUS_FAILURE_ABORTED, "INSTALL_FAILED_ABORTED"))
        assertEquals("Falta espaço no telemóvel. (sem espaço)", RecetorInstalacao.explicar(PackageInstaller.STATUS_FAILURE_STORAGE, "sem espaço"))
        // Um ficheiro que não é um APK desta app não chega a abrir uma sessão.
        val lixo = File(app.cacheDir, "lixo.apk").apply { writeText("isto não é um APK") }
        assertTrue(runCatching { InstaladorAndroid(app).instalar(lixo) }.exceptionOrNull() is ErroAtualizacao)
        // Já na versão nova: avisa só se foi a app a pedir a atualização.
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val avisos = { shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications.map { it.extras.getCharSequence("android.title").toString() } }
        val trocada = Intent(Intent.ACTION_MY_PACKAGE_REPLACED)
        RecetorAtualizada().onReceive(app, trocada)
        assertEquals(emptyList<String>(), avisos())
        Repositorio(app).atualizacaoPedida = true
        RecetorAtualizada().onReceive(app, trocada)
        assertEquals(listOf("Carteira atualizada"), avisos())
        assertFalse(Repositorio(app).atualizacaoPedida)
        // Ao abrir pela primeira vez a versão nova, a app diz qual é; se o Android a fechou ao autorizar, volta às Definições.
        app.getSharedPreferences("carteira", Context.MODE_PRIVATE).edit()
            .putString("url", "https://script.google.com/macros/s/teste/exec").putString("chave", "chave-de-teste")
            .putInt("versao_aberta", BuildConfig.VERSION_CODE - 1).putBoolean("voltar_as_definicoes", true).commit()
        val primeira = CarteiraViewModel(app, AtualizacoesFalsas()) { _, _ -> FonteFalsa(amostra) }.estado.value
        assertEquals("App atualizada para a versão ${BuildConfig.VERSION_NAME}.", primeira.mensagem)
        assertEquals(listOf(Ecra.Mais, Ecra.Definicoes), primeira.pilha)
        val segunda = CarteiraViewModel(app, AtualizacoesFalsas()) { _, _ -> FonteFalsa(amostra) }.estado.value
        assertNull(segunda.mensagem)
        assertEquals(listOf(Ecra.Resumo), segunda.pilha)
    }

    /** Atalhos do ícone da app, a ordem da Carteira e as preferências (guardadas no telemóvel). */
    @Test
    fun atalhosEPreferencias() {
        abrir()
        esperar("Ações hoje")
        foto("41-hoje")
        val preferencias = app.getSharedPreferences("carteira", Context.MODE_PRIVATE)

        // O atalho "Dividendo" do ícone da app abre o formulário por cima do Hoje.
        compose.runOnIdle { vm.abrir("ECRA:Dividendo") }
        assentar()
        esperar("Valor bruto recebido")
        tocarDescricao("Voltar")
        esperar("Ações hoje")
        // O das vendas abre por cima do Desempenho.
        compose.runOnIdle { vm.abrir("ECRA:Vendas") }
        assentar()
        esperar("Mais-valias em 2026")
        tocarDescricao("Voltar")
        esperar("Só ações")

        // Carteira: a ordem escolhe-se numa lista e fica guardada.
        tocarSeparador("Carteira")
        tocar("Ordenar: Valor ▾")
        fotoDaDica("42-carteira-ordem")
        tocar("A–Z")
        esperar("Ordenar: A–Z")
        assertEquals("A–Z", preferencias.getString("ordem_posicoes", null))
        val topo = { t: String -> compose.onAllNodes(hasText(t) and hasClickAction()).onFirst().fetchSemanticsNode().boundsInRoot.top }
        assertTrue("ALFA antes da BORE", topo("ALFA") < topo("BORE"))
        foto("42b-carteira-a-z")
        // A pesquisa (e o filtro) ficam ao voltar de uma empresa.
        abrirPosicao("GIRA")
        esperar("Quando comprar e vender")
        tocarDescricao("Voltar")
        esperar("Ordenar: A–Z")
        assertTrue(compose.onAllNodes(hasText("GIRA") and hasSetTextAction()).fetchSemanticsNodes().isNotEmpty())

        // Definições: com a ponte ligada, as preferências vêm primeiro.
        tocarSeparador("Mais")
        tocar("Definições")
        esperar("Preferências")
        foto("43-definicoes-preferencias")
        tocar("Carteira")
        assertEquals("Posicoes", preferencias.getString("ecra_inicial", null))
        assertEquals(Ecra.Posicoes, CarteiraViewModel(app) { _, _ -> FonteFalsa(amostra) }.estado.value.ecra)
        // O antigo separador Evolução abre agora no Património.
        preferencias.edit().putString("ecra_inicial", "Evolucao").commit()
        assertEquals(Ecra.Patrimonio, CarteiraViewModel(app) { _, _ -> FonteFalsa(amostra) }.estado.value.ecra)
        preferencias.edit().putString("ecra_inicial", "Posicoes").commit()
        // O valor habitual do reforço: o primeiro campo do ecrã.
        compose.onAllNodes(hasSetTextAction())[0].performTextInput("1000")
        assentar()
        assertEquals(1000f, preferencias.getFloat("reforco_valor", 0f))
        tocarDescricao("Voltar")
        tocarSeparador("Hoje")
        deslizarPara(2)
        tocar("Reforço")
        esperar("Investe 916,56")
        esperar("o teu valor habitual")
        foto("44-reforco-1000")
    }

    /**
     * A tab Ações Histórico ainda com a fórmula nos meses fechados (a ponte não lê o GOOGLEFINANCE histórico): o
     * Desempenho explica como os passar a valor e o Hoje deixa as ações sozinhas de fora.
     */
    @Test
    fun mesAMesDasAcoesPorFixar() {
        abrir(dados = comSeriePorFixar(amostra))
        esperar("Ações hoje")
        deslizarPara(5)
        esperar("em dólares): carteira ")
        tocarSeparador("Desempenho")
        deslizarPara(5)
        esperar("Faltam 50 meses em valor na tab Ações Histórico")
        esperar("2. Copia C11:C60 e cola só os valores (Ctrl+Shift+V).")
        esperar("Daí para a frente, a ponte fixa sozinha cada fim de mês.")
        foto("15h-desempenho-mes-a-mes-por-fixar")
    }

    /** A série das ações como chega de uma folha onde só o mês em curso tem valor (os outros ainda têm a fórmula). */
    private fun comSeriePorFixar(json: String): String {
        val raiz = JSONObject(json)
        val s = raiz.getJSONObject("dados").getJSONObject("serieAcoes")
        val meses = s.getJSONArray("meses")
        for (k in 0 until meses.length() - 1) {
            meses.getJSONObject(k).put("valorUsd", JSONObject.NULL).put("ror", JSONObject.NULL)
        }
        meses.getJSONObject(meses.length() - 1).put("ror", JSONObject.NULL)
        s.put("porFixar", meses.length() - 1)
        s.put("celulasPorFixar", "C11:C60")
        return raiz.toString()
    }

    private fun comMudancas(json: String): String {
        val raiz = JSONObject(json)
        val d = raiz.getJSONObject("dados")
        val posicoes = d.getJSONArray("posicoes")
        for (k in 0 until posicoes.length()) {
            val p = posicoes.getJSONObject(k)
            when (p.getString("ticker")) {
                "ALFA" -> p.put("sinal", "🟢 Reforçar até ao alvo")
                "GIRA" -> p.put("varDiaPct", -0.072)
            }
        }
        val watchlist = d.getJSONArray("watchlist")
        for (k in 0 until watchlist.length()) {
            val w = watchlist.getJSONObject(k)
            if (w.getString("ticker") == "KAPA") w.put("sinal", "🟢 Subvalorizada")
        }
        return raiz.toString()
    }
}
