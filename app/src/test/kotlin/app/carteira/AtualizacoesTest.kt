package app.carteira

import app.carteira.atualizacao.AtualizacoesGitHub
import app.carteira.atualizacao.ErroAtualizacao
import app.carteira.atualizacao.VersaoPublicada
import app.carteira.atualizacao.compararVersoes
import app.carteira.atualizacao.sha256De
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** A ficha da versão publicada e a descarga do APK (com um servidor local no lugar do GitHub). */
class AtualizacoesTest {

    private val apk = ByteArray(200_000) { (it % 253).toByte() }
    private val resumo = File.createTempFile("apk", null).let { f -> f.writeBytes(apk); sha256De(f).also { f.delete() } }

    private fun ficha(mudar: JSONObject.() -> Unit = {}): String = JSONObject(
        """{"codigo":40,"versao":"1.30.0","ficheiro":"carteira-1.30.0.apk","tamanho":200000,"sha256":"$resumo",
            "novidades":[{"versao":"1.30.0","notas":["Nota A.","Nota B."]},{"versao":"1.29.0","notas":[]},
            {"versao":"1.28.0","notas":["Nota C."]},{"versao":"1.27.0","notas":["Nota D."]}]}""",
    ).apply(mudar).toString()

    @Test
    fun versoesComparamSeNumeroANumero() {
        assertTrue(compararVersoes("1.9.0", "1.10.0") < 0)
        assertTrue(compararVersoes("2.0", "1.99.9") > 0)
        assertEquals(0, compararVersoes("1.28", "1.28.0"))
    }

    @Test
    fun aFichaDizSoAsNovidadesDesdeAInstalada() {
        val v = VersaoPublicada.ler(ficha())
        assertEquals(40, v.codigo)
        assertEquals(listOf("1.30.0", "1.28.0"), v.novidadesDesde("1.27.0").map { it.versao })
        assertEquals(listOf("Nota A.", "Nota B."), v.novidadesDesde("1.29.0").flatMap { it.notas })
        assertTrue(v.novidadesDesde("1.30.0").isEmpty())
    }

    /** Uma ficha estragada (ou a apontar para outro sítio) não chega ao instalador. */
    @Test
    fun aFichaEstragadaERecusada() {
        listOf<JSONObject.() -> Unit>(
            { put("ficheiro", "../outra/coisa.apk") },
            { put("ficheiro", "https://exemplo.pt/carteira-1.30.0.apk") },
            { put("sha256", "abc") },
            { put("tamanho", 0) },
            { put("codigo", 0) },
            { remove("versao") },
        ).forEach { mudar -> assertThrows(Exception::class.java) { VersaoPublicada.ler(ficha(mudar)) } }
    }

    @Test
    fun descarregaEConfirmaOFicheiro() = runBlocking {
        comServidor(mapOf("versao.json" to ficha().toByteArray(), "carteira-1.30.0.apk" to apk)) { fonte ->
            val v = fonte.maisRecente()
            val destino = File.createTempFile("nova", ".apk")
            val passos = mutableListOf<Long>()
            fonte.descarregar(v, destino) { passos.add(it) }
            assertArrayEquals(apk, destino.readBytes())
            assertTrue(v.bateCertoCom(destino))
            assertEquals(apk.size.toLong(), passos.last())
            assertEquals(passos.sorted(), passos)
            // Um byte trocado ou a menos já não serve.
            destino.writeBytes(apk.copyOf().also { it[1000] = 0x55 })
            assertFalse(v.bateCertoCom(destino))
            destino.writeBytes(apk.copyOf(apk.size - 1))
            assertFalse(v.bateCertoCom(destino))
            destino.delete()
        }
    }

    @Test
    fun osErrosVemEscritosParaOEcra() = runBlocking {
        comServidor(emptyMap()) { fonte ->
            val e = runCatching { fonte.maisRecente() }.exceptionOrNull()
            assertTrue("$e", e is ErroAtualizacao && e.message!!.contains("Tenta daqui a 5 minutos"))
        }
        comServidor(mapOf("versao.json" to "não é json".toByteArray())) { fonte ->
            assertTrue(runCatching { fonte.maisRecente() }.exceptionOrNull() is ErroAtualizacao)
        }
        // Um ficheiro maior do que o anunciado para logo.
        comServidor(mapOf("versao.json" to ficha { put("tamanho", 1000) }.toByteArray(), "carteira-1.30.0.apk" to apk)) { fonte ->
            val destino = File.createTempFile("nova", ".apk")
            assertTrue(runCatching { fonte.descarregar(fonte.maisRecente(), destino) {} }.exceptionOrNull() is ErroAtualizacao)
            destino.delete()
        }
        val semRepositorio = runCatching { AtualizacoesGitHub("").maisRecente() }.exceptionOrNull()
        assertTrue("$semRepositorio", semRepositorio is ErroAtualizacao)
    }

    /** O novidades.txt começa pela versão desta app: é o que a versão anterior mostra antes de se atualizar. */
    @Test
    fun oNovidadesComecaPelaVersaoAtual() {
        val linhas = File("../novidades.txt").readLines(Charsets.UTF_8)
        assertEquals(BuildConfig.VERSION_NAME, linhas.first())
        assertTrue("sem novidades da ${linhas.first()}", linhas[1].startsWith("- "))
    }

    /** Um servidor HTTP mínimo, numa porta livre deste computador: serve os [ficheiros] do "ramo" apk e 404 no resto. */
    private suspend fun comServidor(ficheiros: Map<String, ByteArray>, usar: suspend (AtualizacoesGitHub) -> Unit) {
        val porta = ServerSocket(0, 5, InetAddress.getLoopbackAddress())
        val servidor = thread(isDaemon = true) {
            while (!porta.isClosed) {
                val pedido = runCatching { porta.accept() }.getOrNull() ?: break
                pedido.use { s ->
                    val leitor = s.getInputStream().bufferedReader()
                    val caminho = leitor.readLine()?.split(' ')?.getOrNull(1).orEmpty()
                    // Os cabeçalhos do pedido, até à linha vazia.
                    do { val linha = leitor.readLine() } while (!linha.isNullOrEmpty())
                    val corpo = ficheiros.entries.firstOrNull { caminho == "/dono/nome/apk/${it.key}" }?.value
                    val saida = s.getOutputStream()
                    saida.write(
                        ("HTTP/1.1 ${if (corpo == null) "404 Not Found" else "200 OK"}\r\n" +
                            "Content-Length: ${corpo?.size ?: 0}\r\nConnection: close\r\n\r\n").toByteArray(),
                    )
                    runCatching { corpo?.let { saida.write(it) } }
                    saida.flush()
                }
            }
        }
        try {
            usar(AtualizacoesGitHub("dono/nome", "http://127.0.0.1:${porta.localPort}"))
        } finally {
            porta.close()
            servidor.join(1000)
        }
    }
}
