package app.carteira.alertas

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.carteira.dados.FonteDados
import app.carteira.dados.Ponte
import app.carteira.dados.Repositorio
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

/**
 * Verificação em segundo plano: de X em X horas (de 30 em 30 minutos com alertas de preço) pede os preços à ponte e avisa no telemóvel.
 * O Android decide a hora exata (poupança de bateria), por isso pode atrasar uns minutos.
 */
class VerificadorAlertas(contexto: Context, parametros: WorkerParameters) : CoroutineWorker(contexto, parametros) {

    override suspend fun doWork(): Result {
        val repo = Repositorio(applicationContext)
        if (!repo.configurado || !repo.precisaDeVerificar) return Result.success()
        val forcar = inputData.getBoolean(FORCAR, false)
        if (!forcar && repo.soMercadoAberto && !ServicoAlertas.mercadoAberto(ZonedDateTime.now(ServicoAlertas.ZONA))) {
            return Result.success()
        }
        return try {
            val novos = ServicoAlertas(applicationContext).verificar(criarFonte(repo.url, repo.chave))
            Notificacoes.mostrar(applicationContext, novos)
            Result.success()
        } catch (e: Exception) {
            // Sem rede ou a ponte demorou: tenta mais tarde (o Android espaça as tentativas).
            if (runAttemptCount < 2) Result.retry() else Result.success()
        }
    }

    companion object {
        private const val NOME = "verificar-alertas"
        /** Verifica mesmo com os mercados fechados (os testes usam-no). */
        const val FORCAR = "forcar"
        private const val MINUTOS_PRECO = 30L

        /** A ponte a sério; os testes trocam por uma fonte falsa. */
        @Volatile
        var criarFonte: (url: String, chave: String) -> FonteDados = { url, chave -> Ponte(url, chave) }

        /** Agenda (ou cancela) a verificação conforme as definições. Seguro de chamar muitas vezes. */
        fun agendar(contexto: Context) {
            val repo = Repositorio(contexto)
            runCatching {
                val wm = WorkManager.getInstance(contexto)
                if (!repo.precisaDeVerificar || !repo.configurado) {
                    wm.cancelUniqueWork(NOME)
                    return
                }
                // Um alerta de preço pede mais atenção do que os sinais, que mudam devagar.
                val minutos = if (repo.temAlertasPreco) MINUTOS_PRECO else repo.intervaloHoras.toLong().coerceAtLeast(1) * 60
                val pedido = PeriodicWorkRequestBuilder<VerificadorAlertas>(minutos, TimeUnit.MINUTES)
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                    .build()
                wm.enqueueUniquePeriodicWork(NOME, ExistingPeriodicWorkPolicy.UPDATE, pedido)
            }
        }
    }
}
