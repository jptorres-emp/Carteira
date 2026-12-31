package app.carteira.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.carteira.dados.AnalisePatrimonio
import app.carteira.dados.Dados
import app.carteira.dados.Ganhos
import app.carteira.dados.MoedaComparacao
import app.carteira.dados.MudancaMes
import app.carteira.dados.ProjecaoRendimentos
import app.carteira.dados.Rendimentos

private const val VISTA_EVOLUCAO = "Evolução"
private const val VISTA_PLANO = "Plano"
private const val VISTA_ATIVOS = "Ativos"
private const val VISTA_RENDIMENTO = "Rendimento"

/**
 * Separador Património ("quanto tenho?"): o total no topo e, por baixo, uma vista de cada vez. Evolução (o mês a mês,
 * o ano a ano e quanto a carteira rendeu em cada ano), Plano (as metas da folha e os marcos), Ativos (a composição, a
 * alocação ideal e a segurança) e Rendimento (o que já ganhaste e perdeste, o que rende hoje e no futuro).
 */
@Composable
fun PatrimonioSeparador(estado: Estado, vm: CarteiraViewModel) {
    val d = estado.dados ?: return SemDados(estado, vm)
    val a = remember(d) { AnalisePatrimonio.de(d) }
    val rendimentos = remember(d) { Rendimentos.de(d)?.takeIf { it.tipos.isNotEmpty() } }
    // O reforço real é a média dos últimos 12 meses fechados, a mesma que a folha compara com o plano.
    val projecao = remember(d, a) { rendimentos?.let { ProjecaoRendimentos.de(d, it, a?.reforcoMedio12mEur) } }
    val ganhos = remember(d) { Ganhos.de(d) }
    val composicao = d.patrimonio?.takeIf { it.classes.isNotEmpty() }
    val temPlano = a != null && (a.metaHoje != null || a.fimDoPlano != null || a.proximoMarcoEur != null)
    // Só as vistas com alguma coisa para mostrar.
    val vistas = listOfNotNull(
        VISTA_EVOLUCAO,
        VISTA_PLANO.takeIf { temPlano },
        VISTA_ATIVOS.takeIf { composicao != null || d.alocacao != null },
        VISTA_RENDIMENTO.takeIf { rendimentos != null || ganhos != null },
    )
    var escolhida by rememberSaveable { mutableStateOf(VISTA_EVOLUCAO) }
    val vista = escolhida.takeIf { it in vistas } ?: VISTA_EVOLUCAO
    val registo = remember(d) { RegistoDoMes.de(d) }
    val comSaldos = fechaComSaldos(d, Ecra.AtualizarPatrimonio())
    ListaAtualizavel(estado, vm) {
        item {
            if (a != null) {
                TopoPatrimonio(a)
            } else {
                Cartao("Património") {
                    Text(
                        "A folha ainda não tem valores de património (tab Evolução Patrimonial, coluna Net Worth (€)).",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
        // Só pede atenção quando é altura de gravar; no resto do mês é uma linha no fim da Evolução.
        if (registo?.naAltura == true) item { CartaoRegistoAgora(registo, a, vm, comSaldos) }
        if (vistas.size > 1) item { Seletor(vistas, vista) { escolhida = it } }
        when (vista) {
            VISTA_EVOLUCAO -> itensEvolucao(d, a, vm, MoedaComparacao.de(estado.prefs.moedaObjetivos), registo, estado.prefs.soAcoes)
            VISTA_PLANO -> if (a != null) {
                if (a.metaHoje != null || a.fimDoPlano != null) item { CartaoPlano(a) }
                if (a.proximoMarcoEur != null) item { CartaoMarcos(a) }
            }
            VISTA_ATIVOS -> {
                if (composicao != null) item { CartaoComposicao(composicao, d.patrimonioPorTipo) }
                if (comSaldos) {
                    item {
                        OutlinedButton(onClick = { vm.irPara(Ecra.AtualizarPatrimonio()) }, modifier = Modifier.fillMaxWidth()) {
                            Text("Editar saldos")
                        }
                    }
                }
                d.alocacao?.let { alocacao ->
                    if (alocacao.classes.isNotEmpty()) item { CartaoAlocacaoIdeal(alocacao) }
                    if (alocacao.reservaHoje != null || alocacao.quedaHoje != null) item { CartaoSeguranca(alocacao) }
                }
            }
            VISTA_RENDIMENTO -> {
                val comIrs = estado.prefs.irsRendimentos
                if (ganhos != null) item { CartaoGanhos(ganhos) }
                if (rendimentos != null) item { CartaoRendimentos(rendimentos, comIrs) }
                if (projecao != null) item {
                    CartaoProjecao(
                        projecao,
                        comIrs,
                        aoMudarIrs = vm::escolherIrsRendimentos,
                        novoNoEtf = estado.prefs.novoNoEtf,
                        aoMudarNovo = vm::escolherNovoNoEtf,
                    )
                }
            }
        }
    }
}

// ───────────────────────────── Evolução ─────────────────────────────

/** moeda: a da rentabilidade por ano, a mesma do ecrã Objetivos. */
private fun LazyListScope.itensEvolucao(
    d: Dados,
    a: AnalisePatrimonio?,
    vm: CarteiraViewModel,
    moeda: MoedaComparacao,
    registo: RegistoDoMes?,
    soAcoes: Boolean,
) {
    if (a != null && a.serie.size >= 2) {
        item {
            Cartao(
                "Mês a mês",
                dica = "Da tab Evolução Patrimonial: cada mês é o património no fim do mês; o deste mês é o valor de " +
                    "agora (tab Investimentos).\n\nA mudança divide-se em duas partes: as compras menos as vendas de ações e " +
                    "ETFs, e o resto (mercado, juros, contas e certificados). Se venderes e deixares o dinheiro numa conta, a " +
                    "primeira desce e a segunda sobe: não é ganho nem perda.\n\nToca no gráfico ou " +
                    "numa barra para ver um mês.",
            ) { GraficoPatrimonio(a) }
        }
    }
    val mudancas = MudancaMes.de(d)
    if (mudancas.isNotEmpty()) item { CartaoOQueMudou(mudancas) }
    if (a != null && a.anos.isNotEmpty()) item { CartaoAnoAAno(a) }
    // Quanto a carteira rendeu em cada ano, de 1 de janeiro a 31 de dezembro.
    if (d.anoAAno?.anos?.isNotEmpty() == true) {
        item {
            CartaoRentabilidadeAnual(
                d, moeda, aoMudarMoeda = vm::escolherMoedaObjetivos, aoComparar = { vm.irPara(Ecra.Objetivos) },
                querSoAcoes = soAcoes, aoMudarSoAcoes = vm::compararSoAcoes,
            )
        }
    } else if (d.versaoPonte in 3..9) {
        item { AvisoPonteSemRentabilidadeAnual(vm) }
    }
    if (d.versaoPonte < 3) {
        item {
            Cartao("Há mais para ver") {
                Text(
                    "Atualiza a ponte da folha (versão 3) para veres o plano até 2030 — as metas de referência, base e " +
                        "alargada de cada mês — e para gravares o património do mês a partir daqui.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                TextButton(onClick = { vm.irPara(Ecra.Definicoes) }) { Text("Como atualizar") }
            }
        }
    }
    // Com a ponte v12, os saldos e o fecho têm o seu ecrã (Ativos e "+"): esta linha só faz falta antes disso.
    if (registo != null && !registo.naAltura && !fechaComSaldos(d, Ecra.AtualizarPatrimonio())) item { LinhaRegisto(registo, vm) }
}

/** De onde veio a mudança: quanto subiu ou desceu cada tipo de ativo entre dois fechos do mês, ou desde o último. */
@Composable
private fun CartaoOQueMudou(mudancas: List<MudancaMes>) {
    // Os 6 mais recentes: cabem numa linha de filtros.
    val meses = mudancas.takeLast(6)
    var escolhido by rememberSaveable { mutableStateOf(meses.last().mes) }
    val m = meses.firstOrNull { it.mes == escolhido } ?: meses.last()
    Cartao(
        "O que mudou",
        dica = "Compara quanto tinhas em cada tipo de ativo em dois fechos do mês (tab Fechos do Mês). Junta as entradas e o " +
            "que rendeu. Passar dinheiro de uma conta para ações desce as contas e sobe as ações: o total fica igual.",
    ) {
        if (meses.size > 1) Filtros(meses.map { mesCurto(it.mes) }, mesCurto(m.mes)) { r -> meses.firstOrNull { mesCurto(it.mes) == r }?.let { escolhido = it.mes } }
        TextoPequeno(if (m.agora) "Desde o fecho de ${mesLongo(m.desde)}, até agora" else "${maiuscula(mesLongo(m.mes))}, face a ${mesLongo(m.desde)}")
        val (mexeram, iguais) = m.tipos.partition { kotlin.math.abs(it.diferencaEur) >= 0.5 }
        mexeram.forEach { t ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(t.tipo, style = MaterialTheme.typography.bodyMedium)
                    TextoPequeno("${Formatos.eur(t.antesEur, 0)} → ${Formatos.eur(t.depoisEur, 0)}")
                }
                Text(
                    Formatos.eurSinal(t.diferencaEur, 0),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = legivel(if (t.diferencaEur >= 0) Paleta.verde else Paleta.vermelho),
                )
            }
        }
        if (iguais.isNotEmpty()) TextoPequeno("Sem mudança: " + iguais.joinToString(", ") { it.tipo } + ".")
        HorizontalDivider(color = corBordaCartao())
        LinhaValor("Total", Formatos.eurSinal(m.totalEur, 0), destaque = true)
    }
}

// ───────────────────────────── Registo do mês ─────────────────────────────

/** O que está gravado na folha: o mês corrente e, se faltar, o anterior. */
private data class RegistoDoMes(
    val mes: String,
    val gravadoEur: Double?,
    /** O mês passado, se ficou por gravar. */
    val emFalta: String?,
    /** O mês que faz sentido gravar (no início do mês, o que acabou de fechar). */
    val sugerido: String,
    /** Falta o mês passado, ou este está a acabar e ainda não tem valor. */
    val naAltura: Boolean,
) {
    companion object {
        /** Null antes da ponte 3, que não grava o património. */
        fun de(d: Dados): RegistoDoMes? {
            if (d.versaoPonte < 3) return null
            val mes = d.meta.hoje.take(7).takeIf { it.length == 7 } ?: return null
            val anterior = AnalisePatrimonio.somarMeses(mes, -1)
            val porMes = d.evolucao.associateBy { it.mes }
            val gravado = porMes[mes]?.netWorthFolhaEur
            val linhaAnterior = porMes[anterior]
            val falta = anterior.takeIf { linhaAnterior != null && linhaAnterior.netWorthFolhaEur == null }
            val dia = d.meta.hoje.drop(8).take(2).toIntOrNull() ?: 15
            return RegistoDoMes(
                mes, gravado, falta,
                sugerido = if (falta != null && dia <= 10) falta else mes,
                naAltura = falta != null || (gravado == null && dia >= 25),
            )
        }
    }
}

@Composable
private fun CartaoRegistoAgora(r: RegistoDoMes, a: AnalisePatrimonio?, vm: CarteiraViewModel, comSaldos: Boolean) {
    Cartao(if (comSaldos) "Fechar o mês" else "Registo na folha") {
        Text(
            if (r.emFalta != null) {
                "${maiuscula(mesLongo(r.emFalta))} ainda não tem valor na folha."
            } else {
                "${maiuscula(mesLongo(r.mes))} está a acabar e ainda não tem valor na folha." +
                    (a?.let { " Agora são ${Formatos.eur(it.atualEur, 0)}." } ?: "")
            },
            style = MaterialTheme.typography.bodyMedium,
            color = if (r.emFalta != null) legivel(Paleta.ambar) else MaterialTheme.colorScheme.onSurface,
        )
        Button(onClick = { vm.irPara(Ecra.AtualizarPatrimonio(r.sugerido)) }, modifier = Modifier.fillMaxWidth()) {
            Text(if (comSaldos) "Rever saldos e fechar o mês" else "Atualizar património")
        }
    }
}

/** Fora da altura de gravar: uma linha que diz como está o mês e abre o formulário. */
@Composable
private fun LinhaRegisto(r: RegistoDoMes, vm: CarteiraViewModel) {
    CartaoClicavel({ vm.irPara(Ecra.AtualizarPatrimonio(r.sugerido)) }) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Registo na folha", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                TextoPequeno(
                    maiuscula(mesLongo(r.mes)) +
                        if (r.gravadoEur != null) ": ${Formatos.eur(r.gravadoEur, 0)} gravados" else ": por gravar, no fim do mês",
                )
            }
            SetaAbrir()
        }
    }
}

/** "novembro de 2026" → "Novembro de 2026". */
internal fun maiuscula(texto: String): String = texto.replaceFirstChar { it.uppercase() }
