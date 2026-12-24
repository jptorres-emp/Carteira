package app.carteira.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import app.carteira.BuildConfig
import app.carteira.atualizacao.VersaoPublicada
import kotlin.math.roundToInt

/** Em que ponto está a atualização da app (o cartão Atualizações, nas Definições). */
sealed interface Atualizacao {
    data object PorProcurar : Atualizacao
    data object AProcurar : Atualizacao
    data object EmDia : Atualizacao

    /** Não deu para saber se há uma versão nova. */
    data class SemResposta(val mensagem: String) : Atualizacao

    /** Há uma versão nova. [aviso]: o que correu mal na última tentativa. */
    data class Disponivel(val versao: VersaoPublicada, val aviso: String? = null) : Atualizacao
    data class ADescarregar(val versao: VersaoPublicada, val recebidos: Long = 0) : Atualizacao
    data class AInstalar(val versao: VersaoPublicada) : Atualizacao
}

/**
 * Definições: a versão instalada e, se houver outra mais recente, o que traz e o botão que a descarrega e instala. Procura
 * sozinho ao abrir o ecrã.
 */
@Composable
internal fun CartaoAtualizacoes(estado: Estado, vm: CarteiraViewModel) {
    val a = estado.atualizacao
    LaunchedEffect(Unit) { vm.procurarAtualizacao() }
    val autorizar = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { vm.voltarDaAutorizacao() }
    val parado = a is Atualizacao.EmDia || a is Atualizacao.SemResposta
    Cartao("Atualizações", acao = if (parado) "Procurar" else null, aoAcao = { vm.procurarAtualizacao() }) {
        LinhaValor("Versão instalada", BuildConfig.VERSION_NAME)
        when (a) {
            Atualizacao.PorProcurar, Atualizacao.AProcurar -> TextoPequeno("A ver se há uma versão nova…")
            Atualizacao.EmDia -> TextoPequeno("✓ É a mais recente.", cor = Paleta.verde)
            is Atualizacao.SemResposta -> TextoPequeno(a.mensagem, cor = MaterialTheme.colorScheme.error)
            is Atualizacao.Disponivel -> {
                Text("Versão ${a.versao.nome} disponível", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                a.versao.novidadesDesde(BuildConfig.VERSION_NAME).flatMap { it.notas }.forEach { TextoPequeno("• $it") }
                a.aviso?.let { TextoPequeno(it, cor = MaterialTheme.colorScheme.error) }
                if (!vm.podeInstalarApps()) {
                    TextoPequeno("Da primeira vez, o Android pede que autorizes a Carteira a instalar apps. Liga essa opção e volta aqui.")
                }
                Button(
                    onClick = {
                        if (vm.podeInstalarApps()) {
                            vm.atualizarApp()
                        } else {
                            runCatching { autorizar.launch(vm.pedirAutorizacao()) }
                                .onFailure { vm.mostrar("Autoriza a Carteira em Definições do telemóvel > Apps > Instalar apps desconhecidas.") }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Atualizar agora (${megas(a.versao.tamanho)})") }
            }
            is Atualizacao.ADescarregar -> {
                val fracao = (a.recebidos.toFloat() / a.versao.tamanho).coerceIn(0f, 1f)
                Text("A descarregar a versão ${a.versao.nome}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                LinearProgressIndicator(progress = { fracao }, modifier = Modifier.fillMaxWidth())
                TextoPequeno("${(fracao * 100).roundToInt()}% de ${megas(a.versao.tamanho)}")
            }
            is Atualizacao.AInstalar -> {
                Text("A instalar a versão ${a.versao.nome}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                TextoPequeno("Se o Android perguntar, confirma. A app fecha-se sozinha para se trocar: volta a abri-la daqui a uns segundos.")
            }
        }
    }
}

/** 13 461 593 → "13 MB". */
private fun megas(bytes: Long): String = "${(bytes / 1_000_000.0).roundToInt().coerceAtLeast(1)}${Formatos.NB}MB"
