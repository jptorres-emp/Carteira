package app.carteira.widgets

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.carteira.dados.FonteDados
import app.carteira.dados.Leitor
import app.carteira.dados.Ponte
import app.carteira.dados.Repositorio
import java.util.concurrent.TimeUnit

/**
 * Dados novos para os widgets: pede-os à ponte, guarda a cópia (a mesma da app) e redesenha. Corre quando se toca no ↻
 * e, com algum widget no ecrã, de 3 em 3 horas (o Android escolhe a hora exata, com rede).
 */
class AtualizadorWidgets(contexto: Context, parametros: WorkerParameters) : CoroutineWorker(contexto, parametros) {

    override suspend fun doWork(): Result {
        val app = applicationContext
        val repo = Repositorio(app)
        if (!repo.configurado) {
            Widgets.aAtualizar = false
            Widgets.atualizarTodos(app, jaNesteFio = true)
            return Result.success()
        }
        val resultado = try {
            val texto = criarFonte(repo.url, repo.chave).dados()
            // Só guarda uma resposta que se lê: uma página de erro não apaga a última cópia boa.
            Leitor.lerResposta(texto)
            repo.guardarCache(texto)
            Widgets.falhou = false
            Result.success()
        } catch (e: Exception) {
            Widgets.falhou = true
            if (runAttemptCount < 2) Result.retry() else Result.success()
        }
        Widgets.aAtualizar = false
        Widgets.atualizarTodos(app, jaNesteFio = true)
        return resultado
    }

    companion object {
        internal const val PERIODICO = "atualizar-widgets"
        private const val AGORA = "atualizar-widgets-agora"

        /** A ponte a sério; os testes trocam por uma fonte falsa. */
        @Volatile
        var criarFonte: (url: String, chave: String) -> FonteDados = { url, chave -> Ponte(url, chave) }

        private val comRede get() = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        /** Com algum widget no ecrã (e a ponte ligada), de 3 em 3 horas; sem nenhum, cancela. Seguro de chamar muitas vezes. */
        fun agendar(contexto: Context) {
            runCatching {
                val wm = WorkManager.getInstance(contexto)
                if (!Widgets.existeAlgum(contexto) || !Repositorio(contexto).configurado) {
                    wm.cancelUniqueWork(PERIODICO)
                    return
                }
                val pedido = PeriodicWorkRequestBuilder<AtualizadorWidgets>(3, TimeUnit.HOURS).setConstraints(comRede).build()
                wm.enqueueUniquePeriodicWork(PERIODICO, ExistingPeriodicWorkPolicy.KEEP, pedido)
            }
        }

        /** O ↻ de um widget: já (assim que houver rede). */
        fun atualizarJa(contexto: Context) {
            val agendado = runCatching {
                val pedido = OneTimeWorkRequestBuilder<AtualizadorWidgets>().setConstraints(comRede).build()
                WorkManager.getInstance(contexto).enqueueUniqueWork(AGORA, ExistingWorkPolicy.REPLACE, pedido)
            }.isSuccess
            if (!agendado) {
                Widgets.aAtualizar = false
                Widgets.atualizarTodos(contexto)
            }
        }
    }
}
