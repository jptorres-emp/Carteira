package app.carteira

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.work.Configuration
import androidx.work.ListenableWorker
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import app.carteira.dados.FonteDados
import app.carteira.dados.Ponte
import app.carteira.dados.Repositorio
import app.carteira.widgets.AtualizadorWidgets
import app.carteira.widgets.TipoWidget
import app.carteira.widgets.WidgetFazerAgora
import app.carteira.widgets.WidgetObjetivos
import app.carteira.widgets.Widgets
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Uma resposta fixa da ponte (dados inventados). */
private class FonteFixa(val dados: String) : FonteDados {
    override suspend fun dados(): String = dados
    override suspend fun ping(): String = """{"ok":true,"versaoPonte":10,"folha":"Carteira de teste"}"""
    override suspend fun enviar(pedido: JSONObject): String = """{"ok":true}"""
}

/**
 * Os widgets do ecrã inicial com a amostra dos ecrãs: cada tamanho desenhado como no telemóvel (capturas em
 * app/build/screenshots), o modo privado, sem dados, e o ↻ que pede dados novos à ponte.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "pt-rPT-w411dp-h891dp-xhdpi")
class WidgetsTest {

    private val app get() = RuntimeEnvironment.getApplication()

    private val amostra: String by lazy {
        javaClass.classLoader!!.getResourceAsStream("amostra-ecras.json")!!.bufferedReader(Charsets.UTF_8).use { it.readText() }
    }

    private val repo get() = Repositorio(app)

    @Before
    fun preparar() {
        // O WorkManager dos testes: guarda os pedidos mas não os corre sozinho (precisam de rede).
        WorkManagerTestInitHelper.initializeTestWorkManager(app, Configuration.Builder().setExecutor(SynchronousExecutor()).build())
        Widgets.sincrono = true
        Widgets.aAtualizar = false
        Widgets.falhou = false
        app.getSharedPreferences("carteira", Context.MODE_PRIVATE).edit().clear()
            .putString("url", "https://script.google.com/macros/s/teste/exec")
            .putString("chave", "chave-de-teste")
            .putBoolean("comparar_so_acoes", false)
            .putBoolean("novo_no_etf", false)
            .commit()
        repo.guardarCache(amostra)
    }

    @After
    fun repor() {
        Widgets.sincrono = false
        Widgets.aAtualizar = false
        Widgets.falhou = false
        AtualizadorWidgets.criarFonte = { url, chave -> Ponte(url, chave) }
    }

    /**
     * Desenha uma versão de um widget (nível como em Widgets.variantes) com o tamanho dado em dp, sobre a cor de um
     * fundo de ecrã, e guarda a captura. Devolve a vista para ver os textos.
     */
    private fun desenhar(nome: String, tipo: TipoWidget, nivel: Int, larguraDp: Int, alturaDp: Int): View {
        val r = repo
        val vista = Widgets.construir(app, tipo, nivel, r.lerCache(), r).apply(app, FrameLayout(app))
        val densidade = app.resources.displayMetrics.density
        val w = (larguraDp * densidade).roundToInt()
        val h = (alturaDp * densidade).roundToInt()
        vista.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        vista.layout(0, 0, w, h)
        val margem = (16 * densidade).roundToInt()
        val imagem = Bitmap.createBitmap(w + 2 * margem, h + 2 * margem, Bitmap.Config.ARGB_8888)
        Canvas(imagem).run {
            drawColor(0xFF6B7A99.toInt())
            translate(margem.toFloat(), margem.toFloat())
            vista.draw(this)
        }
        val pasta = File("build/screenshots").apply { mkdirs() }
        File(pasta, "$nome.png").outputStream().use { imagem.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return vista
    }

    /** Os textos à vista (sem os escondidos), com espaços normais em vez dos inquebráveis. */
    private fun textos(v: View): List<String> = when {
        v.visibility != View.VISIBLE -> emptyList()
        v is TextView -> listOf(v.text.toString().replace(' ', ' '))
        v is ViewGroup -> (0 until v.childCount).flatMap { textos(v.getChildAt(it)) }
        else -> emptyList()
    }

    private fun contem(v: View, texto: String) {
        val t = textos(v)
        assertTrue("\"$texto\" não está em $t", t.any { it.contains(texto) })
    }

    @Test
    fun patrimonio() {
        val grande = desenhar("50-widget-patrimonio", TipoWidget.PATRIMONIO, 2, 300, 140)
        contem(grande, "Património")
        contem(grande, "31 894 €")
        contem(grande, "Ações 12 551 € · ETFs 5 344 € · Resto 14 000 €")
        contem(grande, " hoje")
        // Com menos altura, sem as partes.
        val medio = desenhar("50c-widget-patrimonio-medio", TipoWidget.PATRIMONIO, 1, 300, 110)
        contem(medio, "31 894 €")
        assertFalse(textos(medio).any { it.contains("Ações") })
        val pequeno = desenhar("50b-widget-patrimonio-pequeno", TipoWidget.PATRIMONIO, 0, 170, 64)
        contem(pequeno, "31 894 €")
        assertFalse(textos(pequeno).any { it.contains("Ações") })
    }

    @Test
    fun ondeMeSituo() {
        val grande = desenhar("51-widget-objetivos", TipoWidget.OBJETIVOS, 2, 330, 140)
        contem(grande, "Onde me situo · em euros")
        contem(grande, "+6,6%")
        contem(grande, "▼ 4,9 pp atrás do S&P 500")
        contem(grande, "Sem risco")
        contem(grande, "+4,0 pp")
        contem(grande, "3 de 7 objetivos no caminho")
        val pequeno = desenhar("51b-widget-objetivos-pequeno", TipoWidget.OBJETIVOS, 0, 170, 64)
        contem(pequeno, "+6,6%/ano")
        contem(pequeno, "▼ 4,9 pp vs S&P 500")
        // Com menos altura: o "por ano" vai para o número e o rodapé sai.
        val medio = desenhar("51d-widget-objetivos-medio", TipoWidget.OBJETIVOS, 1, 330, 110)
        contem(medio, "+6,6%/ano")
        contem(medio, "Sem risco")
        assertFalse(textos(medio).any { it.contains("objetivos no caminho") })
        // A moeda é a do ecrã Objetivos.
        app.getSharedPreferences("carteira", Context.MODE_PRIVATE).edit().putString("moeda_objetivos", "Em dólares").commit()
        val usd = desenhar("51c-widget-objetivos-dolares", TipoWidget.OBJETIVOS, 2, 330, 140)
        contem(usd, "Onde me situo · em dólares")
        contem(usd, "+11,0%")
        // Por omissão, a app compara só as ações.
        app.getSharedPreferences("carteira", Context.MODE_PRIVATE).edit().remove("comparar_so_acoes").commit()
        contem(desenhar("51e-widget-objetivos-so-acoes", TipoWidget.OBJETIVOS, 2, 330, 140), "Só ações · em dólares")
    }

    @Test
    fun fazerAgoraConformeAAltura() {
        // Duas linhas: o reforço e os dividendos do mês; o título diz que são 8 ao todo.
        val baixo = desenhar("52-widget-fazer-agora-2-linhas", TipoWidget.FAZER_AGORA, 2, 330, 130)
        contem(baixo, "Fazer agora · 8")
        contem(baixo, "por investir")
        contem(baixo, "Dividendos de novembro")
        assertFalse(textos(baixo).any { it.contains("BORE") })
        // Cinco: também o que as regras pedem (reduzir a BORE, sair da CAST).
        val alto = desenhar("52b-widget-fazer-agora-5-linhas", TipoWidget.FAZER_AGORA, 5, 330, 250)
        contem(alto, "BORE")
        contem(alto, "Sair")
        contem(alto, "Reforço")
        val pequeno = desenhar("52c-widget-fazer-agora-1-linha", TipoWidget.FAZER_AGORA, 1, 250, 80)
        contem(pequeno, "por investir")
    }

    /** O widget segue a escolha «Só o ETF global» guardada no telemóvel. */
    @Test
    fun fazerAgoraSoComOEtfGlobal() {
        contem(desenhar("52d-widget-fazer-agora-com-acoes", TipoWidget.FAZER_AGORA, 2, 330, 130), "GIRA, MUND")
        repo.novoNoEtf = true
        val v = desenhar("52e-widget-fazer-agora-so-etf", TipoWidget.FAZER_AGORA, 2, 330, 130)
        contem(v, "→ MUND")
        assertFalse(textos(v).toString(), textos(v).any { it.contains("GIRA, MUND") })
    }

    @Test
    fun modoPrivadoEscondeOsValores() {
        app.getSharedPreferences("carteira", Context.MODE_PRIVATE).edit().putBoolean("privado", true).commit()
        val v = desenhar("53-widget-patrimonio-privado", TipoWidget.PATRIMONIO, 2, 300, 140)
        contem(v, "••• €")
        val comValor = Regex("\\d €")
        assertFalse(textos(v).toString(), textos(v).any { comValor.containsMatchIn(it) })
        val f = desenhar("53b-widget-fazer-agora-privado", TipoWidget.FAZER_AGORA, 3, 330, 170)
        assertFalse(textos(f).toString(), textos(f).any { comValor.containsMatchIn(it) })
    }

    @Test
    fun semDadosPedeParaAbrirAApp() {
        File(app.filesDir, "dados.json").delete()
        contem(desenhar("54-widget-sem-dados", TipoWidget.FAZER_AGORA, 2, 330, 130), "Abre a app para ler a folha.")
        app.getSharedPreferences("carteira", Context.MODE_PRIVATE).edit().clear().commit()
        contem(desenhar("54b-widget-sem-ligacao", TipoWidget.OBJETIVOS, 1, 330, 140), "Abre a app para ligar à folha.")
    }

    @Test
    @Config(qualifiers = "+night")
    fun temaEscuro() {
        desenhar("55-escuro-widget-objetivos", TipoWidget.OBJETIVOS, 2, 330, 140)
        desenhar("55b-escuro-widget-fazer-agora", TipoWidget.FAZER_AGORA, 4, 330, 210)
        desenhar("55c-escuro-widget-patrimonio", TipoWidget.PATRIMONIO, 2, 300, 140)
    }

    /** Um widget no ecrã: o sistema chama o onUpdate; o ↻ pede dados à ponte e a cópia nova fica para a app e os widgets. */
    @Test
    fun noEcraEAtualizar() {
        val novos = amostra.replace("2026-11-16T09:40:00+00:00", "2026-11-17T18:05:00+00:00")
        AtualizadorWidgets.criarFonte = { _, _ -> FonteFixa(novos) }
        val gestor = AppWidgetManager.getInstance(app)
        val id = shadowOf(gestor).createWidget(WidgetFazerAgora::class.java, R.layout.widget_inicial)
        assertTrue(Widgets.ids(app, TipoWidget.FAZER_AGORA).contains(id))
        assertTrue(Widgets.existeAlgum(app))
        assertEquals(0, Widgets.ids(app, TipoWidget.PATRIMONIO).size)
        // Com um widget no ecrã, os dados novos pedem-se sozinhos de 3 em 3 horas.
        val periodico = WorkManager.getInstance(app).getWorkInfosForUniqueWork(AtualizadorWidgets.PERIODICO).get()
        assertEquals(listOf(WorkInfo.State.ENQUEUED), periodico.map { it.state })

        // O ↻: fica "a atualizar…" até a ponte responder.
        WidgetObjetivos().onReceive(app, Intent(Widgets.ACAO_ATUALIZAR))
        assertTrue(Widgets.aAtualizar)
        contem(desenhar("56-widget-a-atualizar", TipoWidget.FAZER_AGORA, 2, 330, 130), "a atualizar…")

        // A ponte responde com dados mais recentes: a cópia muda e o widget desenha-se com eles.
        val trabalhador = TestListenableWorkerBuilder<AtualizadorWidgets>(app).build()
        assertEquals(ListenableWorker.Result.success(), runBlocking { trabalhador.doWork() })
        assertFalse(Widgets.aAtualizar)
        assertFalse(Widgets.falhou)
        assertEquals("2026-11-17T18:05:00+00:00", repo.lerCache()!!.meta.atualizadoEm)
        contem(desenhar("56b-widget-depois-de-atualizar", TipoWidget.FAZER_AGORA, 2, 330, 130), "17/11 às 18:05")

        // A ponte devolve um erro: a cópia boa fica e o widget diz que não conseguiu.
        AtualizadorWidgets.criarFonte = { _, _ -> FonteFixa("""{"ok":false,"erro":"Chave inválida."}""") }
        runBlocking { TestListenableWorkerBuilder<AtualizadorWidgets>(app).setRunAttemptCount(2).build().doWork() }
        assertEquals("2026-11-17T18:05:00+00:00", repo.lerCache()!!.meta.atualizadoEm)
        assertTrue(Widgets.falhou)
        contem(desenhar("56c-widget-sem-ligacao", TipoWidget.FAZER_AGORA, 2, 330, 130), "sem ligação · 17/11 às 18:05")
    }
}
