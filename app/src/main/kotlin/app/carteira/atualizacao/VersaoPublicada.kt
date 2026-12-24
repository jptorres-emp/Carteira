package app.carteira.atualizacao

import java.io.File
import java.io.IOException
import java.security.MessageDigest
import org.json.JSONArray
import org.json.JSONObject

/** Uma versão e o que trouxe, em frases curtas (do novidades.txt do repositório). */
data class Novidade(val versao: String, val notas: List<String>)

/** O que correu mal ao atualizar, já escrito para o ecrã. */
class ErroAtualizacao(mensagem: String) : IOException(mensagem)

/**
 * A última versão publicada: o versao.json que o CI deixa ao lado do APK, no ramo "apk". Só passa o que tem a forma
 * certa, para um ficheiro estragado ou trocado não chegar ao instalador.
 */
data class VersaoPublicada(
    val codigo: Int,
    val nome: String,
    val ficheiro: String,
    val tamanho: Long,
    val sha256: String,
    val novidades: List<Novidade> = emptyList(),
) {
    /** O que mudou desde a versão [instalada] (várias versões, se saltaste alguma), da mais recente para a mais antiga. */
    fun novidadesDesde(instalada: String): List<Novidade> =
        novidades.filter { it.notas.isNotEmpty() && compararVersoes(it.versao, instalada) > 0 && compararVersoes(it.versao, nome) <= 0 }

    /** O ficheiro descarregado é mesmo o anunciado: o mesmo tamanho e o mesmo resumo (sha256). */
    fun bateCertoCom(apk: File): Boolean = apk.length() == tamanho && sha256De(apk) == sha256

    companion object {
        private const val TAMANHO_MAXIMO = 200L * 1024 * 1024
        private val FICHEIRO = Regex("""carteira-\d+(\.\d+)*\.apk""")
        private val SHA256 = Regex("[0-9a-f]{64}")

        fun ler(texto: String): VersaoPublicada {
            val o = JSONObject(texto)
            val v = VersaoPublicada(
                codigo = o.getInt("codigo"),
                nome = o.getString("versao"),
                ficheiro = o.getString("ficheiro"),
                tamanho = o.getLong("tamanho"),
                sha256 = o.getString("sha256").lowercase(),
                novidades = (o.optJSONArray("novidades") ?: JSONArray()).let { lista ->
                    (0 until lista.length()).map { k ->
                        val n = lista.getJSONObject(k)
                        val notas = n.optJSONArray("notas") ?: JSONArray()
                        Novidade(n.getString("versao"), (0 until notas.length()).map { notas.getString(it) })
                    }
                },
            )
            require(v.codigo > 0) { "código ${v.codigo}" }
            require(FICHEIRO.matches(v.ficheiro)) { "ficheiro ${v.ficheiro}" }
            require(v.tamanho in 1..TAMANHO_MAXIMO) { "tamanho ${v.tamanho}" }
            require(SHA256.matches(v.sha256)) { "sha256" }
            return v
        }
    }
}

/** "1.9.0" < "1.10.0": compara número a número (o que falta conta como zero). */
fun compararVersoes(a: String, b: String): Int {
    val x = a.split('.').map { it.toIntOrNull() ?: 0 }
    val y = b.split('.').map { it.toIntOrNull() ?: 0 }
    for (k in 0 until maxOf(x.size, y.size)) {
        val c = (x.getOrElse(k) { 0 }).compareTo(y.getOrElse(k) { 0 })
        if (c != 0) return c
    }
    return 0
}

fun sha256De(ficheiro: File): String {
    val resumo = MessageDigest.getInstance("SHA-256")
    ficheiro.inputStream().use { entrada ->
        val bloco = ByteArray(64 * 1024)
        while (true) {
            val n = entrada.read(bloco)
            if (n < 0) break
            resumo.update(bloco, 0, n)
        }
    }
    return resumo.digest().joinToString("") { "%02x".format(it) }
}
