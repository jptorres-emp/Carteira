package app.carteira.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.carteira.BuildConfig
import app.carteira.R
import app.carteira.dados.Dados
import app.carteira.dados.MoedaComparacao
import app.carteira.dados.Regra
import app.carteira.dados.Sinais

/** Separador Mais: o que não se usa todos os dias (objetivos, dividendos, vendas, watchlist, regras, alertas e definições). */
@Composable
fun MaisEcra(estado: Estado, vm: CarteiraViewModel) {
    val d = estado.dados
    ListaAtualizavel(estado, vm) {
        // Em grupos, para se encontrar mais depressa: como vais, o que decidir e a app.
        item {
            GrupoMais {
                EntradaMais(R.drawable.ic_objetivos, "Objetivos", resumoObjetivos(d, MoedaComparacao.de(estado.prefs.moedaObjetivos), estado.prefs.soAcoes)) {
                    vm.irPara(Ecra.Objetivos)
                }
                HorizontalDivider(color = corBordaCartao())
                EntradaMais(R.drawable.ic_dividendos, "Dividendos", resumoDividendos(d)) { vm.irPara(Ecra.Dividendos) }
                HorizontalDivider(color = corBordaCartao())
                // As mesmas Vendas do Desempenho (mais-valias por ano, posições fechadas e "de borla"), à mão no Mais.
                EntradaMais(R.drawable.ic_vendas, "Vendas", resumoVendas(d)) { vm.irPara(Ecra.Vendas) }
            }
        }
        item {
            GrupoMais {
                EntradaMais(R.drawable.ic_watchlist, "Watchlist", resumoWatchlist(d)) { vm.irPara(Ecra.Watchlist) }
                HorizontalDivider(color = corBordaCartao())
                EntradaMais(R.drawable.ic_regras, "Regras da carteira", resumoRegras(d)) { vm.irPara(Ecra.Regras) }
            }
        }
        item {
            GrupoMais {
                EntradaMais(R.drawable.ic_alertas, "Alertas", resumoAlertas(estado)) { vm.irPara(Ecra.Alertas) }
                HorizontalDivider(color = corBordaCartao())
                EntradaMais(R.drawable.ic_definicoes, "Definições", "Ligação à folha, preferências e alertas") { vm.irPara(Ecra.Definicoes) }
            }
        }
        item {
            TextoPequeno(
                "Versão ${BuildConfig.VERSION_NAME} da app" + (d?.let { " · ponte da folha v${it.versaoPonte}" } ?: ""),
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            )
        }
    }
}

private fun resumoDividendos(d: Dados?): String {
    if (d == null) return "Recebidos, previsão e quem paga"
    val ano = d.meta.hoje.take(4).toIntOrNull() ?: return "Recebidos, previsão e quem paga"
    val este = d.dividendos.anos.firstOrNull { it.ano == ano }
    val usd = este?.totalUsd ?: este?.meses?.sum()
    val usdEur = d.cambio.usdEur
    return if (usd != null && usdEur != null) "Recebido em $ano: ≈ ${Formatos.eur(usd * usdEur, 0)} brutos" else "Recebidos, previsão e quem paga"
}

private fun resumoWatchlist(d: Dados?): String {
    val lista = d?.watchlist ?: return "Empresas a seguir"
    val agora = lista.count { Sinais.compra(it.sinal) }
    return "${lista.size} empresas" + if (agora > 0) " · $agora com sinal de compra" else ""
}

private fun resumoRegras(d: Dados?): String {
    val regras = d?.regras ?: return "As verificações da folha"
    if (regras.isEmpty()) return "As verificações da folha"
    val avisos = regras.count { it.alerta }
    return if (avisos == 0) "Todas as ${regras.size} cumpridas" else "$avisos com aviso · ${regras.count { it.ok }} cumpridas"
}

private fun resumoAlertas(estado: Estado): String = when {
    estado.alertasNaoVistos > 0 -> "${estado.alertasNaoVistos} novos"
    estado.alertasPreco.any { it.ativo } -> plural(estado.alertasPreco.count { it.ativo }, "alerta de preço à espera", "alertas de preço à espera")
    estado.defAlertas.ativo -> "Ligados · de ${estado.defAlertas.intervaloHoras} em ${estado.defAlertas.intervaloHoras} horas"
    else -> "Desligados"
}

/** Um cartão com várias entradas do Mais. */
@Composable
private fun GrupoMais(conteudo: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = corCartao()),
        border = BorderStroke(1.dp, corBordaCartao()),
        content = conteudo,
    )
}

/** Uma entrada do Mais: ícone num círculo, o nome, o resumo e a seta. */
@Composable
private fun EntradaMais(icone: Int, titulo: String, resumo: String, aoTocar: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = aoTocar).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.size(40.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    painterResource(icone),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(titulo, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            TextoPequeno(resumo)
        }
        Spacer(Modifier.width(8.dp))
        SetaAbrir()
    }
}

// ───────────────────────────── Regras ─────────────────────────────

/** Todas as verificações da tab Regras da Carteira: primeiro as que têm aviso. */
@Composable
fun RegrasEcra(estado: Estado, vm: CarteiraViewModel) {
    val d = estado.dados ?: return SemDados(estado, vm)
    val avisos = d.regras.filter { it.alerta }
    val outras = d.regras.filter { !it.alerta }
    ListaAtualizavel(estado, vm) {
        if (d.regras.isEmpty()) {
            item { Cartao("Regras da carteira") { TextoPequeno("A ponte não trouxe a tab Regras da Carteira.") } }
            return@ListaAtualizavel
        }
        item {
            Cartao(
                if (avisos.isEmpty()) "Todas as regras cumpridas" else "${avisos.size} com aviso",
                dica = "Da tab Regras da Carteira: o que a folha verifica, o valor de hoje e o limite. ⚠ pede para agir " +
                    "(aparar, reduzir, pôr o dinheiro novo no ETF); ℹ é só informação.",
            ) {
                TextoPequeno("${d.regras.count { it.ok }} cumpridas de ${d.regras.size}")
            }
        }
        if (avisos.isNotEmpty()) item { CartaoRegras("Com aviso", avisos) }
        if (outras.isNotEmpty()) item { CartaoRegras(if (avisos.isEmpty()) "As regras" else "As outras", outras) }
    }
}

@Composable
private fun CartaoRegras(titulo: String, regras: List<Regra>) {
    Cartao(titulo) {
        regras.forEachIndexed { k, r ->
            if (k > 0) HorizontalDivider(color = corBordaCartao())
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(r.regra, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    val valores = listOfNotNull(
                        "hoje ${r.hoje}".takeIf { r.hoje.isNotBlank() },
                        "limite ${r.limite}".takeIf { r.limite.isNotBlank() && r.limite != "—" },
                    ).joinToString(" · ")
                    if (valores.isNotEmpty()) TextoPequeno(valores)
                    r.nota?.takeIf { it.isNotBlank() }?.let { TextoPequeno(it) }
                }
                Spacer(Modifier.width(8.dp))
                SeloEstado(if (r.estado.trim() == "✓") "✓ Cumpre" else r.estado.trim(), corDoEstado(r.estado))
            }
        }
    }
}
