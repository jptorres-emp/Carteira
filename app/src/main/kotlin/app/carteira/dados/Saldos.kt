package app.carteira.dados

/**
 * Uma linha da tab Investimentos (ponte v12): uma conta, um certificado ou uma categoria de uma conta repartida (grupo).
 * Só se edita o que na folha não é fórmula. Ligado: o valor atual copia o investido, por isso há um saldo só.
 */
data class Saldo(
    val grupo: String?,
    val nome: String,
    val valorEur: Double,
    val investidoEur: Double?,
    /** Quanto rende por ano, em fração (0,04 = 4%). */
    val taxa: Double?,
    val valorEditavel: Boolean,
    val ligado: Boolean,
    val investidoEditavel: Boolean,
    val taxaEditavel: Boolean,
) {
    fun de(campo: CampoSaldo): Double? = when (campo) {
        CampoSaldo.VALOR -> valorEur
        CampoSaldo.INVESTIDO -> investidoEur
        CampoSaldo.TAXA -> taxa
    }

    fun editavel(campo: CampoSaldo): Boolean = when (campo) {
        CampoSaldo.VALOR -> valorEditavel
        CampoSaldo.INVESTIDO -> investidoEditavel
        CampoSaldo.TAXA -> taxaEditavel
    }
}

/** As colunas que se editam; ponte: o nome que vai no pedido. */
enum class CampoSaldo(val rotulo: String, val ponte: String) {
    VALOR("Valor atual", "valor"),
    INVESTIDO("Investido", "investido"),
    TAXA("Rende/ano", "taxa"),
}

/** Uma célula mudada na app, com o valor que lá estava (a ponte recusa se a folha tiver mudado entretanto). */
data class AlteracaoSaldo(val saldo: Saldo, val campo: CampoSaldo, val antes: Double?, val depois: Double)

/** O que se escreveu nos campos, comparado com a folha. */
class EdicaoSaldos(private val saldos: List<Saldo>, textos: Map<String, String>, ler: (String) -> Double?) {
    /** As células com um texto que não é um número válido. */
    val invalidos: Set<String>
    val alteracoes: List<AlteracaoSaldo>

    init {
        val maus = mutableSetOf<String>()
        val mudadas = mutableListOf<AlteracaoSaldo>()
        for (s in saldos) for (campo in CampoSaldo.entries) {
            val texto = textos[chave(s, campo)] ?: continue
            if (!s.editavel(campo)) continue
            val lido = ler(texto)
            val taxa = campo == CampoSaldo.TAXA
            if (lido == null || lido < 0 || lido >= (if (taxa) 100.0 else 1e9)) {
                maus += chave(s, campo)
                continue
            }
            val depois = if (taxa) lido / 100 else lido
            val antes = s.de(campo)
            // Meio cêntimo (ou meia centésima de ponto): é o arredondamento do campo, não uma mudança.
            if (antes != null && kotlin.math.abs(antes - depois) < (if (taxa) 0.00005 else 0.005)) continue
            mudadas += AlteracaoSaldo(s, campo, antes, depois)
        }
        invalidos = maus
        alteracoes = mudadas
    }

    /** Quanto o património muda com os valores novos. */
    val diferencaEur: Double get() = alteracoes.filter { it.campo == CampoSaldo.VALOR }.sumOf { it.depois - (it.antes ?: 0.0) }

    companion object {
        fun chave(s: Saldo, campo: CampoSaldo): String = "${s.grupo.orEmpty()}|${s.nome}|${campo.ponte}"
    }
}

/** Quanto havia em cada tipo de ativo quando se fechou o mês. */
data class FechoMes(val mes: String, val tipos: List<TipoPatrimonio>)

data class MudancaTipo(val tipo: String, val antesEur: Double, val depoisEur: Double) {
    val diferencaEur: Double get() = depoisEur - antesEur
}

/** De onde veio a mudança do património entre dois meses seguidos (ou do último fecho até agora), por tipo de ativo. */
data class MudancaMes(val mes: String, val desde: String, val agora: Boolean, val tipos: List<MudancaTipo>) {
    val totalEur: Double get() = tipos.sumOf { it.diferencaEur }

    companion object {
        /** Do mais antigo para o mais recente; o mês corrente compara o valor de agora com o último fecho antes dele. */
        fun de(d: Dados): List<MudancaMes> {
            val corrente = d.meta.hoje.take(7)
            val fechados = d.fechos.filter { it.mes < corrente }.sortedBy { it.mes }
            val meses = fechados.zipWithNext()
                .filter { (a, b) -> AnalisePatrimonio.mesesEntre(a.mes, b.mes) == 1L }
                .map { (a, b) -> comparar(b.mes, a, b.tipos, agora = false) }
            val hoje = d.patrimonioPorTipo?.tipos
            val ultimo = fechados.lastOrNull()?.takeIf { corrente.length == 7 && AnalisePatrimonio.mesesEntre(it.mes, corrente) == 1L }
            return if (hoje != null && ultimo != null) meses + comparar(corrente, ultimo, hoje, agora = true) else meses
        }

        private fun comparar(mes: String, antes: FechoMes, depois: List<TipoPatrimonio>, agora: Boolean): MudancaMes {
            val a = antes.tipos.associate { it.tipo to it.valorEur }
            val b = depois.associate { it.tipo to it.valorEur }
            val tipos = (b.keys + a.keys).map { MudancaTipo(it, a[it] ?: 0.0, b[it] ?: 0.0) }
            return MudancaMes(mes, antes.mes, agora, tipos.sortedByDescending { kotlin.math.abs(it.diferencaEur) })
        }
    }
}
