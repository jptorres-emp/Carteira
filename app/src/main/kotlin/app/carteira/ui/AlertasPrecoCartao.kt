package app.carteira.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.carteira.alertas.AlertaPreco
import app.carteira.alertas.AlertasPreco
import app.carteira.alertas.PrecoAgora
import app.carteira.dados.Gatilhos

/** Na página de uma posição, de um ETF ou de uma empresa da Watchlist: os alertas de preço que lá puseste e o formulário para criar outro. */
@Composable
internal fun CartaoAlertasPreco(
    estado: Estado,
    vm: CarteiraViewModel,
    chave: String,
    gatilhos: Gatilhos? = null,
    valorJusto: Double? = null,
) {
    val agora = estado.dados?.let { AlertasPreco.precoAgora(it, chave) } ?: return
    val meus = estado.alertasPreco.filter { it.chave == chave }
    var aCriar by rememberSaveable(chave) { mutableStateOf(false) }
    var texto by rememberSaveable(chave) { mutableStateOf("") }
    val nivel = Formatos.lerNumero(texto)?.takeIf { it > 0 }
    val pedir = lembrarPedidoNotificacoes { concedida ->
        if (nivel != null && vm.criarAlertaPreco(chave, nivel, concedida)) {
            aCriar = false
            texto = ""
        }
    }
    Cartao("Alertas de preço") {
        meus.forEachIndexed { k, a ->
            if (k > 0) HorizontalDivider(color = corBordaCartao())
            LinhaAlertaPreco(a, agora, vm, comTicker = false)
        }
        if (!aCriar) {
            if (meus.isEmpty()) TextoPequeno("Escolhe um preço e aviso-te no telemóvel quando lá chegar.")
            OutlinedButton(onClick = { aCriar = true }, modifier = Modifier.fillMaxWidth()) { Text("Criar alerta de preço") }
            return@Cartao
        }
        if (meus.isNotEmpty()) HorizontalDivider(color = corBordaCartao())
        CampoNumero(
            texto, "Avisar quando chegar a", { texto = it },
            erro = when {
                texto.isNotBlank() && nivel == null -> "Escreve um preço, como ${Formatos.paraCampo(agora.preco)}"
                nivel != null && nivel == agora.preco -> "É o preço de agora"
                else -> null
            },
            sufixo = simboloMoeda(agora.moeda).ifEmpty { null },
        )
        TextoPequeno(
            "Agora: ${Formatos.preco(agora.preco, agora.moeda)}" +
                (nivel?.takeIf { it != agora.preco }?.let {
                    " · avisa quando ${if (it > agora.preco) "subir" else "descer"} ${Formatos.pct(kotlin.math.abs(it / agora.preco - 1))}"
                } ?: ""),
        )
        LinhaLegendas(espaco = 6.dp) {
            listOf(-0.10, -0.05, 0.05, 0.10).forEach { v ->
                AssistChip(onClick = { texto = Formatos.paraCampo(agora.preco * (1 + v)) }, label = { Text(Formatos.pctSinal(v, 0)) })
            }
            (niveisDaFolha(gatilhos) + listOfNotNull(valorJusto?.takeIf { it > 0 }?.let { "Valor justo" to it })).forEach { (nome, preco) ->
                AssistChip(onClick = { texto = Formatos.paraCampo(preco) }, label = { Text(nome) })
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { pedir() }, enabled = nivel != null && nivel != agora.preco) { Text("Guardar alerta") }
            TextButton(onClick = { aCriar = false; texto = "" }) { Text("Cancelar") }
        }
        TextoPequeno("Avisa uma vez. Vejo os preços cerca de 30 em 30 minutos, por isso um toque rápido no preço pode escapar.")
    }
}

/** Os preços de decisão da folha, para os escolher com um toque. */
private fun niveisDaFolha(g: Gatilhos?): List<Pair<String, Double>> = listOfNotNull(
    g?.comprar?.let { "Comprar" to it },
    g?.reduzir?.let { "Reduzir" to it },
    g?.vender?.let { "Vender" to it },
)

private fun simboloMoeda(moeda: String): String = when (moeda) {
    "USD" -> "$"
    "EUR" -> "€"
    "GBp", "GBX" -> "p"
    else -> moeda
}

/** Um alerta de preço, com o que falta para lá chegar (ou quando avisou). */
@Composable
internal fun LinhaAlertaPreco(a: AlertaPreco, agora: PrecoAgora?, vm: CarteiraViewModel, comTicker: Boolean) {
    val preco = Formatos.preco(a.nivel, a.moeda)
    val nome = (if (comTicker) "${a.ticker} · " else "") + (if (a.acima) "Sobe a " else "Desce a ") + preco
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(
            Modifier.weight(1f).then(if (comTicker) Modifier.clickable { abrirDono(a, agora, vm) } else Modifier),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(nome, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            TextoPequeno(
                when {
                    !a.ativo -> "Avisou ${Formatos.quando(a.avisouEm)}"
                    agora == null -> if (a.chave.startsWith("W:")) "Já não está na Watchlist" else "Já não está na carteira"
                    else -> "Agora ${Formatos.preco(agora.preco, agora.moeda)} · falta ${Formatos.pctSinal(a.nivel / agora.preco - 1)}"
                },
            )
        }
        if (!a.ativo && agora != null) {
            TextButton(
                onClick = { vm.religarAlertaPreco(a.id) },
                modifier = Modifier.semantics { contentDescription = "Repetir o alerta de ${a.ticker} a $preco" },
            ) { Text("Repetir") }
        }
        TextButton(
            onClick = { vm.apagarAlertaPreco(a.id) },
            modifier = Modifier.semantics { contentDescription = "Apagar o alerta de ${a.ticker} a $preco" },
        ) { Text("Apagar") }
    }
}

/** A página da empresa do alerta (na Watchlist, a da própria empresa e não a lista). */
private fun abrirDono(a: AlertaPreco, agora: PrecoAgora?, vm: CarteiraViewModel) =
    if (a.chave.startsWith("W:") && agora != null) vm.irPara(Ecra.EmpresaWatchlist(a.ticker)) else vm.abrir(a.chave)

/** No ecrã Alertas: todos os alertas de preço, os que esperam primeiro. */
@Composable
internal fun CartaoTodosAlertasPreco(estado: Estado, vm: CarteiraViewModel) {
    Cartao("Alertas de preço") {
        estado.alertasPreco.sortedWith(compareBy({ !it.ativo }, { it.ticker }, { it.nivel })).forEachIndexed { k, a ->
            if (k > 0) HorizontalDivider(color = corBordaCartao())
            LinhaAlertaPreco(a, estado.dados?.let { AlertasPreco.precoAgora(it, a.chave) }, vm, comTicker = true)
        }
        if (estado.alertasPreco.isEmpty()) TextoPequeno("Abre uma posição, um ETF ou uma empresa da Watchlist e escolhe o preço em que queres ser avisado.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { vm.irPara(Ecra.Posicoes) }, modifier = Modifier.weight(1f)) { Text("Ver carteira") }
            OutlinedButton(onClick = { vm.irPara(Ecra.Watchlist) }, modifier = Modifier.weight(1f)) { Text("Ver Watchlist") }
        }
    }
}
