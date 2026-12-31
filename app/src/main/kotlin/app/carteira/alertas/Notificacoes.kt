package app.carteira.alertas

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import app.carteira.MainActivity
import app.carteira.R

/** Notificações dos alertas: um canal próprio e um toque que abre a empresa na app. */
object Notificacoes {
    const val CANAL = "alertas"
    private const val ID_RESUMO = 1
    private const val ID_TESTE = 2
    private const val ID_ATUALIZADA = 3
    private const val CANAL_APP = "app"
    private const val COR = 0xFF1F2A44.toInt()

    fun criarCanal(contexto: Context) {
        val canal = NotificationChannel(CANAL, "Alertas da carteira", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "Os teus alertas de preço, sinais de compra, watchlist abaixo do valor justo e variações grandes"
        }
        contexto.getSystemService(NotificationManager::class.java)?.createNotificationChannel(canal)
    }

    /** No Android 13+ é preciso autorizar; e o utilizador pode desligar as notificações da app. */
    fun podeNotificar(contexto: Context): Boolean {
        val autorizado = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(contexto, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        return autorizado && NotificationManagerCompat.from(contexto).areNotificationsEnabled()
    }

    @SuppressLint("MissingPermission")
    fun mostrar(contexto: Context, alertas: List<Alerta>) {
        if (alertas.isEmpty() || !podeNotificar(contexto)) return
        criarCanal(contexto)
        val gestor = NotificationManagerCompat.from(contexto)
        if (alertas.size == 1) {
            val a = alertas[0]
            gestor.notify(idDe(a), base(contexto, a.titulo, a.texto, a.chave).build())
            return
        }
        // Vários de uma vez: um só aviso com a lista, em vez de um por empresa. O toque abre os alertas na app.
        val caixa = NotificationCompat.InboxStyle()
        alertas.take(6).forEach { caixa.addLine(it.titulo) }
        if (alertas.size > 6) caixa.setSummaryText("e mais ${alertas.size - 6}")
        val n = base(contexto, "${alertas.size} alertas na carteira", alertas.joinToString(" · ") { it.titulo.replace(" · ", ": ") }, null)
            .setStyle(caixa)
            .setOnlyAlertOnce(false)
            .build()
        gestor.notify(ID_RESUMO, n)
    }

    /** Para confirmares que o telemóvel mostra os avisos. */
    @SuppressLint("MissingPermission")
    fun mostrarTeste(contexto: Context): Boolean {
        if (!podeNotificar(contexto)) return false
        criarCanal(contexto)
        val n = base(
            contexto,
            "Alertas ligados",
            "É assim que vais ver os sinais de compra, a watchlist e as variações grandes.",
            null,
        ).build()
        NotificationManagerCompat.from(contexto).notify(ID_TESTE, n)
        return true
    }

    /** A app atualizou-se e o Android fechou-a: um toque volta a abri-la, já na versão nova. */
    @SuppressLint("MissingPermission")
    fun mostrarAtualizada(contexto: Context, versao: String) {
        if (!podeNotificar(contexto)) return
        contexto.getSystemService(NotificationManager::class.java)?.createNotificationChannel(
            NotificationChannel(CANAL_APP, "Atualizações da app", NotificationManager.IMPORTANCE_DEFAULT),
        )
        val abrir = PendingIntent.getActivity(
            contexto,
            ID_ATUALIZADA,
            Intent(contexto, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(contexto, CANAL_APP)
            .setSmallIcon(R.drawable.ic_notificacao)
            .setColor(COR)
            .setContentTitle("Carteira atualizada")
            .setContentText("Já tens a versão $versao. Toca para abrir.")
            .setContentIntent(abrir)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(contexto).notify(ID_ATUALIZADA, n)
    }

    private fun base(contexto: Context, titulo: String, texto: String, chave: String?): NotificationCompat.Builder {
        val intencao = Intent(contexto, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MainActivity.EXTRA_ABRIR, chave ?: MainActivity.ABRIR_ALERTAS)
        }
        val pendente = PendingIntent.getActivity(
            contexto,
            (chave ?: "alertas").hashCode(),
            intencao,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(contexto, CANAL)
            .setSmallIcon(R.drawable.ic_notificacao)
            .setColor(COR)
            .setContentTitle(titulo)
            .setContentText(texto)
            .setStyle(NotificationCompat.BigTextStyle().bigText(texto))
            .setContentIntent(pendente)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
    }

    /** Um id por tipo e empresa: um aviso novo da mesma empresa substitui o anterior (cada alerta de preço tem o seu). */
    private fun idDe(a: Alerta): Int = 1000 + ("${a.tipo.name}:${a.chave}${if (a.tipo == TipoAlerta.ALVO) a.titulo else ""}".hashCode() and 0x7FFFFFF)
}
