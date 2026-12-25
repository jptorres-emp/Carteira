@file:OptIn(ExperimentalMaterial3Api::class)

package app.carteira.ui

import androidx.compose.foundation.BorderStroke
import app.carteira.R
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.material3.Icon
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.Popup
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.IconButton
import androidx.compose.foundation.border
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction

/** Cartão branco com contorno fino, título opcional e uma ação à direita do título ("Ver tudo"). */
@Composable
fun Cartao(
    titulo: String? = null,
    modifier: Modifier = Modifier,
    acao: String? = null,
    aoAcao: (() -> Unit)? = null,
    /** O texto a mais (como se calcula, de onde vem): fica num ⓘ ao lado do título em vez de ocupar o cartão. */
    dica: String? = null,
    conteudo: @Composable ColumnScope.() -> Unit,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = corCartao()),
        border = BorderStroke(1.dp, corBordaCartao()),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (titulo != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            titulo,
                            modifier = Modifier.weight(1f, fill = false),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        if (dica != null) Dica(dica, titulo)
                    }
                    if (acao != null && aoAcao != null) {
                        Text(
                            acao,
                            modifier = Modifier.clickable(onClick = aoAcao).padding(horizontal = 4.dp, vertical = 2.dp),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
            conteudo()
        }
    }
}

/**
 * Um ⓘ que abre uma caixa com o texto a mais (como se calcula, de onde vem, ressalvas): toca para abrir; toca na
 * caixa, fora dela ou em Voltar para fechar. Assim os cartões mostram só o necessário. Parágrafos separados por uma
 * linha em branco.
 */
@Composable
fun Dica(texto: String, titulo: String? = null, modifier: Modifier = Modifier) {
    var aberta by remember { mutableStateOf(false) }
    Box(modifier) {
        Box(
            Modifier
                .size(32.dp)
                .clip(CircleShape)
                .clickable { aberta = !aberta }
                .semantics { contentDescription = "Explicação" + (titulo?.let { ": $it" } ?: "") },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painterResource(R.drawable.ic_info),
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (aberta) {
            val densidade = LocalDensity.current
            val posicao = remember(densidade) {
                PosicaoDaDica(margem = with(densidade) { 16.dp.roundToPx() }, espaco = with(densidade) { 4.dp.roundToPx() })
            }
            Popup(
                popupPositionProvider = posicao,
                onDismissRequest = { aberta = false },
                properties = PopupProperties(focusable = true),
            ) {
                Surface(
                    onClick = { aberta = false },
                    modifier = Modifier.widthIn(max = 360.dp),
                    shape = RoundedCornerShape(12.dp),
                    // Highest e com contorno: no tema escuro os cartões já são surfaceContainerHigh.
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    shadowElevation = 6.dp,
                ) {
                    Column(
                        Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (titulo != null) {
                            Text(titulo, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        }
                        texto.split("\n\n").forEach { paragrafo ->
                            Text(paragrafo, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }
    }
}

/**
 * Onde abre a caixa de um ⓘ: centrada no ⓘ mas sem sair do ecrã (com [margem] dos lados), por baixo dele se couber,
 * senão por cima, senão encostada ao fundo.
 */
private class PosicaoDaDica(private val margem: Int, private val espaco: Int) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val maxX = (windowSize.width - popupContentSize.width - margem).coerceAtLeast(margem)
        val x = (anchorBounds.center.x - popupContentSize.width / 2).coerceIn(margem, maxX)
        val abaixo = anchorBounds.bottom + espaco
        val acima = anchorBounds.top - espaco - popupContentSize.height
        val y = when {
            abaixo + popupContentSize.height <= windowSize.height - margem -> abaixo
            acima >= margem -> acima
            else -> (windowSize.height - popupContentSize.height - margem).coerceAtLeast(0)
        }
        return IntOffset(x, y)
    }
}

@Composable
fun TextoComDica(texto: String, dica: String, modifier: Modifier = Modifier, tituloDica: String? = null) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        TextoPequeno(texto, modifier = Modifier.weight(1f, fill = false))
        Dica(dica, tituloDica)
    }
}

/** Cartão de uma linha de lista, que abre um detalhe ao tocar. */
@Composable
fun CartaoClicavel(aoTocar: () -> Unit, modifier: Modifier = Modifier, conteudo: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = modifier.fillMaxWidth().clickable(onClick = aoTocar),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = corCartao()),
        border = BorderStroke(1.dp, corBordaCartao()),
        content = conteudo,
    )
}

/** Rótulo à esquerda, valor à direita. */
@Composable
fun LinhaValor(rotulo: String, valor: String, cor: Color = Color.Unspecified, destaque: Boolean = false) {
    // O valor fica com 60% da largura no máximo (se for comprido, passa para a linha de baixo); o rótulo
    // fica com o resto. Numa Row simples, um valor comprido espremia o rótulo até uma letra por linha.
    Layout(
        content = {
            Text(
                rotulo,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                valor,
                style = (if (destaque) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium).numeros(),
                fontWeight = if (destaque) FontWeight.SemiBold else FontWeight.Normal,
                color = if (cor == Color.Unspecified) MaterialTheme.colorScheme.onSurface else legivel(cor),
                textAlign = TextAlign.End,
            )
        },
        modifier = Modifier.fillMaxWidth(),
    ) { pecas, limites ->
        val espaco = 12.dp.roundToPx()
        val total = if (limites.hasBoundedWidth) limites.maxWidth else Constraints.Infinity
        val maxValor = if (limites.hasBoundedWidth) (total * 0.6f).toInt() else Constraints.Infinity
        val valorP = pecas[1].measure(Constraints(maxWidth = maxValor))
        val maxRotulo = if (limites.hasBoundedWidth) (total - valorP.width - espaco).coerceAtLeast(0) else Constraints.Infinity
        val rotuloP = pecas[0].measure(Constraints(maxWidth = maxRotulo))
        val largura = if (limites.hasBoundedWidth) total else rotuloP.width + espaco + valorP.width
        val altura = maxOf(rotuloP.height, valorP.height).coerceIn(limites.minHeight, limites.maxHeight)
        layout(largura, altura) {
            rotuloP.placeRelative(0, (altura - rotuloP.height) / 2)
            valorP.placeRelative(largura - valorP.width, (altura - valorP.height) / 2)
        }
    }
}

/** Quadrado com um número grande, como os quadros do Dashboard. */
@Composable
fun Mosaico(rotulo: String, valor: String, modifier: Modifier = Modifier, detalhe: String? = null, corDetalhe: Color = Color.Unspecified) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = corCartao()),
        border = BorderStroke(1.dp, corBordaCartao()),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                rotulo,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
            )
            // Sem cortes: com letra grande, o texto passa para a linha de baixo (os mosaicos lado a lado
            // ficam todos da altura do maior).
            Text(
                valor,
                style = MaterialTheme.typography.titleMedium.numeros(),
                fontWeight = FontWeight.SemiBold,
            )
            if (detalhe != null) {
                Text(
                    detalhe,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (corDetalhe == Color.Unspecified) MaterialTheme.colorScheme.onSurfaceVariant else corDetalhe,
                )
            }
        }
    }
}

/** Linha de mosaicos todos da mesma altura (passa Modifier.weight(1f).fillMaxHeight() a cada um). */
@Composable
fun LinhaDeMosaicos(conteudo: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        content = conteudo,
    )
}

/** Selo colorido com a zona ou o sinal da folha (Comprar, Manter, Reduzir, Sair...). */
@Composable
fun SeloZona(zona: String?, modifier: Modifier = Modifier) {
    if (zona.isNullOrBlank()) return
    val e = estiloZona(zona, isSystemInDarkTheme())
    Surface(color = e.fundo, shape = RoundedCornerShape(50), modifier = modifier) {
        Text(
            e.rotulo,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelSmall,
            color = e.texto,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Selo com a cor de um estado ("No limite", "Acima do plano", "🔴 Acima do limite"). */
@Composable
fun SeloEstado(texto: String, cor: Color, modifier: Modifier = Modifier) {
    Surface(color = cor.copy(alpha = 0.14f), shape = RoundedCornerShape(50), modifier = modifier) {
        Text(
            texto,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelSmall,
            color = legivel(cor),
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Fila de filtros que desliza na horizontal. */
@Composable
fun Filtros(
    opcoes: List<String>,
    escolhido: String,
    compacto: Boolean = false,
    /** As opções que não cabem passam para a linha de baixo (em vez de deslizarem para o lado). */
    quebrar: Boolean = false,
    aoEscolher: (String) -> Unit,
) {
    val espaco = if (compacto) 6.dp else 8.dp
    val chips: @Composable () -> Unit = {
        opcoes.forEach { o ->
            FilterChip(
                selected = o == escolhido,
                onClick = { aoEscolher(o) },
                label = { Text(o, style = if (compacto) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge) },
                modifier = if (compacto) Modifier.height(30.dp) else Modifier,
            )
        }
    }
    if (quebrar) {
        LinhaLegendas(espaco = espaco) { chips() }
    } else {
        Row(
            (if (compacto) Modifier else Modifier.fillMaxWidth()).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(espaco),
        ) { chips() }
    }
}

/** As vistas de um ecrã numa só peça, de lado a lado: todas à vista e a escolhida em cima, como num interruptor. */
@Composable
fun Seletor(opcoes: List<String>, escolhido: String, aoEscolher: (String) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // Com letra grande, encolhe o que for preciso para nenhuma opção ficar cortada.
        val estilo = estiloQueCabeEm(opcoes, (maxWidth - 6.dp) / opcoes.size - 10.dp, MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold))
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(corTrilhoSeletor())
                .padding(3.dp)
                .selectableGroup(),
        ) {
            opcoes.forEach { o ->
                val ativo = o == escolhido
                Box(
                    Modifier
                        .weight(1f)
                        .heightIn(min = 42.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .then(if (ativo) Modifier.background(corSeletor()) else Modifier)
                        .selectable(selected = ativo, role = Role.RadioButton) { aoEscolher(o) }
                        .padding(horizontal = 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        o,
                        style = estilo,
                        fontWeight = if (ativo) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (ativo) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

/** A seta no fim das linhas que abrem outro ecrã. */
@Composable
fun SetaAbrir(modifier: Modifier = Modifier) {
    Icon(
        painterResource(R.drawable.ic_seguinte),
        contentDescription = null,
        modifier = modifier.size(20.dp),
        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
    )
}

/** Aviso de erro com botão para tentar outra vez. */
@Composable
fun AvisoErro(mensagem: String, temDados: Boolean, aoTentar: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                mensagem,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
            if (temDados) {
                Text(
                    "Estás a ver os últimos dados guardados.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
            TextButton(onClick = aoTentar) { Text("Tentar outra vez") }
        }
    }
}

@Composable
fun TextoPequeno(texto: String, modifier: Modifier = Modifier, cor: Color = Color.Unspecified) {
    Text(
        texto,
        modifier = modifier,
        style = MaterialTheme.typography.bodySmall,
        color = if (cor == Color.Unspecified) MaterialTheme.colorScheme.onSurfaceVariant else legivel(cor),
    )
}

/** Lista que se atualiza ao puxar para baixo, comum aos quatro separadores. */
@Composable
fun ListaAtualizavel(
    estado: Estado,
    vm: CarteiraViewModel,
    estadoLista: LazyListState = rememberLazyListState(),
    conteudo: LazyListScope.() -> Unit,
) {
    PullToRefreshBox(
        isRefreshing = estado.aCarregar,
        onRefresh = { vm.atualizar() },
        modifier = Modifier.fillMaxSize(),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = estadoLista,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val erro = estado.erro
            if (erro != null) {
                item { AvisoErro(erro, estado.dados != null) { vm.atualizar() } }
            }
            conteudo()
        }
    }
}

/** Ecrã para quando ainda não há dados (primeira vez ou sem ligação). */
@Composable
fun SemDados(estado: Estado, vm: CarteiraViewModel) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (estado.aCarregar) {
            Text("A ler a folha…", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(12.dp))
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        } else {
            Text(
                estado.erro ?: "Ainda não há dados. Liga a app à folha nas Definições.",
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(16.dp))
            if (estado.configurado) {
                Button(onClick = { vm.atualizar() }) { Text("Tentar outra vez") }
            } else {
                Button(onClick = { vm.irPara(Ecra.Definicoes) }) { Text("Ligar à folha") }
            }
        }
    }
}

/** Campo de procura: lupa à esquerda, × para limpar e a tecla de procurar do teclado a fechá-lo. */
@Composable
fun CampoProcura(texto: String, dica: String, aoMudar: (String) -> Unit, modifier: Modifier = Modifier) {
    val teclado = LocalSoftwareKeyboardController.current
    val cores = MaterialTheme.colorScheme
    BasicTextField(
        value = texto,
        onValueChange = aoMudar,
        modifier = modifier.fillMaxWidth(),
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = cores.onSurface),
        cursorBrush = SolidColor(cores.primary),
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { teclado?.hide() }),
        decorationBox = { campo ->
            // Mais baixo do que o campo do Material (56 dp): numa lista, o que interessa são as linhas.
            Row(
                Modifier
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(corCartao())
                    .border(1.dp, cores.outline, RoundedCornerShape(14.dp))
                    .padding(start = 14.dp, end = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(painterResource(R.drawable.ic_procurar), contentDescription = null, modifier = Modifier.size(20.dp), tint = cores.onSurfaceVariant)
                Spacer(Modifier.width(10.dp))
                Box(Modifier.weight(1f)) {
                    if (texto.isEmpty()) {
                        Text(dica, style = MaterialTheme.typography.bodyLarge, color = cores.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    campo()
                }
                if (texto.isNotEmpty()) {
                    IconButton(onClick = { aoMudar("") }) { Icon(painterResource(R.drawable.ic_limpar), contentDescription = "Limpar a procura") }
                }
            }
        },
    )
}
