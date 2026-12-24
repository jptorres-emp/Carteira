package app.carteira.atualizacao

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.IntentCompat
import androidx.core.content.pm.PackageInfoCompat
import app.carteira.BuildConfig
import app.carteira.alertas.Notificacoes
import app.carteira.dados.Repositorio
import java.io.File
import kotlinx.coroutines.flow.MutableSharedFlow

/** Quem instala o APK: o Android ou, nos testes, um substituto. */
interface Instalador {
    /** O Android já deixa a Carteira instalar apps? Autoriza-se uma vez, no ecrã de [autorizacao]. */
    fun autorizado(): Boolean

    fun autorizacao(): Intent

    /** Onde guardar o APK enquanto chega (apaga o que lá estiver de outra tentativa). */
    fun preparar(versao: VersaoPublicada): File

    /** Entrega o APK ao Android. O que acontecer a seguir chega pelo [RecetorInstalacao]. */
    fun instalar(apk: File)
}

/** As instalações que não chegaram ao fim, com a razão. (Se corre bem, o Android fecha a app para a trocar.) */
object InstalacoesFalhadas {
    val mensagens = MutableSharedFlow<String>(extraBufferCapacity = 4)
}

/**
 * Atualiza a própria app com o PackageInstaller. A partir do Android 12, uma app pode atualizar-se a si mesma sem
 * mais perguntas (UPDATE_PACKAGES_WITHOUT_USER_ACTION); se o telemóvel quiser confirmar, ou se for mais antigo,
 * aparece a pergunta normal. O Android só aceita um APK assinado com a mesma chave desta versão.
 */
class InstaladorAndroid(private val contexto: Context) : Instalador {

    override fun autorizado(): Boolean = contexto.packageManager.canRequestPackageInstalls()

    override fun autorizacao(): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${contexto.packageName}"))

    override fun preparar(versao: VersaoPublicada): File {
        limpar(contexto)
        return File(pasta(contexto).apply { mkdirs() }, versao.ficheiro)
    }

    override fun instalar(apk: File) {
        val info = contexto.packageManager.getPackageArchiveInfo(apk.path, 0)
        if (info == null || info.packageName != contexto.packageName || PackageInfoCompat.getLongVersionCode(info) <= BuildConfig.VERSION_CODE) {
            throw ErroAtualizacao("O ficheiro não é uma versão mais recente da Carteira.")
        }
        val instalador = contexto.packageManager.packageInstaller
        // As sessões de tentativas anteriores que ficaram a meio.
        instalador.mySessions.forEach { s -> runCatching { instalador.abandonSession(s.sessionId) } }
        val parametros = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(contexto.packageName)
            setSize(apk.length())
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
        }
        val id = instalador.createSession(parametros)
        try {
            instalador.openSession(id).use { sessao ->
                sessao.openWrite("carteira.apk", 0, apk.length()).use { saida ->
                    apk.inputStream().use { it.copyTo(saida) }
                    sessao.fsync(saida)
                }
                sessao.commit(resposta(id).intentSender)
            }
        } catch (e: Exception) {
            runCatching { instalador.abandonSession(id) }
            throw e
        }
    }

    /** O Android escreve o resultado neste aviso, por isso tem de se poder alterar (e só chega a este recetor). */
    private fun resposta(id: Int): PendingIntent {
        val alteravel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        return PendingIntent.getBroadcast(
            contexto,
            id,
            Intent(contexto, RecetorInstalacao::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or alteravel,
        )
    }

    companion object {
        private fun pasta(contexto: Context) = File(contexto.cacheDir, "atualizacao")

        /** Apaga o APK descarregado: depois de instalado não faz falta. */
        fun limpar(contexto: Context) {
            runCatching { pasta(contexto).deleteRecursively() }
        }
    }
}

/** A resposta do Android a uma instalação: pede para confirmar ou diz porque falhou. */
class RecetorInstalacao : BroadcastReceiver() {
    override fun onReceive(contexto: Context, intent: Intent) {
        when (val estado = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirmar = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java) ?: return
                runCatching { contexto.startActivity(confirmar.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    .onFailure { InstalacoesFalhadas.mensagens.tryEmit("O Android não mostrou o pedido para confirmar. Tenta outra vez.") }
            }
            PackageInstaller.STATUS_SUCCESS -> Unit
            else -> InstalacoesFalhadas.mensagens.tryEmit(
                explicar(estado, intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)),
            )
        }
    }

    companion object {
        internal fun explicar(estado: Int, detalhe: String?): String {
            val texto = when (estado) {
                PackageInstaller.STATUS_FAILURE_ABORTED -> return "A instalação foi cancelada."
                PackageInstaller.STATUS_FAILURE_BLOCKED -> "O telemóvel bloqueou a instalação."
                PackageInstaller.STATUS_FAILURE_CONFLICT, PackageInstaller.STATUS_FAILURE_INCOMPATIBLE ->
                    "Esta versão não se instala por cima da que tens."
                PackageInstaller.STATUS_FAILURE_STORAGE -> "Falta espaço no telemóvel."
                else -> "O Android não instalou a versão nova."
            }
            return texto + if (detalhe.isNullOrBlank()) "" else " ($detalhe)"
        }
    }
}

/** Já na versão nova: apaga o APK e, se foi a app a atualizar-se, avisa que pode voltar a abrir (o Android fechou-a). */
class RecetorAtualizada : BroadcastReceiver() {
    override fun onReceive(contexto: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        InstaladorAndroid.limpar(contexto)
        val repositorio = Repositorio(contexto)
        if (repositorio.atualizacaoPedida) {
            repositorio.atualizacaoPedida = false
            Notificacoes.mostrarAtualizada(contexto, BuildConfig.VERSION_NAME)
        }
    }
}
