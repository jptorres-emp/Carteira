package app.carteira.widgets

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Bundle

/**
 * O que os três widgets têm em comum: desenham-se com a última cópia dos dados (em segundo plano), redesenham-se ao
 * mudar de tamanho e o ↻ pede dados novos à ponte. Com algum widget no ecrã, a app pede-os sozinha de 3 em 3 horas.
 */
abstract class WidgetBase(private val tipo: TipoWidget) : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        Widgets.desenharDepois(this, context, appWidgetManager, tipo, appWidgetIds)
        AtualizadorWidgets.agendar(context)
    }

    override fun onAppWidgetOptionsChanged(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int, newOptions: Bundle) {
        Widgets.desenharDepois(this, context, appWidgetManager, tipo, intArrayOf(appWidgetId))
    }

    override fun onEnabled(context: Context) {
        AtualizadorWidgets.agendar(context)
    }

    /** O último widget deste tipo saiu: sem nenhum widget, deixa de pedir dados em segundo plano. */
    override fun onDisabled(context: Context) {
        AtualizadorWidgets.agendar(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Widgets.ACAO_ATUALIZAR) {
            Widgets.pedirDadosNovos(context)
            return
        }
        super.onReceive(context, intent)
    }
}

/** O património, o dia e o mês (como o topo do Hoje). */
class WidgetPatrimonio : WidgetBase(TipoWidget.PATRIMONIO)

/** Onde me situo: a carteira por ano contra o S&P 500, o mundo e a taxa sem risco. */
class WidgetObjetivos : WidgetBase(TipoWidget.OBJETIVOS)

/** O reforço do mês, os dividendos e o que as regras pedem (como o "Fazer agora" do Hoje). */
class WidgetFazerAgora : WidgetBase(TipoWidget.FAZER_AGORA)
