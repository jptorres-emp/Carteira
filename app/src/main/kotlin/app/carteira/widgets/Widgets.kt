package app.carteira.widgets

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.ColorRes
import app.carteira.MainActivity
import app.carteira.R
import app.carteira.dados.Dados
import app.carteira.dados.MesReforco
import app.carteira.dados.MoedaComparacao
import app.carteira.dados.Repositorio
import app.carteira.ui.Preferencias
import app.carteira.ui.TipoAfazer
import java.time.LocalDate
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/** Os três widgets do ecrã inicial. */
enum class TipoWidget {
    PATRIMONIO,
    OBJETIVOS,
    FAZER_AGORA;

    val classe: Class<out AppWidgetProvider>
        get() = when (this) {
            PATRIMONIO -> WidgetPatrimonio::class.java
            OBJETIVOS -> WidgetObjetivos::class.java
            FAZER_AGORA -> WidgetFazerAgora::class.java
        }
}

/**
 * Desenhar os widgets: sempre com a última cópia dos dados que a app guardou (sem rede, rápido). A app chama
 * [atualizarTodos] depois de ler a folha e quando muda o modo privado, o reforço ou a moeda dos objetivos; o botão ↻
 * de cada widget pede dados novos à ponte (AtualizadorWidgets).
 */
object Widgets {
    /** O ↻ dos widgets: pedir dados novos à ponte. */
    const val ACAO_ATUALIZAR = "app.carteira.widgets.ATUALIZAR"

    /** Os testes desenham logo, no mesmo fio. */
    @Volatile
    var sincrono = false

    /** Enquanto o widget espera pela ponte, a hora diz "a atualizar…". */
    @Volatile
    var aAtualizar = false

    /** A última atualização pedida pelo widget falhou (sem rede, a ponte não respondeu). */
    @Volatile
    var falhou = false

    private val fio: ExecutorService by lazy { Executors.newSingleThreadExecutor() }

    private fun executar(tarefa: () -> Unit) {
        if (sincrono) tarefa() else fio.execute { runCatching(tarefa) }
    }

    fun ids(contexto: Context, tipo: TipoWidget): IntArray = runCatching {
        AppWidgetManager.getInstance(contexto).getAppWidgetIds(ComponentName(contexto, tipo.classe))
    }.getOrNull() ?: IntArray(0)

    /** Há algum widget da app no ecrã inicial? */
    fun existeAlgum(contexto: Context): Boolean = TipoWidget.entries.any { ids(contexto, it).isNotEmpty() }

    /**
     * Redesenha todos os widgets que estiverem no ecrã. Sem widgets não faz nada (é barato chamar sempre). [jaNesteFio]:
     * quem chama já está em segundo plano (o AtualizadorWidgets).
     */
    fun atualizarTodos(contexto: Context, jaNesteFio: Boolean = false) {
        val app = contexto.applicationContext
        val porTipo = TipoWidget.entries.map { it to ids(app, it) }.filter { it.second.isNotEmpty() }
        if (porTipo.isEmpty()) return
        val tarefa = {
            val gestor = AppWidgetManager.getInstance(app)
            porTipo.forEach { (tipo, ids) -> desenhar(app, gestor, tipo, ids) }
        }
        if (jaNesteFio) runCatching(tarefa) else executar(tarefa)
    }

    /** Para os AppWidgetProvider: desenha em segundo plano sem o Android matar o processo a meio (goAsync). */
    internal fun desenharDepois(recetor: BroadcastReceiver, contexto: Context, gestor: AppWidgetManager, tipo: TipoWidget, ids: IntArray) {
        val app = contexto.applicationContext
        if (sincrono) {
            desenhar(app, gestor, tipo, ids)
            return
        }
        val pendente: BroadcastReceiver.PendingResult? = runCatching { recetor.goAsync() }.getOrNull()
        fio.execute {
            runCatching { desenhar(app, gestor, tipo, ids) }
            pendente?.finish()
        }
    }

    /** O ↻: mostra "a atualizar…" e pede os dados à ponte (sem a ligação feita, abre a app). */
    internal fun pedirDadosNovos(contexto: Context) {
        val app = contexto.applicationContext
        aAtualizar = true
        falhou = false
        atualizarTodos(app)
        AtualizadorWidgets.atualizarJa(app)
    }

    fun desenhar(contexto: Context, gestor: AppWidgetManager, tipo: TipoWidget, ids: IntArray) {
        if (ids.isEmpty()) return
        val repo = Repositorio(contexto)
        val dados = runCatching { repo.lerCache() }.getOrNull()
        ids.forEach { id ->
            runCatching { gestor.updateAppWidget(id, vistas(contexto, gestor, id, tipo, dados, repo)) }
        }
    }

    // ───────────────────────────── Tamanhos ─────────────────────────────

    /** Cada widget tem versões para alturas diferentes; o Android 12+ escolhe a que cabe, nos antigos escolhe-se aqui. */
    private fun vistas(contexto: Context, gestor: AppWidgetManager, id: Int, tipo: TipoWidget, d: Dados?, repo: Repositorio): RemoteViews {
        val variantes = variantes(tipo)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return RemoteViews(variantes.associate { (tamanho, linhas) -> tamanho to construir(contexto, tipo, linhas, d, repo) })
        }
        val opcoes = gestor.getAppWidgetOptions(id)
        val largura = opcoes.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
        val altura = opcoes.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
        val escolhida = if (largura <= 0 || altura <= 0) {
            variantes[variantes.size / 2]
        } else {
            variantes.lastOrNull { (t, _) -> t.width <= largura && t.height <= altura } ?: variantes.first()
        }
        return construir(contexto, tipo, escolhida.second, d, repo)
    }

    /**
     * As versões de cada widget, da mais pequena para a maior: o tamanho mínimo (dp) e o "nível" (0 = pequeno; no
     * Fazer agora, o número de linhas).
     */
    internal fun variantes(tipo: TipoWidget): List<Pair<SizeF, Int>> = when (tipo) {
        // 0: só o número; 1: com o cabeçalho; 2: tudo (as partes do património, a legenda e o rodapé dos objetivos).
        TipoWidget.PATRIMONIO, TipoWidget.OBJETIVOS -> listOf(SizeF(100f, 40f) to 0, SizeF(180f, 100f) to 1, SizeF(180f, 130f) to 2)
        // Cada linha ocupa uns 38 dp; o cabeçalho e as margens, uns 48.
        TipoWidget.FAZER_AGORA -> listOf(
            SizeF(150f, 50f) to 1,
            SizeF(150f, 120f) to 2,
            SizeF(150f, 158f) to 3,
            SizeF(150f, 196f) to 4,
            SizeF(150f, 234f) to 5,
        )
    }

    /** Uma versão de um widget (nível como em [variantes]). Também para os testes desenharem cada uma. */
    internal fun construir(contexto: Context, tipo: TipoWidget, nivel: Int, d: Dados?, repo: Repositorio): RemoteViews {
        val f = FormatoWidget(repo.privado)
        val hoje = LocalDate.now()
        return when (tipo) {
            TipoWidget.PATRIMONIO -> patrimonio(contexto, d?.let { ConteudoWidgets.patrimonio(it, f, hoje) }, nivel, repo.configurado)
            TipoWidget.OBJETIVOS -> objetivos(
                contexto,
                d?.let { ConteudoWidgets.objetivos(it, MoedaComparacao.de(repo.moedaObjetivos), repo.compararSoAcoes) },
                nivel,
                repo.configurado,
            )
            TipoWidget.FAZER_AGORA -> {
                val prefs = Preferencias(reforcoValor = repo.reforcoValor, reforcoFracoes = repo.reforcoFracoes, etfReforco = repo.etfReforco, novoNoEtf = repo.novoNoEtf)
                val reforco = MesReforco.deTexto(repo.reforcoMes) ?: MesReforco(hoje.toString().take(7))
                fazerAgora(contexto, d?.let { ConteudoWidgets.fazerAgora(it, reforco, prefs, hoje, f) }, nivel, repo.configurado)
            }
        }
    }

    // ───────────────────────────── Desenho ─────────────────────────────

    private fun patrimonio(ctx: Context, c: ConteudoPatrimonio?, nivel: Int, configurado: Boolean): RemoteViews {
        val grande = nivel > 0
        val rv = RemoteViews(ctx.packageName, if (grande) R.layout.widget_patrimonio else R.layout.widget_patrimonio_pequeno)
        rv.setOnClickPendingIntent(android.R.id.background, abrirApp(ctx, "ECRA:Hoje"))
        if (c == null) {
            rv.setTextViewText(R.id.valor, "Carteira")
            rv.setTextViewText(R.id.variacao, semDados(configurado))
            if (grande) {
                rv.setTextViewText(R.id.titulo, "Património")
                rv.setTextViewText(R.id.quando, "")
                rv.setTextViewText(R.id.partes, "")
                rv.setViewVisibility(R.id.divisoria, View.GONE)
                botaoAtualizar(ctx, rv, TipoWidget.PATRIMONIO, configurado)
            }
            return rv
        }
        rv.setTextViewText(R.id.valor, c.valor)
        val verde = ctx.getColor(R.color.widget_verde_claro)
        val vermelho = ctx.getColor(R.color.widget_vermelho_claro)
        if (grande) {
            rv.setTextViewText(R.id.titulo, c.titulo)
            rv.setTextViewText(R.id.quando, quando(c.quando))
            val texto = SpannableStringBuilder()
            c.hoje?.let { pintado(texto, it, if (c.hojePositivo) verde else vermelho) }
            c.mes?.let {
                if (texto.isNotEmpty()) texto.append(" · ")
                pintado(texto, it, if (c.mesPositivo) verde else vermelho)
            }
            rv.setTextViewText(R.id.variacao, if (texto.isEmpty()) "Sem variação de hoje" else texto)
            rv.setTextViewText(R.id.partes, c.partes)
            val comPartes = if (nivel > 1) View.VISIBLE else View.GONE
            rv.setViewVisibility(R.id.divisoria, comPartes)
            rv.setViewVisibility(R.id.partes, comPartes)
            botaoAtualizar(ctx, rv, TipoWidget.PATRIMONIO, configurado)
        } else {
            val texto = SpannableStringBuilder()
            val curto = c.hojeCurto ?: c.mes
            val positivo = if (c.hojeCurto != null) c.hojePositivo else c.mesPositivo
            curto?.let { pintado(texto, it, if (positivo) verde else vermelho) }
            rv.setTextViewText(R.id.variacao, if (texto.isEmpty()) c.titulo else texto)
        }
        return rv
    }

    private fun objetivos(ctx: Context, c: ConteudoObjetivos?, nivel: Int, configurado: Boolean): RemoteViews {
        val grande = nivel > 0
        val rv = RemoteViews(ctx.packageName, if (grande) R.layout.widget_objetivos else R.layout.widget_objetivos_pequeno)
        rv.setOnClickPendingIntent(android.R.id.background, abrirApp(ctx, "ECRA:Objetivos"))
        if (c == null) {
            rv.setTextViewText(R.id.valor, "Objetivos")
            rv.setTextViewText(R.id.vs_sp, semDados(configurado))
            corDoTexto(ctx, rv, R.id.vs_sp, R.color.widget_texto2)
            if (grande) {
                rv.setTextViewText(R.id.titulo, "Onde me situo")
                rv.setTextViewText(R.id.legenda, "")
                rv.setViewVisibility(R.id.referencias, View.GONE)
                rv.setViewVisibility(R.id.rodape, View.GONE)
                botaoAtualizar(ctx, rv, TipoWidget.OBJETIVOS, configurado)
            }
            return rv
        }
        val corVs = when (c.vsSpAFrente) {
            true -> R.color.widget_verde
            false -> R.color.widget_vermelho
            null -> R.color.widget_texto2
        }
        if (!grande) {
            rv.setTextViewText(R.id.valor, if (c.vsSp != null) "${c.valor}/ano" else c.valor)
            rv.setTextViewText(R.id.vs_sp, c.vsSpCurto ?: c.legenda)
            corDoTexto(ctx, rv, R.id.vs_sp, corVs)
            return rv
        }
        // Sem altura para a legenda ("por ano desde…"), o "por ano" passa para o número.
        val completo = nivel > 1
        rv.setTextViewText(R.id.titulo, c.titulo)
        rv.setTextViewText(R.id.valor, if (completo || c.vsSp == null) c.valor else "${c.valor}/ano")
        rv.setTextViewText(R.id.legenda, c.legenda)
        rv.setViewVisibility(R.id.legenda, if (completo || c.vsSp == null) View.VISIBLE else View.GONE)
        if (c.vsSp != null) {
            rv.setViewVisibility(R.id.vs_sp, View.VISIBLE)
            rv.setTextViewText(R.id.vs_sp, c.vsSp)
            corDoTexto(ctx, rv, R.id.vs_sp, corVs)
        } else {
            rv.setViewVisibility(R.id.vs_sp, View.GONE)
        }
        val linhas = listOf(
            Triple(R.id.ref1, R.id.ref1_nome, Pair(R.id.ref1_valor, R.id.ref1_dif)),
            Triple(R.id.ref2, R.id.ref2_nome, Pair(R.id.ref2_valor, R.id.ref2_dif)),
            Triple(R.id.ref3, R.id.ref3_nome, Pair(R.id.ref3_valor, R.id.ref3_dif)),
        )
        rv.setViewVisibility(R.id.referencias, if (c.referencias.isEmpty()) View.GONE else View.VISIBLE)
        linhas.forEachIndexed { k, (linha, nome, valorDif) ->
            val r = c.referencias.getOrNull(k)
            if (r == null) {
                rv.setViewVisibility(linha, View.GONE)
                return@forEachIndexed
            }
            rv.setViewVisibility(linha, View.VISIBLE)
            rv.setTextViewText(nome, r.nome)
            rv.setTextViewText(valorDif.first, r.valor)
            rv.setTextViewText(valorDif.second, r.diferenca ?: "")
            corDoTexto(
                ctx, rv, valorDif.second,
                when (r.aFrente) {
                    true -> R.color.widget_verde
                    false -> R.color.widget_vermelho
                    null -> R.color.widget_texto2
                },
            )
        }
        if (c.rodape != null && completo) {
            rv.setViewVisibility(R.id.rodape, View.VISIBLE)
            rv.setTextViewText(R.id.rodape, c.rodape)
        } else {
            rv.setViewVisibility(R.id.rodape, View.GONE)
        }
        botaoAtualizar(ctx, rv, TipoWidget.OBJETIVOS, configurado)
        return rv
    }

    private fun fazerAgora(ctx: Context, c: ConteudoFazerAgora?, linhas: Int, configurado: Boolean): RemoteViews {
        val rv = RemoteViews(ctx.packageName, R.layout.widget_fazer_agora)
        rv.setOnClickPendingIntent(android.R.id.background, abrirApp(ctx, "ECRA:Hoje"))
        rv.setOnClickPendingIntent(R.id.titulo, abrirApp(ctx, "ECRA:Hoje"))
        botaoAtualizar(ctx, rv, TipoWidget.FAZER_AGORA, configurado)
        rv.removeAllViews(R.id.lista)
        if (c == null) {
            rv.setTextViewText(R.id.titulo, "Fazer agora")
            rv.setTextViewText(R.id.quando, "")
            rv.setViewVisibility(R.id.vazio, View.VISIBLE)
            rv.setTextViewText(R.id.vazio, semDados(configurado))
            return rv
        }
        // Com mais coisas do que linhas, o título diz quantas são (o resto vê-se no Hoje, com um toque).
        val mostradas = c.linhas.take(linhas.coerceAtLeast(1))
        rv.setTextViewText(R.id.titulo, if (c.linhas.size > mostradas.size) "Fazer agora · ${c.linhas.size}" else "Fazer agora")
        rv.setTextViewText(R.id.quando, quando(c.quando))
        rv.setViewVisibility(R.id.vazio, if (c.linhas.isEmpty()) View.VISIBLE else View.GONE)
        if (c.linhas.isEmpty()) rv.setTextViewText(R.id.vazio, "Nada por fazer ✓")
        mostradas.forEach { l ->
            val linha = RemoteViews(ctx.packageName, R.layout.widget_linha)
            linha.setTextViewText(R.id.linha_titulo, l.titulo)
            if (l.detalhe.isNullOrBlank()) {
                linha.setViewVisibility(R.id.linha_detalhe, View.GONE)
            } else {
                linha.setViewVisibility(R.id.linha_detalhe, View.VISIBLE)
                linha.setTextViewText(R.id.linha_detalhe, l.detalhe)
            }
            linha.setTextViewText(R.id.linha_selo, l.selo)
            corDoTexto(ctx, linha, R.id.linha_selo, corDoTipo(l.tipo))
            linha.setOnClickPendingIntent(R.id.linha, abrirApp(ctx, l.abrir))
            rv.addView(R.id.lista, linha)
        }
        return rv
    }

    @ColorRes
    private fun corDoTipo(t: TipoAfazer): Int = when (t) {
        TipoAfazer.REFORCO, TipoAfazer.COMPRA -> R.color.widget_verde
        TipoAfazer.FEITO, TipoAfazer.PRECO_COMPRA, TipoAfazer.PRECO_VENDA -> R.color.widget_cinzento
        TipoAfazer.PATRIMONIO, TipoAfazer.REDUZIR, TipoAfazer.REGRA -> R.color.widget_ambar
        TipoAfazer.DIVIDENDO -> R.color.widget_dourado
        TipoAfazer.SAIR, TipoAfazer.SETOR -> R.color.widget_vermelho
    }

    private fun semDados(configurado: Boolean) = if (configurado) "Abre a app para ler a folha." else "Abre a app para ligar à folha."

    /** A hora da leitura, ou o que se passa com o ↻. */
    private fun quando(lido: String): String = when {
        aAtualizar -> "a atualizar…"
        falhou -> "sem ligação · $lido"
        else -> lido
    }

    private fun pintado(texto: SpannableStringBuilder, parte: String, cor: Int) {
        val inicio = texto.length
        texto.append(parte)
        texto.setSpan(ForegroundColorSpan(cor), inicio, texto.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }

    /** A cor de um texto a partir de um recurso: no Android 12+ resolve-se no ecrã inicial (segue o tema claro/escuro). */
    private fun corDoTexto(ctx: Context, rv: RemoteViews, id: Int, @ColorRes cor: Int) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            rv.setColorStateList(id, "setTextColor", cor)
        } else {
            rv.setTextColor(id, ctx.getColor(cor))
        }
    }

    private fun botaoAtualizar(ctx: Context, rv: RemoteViews, tipo: TipoWidget, configurado: Boolean) {
        rv.setOnClickPendingIntent(R.id.atualizar, if (configurado) pedirAtualizacao(ctx, tipo) else abrirApp(ctx, "ECRA:Hoje"))
    }

    /** Abre a app num ecrã ("ECRA:Objetivos", "P:ALFA"...); cada destino tem o seu PendingIntent. */
    internal fun abrirApp(ctx: Context, destino: String): PendingIntent {
        val intent = Intent(ctx, MainActivity::class.java)
            .setAction("app.carteira.widgets.ABRIR/$destino")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(MainActivity.EXTRA_ABRIR, destino)
        return PendingIntent.getActivity(ctx, destino.hashCode(), intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun pedirAtualizacao(ctx: Context, tipo: TipoWidget): PendingIntent {
        val intent = Intent(ctx, tipo.classe).setAction(ACAO_ATUALIZAR)
        return PendingIntent.getBroadcast(ctx, 7100 + tipo.ordinal, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }
}
