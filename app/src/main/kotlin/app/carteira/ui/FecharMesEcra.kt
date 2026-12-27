package app.carteira.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.carteira.dados.AnalisePatrimonio
import app.carteira.dados.CampoSaldo
import app.carteira.dados.Dados
import app.carteira.dados.EdicaoSaldos
import app.carteira.dados.Ganhos
import app.carteira.dados.Saldo
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs

/** Com a ponte v12, o mês corrente e o anterior fecham-se com os saldos; os mais antigos só se corrigem. */
internal fun fechaComSaldos(d: Dados?, ecra: Ecra.AtualizarPatrimonio): Boolean =
    d != null && !ecra.soTotal && d.saldos.any { it.valorEditavel }

/**
 * Edita os saldos da tab Investimentos (contas, certificados, PPR…) e, no fim do mês, fecha-o com eles: a ponte grava os
 * saldos, o Net Worth, o Portefólio e o S&P 500 do mês. As ações e os ETFs vêm da Carteira e não se editam.
 */
@Composable
fun FecharMesEcra(estado: Estado, vm: CarteiraViewModel, ecra: Ecra.AtualizarPatrimonio) {
    val d = estado.dados ?: return SemDados(estado, vm)
    val hoje = runCatching { LocalDate.parse(d.meta.hoje.take(10)) }.getOrDefault(LocalDate.now())
    val corrente = hoje.toString().take(7)
    val anterior = AnalisePatrimonio.somarMeses(corrente, -1)
    val porMes = d.evolucao.associateBy { it.mes }
    // No início do mês, o que faz sentido fechar é o que acabou.
    // O mês anterior só se fecha se ainda estiver vazio: já fechado, os saldos e os preços de hoje estragavam o valor certo.
    val anteriorPorFechar = porMes[anterior] != null && porMes[anterior]?.netWorthFolhaEur == null
    val sugerido = if (hoje.dayOfMonth <= 10 && anteriorPorFechar) anterior else corrente
    var escolhido by rememberSaveable { mutableStateOf(ecra.mes?.takeIf { it == corrente || it == anterior } ?: sugerido) }
    val mes = if (escolhido == anterior && !anteriorPorFechar) corrente else escolhido
    var campo by rememberSaveable { mutableStateOf(CampoSaldo.VALOR) }
    // O que escreveste; limpa-se quando a folha volta com os saldos novos.
    var textos by rememberSaveable(d.saldos.hashCode()) { mutableStateOf(HashMap<String, String>()) }
    val edicao = remember(d, textos) { EdicaoSaldos(d.saldos, textos, Formatos::lerNumero) }
    val total = d.patrimonio?.totalEur
    val novo = total?.plus(edicao.diferencaEur)
    val naFolha = porMes[mes]?.netWorthFolhaEur
    val nomeMes = mesLongo(mes).substringBefore(" de ")
    val base = porMes[AnalisePatrimonio.somarMeses(mes, -1)]?.netWorthFolhaEur

    // Nada vai para a folha sem passar pela revisão: o que lá está e o que fica.
    var rever by rememberSaveable { mutableStateOf<Revisao?>(null) }
    BackHandler(enabled = rever != null) { rever = null }
    val aRever = rever
    if (aRever != null && !estado.privado) {
        RevisaoEcra(d, estado, aRever, mes, edicao, naFolha, novo, aoVoltar = { rever = null }) {
            if (aRever == Revisao.FECHO) {
                vm.fecharMes(mes, edicao.alteracoes) { ok -> if (ok) vm.voltar() }
            } else {
                vm.gravarSaldos(edicao.alteracoes) { ok -> if (ok) rever = null }
            }
        }
        return
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .imePadding()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (estado.privado) {
            Text("Os valores estão escondidos. Mostra-os para editares os saldos.", style = MaterialTheme.typography.bodyMedium)
            OutlinedButton(onClick = { vm.alternarPrivacidade() }, modifier = Modifier.fillMaxWidth()) { Text("Mostrar valores") }
            return@Column
        }
        Cartao {
            TextoPequeno("Património com estes saldos")
            Text(
                Formatos.eur(novo, 2),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.SemiBold,
            )
            if (total != null && abs(edicao.diferencaEur) >= 0.005) {
                LinhaValor("Mudança nos saldos", Formatos.eurSinal(edicao.diferencaEur, 2))
            }
            if (base != null && novo != null) {
                LinhaValor("Face a ${mesLongo(AnalisePatrimonio.somarMeses(mes, -1)).substringBefore(" de ")}", Formatos.eurSinal(novo - base, 0))
            }
        }
        Cartao(
            "Saldos",
            dica = "São as células da tab Investimentos que preenches à mão. As ações e os ETFs vêm da Carteira e as linhas " +
                "com fórmula não se editam aqui. Nas contas em que o valor atual é igual ao investido há um saldo só.",
        ) {
            Seletor(CampoSaldo.entries.map { it.rotulo }, campo.rotulo) { r -> campo = CampoSaldo.entries.first { it.rotulo == r } }
            if (campo == CampoSaldo.TAXA) {
                TextoPequeno("Quanto cada um rende por ano: dividendos nas ações e nos ETFs, juros nos certificados, no P2P e nas contas.")
            }
            d.saldos.groupBy { it.grupo }.forEach { (grupo, linhas) ->
                if (grupo != null) {
                    HorizontalDivider(color = corBordaCartao())
                    Text(nomeDoGrupo(grupo), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                }
                linhas.forEach { s ->
                    val chave = EdicaoSaldos.chave(s, campo)
                    LinhaSaldo(
                        s, campo, textos[chave] ?: paraEditar(s.de(campo), campo),
                        mudou = edicao.alteracoes.any { it.saldo == s && it.campo == campo },
                        invalido = chave in edicao.invalidos,
                    ) { texto -> textos = HashMap(textos).apply { put(chave, texto) } }
                }
            }
        }
        val pronto = edicao.invalidos.isEmpty()
        if (!pronto) Text("Há um valor inválido.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        OutlinedButton(
            onClick = { rever = Revisao.SALDOS },
            enabled = pronto && edicao.alteracoes.isNotEmpty() && !estado.aEnviar,
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Guardar só os saldos") }

        Cartao(
            "Fechar o mês",
            dica = "Grava os saldos e, na tab Evolução Patrimonial, o Net Worth do mês, o Portefólio ($) e o S&P500 ($). " +
                "Em dezembro grava também o câmbio e os fechos do ano, que a comparação do ano seguinte precisa.\n\nO " +
                "Portefólio e o S&P 500 usam os preços do momento: o melhor é fechar no último dia, depois das 21h. Se " +
                "fechares antes, podes fechar outra vez até ao fim do mês. Um mês que já acabou só recebe esses dois valores " +
                "até ao dia 5 e se estiverem vazios.",
        ) {
            if (anteriorPorFechar) {
                Seletor(listOf(mesCurto(anterior), mesCurto(corrente)), mesCurto(mes)) { r -> escolhido = if (r == mesCurto(anterior)) anterior else corrente }
            } else {
                porMes[anterior]?.netWorthFolhaEur?.let {
                    LinhaValor("${maiuscula(mesLongo(anterior))} · já fechado", Formatos.eur(it, 2))
                }
            }
            LinhaValor("Na folha, em ${mesLongo(mes)}", naFolha?.let { Formatos.eur(it, 2) } ?: "por fechar")
            val faltam = YearMonth.parse(corrente).lengthOfMonth() - hoje.dayOfMonth
            if (mes == corrente && faltam > 0) {
                TextoPequeno("Faltam $faltam ${if (faltam == 1) "dia" else "dias"} para o fim do mês. Se fechares já, podes fechar outra vez até lá.")
            } else if (mes == anterior) {
                TextoPequeno("Usa os saldos e os preços de hoje, não os do fim de $nomeMes.", cor = Paleta.ambar)
            }
            BotaoEnviar("Rever e fechar $nomeMes", pronto && novo != null && novo > 0, estado.aEnviar) { rever = Revisao.FECHO }
        }
        TextButton(onClick = { vm.irPara(Ecra.AtualizarPatrimonio(anterior, soTotal = true)) }) { Text("Corrigir o total de um mês antigo") }
        Spacer(Modifier.size(80.dp))
    }
}

private enum class Revisao { SALDOS, FECHO }

/** A revisão antes de gravar: cada valor como está na folha e como fica, e o que o fecho escreve no mês. */
@Composable
private fun RevisaoEcra(
    d: Dados,
    estado: Estado,
    tipo: Revisao,
    mes: String,
    edicao: EdicaoSaldos,
    naFolha: Double?,
    novo: Double?,
    aoVoltar: () -> Unit,
    aoConfirmar: () -> Unit,
) {
    val nomeMes = mesLongo(mes).substringBefore(" de ")
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Ainda nada foi gravado. Confirma o que muda na folha.", style = MaterialTheme.typography.bodyMedium)
        if (tipo == Revisao.FECHO) {
            Cartao("Fecho de ${mesLongo(mes)}") {
                AntesDepois("Património (Net Worth)", naFolha?.let { Formatos.eur(it, 2) } ?: "vazio", Formatos.eur(novo, 2), novo?.minus(naFolha ?: novo))
                val corrente = d.meta.hoje.take(7)
                val ponto = d.evolucao.firstOrNull { it.mes == mes }
                if (mes == corrente) {
                    // Até ao fecho são fórmulas ao vivo: aqui vê-se o valor da última leitura.
                    ponto?.let { AntesDepois("Portefólio ($)", "ao vivo", "≈ " + Formatos.usd(it.carteiraUsd, 0), null) }
                    ponto?.sp500Usd?.let { AntesDepois("S&P500 ($)", "ao vivo", "≈ " + Formatos.usd(it, 0), null) }
                    TextoPequeno("Estes dois ficam com os preços do momento em que confirmares.")
                } else {
                    TextoPequeno("O Portefólio e o S&P 500 de $nomeMes só se gravam se ainda estiverem vazios, até ao dia 5.")
                }
                if (mes.endsWith("-12")) TextoPequeno("Grava também o câmbio e os fechos do ano, para a comparação do ano seguinte.")
            }
        }
        Cartao("Saldos que mudam") {
            if (edicao.alteracoes.isEmpty()) {
                Text("Nenhum: ficam todos como estão.", style = MaterialTheme.typography.bodyMedium)
            }
            edicao.alteracoes.forEach { a ->
                val nome = a.saldo.nome + if (a.campo == CampoSaldo.VALOR) "" else " · ${a.campo.rotulo.lowercase()}"
                AntesDepois(
                    nome, mostrar(a.antes, a.campo), mostrar(a.depois, a.campo),
                    if (a.campo == CampoSaldo.TAXA) null else a.depois - (a.antes ?: 0.0),
                )
            }
            if (edicao.alteracoes.any { it.campo == CampoSaldo.VALOR }) {
                HorizontalDivider(color = corBordaCartao())
                AntesDepois("Total do património", Formatos.eur(d.patrimonio?.totalEur, 2), Formatos.eur(novo, 2), edicao.diferencaEur)
            }
        }
        // Os que ficam na mesma também se vêem: é a maneira de apanhar um saldo esquecido.
        val iguais = d.saldos.filter { s -> s.valorEditavel && edicao.alteracoes.none { it.saldo == s && it.campo == CampoSaldo.VALOR } }
        if (iguais.isNotEmpty()) {
            Cartao("Ficam na mesma") { iguais.forEach { LinhaValor(it.nome, Formatos.eur(it.valorEur, 2)) } }
        }
        BotaoEnviar(if (tipo == Revisao.FECHO) "Confirmar e fechar $nomeMes" else "Confirmar e guardar", true, estado.aEnviar, aoConfirmar)
        OutlinedButton(onClick = aoVoltar, enabled = !estado.aEnviar, modifier = Modifier.fillMaxWidth()) { Text("Voltar a editar") }
        Spacer(Modifier.size(80.dp))
    }
}

/** Um valor antes e depois, com a diferença à direita. */
@Composable
private fun AntesDepois(nome: String, antes: String, depois: String, diferenca: Double?) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(nome, style = MaterialTheme.typography.bodyMedium)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(antes, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("  →  ", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(depois, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            if (diferenca != null && abs(diferenca) >= 0.005) TextoPequeno(Formatos.eurSinal(diferenca, 2))
        }
    }
}

@Composable
private fun LinhaSaldo(s: Saldo, campo: CampoSaldo, texto: String, mudou: Boolean, invalido: Boolean, aoMudar: (String) -> Unit) {
    val antes = s.de(campo)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text(s.nome, style = MaterialTheme.typography.bodyMedium)
            val novo = Formatos.lerNumero(texto)
            // Um aviso (não impede): apanha um algarismo a mais ou a menos.
            val estranho = mudou && campo != CampoSaldo.TAXA && antes != null && antes > 100 && novo != null && abs(novo / antes - 1) > 0.5
            if (campo == CampoSaldo.TAXA && novo != null && novo > 0) {
                val tipo = if (Ganhos.eDividendo(s.nome)) "dividendos" else "juros"
                TextoPequeno("≈ ${Formatos.eur(s.valorEur * novo / 100, 0)} por ano em $tipo")
            }
            if (mudou) {
                TextoPequeno(
                    "antes ${mostrar(antes, campo)}" + if (estranho) " · confirma, muda muito" else "",
                    cor = if (estranho) Paleta.ambar else MaterialTheme.colorScheme.primary,
                )
            }
        }
        if (s.editavel(campo)) {
            OutlinedTextField(
                value = texto,
                onValueChange = aoMudar,
                singleLine = true,
                isError = invalido,
                textStyle = MaterialTheme.typography.bodyMedium.merge(TextStyle(textAlign = TextAlign.End)),
                suffix = { Text(if (campo == CampoSaldo.TAXA) "%" else "€") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
                modifier = Modifier.width(150.dp).semantics { contentDescription = "${campo.rotulo}: ${s.nome}" },
            )
        } else {
            Column(horizontalAlignment = Alignment.End) {
                Text(mostrar(antes, campo), style = MaterialTheme.typography.bodyMedium)
                TextoPequeno(if (campo == CampoSaldo.INVESTIDO && s.ligado) "igual ao saldo" else "automático")
            }
        }
    }
}

private fun mostrar(x: Double?, campo: CampoSaldo): String =
    if (campo == CampoSaldo.TAXA) Formatos.pct(x, 2) else Formatos.eur(x, 2)

private fun paraEditar(x: Double?, campo: CampoSaldo): String = when {
    x == null -> ""
    campo == CampoSaldo.TAXA -> Formatos.paraCampo(x * 100)
    else -> Formatos.paraCampo(x)
}

/** "CONTA MISTA" → "Conta Mista". */
private fun nomeDoGrupo(g: String): String = g.lowercase().split(" ").joinToString(" ") { p -> p.replaceFirstChar { it.uppercase() } }
