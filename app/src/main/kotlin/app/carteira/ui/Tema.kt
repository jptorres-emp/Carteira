package app.carteira.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import app.carteira.dados.NivelEstado
import app.carteira.dados.nivelDoEstado

// Azuis da folha (quadros e cabeçalhos).
private val Marinho = Color(0xFF1F2A44)
private val Azul = Color(0xFF2D5497)

private val Claro = lightColorScheme(
    primary = Azul,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6DCE5),
    onPrimaryContainer = Marinho,
    secondary = Color(0xFF55607A),
    secondaryContainer = Color(0xFFDCE6F8),
    onSecondaryContainer = Marinho,
    tertiary = Color(0xFFB7950B),
    background = Color(0xFFF2F4F8),
    surface = Color(0xFFF2F4F8),
    onBackground = Color(0xFF1A1D24),
    onSurface = Color(0xFF1A1D24),
    surfaceVariant = Color(0xFFE6E9EF),
    onSurfaceVariant = Color(0xFF4A5264),
    outline = Color(0xFF747C8E),
    outlineVariant = Color(0xFFD5DAE3),
    // Sem estes, a barra de baixo, os menus e as caixas ficavam no lilás de origem do Material.
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF7F8FB),
    surfaceContainer = Color(0xFFFBFCFE),
    surfaceContainerHigh = Color(0xFFECEFF5),
    surfaceContainerHighest = Color(0xFFE6E9EF),
)

private val Escuro = darkColorScheme(
    primary = Color(0xFFAFC6FF),
    onPrimary = Marinho,
    primaryContainer = Color(0xFF2D4470),
    onPrimaryContainer = Color(0xFFD9E2FF),
    secondary = Color(0xFFBDC6DC),
    secondaryContainer = Color(0xFF2D4470),
    onSecondaryContainer = Color(0xFFD9E2FF),
    tertiary = Color(0xFFF2C14E),
    background = Color(0xFF0F121A),
    onBackground = Color(0xFFE4E7EE),
    surface = Color(0xFF0F121A),
    onSurface = Color(0xFFE4E7EE),
    surfaceVariant = Color(0xFF3A4152),
    onSurfaceVariant = Color(0xFFC1C7D4),
    outline = Color(0xFF8A92A3),
    outlineVariant = Color(0xFF3A4152),
    surfaceContainerLowest = Color(0xFF0A0D13),
    surfaceContainerLow = Color(0xFF151923),
    surfaceContainer = Color(0xFF171C27),
    surfaceContainerHigh = Color(0xFF1C222F),
    surfaceContainerHighest = Color(0xFF283041),
)

/**
 * Cores da folha (azuis) por omissão; com coresDoSistema = true, usa as cores do papel de parede
 * (Android 12+).
 */
@Composable
fun TemaCarteira(coresDoSistema: Boolean = false, conteudo: @Composable () -> Unit) {
    val escuro = isSystemInDarkTheme()
    val contexto = LocalContext.current
    val esquema: ColorScheme = when {
        coresDoSistema && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (escuro) dynamicDarkColorScheme(contexto) else dynamicLightColorScheme(contexto)
        escuro -> Escuro
        else -> Claro
    }
    MaterialTheme(colorScheme = esquema, content = conteudo)
}

/** Cores dos ganhos e perdas, legíveis em claro e em escuro. */
object Cores {
    val ganho = Color(0xFF1B8A3A)
    val perda = Color(0xFFC62828)
    val ganhoEscuro = Color(0xFF6FD08C)
    val perdaEscuro = Color(0xFFFF8A80)
}

@Composable
fun corDoSinal(x: Double?): Color {
    val escuro = isSystemInDarkTheme()
    return when {
        x == null || x == 0.0 -> MaterialTheme.colorScheme.onSurfaceVariant
        x > 0 -> if (escuro) Cores.ganhoEscuro else Cores.ganho
        else -> if (escuro) Cores.perdaEscuro else Cores.perda
    }
}

/** Zonas da folha ("🟢 Comprar", "🟠 Reduzir", ...): cor de fundo e de texto, e o texto sem o emoji. */
data class EstiloZona(val fundo: Color, val texto: Color, val rotulo: String)

fun estiloZona(zona: String?, escuro: Boolean = false): EstiloZona {
    val z = zona?.trim().orEmpty()
    val rotulo = z.replace(Regex("^[\\p{So}\\p{Sk}\\uFE0F\\u200D\\s]+"), "").ifEmpty { z.ifEmpty { "—" } }
    // No tema escuro, os fundos claros dos selos ofuscavam: tons escuros da mesma cor, texto claro (6,7:1 ou mais).
    if (escuro) {
        return when {
            z.startsWith("🟢🟢") -> EstiloZona(Color(0xFF0F6B2F), Color.White, rotulo)
            z.startsWith("🟢") -> EstiloZona(Color(0xFF1F4D33), Color(0xFFA8E6B9), rotulo)
            z.startsWith("🟡") -> EstiloZona(Color(0xFF4D4119), Color(0xFFF2D27A), rotulo)
            z.startsWith("🟠") -> EstiloZona(Color(0xFF5A3615), Color(0xFFFFC08A), rotulo)
            z.startsWith("🔴") -> EstiloZona(Color(0xFF5C2723), Color(0xFFFFB4AB), rotulo)
            else -> EstiloZona(Color(0xFF41444D), Color(0xFFD5D9E0), rotulo)
        }
    }
    return when {
        z.startsWith("🟢🟢") -> EstiloZona(Color(0xFF0F6B2F), Color.White, rotulo)
        z.startsWith("🟢") -> EstiloZona(Color(0xFFCDEFD6), Color(0xFF0F5226), rotulo)
        z.startsWith("🟡") -> EstiloZona(Color(0xFFFFF1C2), Color(0xFF6B5200), rotulo)
        z.startsWith("🟠") -> EstiloZona(Color(0xFFFFDDB8), Color(0xFF7A3B00), rotulo)
        z.startsWith("🔴") -> EstiloZona(Color(0xFFFFD2CF), Color(0xFF8C1D18), rotulo)
        z.startsWith("⚪") -> EstiloZona(Color(0xFFE4E6EB), Color(0xFF3B4252), rotulo)
        else -> EstiloZona(Color(0xFFE4E6EB), Color(0xFF3B4252), rotulo)
    }
}

/** Cores do cartão principal, dos gráficos e das categorias. */
object Paleta {
    val marinho = Color(0xFF1F2A44)
    val marinhoClaro = Color(0xFF34497A)
    val dourado = Color(0xFFC9A227)
    val cinzento = Color(0xFF8A94A6)
    val verde = Color(0xFF1B8A5A)
    val ambar = Color(0xFFC98A10)
    val vermelho = Color(0xFFC8463D)
    /** No fundo escuro do cartão principal. */
    val verdeClaro = Color(0xFF8FE3B0)
    val vermelhoClaro = Color(0xFFFFA59E)

    /** Categorias (camadas, classes de ativos), sempre pela mesma ordem. */
    val categorias = listOf(
        Color(0xFF2D5497), Color(0xFF5B8DD6), Color(0xFF9DBDEB), Color(0xFFC9A227),
        Color(0xFF7A5C99), Color(0xFF3E9C8F), Color(0xFFD98C5F), Color(0xFFB0B7C3),
    )

    fun categoria(i: Int): Color = categorias[i % categorias.size]
}

/**
 * A cor da Paleta para TEXTO. As cores dos gráficos não chegam aos 4,5:1 que a letra pequena pede
 * (o âmbar fica em 2,9:1 no branco; o verde e o vermelho em 3:1 no cartão escuro). Esta devolve um tom
 * mais escuro no tema claro e mais claro no escuro (todos acima de 4,9:1, também nos selos com fundo
 * tingido). Para traços, pontos e fundos, fica a cor original. Outras cores passam como estão.
 */
@Composable
fun legivel(cor: Color): Color {
    val escuro = isSystemInDarkTheme()
    return when (cor) {
        Paleta.ambar -> if (escuro) Color(0xFFF2C14E) else Color(0xFF8A5A00)
        Paleta.verde -> if (escuro) Color(0xFF6FD08C) else Color(0xFF14724A)
        Paleta.vermelho -> if (escuro) Color(0xFFFF8A80) else Color(0xFFB3261E)
        Paleta.cinzento -> if (escuro) Color(0xFFAEB6C4) else Color(0xFF5F6878)
        Paleta.dourado -> if (escuro) Color(0xFFE0C25A) else Color(0xFF7A6000)
        else -> cor
    }
}

/** O dourado da estrela dos favoritos: 3,8:1 no cartão branco (o da Paleta fica em 2,4:1) e claro no escuro. */
@Composable
fun corFavorito(): Color = if (isSystemInDarkTheme()) Color(0xFFF2C14E) else Color(0xFFA87B00)

/** Fundo dos cartões: branco no claro, um cinzento acima do fundo no escuro. */
@Composable
fun corCartao(): Color = if (isSystemInDarkTheme()) MaterialTheme.colorScheme.surfaceContainerHigh else Color.White

/** A opção escolhida de um [Seletor]: por cima do trilho nos dois temas. */
@Composable
fun corSeletor(): Color = if (isSystemInDarkTheme()) MaterialTheme.colorScheme.primaryContainer else Color.White

@Composable
fun corTrilhoSeletor(): Color =
    if (isSystemInDarkTheme()) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceVariant

@Composable
fun corBordaCartao(): Color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)

/** Algarismos da mesma largura, para os números alinharem (1 111 e 8 888 ocupam o mesmo). */
fun TextStyle.numeros(): TextStyle = copy(fontFeatureSettings = "tnum")

/** Verde, âmbar ou vermelho a partir de um estado da folha ("🟢 OK", "No limite", "Acima do plano", ...). */
fun corDoEstado(estado: String?): Color = when (nivelDoEstado(estado)) {
    NivelEstado.BOM -> Paleta.verde
    NivelEstado.MAU -> Paleta.vermelho
    NivelEstado.ATENCAO -> Paleta.ambar
    NivelEstado.NEUTRO -> Paleta.cinzento
}
