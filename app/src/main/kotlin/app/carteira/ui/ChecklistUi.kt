package app.carteira.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.carteira.dados.ChecklistCamadas
import app.carteira.dados.ChecklistCamadas.Chave
import app.carteira.dados.ChecklistCamadas.Situacao
import app.carteira.dados.ChecklistCamadas.Teste
import app.carteira.dados.CriteriosCamadas
import app.carteira.dados.Posicao

/*
 * A checklist das camadas, partilhada pelas empresas da Watchlist e pelas posições: cada critério de Core A e de
 * Core B com o valor e onde passa ou falha, e o porquê do limite ao tocar.
 */

/** A legenda do ⓘ do cartão. */
internal const val DICA_CHECKLIST =
    "✓ passa · ✗ falha · ! passa, mas a vigiar (crescimento esperado entre o mínimo e o de 5 anos) · – não conta. " +
        "Toca num critério para ver o porquê do limite (tab Regras da Carteira, secção 1)."

/** O cabeçalho das colunas e uma linha por critério. */
@Composable
internal fun ListaCriterios(r: ChecklistCamadas.Resultado) {
    var aberto by rememberSaveable { mutableStateOf("") }
    Row(verticalAlignment = Alignment.CenterVertically) {
        val cor = MaterialTheme.colorScheme.onSurfaceVariant
        Text("Critério", Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = cor)
        Text("Valor", Modifier.widthIn(min = LARGURA_VALOR), style = MaterialTheme.typography.labelSmall, color = cor, textAlign = TextAlign.End)
        Text("A", Modifier.width(LARGURA_MARCA), style = MaterialTheme.typography.labelSmall, color = cor, textAlign = TextAlign.Center)
        Text("B", Modifier.width(LARGURA_MARCA), style = MaterialTheme.typography.labelSmall, color = cor, textAlign = TextAlign.Center)
    }
    r.criterios.forEach { c ->
        HorizontalDivider(color = corBordaCartao())
        LinhaCriterio(c, aberto == c.chave.name) { aberto = if (aberto == c.chave.name) "" else c.chave.name }
    }
}

// O valor encosta às marcas: se for comprido (com letra grande), cresce para a esquerda em vez de partir a linha.
private val LARGURA_VALOR = 56.dp
private val LARGURA_MARCA = 30.dp

@Composable
private fun LinhaCriterio(c: ChecklistCamadas.Criterio, aberto: Boolean, aoTocar: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clickable(enabled = c.porque != null, onClick = aoTocar).padding(vertical = 4.dp).animateContentSize(),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 8.dp)) {
                Text(nomeDoCriterio(c.chave), style = MaterialTheme.typography.bodyMedium)
                TextoPequeno(limitesDoCriterio(c))
            }
            Text(
                valorDoCriterio(c),
                Modifier.widthIn(min = LARGURA_VALOR),
                style = MaterialTheme.typography.bodyMedium.numeros(),
                textAlign = TextAlign.End,
                maxLines = 1,
            )
            MarcaTeste(c.coreA, "Core A")
            MarcaTeste(c.coreB, "Core B")
        }
        if (c.chave == Chave.ROIC && c.comGoodwill != null) {
            TextoPequeno("Conta o ROIC sem goodwill (exceção da regra 2); com goodwill é ${Formatos.pct(c.comGoodwill)}.")
        }
        if (aberto && c.porque != null) {
            Text(c.porque, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** ✓, ✗, ! ou – numa coluna estreita, com o nome do teste para quem usa o leitor de ecrã. */
@Composable
private fun MarcaTeste(t: Teste, camada: String) {
    val (simbolo, cor, descricao) = when (t) {
        Teste.PASSA -> Triple("✓", Paleta.verde, "passa")
        Teste.VIGIAR -> Triple("!", Paleta.ambar, "passa, a vigiar")
        Teste.FALHA -> Triple("✗", Paleta.vermelho, "falha")
        Teste.NAO_CONTA -> Triple("–", Paleta.cinzento, "não conta")
    }
    Box(Modifier.width(LARGURA_MARCA).semantics { contentDescription = "$camada: $descricao" }, contentAlignment = Alignment.Center) {
        Text(simbolo, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = legivel(cor))
    }
}

/** "Falha em Core A: …" e "Passa todos os critérios de Core B." (ou onde falha em Core B). */
internal fun linhasDasFalhas(r: ChecklistCamadas.Resultado): List<String> = buildList {
    if (r.passaA) {
        add("Passa todos os critérios de Core A.")
    } else {
        add("Falha em Core A: ${r.falhasA.joinToString(", ") { falha(it, true) }}.")
        add(if (r.passaB) "Passa todos os critérios de Core B." else "Falha em Core B: ${r.falhasB.joinToString(", ") { falha(it, false) }}.")
    }
}

/** O crescimento esperado entre o mínimo da camada e o de 5 anos (regra 14), se for o caso. */
internal fun linhaAVigiar(r: ChecklistCamadas.Resultado): String? {
    val c = r.aVigiar.firstOrNull() ?: return null
    val receitas = r.criterios.firstOrNull { it.chave == Chave.RECEITAS }
    val emA = c.coreA == Teste.VIGIAR
    val minimo = if (emA) c.limiteA else c.limiteB
    val de5anos = if (emA) receitas?.limiteA else receitas?.limiteB
    return "Crescimento esperado de ${Formatos.pct(c.valor)}: passa o mínimo de ${if (emA) "Core A" else "Core B"} " +
        "(${Formatos.pct(minimo, 0)}), mas fica abaixo do dos 5 anos (${Formatos.pct(de5anos, 0)}) — a vigiar (regra 14)."
}

internal fun corDaCamada(camada: String): Color = when (camada.trim().lowercase()) {
    "core a" -> Paleta.verde
    "core b" -> Paleta.marinhoClaro
    "satélite" -> Paleta.ambar
    else -> Paleta.cinzento
}

private fun nomeDoCriterio(c: Chave): String = when (c) {
    Chave.ROIC -> "ROIC médio (5 anos)"
    Chave.FCF -> "Conversão de FCF"
    Chave.DIVIDA -> "Dívida líquida ÷ EBITDA"
    Chave.RECEITAS -> "Receitas (5 anos, por ano)"
    Chave.CRESCIMENTO -> "Crescimento esperado"
    Chave.MOAT -> "Moat"
    Chave.AMEACA -> "Ameaça estrutural"
    Chave.TENDENCIA -> "Tendência do moat"
}

private fun vezes(x: Double?): String = if (x == null) "—" else Formatos.numero(x, 2) + "x"

private fun limitesDoCriterio(c: ChecklistCamadas.Criterio): String = when (c.chave) {
    Chave.ROIC, Chave.RECEITAS -> "A ≥ ${Formatos.pct(c.limiteA, 0)} · B ≥ ${Formatos.pct(c.limiteB, 0)}"
    Chave.FCF -> if (c.limiteA == c.limiteB) {
        "A e B ≥ ${Formatos.pct(c.limiteA, 0)} do lucro"
    } else {
        "A ≥ ${Formatos.pct(c.limiteA, 0)} · B ≥ ${Formatos.pct(c.limiteB, 0)}"
    }
    Chave.DIVIDA -> "A ≤ ${vezes(c.limiteA)} · B ≤ ${vezes(c.limiteB)}"
    Chave.CRESCIMENTO -> "A ≥ ${Formatos.pct(c.limiteA, 0)} · B ≥ ${Formatos.pct(c.limiteB, 0)} · sem previsão não conta"
    Chave.MOAT -> "A larga · B larga ou média"
    Chave.AMEACA -> "A sem ameaça · B não conta"
    Chave.TENDENCIA -> "A e B: não pode estar a estreitar (↓)"
}

private fun valorDoCriterio(c: ChecklistCamadas.Criterio): String = when (c.chave) {
    Chave.ROIC, Chave.RECEITAS, Chave.CRESCIMENTO -> Formatos.pct(c.valor)
    Chave.FCF -> Formatos.pct(c.valor, 0)
    Chave.DIVIDA -> vezes(c.valor)
    Chave.MOAT, Chave.AMEACA -> c.texto ?: "—"
    Chave.TENDENCIA -> when (c.texto) {
        "↑" -> "↑ alarga"
        "↓" -> "↓ estreita"
        "→" -> "→ estável"
        null -> "—"
        else -> c.texto
    }
}

/** "ROIC 18,2% (mín. 20%)", "dívida 3,70x (máx. 2,50x)", "moat Média". */
private fun falha(c: ChecklistCamadas.Criterio, coreA: Boolean): String {
    val limite = if (coreA) c.limiteA else c.limiteB
    return when (c.chave) {
        Chave.ROIC -> if (c.valor == null) "ROIC sem dados" else "ROIC ${Formatos.pct(c.valor)} (mín. ${Formatos.pct(limite, 0)})"
        Chave.FCF -> if (c.valor == null) "conversão de FCF sem dados" else "conversão de FCF ${Formatos.pct(c.valor, 0)} (mín. ${Formatos.pct(limite, 0)})"
        Chave.DIVIDA -> if (c.valor == null) "dívida sem dados" else "dívida ${vezes(c.valor)} (máx. ${vezes(limite)})"
        Chave.RECEITAS -> if (c.valor == null) "receitas sem dados" else "receitas ${Formatos.pct(c.valor)}/ano (mín. ${Formatos.pct(limite, 0)})"
        Chave.CRESCIMENTO -> "crescimento esperado ${Formatos.pct(c.valor)} (mín. ${Formatos.pct(limite, 0)})"
        Chave.MOAT -> if (c.texto == null || c.texto == "—") "moat sem classificação" else "moat ${c.texto}"
        Chave.AMEACA -> if (c.texto.equals("Sem histórico", ignoreCase = true)) "sem histórico de lucros" else "ameaça estrutural"
        Chave.TENDENCIA -> "moat a estreitar (↓)"
    }
}

// ───────────────────────────── Posições ─────────────────────────────

/**
 * Se o detalhe da posição mostra o cartão: sempre que a folha tem a checklist (também nas saídas e nas residuais,
 * desde 13/12/2026); sem ela, só numa camada que conta (aí diz que falta na secção 4).
 */
internal fun temChecklistPosicao(p: Posicao): Boolean {
    if (p.checklist != null) return true
    val camada = p.camada ?: return false
    return !camada.startsWith("Sair", ignoreCase = true) && !camada.equals("Residual", ignoreCase = true)
}

/**
 * A checklist de uma posição (tab Regras da Carteira, secção 4): os critérios, a camada que os números dão e a
 * atribuída — que só muda com 2 revisões seguidas e desce uma camada de cada vez (regra 9) —, e porquê. Sem a ponte 9, diz como a ter; as
 * saídas e as residuais sem linha na secção 4 não mostram o cartão.
 */
@Composable
internal fun CartaoChecklistPosicao(p: Posicao, criterios: CriteriosCamadas, temPonte9: Boolean) {
    val k = p.checklist
    if (k == null) {
        if (!temChecklistPosicao(p)) return
        Cartao("Checklist das camadas") {
            TextoPequeno(
                if (temPonte9) {
                    "Esta posição não está na validação das camadas da folha (tab Regras da Carteira, secção 4), " +
                        "por isso não há checklist."
                } else {
                    "Para ver critério a critério onde passa e onde falha, publica a ponte 9 na folha " +
                        "(Extensões > Apps Script > Implementar > Gerir implementações > Nova versão)."
                },
            )
        }
        return
    }
    val r = ChecklistCamadas.de(k, criterios)
    val atribuida = k.camadaAtribuida ?: p.camada
    val pelosNumeros = k.camadaNumeros ?: r.camada
    Cartao("Checklist das camadas", dica = "Os mesmos testes da secção 4 da tab Regras da Carteira. $DICA_CHECKLIST") {
        ListaCriterios(r)
        HorizontalDivider(color = corBordaCartao())
        Spacer(Modifier.height(2.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                TextoPequeno("Pelos números")
                SeloEstado(pelosNumeros, corDaCamada(pelosNumeros))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                TextoPequeno("Atribuída (a que conta)")
                atribuida?.let { SeloEstado(it, corDaCamada(it)) } ?: Text("—")
            }
        }
        val destino = ChecklistCamadas.camadaAoDescer(k, atribuida) ?: pelosNumeros
        val linhas = buildList {
            addAll(linhasDasFalhas(r))
            when (ChecklistCamadas.situacao(k, atribuida)) {
                Situacao.IGUAL -> add("A camada atribuída é a que os números dão.")
                Situacao.VIGIAR -> add(
                    "Os números dão $pelosNumeros, mas é a 1.ª revisão a falhar: fica $atribuida, a vigiar e sem compras. " +
                        "Se a próxima revisão também falhar, desce para $destino, uma camada de cada vez (regra 9).",
                )
                Situacao.DESCE -> add(
                    if (ChecklistCamadas.moatAEstreitar(k)) {
                        "O moat está a estreitar: desce já para $destino (regra 14)."
                    } else {
                        "${k.revisoesAFalhar} revisões seguidas a falhar: desce para $destino (regra 9)."
                    },
                )
                Situacao.SOBE -> add("Os números já dão $pelosNumeros: sobe com 2 revisões seguidas a passar (regra 9).")
                Situacao.RESIDUAL -> add("Posição residual: não conta nem se reforça (regra 1).")
                Situacao.SAIR -> add("Está no plano de saída (tab Regras da Carteira, secção 7).")
                Situacao.DIFERENTE -> k.coerente?.let { add("Na folha: $it") }
            }
            linhaAVigiar(r)?.let { add(it) }
            // A conta da app é a da folha; se der outra coisa, mostra a da folha.
            if (k.camadaNumeros != null && k.camadaNumeros != r.camada) {
                add("A folha dá ${k.camadaNumeros} pelos números (os limites mudaram desde a última leitura?).")
            }
        }
        linhas.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
    }
}
