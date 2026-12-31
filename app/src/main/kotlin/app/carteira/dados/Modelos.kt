package app.carteira.dados

/*
 * O que a ponte da folha devolve. Os valores em dinheiro vêm como estão na folha: ações em dólares,
 * ETFs e totais em euros. Campos que a folha mostra como "—" chegam a null.
 */

data class Dados(
    val meta: Meta,
    val cambio: Cambio,
    val totaisAcoes: TotaisAcoes?,
    val totaisEtfs: TotaisEtfs?,
    val camadas: List<Camada>,
    val indicadores: List<Indicador>,
    val regras: List<Regra>,
    val posicoes: List<Posicao>,
    val etfs: List<Etf>,
    val tickers: List<TickerInfo>,
    val dividendos: Dividendos,
    val watchlist: List<ItemWatchlist>,
    val transacoes: List<Transacao>,
    /** Versão da ponte que respondeu (a 2 traz a evolução, os objetivos, o património e os setores). */
    val versaoPonte: Int = 1,
    val evolucao: List<PontoEvolucao> = emptyList(),
    /** Metas do património mês a mês, também as futuras (ponte v3). */
    val plano: Plano? = null,
    val objetivos: List<Objetivo> = emptyList(),
    val patrimonio: Patrimonio? = null,
    val comparacoes: List<Comparacao> = emptyList(),
    val setores: List<Setor> = emptyList(),
    /** Todas as compras e vendas da tab Transações (ponte v4). */
    val movimentos: List<Movimento> = emptyList(),
    /** Dividendos brutos recebidos por empresa (ponte v4). */
    val dividendosPorEmpresa: DividendosPorEmpresa? = null,
    /** A tab Vendas: cada venda comparada com o que valeria hoje (ponte v4). */
    val analiseVendas: List<AnaliseVenda> = emptyList(),
    /** Preço de hoje do S&P 500 (VUAA em euros e SPY), do topo da tab Transações (ponte v5). */
    val indice: IndiceHoje? = null,
    /** Dividendos brutos de cada empresa em cada mês (Dividendos Mensais, ponte v5). */
    val dividendosPorMes: List<DividendoMes> = emptyList(),
    /** Euros por dólar, média de cada mês ("2024-03"), da tab Validação S&P 500 (ponte v5). */
    val cambioMensal: Map<String, Double> = emptyMap(),
    /** O património por tipo de ativo, com as contas mistas repartidas (tab Investimentos, ponte v7). */
    val patrimonioPorTipo: PatrimonioPorTipo? = null,
    /** As ações sozinhas mês a mês (tab Ações Histórico, ponte v8). */
    val serieAcoes: SerieAcoes? = null,
    /** A alocação ideal do património, a reserva e o teste de queda (tab Investimentos, ponte v8). */
    val alocacao: Alocacao? = null,
    /** Os limites de Core A e Core B (tab Regras da Carteira, ponte v9). */
    val criteriosCamadas: CriteriosCamadas? = null,
    /** Cada ano contra o S&P 500, o mundo e a taxa sem risco (tab Evolução Patrimonial, ponte v10). */
    val anoAAno: AnoAAno? = null,
    /** Os saldos da tab Investimentos que se editam na app (ponte v12). */
    val saldos: List<Saldo> = emptyList(),
    /** O que havia em cada tipo de ativo em cada fecho do mês (tab Fechos do Mês, ponte v12). */
    val fechos: List<FechoMes> = emptyList(),
) {
    /** Rentabilidade total de cada ação e mais-valias das vendas, calculadas uma vez por leitura. */
    val historico: Historico by lazy { Historico.de(this) }

    /** Indicador do Dashboard pelo rótulo exato da folha. */
    fun indicador(rotulo: String): Indicador? = indicadores.firstOrNull { it.rotulo == rotulo }

    /** A comparação que a folha marca como "MEDIDA PRINCIPAL" (carteira toda vs VUAA, com dividendos). */
    val comparacaoPrincipal: Comparacao? get() = comparacoes.firstOrNull { it.principal } ?: comparacoes.lastOrNull()
}

/** avisos: secções que a ponte não conseguiu ler (por ex. se uma tab mudou de forma). */
data class Meta(val folha: String, val atualizadoEm: String, val hoje: String, val avisos: List<String> = emptyList())

/** Um mês da tab Evolução Patrimonial (carteira, investido e S&P 500 em dólares; património em euros). */
data class PontoEvolucao(
    val mes: String,
    val carteiraUsd: Double,
    val investidoUsd: Double?,
    val sp500Usd: Double?,
    val netWorthEur: Double?,
    val reforcoEur: Double?,
    val metaBaseEur: Double?,
    val metaReferenciaEur: Double? = null,
    val metaAlargadaEur: Double? = null,
    /**
     * O que está escrito na célula Net Worth (€) do mês (ponte v3). O netWorthEur do mês corrente pode
     * ser o valor de agora; este diz se o mês já foi gravado na folha.
     */
    val netWorthFolhaEur: Double? = null,
    /**
     * Rentabilidade do mês da carteira, como a folha a calcula (RoR Mensal: o valor do fim do mês menos o que
     * entrou nesse mês, sobre o valor do mês anterior), sem e com os dividendos do mês (ponte v6).
     */
    val rorMensal: Double? = null,
    val rorComDividendos: Double? = null,
    /** Rentabilidade do mês do S&P 500, só preço (SPY), da folha (ponte v6); null no mês que ainda não fechou. */
    val sp500Mensal: Double? = null,
)

/**
 * O plano da tab Evolução Patrimonial: reforço mensal e taxas anuais assumidas, e as metas de cada
 * mês (referência, base, alargada e ao ritmo histórico), até ao fim da tabela (2030).
 */
data class Plano(
    val reforcoMensalEur: Double?,
    val taxaReferencia: Double?,
    val taxaBase: Double?,
    val taxaAlargada: Double?,
    val meses: List<MesPlano>,
)

data class MesPlano(
    val mes: String,
    val referenciaEur: Double?,
    val baseEur: Double?,
    val alargadaEur: Double?,
    val historicaEur: Double?,
)

/** Uma linha de "Estou no caminho?" (Evolução Patrimonial). */
data class Objetivo(
    val objetivo: String,
    val meta: Double?,
    val real: Double,
    val metaTexto: String?,
    val realTexto: String?,
    val diferencaTexto: String?,
    val estado: String,
)

/** Em que moeda se comparam a carteira, os índices e a taxa sem risco. */
enum class MoedaComparacao(val rotulo: String, val simbolo: String) {
    EUR("Em euros", "€"),
    USD("Em dólares", "$");

    companion object {
        fun de(rotulo: String?): MoedaComparacao = entries.firstOrNull { it.rotulo == rotulo } ?: EUR
    }
}

/** Rentabilidades de um período, numa moeda (fração: 0,12 = 12%); null quando a folha ainda não tem o valor. */
data class Retornos(val carteira: Double?, val sp500: Double?, val mundo: Double?, val semRisco: Double?)

/**
 * Um ano da tabela "Rentabilidade ano a ano" (ponte v10): a carteira (ações e ETFs, com dividendos, sem contar o dinheiro
 * que entrou ou saiu), o S&P 500 e o mundo com dividendos e a taxa sem risco, em dólares e em euros (ao câmbio do BCE do
 * fim do ano). [periodo]: "out–dez" no primeiro ano, "jan–dez" nos completos e "jan–11/12" no corrente.
 */
data class AnoComparado(
    val ano: Int,
    val periodo: String?,
    val usd: Retornos,
    val eur: Retornos,
    /** Euros por dólar no fim do ano (o de hoje, no ano corrente). */
    val cambioFim: Double? = null,
) {
    fun em(moeda: MoedaComparacao): Retornos = if (moeda == MoedaComparacao.EUR) eur else usd

    /** Não é um ano inteiro: o primeiro (começa no fim de setembro) ou o corrente. */
    val parcial: Boolean get() = periodo != null && periodo.replace('-', '–') != "jan–dez"
}

/**
 * A carteira contra os índices e a taxa sem risco (ponte v10): cada ano e, desde o início, por ano e acumulado, nas duas
 * moedas. [desde]: "set/2022". [nota]: como a folha diz que se lê a tabela.
 */
data class AnoAAno(
    val anos: List<AnoComparado>,
    val porAnoUsd: Retornos? = null,
    val porAnoEur: Retornos? = null,
    val acumuladoUsd: Retornos? = null,
    val acumuladoEur: Retornos? = null,
    val desde: String? = null,
    val nota: String? = null,
) {
    fun porAno(moeda: MoedaComparacao): Retornos? = if (moeda == MoedaComparacao.EUR) porAnoEur else porAnoUsd

    fun acumulado(moeda: MoedaComparacao): Retornos? = if (moeda == MoedaComparacao.EUR) acumuladoEur else acumuladoUsd
}

data class Patrimonio(val totalEur: Double?, val classes: List<ClassePatrimonio>)

data class ClassePatrimonio(
    val classe: String,
    val investidoEur: Double?,
    val valorEur: Double,
    val valorizacao: Double?,
    val rendimentoAnualEur: Double?,
)

/**
 * O património por tipo de ativo (ponte v7): a tabela de dados da tab Investimentos, em que uma conta com várias coisas
 * (por ex. cripto, ETFs, ações e dinheiro na mesma corretora) aparece repartida pelo que lá está. As linhas
 * "… (Carteira)" são as ações e os ETFs da tab Carteira.
 */
data class PatrimonioPorTipo(val totalEur: Double?, val tipos: List<TipoPatrimonio>)

data class TipoPatrimonio(
    val tipo: String,
    val investidoEur: Double?,
    val valorEur: Double,
    val rendimentoAnualEur: Double?,
)

/**
 * As ações sozinhas mês a mês (tab Ações Histórico, ponte v8), sem os ETFs e sem dividendos: o valor de cada fim de mês
 * e o dinheiro que entrou ou saiu, com a rentabilidade de cada mês calculada pela ponte. Os meses fechados só têm valor
 * depois de fixados na folha (a fórmula usa o GOOGLEFINANCE histórico, que a ponte não consegue ler); o último mês é o
 * mês em curso, com o total das ações da Carteira.
 */
data class SerieAcoes(
    val meses: List<MesAcoes>,
    /** Os meses fechados que ainda têm a fórmula na folha (sem valor aqui). */
    val porFixar: Int,
    /** As células a passar a valor, como "C11:C61"; null se não faltar nenhuma. */
    val celulasPorFixar: String?,
    val carteiraUsd: Double?,
) {
    /**
     * Os meses fechados parecem estar ao preço de compra: quase sem volatilidade (menos de 6% por ano). É o que fica se
     * forem colados em valor antes de o GOOGLEFINANCE carregar, porque a fórmula cai no preço de compra.
     */
    val pareceCusto: Boolean
        get() = RentabilidadeMensal.volatilidade(meses.dropLast(1))?.let { it < VOLATILIDADE_MINIMA } ?: false

    /** Todos os meses com valor e com ar de cotações a sério: só assim a app mostra a série. */
    val confiavel: Boolean get() = meses.size >= 2 && porFixar == 0 && meses.all { it.valorUsd != null } && !pareceCusto

    companion object {
        const val VOLATILIDADE_MINIMA = 0.06
    }
}

/**
 * Um mês das ações sozinhas: o valor no fim do mês (null se ainda não está fixado na folha), o dinheiro que entrou (+)
 * ou saiu (−) e a rentabilidade do mês.
 */
data class MesAcoes(val mes: String, val valorUsd: Double?, val fluxoUsd: Double?, val ror: Double?)

/**
 * A alocação ideal do património (tab Investimentos, ponte v8): cada classe com o ideal e o de hoje, a reserva mínima e
 * o teste de queda num crash como o de 2008 (com a alocação ideal e com a de hoje) contra a queda que aceitas.
 */
data class Alocacao(
    val totalEur: Double?,
    val classes: List<ClasseAlocacao>,
    /** As ações dentro da carteira (ações + ETFs): o alvo e o de hoje. */
    val acoesNaCarteiraAlvo: Double?,
    val acoesNaCarteiraHoje: Double?,
    val despesasMensaisEur: Double?,
    val mesesFundo: Double?,
    val reservaMinima: Double?,
    val quedaMaxima: Double?,
    val quedaIdeal: Double?,
    val quedaHoje: Double?,
    val quedaEstado: String?,
) {
    /** A reserva (o dinheiro, os certificados e os depósitos) em % do património, hoje. */
    val reservaHoje: Double? get() = somaDaReserva { it.hojePct }

    /** A reserva na alocação ideal. */
    val reservaIdeal: Double? get() = somaDaReserva { it.idealPct }

    private fun somaDaReserva(valor: (ClasseAlocacao) -> Double?): Double? =
        classes.filter { !it.parte && naReserva(it.classe) }.mapNotNull(valor).takeIf { it.isNotEmpty() }?.sum()

    companion object {
        /** Cash, saldos, certificados e depósitos: o dinheiro que não cai num crash. */
        fun naReserva(classe: String): Boolean = Regex("""(?i)\b(cash|certificado|dep[óo]sito)""").containsMatchIn(classe)
    }
}

/** Uma classe da alocação ideal. [parte]: uma parte da classe de cima (as ações e os ETFs da carteira). */
data class ClasseAlocacao(
    val classe: String,
    val parte: Boolean,
    val idealPct: Double?,
    val idealEur: Double?,
    val hojeEur: Double?,
    val hojePct: Double?,
    /** Hoje − ideal, em euros (positivo: acima do ideal). */
    val diferencaEur: Double?,
    val regra: String?,
)

/** A carteira contra o mesmo dinheiro no índice (tab Validação S&P 500). */
data class Comparacao(
    val comparacao: String,
    val carteiraEur: Double?,
    val indiceEur: Double?,
    val diferencaEur: Double,
    val leitura: String?,
    val principal: Boolean,
) {
    /** Diferença em percentagem do valor do espelho no índice. */
    val diferencaPct: Double? get() = indiceEur?.takeIf { it > 0 }?.let { diferencaEur / it }
}

/** Peso de um setor nas ações e o limite da tab Distribuição. */
data class Setor(
    val setor: String,
    val valorEur: Double,
    val pesoAcoes: Double?,
    val numero: Double?,
    val limite: Double?,
    val estado: String?,
) {
    val acima: Boolean
        get() = estado?.trimStart()?.startsWith("🔴") == true ||
            (limite != null && pesoAcoes != null && limite > 0 && pesoAcoes > limite)
}

/** usdEur: euros por dólar (Carteira!B3). gbpUsd: dólares por libra. */
data class Cambio(val usdEur: Double?, val gbpUsd: Double?)

data class TotaisAcoes(
    val custoUsd: Double?,
    val valorUsd: Double?,
    val ganhoUsd: Double?,
    val ganhoPct: Double?,
    val dividendosAnoUsd: Double?,
    val custoEur: Double?,
    val valorEur: Double?,
    val ajusteSugeridoEur: Double?,
)

data class TotaisEtfs(val custoEur: Double?, val valorEur: Double?, val ganhoEur: Double?, val ganhoPct: Double?)

data class Camada(
    val camada: String,
    val numero: Double?,
    val numeroIdeal: Double?,
    val pesoHoje: Double?,
    val pesoIdeal: Double?,
    val valorEur: Double?,
    val diferencaEur: Double?,
)

/** Quadro do Dashboard ou da tab Dividendos: rótulo, número e o texto tal como a folha o mostra. */
data class Indicador(val rotulo: String, val valor: Double, val texto: String)

data class Regra(val regra: String, val hoje: String, val limite: String, val estado: String, val nota: String?) {
    val alerta: Boolean get() = estado.startsWith("⚠")
    val ok: Boolean get() = estado.startsWith("✓")
}

data class Posicao(
    val ticker: String,
    val empresa: String?,
    val setor: String?,
    val camada: String?,
    val quantidade: Double,
    val precoCompraUsd: Double?,
    val precoUsd: Double?,
    val varDiaPct: Double?,
    val pe: Double?,
    val custoUsd: Double?,
    val valorUsd: Double?,
    val ganhoUsd: Double?,
    val ganhoPct: Double?,
    val pesoAcoes: Double?,
    val divAnualPorAcaoUsd: Double?,
    val yieldPct: Double?,
    val yieldCustoPct: Double?,
    val frequencia: String?,
    val risco: Double?,
    val rating: String?,
    val custoEur: Double?,
    val valorEur: Double?,
    val ganhoEur: Double?,
    val pesoTotal: Double?,
    val pesoAlvo: Double?,
    val pesoMaximo: Double?,
    val zona: String?,
    val sinal: String?,
    val ajusteSugeridoEur: Double?,
    val avaliacao: Avaliacao?,
    /** A validação das camadas desta posição (tab Regras da Carteira, secção 4; ponte v9). */
    val checklist: ChecklistPosicao? = null,
) {
    val nome: String get() = empresa ?: ticker

    /** Ganho em euros sobre o custo em euros (o "Ganho %" da folha é em dólares e inclui o efeito do câmbio). */
    val ganhoPctEur: Double?
        get() = if (ganhoEur != null && custoEur != null && custoEur > 0) ganhoEur / custoEur else null
}

data class Avaliacao(
    val moeda: String?,
    val precoLocal: Double?,
    val rendImplicita: Double?,
    val hurdle: Double?,
    val valorIntrinseco: Double?,
    val potencial: Double?,
    val reforcarForteAbaixo: Double?,
    val reforcarAbaixo: Double?,
    val comprarAbaixo: Double?,
    val reduzirAcima: Double?,
    val venderAcima: Double?,
    val pesoVsMaximo: String?,
    val temaIa: Boolean,
    val tese: String?,
    val alarme: String?,
    val fiscalidade: String?,
    val fonte: String?,
)

data class Etf(
    val ticker: String,
    val nome: String?,
    val quantidade: Double,
    val precoCompraEur: Double?,
    val precoEur: Double?,
    val varDiaPct: Double?,
    val custoEur: Double?,
    val valorEur: Double?,
    val ganhoEur: Double?,
    val ganhoPct: Double?,
    val pesoEtfs: Double?,
)

data class TickerInfo(val ticker: String, val nome: String?, val classe: String, val quantidade: Double)

data class Dividendos(
    val indicadores: List<Indicador>,
    val previsaoAno: Int?,
    val calendario: List<MesCalendario>,
    val anos: List<AnoDividendos>,
    val esteAno: EsteAno?,
) {
    fun indicador(rotulo: String): Indicador? = indicadores.firstOrNull { it.rotulo == rotulo }

    /**
     * Uma barra por ano e, no fim, a previsão da folha. O ano em curso não tem crescimento (não se compara com um ano
     * completo) e os anos que ainda não começaram, que a folha já pode ter a zeros, só aparecem na previsão.
     */
    fun barrasPorAno(anoAtual: Int?): List<BarraDividendos> {
        val feitos = anos.sortedBy { it.ano }.filter { anoAtual == null || it.ano <= anoAtual }
        val barras = feitos.mapIndexed { k, a ->
            val antes = feitos.getOrNull(k - 1)?.usd
            val emCurso = a.ano == anoAtual
            BarraDividendos(
                ano = a.ano,
                usd = a.usd,
                crescimento = if (!emCurso && antes != null && antes > 0) a.usd / antes - 1 else null,
                emCurso = emCurso,
            )
        }
        val ano = previsaoAno?.takeIf { anoAtual == null || it >= anoAtual } ?: return barras
        val bruto = indicador("BRUTO $ano ($)")?.valor ?: return barras
        return barras + BarraDividendos(ano, bruto, previsao = true)
    }
}

/** Os dividendos brutos de um ano: recebidos ou, na última barra, os que a folha prevê. */
data class BarraDividendos(
    val ano: Int,
    val usd: Double,
    val crescimento: Double? = null,
    val emCurso: Boolean = false,
    val previsao: Boolean = false,
)

data class MesCalendario(
    val mes: String,
    val previstoBrutoUsd: Double?,
    val previstoLiquidoEur: Double?,
    val recebidoAnoAnteriorUsd: Double?,
    val recebidoAnoUsd: Double?,
    val quemPaga: String?,
)

data class AnoDividendos(val ano: Int, val meses: List<Double>, val totalUsd: Double?) {
    val usd: Double get() = totalUsd ?: meses.sum()
}

data class EsteAno(val ano: Int, val empresas: List<DividendoEmpresa>)

data class DividendoEmpresa(val ticker: String, val empresa: String?, val meses: List<Double>, val totalUsd: Double)

data class ItemWatchlist(
    val tabela: String,
    val ticker: String,
    val empresa: String?,
    val nota: String?,
    val preco: Double?,
    val intervalo52s: String?,
    val pe: Double?,
    val peJusto: Double?,
    val valorJusto: Double?,
    val margem: Double?,
    val sinal: String?,
    val prioridade: String?,
    val moat: String?,
    val camadaPotencial: String?,
    val crescimento: Double?,
    val fcfYield: Double?,
    /** "✓ Avaliar troca com XYZ: +9,1%/ano", "⏳ ...", "✗ ...". */
    val testeTroca: String? = null,
    // Ponte v9: o resto da linha da Watchlist, para os detalhes e a checklist das camadas.
    val eps: Double? = null,
    val dividendYield: Double? = null,
    /** "Sim" ou "Não" (ameaça estrutural: IA, patentes, regulação). */
    val ameaca: String? = null,
    /** "↑", "→" ou "↓". */
    val tendenciaMoat: String? = null,
    val roic5a: Double? = null,
    /** O ROIC sem o goodwill e os intangíveis comprados, quando a exceção da regra 2 se aplica. */
    val roicSemGoodwill: Double? = null,
    /** Σ FCF ÷ Σ lucro em 5 anos (1,17 = 117%). */
    val conversaoFcf: Double? = null,
    /** Dívida líquida ÷ EBITDA, em vezes (negativa = mais caixa do que dívida). */
    val dividaEbitda: Double? = null,
    /** Receitas, crescimento médio dos últimos 5 anos. */
    val receitas5a: Double? = null,
    /** FCF yield + crescimento esperado (máx. 8%; sem previsão, o dos 5 anos). */
    val rendIndicativa: Double? = null,
    /** A posição que esta substituiria no teste de troca. */
    val substituiria: String? = null,
    val rendIndicativaDela: Double? = null,
    /** O imposto de vender a outra, diluído pelos anos do teste (por ano). */
    val custoFiscalTroca: Double? = null,
    val porque: String? = null,
    val comprarQuando: String? = null,
    /** A camada que fica pela regra 14 na 1.ª revisão a falhar só no crescimento (vazio na maioria). */
    val camadaMantida: String? = null,
    /** Ponte v11: a ★ da coluna «Seguir»; null se a folha ou a ponte não a tiverem. */
    val seguir: Boolean? = null,
)

/**
 * A linha de uma posição na validação das camadas (tab Regras da Carteira, secção 4): os números de 5 anos e a
 * perspetiva, a camada que eles dão, a camada atribuída (a da Avaliação, que só muda com 2 revisões seguidas) e
 * quantas revisões seguidas já falhou (regras 9 e 14).
 */
data class ChecklistPosicao(
    val roic5a: Double? = null,
    val conversaoFcf: Double? = null,
    val dividaEbitda: Double? = null,
    val receitas5a: Double? = null,
    val moat: String? = null,
    val ameaca: String? = null,
    val tendenciaMoat: String? = null,
    val crescimento: Double? = null,
    /** "Core A", "Core B", "Satélite" ou "Aposta", pela fórmula da folha. */
    val camadaNumeros: String? = null,
    /** A camada que conta (a da Avaliação e Zonas). */
    val camadaAtribuida: String? = null,
    /** "✓", "✓ vigiar · sem compras (1.ª falha)", "⚠ desce para Satélite", "↑ Core B pelos números…". */
    val coerente: String? = null,
    val notas: String? = null,
    val revisoesAFalhar: Int? = null,
)

/** Um critério das camadas: o limite de Core A e de Core B e o porquê (tab Regras da Carteira, secção 1). */
data class LimiteCamada(val coreA: Double?, val coreB: Double?, val porque: String? = null)

/**
 * Os limites das camadas (ponte v9). Sem a ponte v9, ficam os da folha a 10/10/2026, os mesmos da coluna
 * Camada potencial da Watchlist.
 */
data class CriteriosCamadas(
    val roic: LimiteCamada = LimiteCamada(0.20, 0.15),
    val fcf: LimiteCamada = LimiteCamada(0.70, 0.70),
    val divida: LimiteCamada = LimiteCamada(1.5, 2.5),
    val receitas: LimiteCamada = LimiteCamada(0.08, 0.05),
    val crescimento: LimiteCamada = LimiteCamada(0.07, 0.04),
    /** O porquê do critério do moat (o moat não tem limite numérico). */
    val porqueMoat: String? = null,
)

data class Transacao(
    val linha: Int,
    val data: String?,
    val tipo: String?,
    val classe: String?,
    val ticker: String,
    val unidades: Double?,
    val preco: Double?,
    val moeda: String?,
    val valor: Double?,
    val comissao: Double?,
)

/**
 * Uma compra ou venda da tab Transações (ponte v4). valor: na moeda da linha (dólares nas ações, euros
 * nos ETF). valorEur: a coluna Custo em EUR, com o câmbio desse dia. cambio: euros por dólar.
 */
data class Movimento(
    val linha: Int,
    val data: String,
    val tipo: String,
    val classe: String?,
    val ticker: String,
    val unidades: Double,
    val preco: Double?,
    val moeda: String?,
    val valor: Double,
    val cambio: Double?,
    val valorEur: Double,
    val comissaoEur: Double,
    /** Preço do VUAA em euros nesse dia (coluna S da tab Transações, ponte v5). */
    val precoIndiceEur: Double? = null,
    val precoSpy: Double? = null,
) {
    val compra: Boolean get() = tipo == "Compra"
    val etf: Boolean get() = classe == "ETF"
}

/** Preço de hoje do VUAA (euros) e do SPY (dólares). */
data class IndiceHoje(val data: String?, val vuaaEur: Double, val spyUsd: Double?)

/** Dividendos brutos de uma empresa num mês ("2024-03"), em dólares. */
data class DividendoMes(val ticker: String, val mes: String, val usd: Double)

/** Dividendos brutos por empresa (Dividendos Anuais). periodos: "2023 (Mai-Dez)", "2024", ... */
data class DividendosPorEmpresa(val periodos: List<String>, val empresas: List<DividendosDaEmpresa>)

data class DividendosDaEmpresa(val ticker: String, val totalUsd: Double, val porPeriodo: List<Double>)

/** Uma linha da tab Vendas: a venda comparada com o que as ações valeriam hoje (na moeda da linha). */
data class AnaliseVenda(
    val data: String?,
    val ticker: String,
    val empresa: String?,
    val unidades: Double?,
    val precoVenda: Double?,
    val valorRecebido: Double?,
    val precoAtual: Double?,
    val valorSeMantivesse: Double?,
    val dividendosPerdidos: Double?,
    val diferenca: Double?,
    val diferencaPct: Double?,
    /** "🟢 Vendeste bem", "🔴 Devias ter mantido" ou "sem dados". */
    val veredito: String?,
)

/** Resposta da ponte a um registo (compra, venda ou dividendo). */
data class RespostaRegisto(val ok: Boolean, val mensagem: String, val aviso: String?)

/**
 * Os sinais da folha. A zona diz só onde está o preço; o SINAL junta as tuas regras (camada, peso,
 * alvo, saídas planeadas). Ex.: um satélite em 🟢 Reforçar tem o sinal "🟡 Em zona · satélite só
 * compra em 🟢🟢". Por isso os alertas e os filtros usam o sinal.
 */
object Sinais {
    private val emojiInicial = Regex("^[\\p{So}\\p{Sk}\\uFE0F\\u200D\\s]+")

    private fun inicio(s: String?) = s?.trimStart().orEmpty()

    fun compra(sinal: String?) = inicio(sinal).startsWith("🟢")
    fun compraForte(sinal: String?) = inicio(sinal).startsWith("🟢🟢")
    fun reduzir(sinal: String?) = inicio(sinal).startsWith("🟠")
    fun sair(sinal: String?) = inicio(sinal).startsWith("🔴")
    fun emZona(sinal: String?) = inicio(sinal).startsWith("🟡")

    /**
     * O preço está em zona de comprar ou de vender, mas as regras não mandam agir (acima do alvo, core que não se vende
     * por estar caro, residual...). É só para saber; null quando o preço não diz nada ou as regras dizem o mesmo.
     */
    fun soPreco(zona: String?, sinal: String?): SoPreco? = when {
        sinal.isNullOrBlank() -> null
        compra(zona) && !compra(sinal) -> SoPreco(true, compraForte(zona), motivo(sinal, false))
        (reduzir(zona) || sair(zona)) && !reduzir(sinal) && !sair(sinal) ->
            SoPreco(false, sair(zona), motivo(sinal, "(core)" in sinal))
        else -> null
    }

    private fun motivo(sinal: String, coreQueNaoVende: Boolean): String {
        val s = semEmoji(sinal)
        return when {
            coreQueNaoVende -> "o core não se vende só por estar caro"
            s.startsWith("Residual") -> "é residual, não conta"
            s.startsWith("Sair") -> "está a sair"
            " · " in s -> s.substringAfterLast(" · ")
            else -> "as regras dizem ${s.replaceFirstChar { it.lowercase() }}"
        }
    }

    /** "🟢🟢 Reforçar forte até ao máx." → "Reforçar forte até ao máx.". */
    fun semEmoji(s: String?): String = s?.trim()?.replace(emojiInicial, "")?.ifEmpty { s.trim() } ?: ""
}

/** O que o preço diz quando as regras não mandam agir (ver [Sinais.soPreco]). */
data class SoPreco(
    /** Preço de comprar; senão, de reduzir ou vender. */
    val compra: Boolean,
    /** 🟢🟢 (compra forte) ou 🔴 (vender): os extremos, que dão aviso. */
    val forte: Boolean,
    /** Porque é que as regras não mandam agir. */
    val motivo: String,
) {
    /** "preço de compra forte". */
    val preco: String
        get() = when {
            compra -> if (forte) "preço de compra forte" else "preço de compra"
            else -> if (forte) "preço de venda" else "preço de reduzir"
        }

    /** "não comprar: acima do alvo". */
    val regra: String get() = (if (compra) "não comprar: " else "não vender: ") + motivo
}

/** De onde vem o preço de um alerta. */
enum class TipoCotacao { POSICAO, ETF, WATCHLIST }

/** Preço, variação e sinal de uma posição, ETF ou empresa da watchlist, para os alertas. */
data class Cotacao(
    val tipo: TipoCotacao,
    val ticker: String,
    val nome: String,
    val preco: Double?,
    /** "USD" (ações), "EUR" (ETFs) ou null (watchlist, na moeda da bolsa). */
    val moeda: String?,
    val varDiaPct: Double?,
    val zona: String?,
    val sinal: String?,
    /** Camada da posição ou tabela da watchlist. */
    val grupo: String?,
    val valorJusto: Double? = null,
    val margem: Double? = null,
    val testeTroca: String? = null,
) {
    /** "P:ALFA", "E:MUND", "W:KAPA". */
    val chave: String get() = tipo.name.first() + ":" + ticker
}

/** O que os alertas comparam de uma verificação para a seguinte. */
data class Mercado(val hoje: String, val atualizadoEm: String, val cotacoes: List<Cotacao>) {
    companion object {
        fun de(d: Dados) = Mercado(
            hoje = d.meta.hoje,
            atualizadoEm = d.meta.atualizadoEm,
            cotacoes = d.posicoes.map {
                Cotacao(TipoCotacao.POSICAO, it.ticker, it.nome, it.precoUsd, "USD", it.varDiaPct, it.zona, it.sinal, it.camada)
            } + d.etfs.map {
                Cotacao(TipoCotacao.ETF, it.ticker, it.nome ?: it.ticker, it.precoEur, "EUR", it.varDiaPct, null, null, "ETFs")
            } + d.watchlist.map {
                Cotacao(
                    TipoCotacao.WATCHLIST, it.ticker, it.empresa ?: it.ticker, it.preco, null, null, null, it.sinal,
                    it.tabela, it.valorJusto, it.margem, it.testeTroca,
                )
            },
        )
    }
}
