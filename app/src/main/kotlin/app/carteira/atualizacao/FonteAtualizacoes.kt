package app.carteira.atualizacao

import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** De onde vêm as versões novas: o GitHub ou, nos testes, uma resposta fixa. */
interface FonteAtualizacoes {
    suspend fun maisRecente(): VersaoPublicada

    /** Guarda o APK em [destino]; [aoReceber] vai dizendo quantos bytes já chegaram. */
    suspend fun descarregar(versao: VersaoPublicada, destino: File, aoReceber: (Long) -> Unit)
}

/**
 * O ramo "apk" do repositório, que é público: tem o último APK e o versao.json (escritos pelo CI). O [repositorio]
 * ("dono/nome") vem do próprio CI, em BuildConfig; numa versão compilada fora dele fica vazio.
 */
class AtualizacoesGitHub(
    private val repositorio: String,
    private val servidor: String = "https://raw.githubusercontent.com",
    private val ramo: String = "apk",
) : FonteAtualizacoes {

    override suspend fun maisRecente(): VersaoPublicada = withContext(Dispatchers.IO) {
        if (repositorio.isBlank()) throw ErroAtualizacao("Esta versão foi compilada à parte e não sabe onde procurar outras.")
        val texto = abrir("versao.json") { fluxo -> fluxo.bufferedReader(Charsets.UTF_8).readText() }
        try {
            VersaoPublicada.ler(texto)
        } catch (e: Exception) {
            throw ErroAtualizacao("A informação da versão nova veio estragada (${e.message}). Tenta mais tarde.")
        }
    }

    override suspend fun descarregar(versao: VersaoPublicada, destino: File, aoReceber: (Long) -> Unit) =
        withContext(Dispatchers.IO) {
            abrir(versao.ficheiro) { fluxo ->
                destino.outputStream().use { saida ->
                    val bloco = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        ensureActive()
                        val n = fluxo.read(bloco)
                        if (n < 0) break
                        total += n
                        if (total > versao.tamanho) throw ErroAtualizacao("O ficheiro é maior do que o anunciado. Tenta mais tarde.")
                        saida.write(bloco, 0, n)
                        aoReceber(total)
                    }
                }
            }
        }

    private inline fun <T> abrir(ficheiro: String, usar: (InputStream) -> T): T {
        val ligacao = URL("$servidor/$repositorio/$ramo/$ficheiro").openConnection() as HttpURLConnection
        try {
            // Sem redirecionamentos: o ficheiro vem deste servidor ou não vem.
            ligacao.instanceFollowRedirects = false
            ligacao.connectTimeout = 15_000
            ligacao.readTimeout = 30_000
            when (val codigo = ligacao.responseCode) {
                200 -> return ligacao.inputStream.use { usar(it) }
                // O GitHub guarda cópias durante 5 minutos: logo depois de publicar, o índice e o APK podem não bater.
                404 -> throw ErroAtualizacao("O ficheiro da versão nova ainda não está disponível. Tenta daqui a 5 minutos.")
                else -> throw ErroAtualizacao("O GitHub respondeu com o erro $codigo. Tenta mais tarde.")
            }
        } finally {
            ligacao.disconnect()
        }
    }
}
