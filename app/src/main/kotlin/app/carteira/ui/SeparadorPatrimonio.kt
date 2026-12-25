package app.carteira.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import app.carteira.dados.AnalisePatrimonio
import app.carteira.dados.Dados
import app.carteira.dados.MoedaComparacao
import app.carteira.dados.ProjecaoRendimentos
import app.carteira.dados.Rendimentos

/**
 * Separador Património ("quanto tenho?"): o net worth mês a mês face ao plano da folha, o registo do mês, os
 * marcos, o ano a ano, a composição, os rendimentos (hoje e no futuro) e quanto a carteira rendeu em cada ano.
 */
@Composable
fun PatrimonioSeparador(estado: Estado, vm: CarteiraViewModel) {
    val d = estado.dados ?: return SemDados(estado, vm)
    val a = remember(d) { AnalisePatrimonio.de(d) }
    ListaAtualizavel(estado, vm) {
        itensPatrimonio(d, a, vm, comIrs = estado.prefs.irsRendimentos, moeda = MoedaComparacao.de(estado.prefs.moedaObjetivos))
    }
}

// ───────────────────────────── Património ─────────────────────────────

/**
 * comIrs: descontar os 28% de IRS nos rendimentos (a escolha guardada, que se muda em Rendimentos no futuro).
 * moeda: a da rentabilidade por ano, a mesma do ecrã Objetivos.
 */
private fun LazyListScope.itensPatrimonio(
    d: Dados,
    a: AnalisePatrimonio?,
    vm: CarteiraViewModel,
    comIrs: Boolean,
    moeda: MoedaComparacao,
) {
    val rendimentos = Rendimentos.de(d)?.takeIf { it.tipos.isNotEmpty() }
    if (a == null) {
        item {
            Cartao("Património") {
                Text(
                    "A folha ainda não tem valores de património (tab Evolução Patrimonial, coluna Net Worth (€)).",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    } else {
        item { TopoPatrimonio(a, rendimentos) }
    }
    if (d.versaoPonte >= 3) item { CartaoRegistoMensal(d, a, vm) }
    if (a != null) {
        if (a.serie.size >= 2) {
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
        if (a.metaHoje != null || a.fimDoPlano != null) item { CartaoPlano(a) }
        if (a.proximoMarcoEur != null) item { CartaoMarcos(a) }
        if (a.anos.isNotEmpty()) item { CartaoAnoAAno(a) }
    }
    val p = d.patrimonio
    if (p != null && p.classes.isNotEmpty()) item { CartaoComposicao(p, d.patrimonioPorTipo) }
    d.alocacao?.let { alocacao -> item { CartaoAlocacaoIdeal(alocacao) } }
    if (rendimentos != null) item { CartaoRendimentos(rendimentos, comIrs) }
    // O reforço real é a média dos últimos 12 meses fechados, a mesma que a folha compara com o plano.
    val projecao = rendimentos?.let { ProjecaoRendimentos.de(d, it, a?.reforcoMedio12mEur) }
    if (projecao != null) item { CartaoProjecao(projecao, comIrs, aoMudarIrs = vm::escolherIrsRendimentos) }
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
    // A última: quanto a carteira rendeu em cada ano, de 1 de janeiro a 31 de dezembro.
    if (d.anoAAno?.anos?.isNotEmpty() == true) {
        item {
            CartaoRentabilidadeAnual(d, moeda, aoMudarMoeda = vm::escolherMoedaObjetivos, aoComparar = { vm.irPara(Ecra.Objetivos) })
        }
    } else if (d.versaoPonte in 3..9) {
        item { AvisoPonteSemRentabilidadeAnual(vm) }
    }
}

/**
 * O que está gravado na folha: o mês corrente e, se faltar, o anterior. O botão abre o formulário com o
 * mês que faz sentido gravar (no início do mês, o que acabou de fechar).
 */
@Composable
private fun CartaoRegistoMensal(d: Dados, a: AnalisePatrimonio?, vm: CarteiraViewModel) {
    val hoje = d.meta.hoje.take(7).takeIf { it.length == 7 } ?: return
    val anterior = AnalisePatrimonio.somarMeses(hoje, -1)
    val porMes = d.evolucao.associateBy { it.mes }
    val gravado = porMes[hoje]?.netWorthFolhaEur
    val linhaAnterior = porMes[anterior]
    val faltaAnterior = linhaAnterior != null && linhaAnterior.netWorthFolhaEur == null
    val dia = d.meta.hoje.drop(8).take(2).toIntOrNull() ?: 15
    val sugerido = if (faltaAnterior && dia <= 10) anterior else hoje
    Cartao("Registo na folha") {
        if (faltaAnterior) {
            Text(
                "${maiuscula(mesLongo(anterior))} ainda não tem valor na folha.",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = legivel(Paleta.ambar),
            )
        }
        LinhaValor(maiuscula(mesLongo(hoje)), if (gravado != null) Formatos.eur(gravado, 0) else "por gravar")
        if (a != null) {
            TextoPequeno(
                "Agora: ${Formatos.eur(a.atualEur, 0)} (tab Investimentos). Grava no fim do mês, como fazias com o " +
                    "Preenchimento rápido.",
            )
        }
        Button(onClick = { vm.irPara(Ecra.AtualizarPatrimonio(sugerido)) }, modifier = Modifier.fillMaxWidth()) {
            Text("Atualizar património")
        }
    }
}

/** "novembro de 2026" → "Novembro de 2026". */
internal fun maiuscula(texto: String): String = texto.replaceFirstChar { it.uppercase() }
