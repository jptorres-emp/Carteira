package app.carteira.ui

import android.app.Application
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.carteira.BuildConfig
import app.carteira.alertas.Alerta
import app.carteira.alertas.AlertaPreco
import app.carteira.alertas.AlertasPreco
import app.carteira.alertas.Notificacoes
import app.carteira.alertas.ServicoAlertas
import app.carteira.alertas.VerificadorAlertas
import app.carteira.atualizacao.AtualizacoesGitHub
import app.carteira.atualizacao.ErroAtualizacao
import app.carteira.atualizacao.FonteAtualizacoes
import app.carteira.atualizacao.InstalacoesFalhadas
import app.carteira.atualizacao.Instalador
import app.carteira.atualizacao.InstaladorAndroid
import app.carteira.dados.AlteracaoSaldo
import app.carteira.dados.BasePesos
import app.carteira.dados.Dados
import app.carteira.dados.Favoritos
import app.carteira.dados.FonteDados
import app.carteira.dados.Leitor
import app.carteira.dados.Mercado
import app.carteira.dados.MesReforco
import app.carteira.dados.MoedaComparacao
import app.carteira.dados.Parte
import app.carteira.dados.Reforco
import app.carteira.dados.RegistoReforco
import app.carteira.dados.Ponte
import app.carteira.dados.Repositorio
import app.carteira.widgets.Widgets
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/**
 * Ecrãs da app. Os cinco separadores (Hoje, Carteira, Desempenho, Património e Mais) respondem cada um a uma
 * pergunta; os de detalhe e de registo empilham-se por cima deles.
 */
sealed interface Ecra {
    /** Hoje: o património, o que fazer agora e o dia (o nome antigo fica para as preferências guardadas). */
    data object Resumo : Ecra

    /** Carteira: as posições (lista, pesos e camadas). */
    data object Posicoes : Ecra

    /** Desempenho: só ações, só ETFs e a carteira contra o S&P 500 e o mundo. */
    data object Desempenho : Ecra

    /** Património: o total, o plano, os marcos, a composição e os rendimentos. */
    data object Patrimonio : Ecra

    /** Mais: dividendos, watchlist, regras, alertas e definições. */
    data object Mais : Ecra
    data object Dividendos : Ecra
    data object Watchlist : Ecra

    /** Os detalhes de uma empresa da Watchlist: a checklist das camadas, o valor e o teste de troca. */
    data class EmpresaWatchlist(val ticker: String) : Ecra

    /** Todas as verificações da tab Regras da Carteira. */
    data object Regras : Ecra

    /** Os objetivos da folha e cada ano contra o S&P 500, o mundo e a taxa sem risco (ponte v10). */
    data object Objetivos : Ecra
    data class Posicao(val ticker: String) : Ecra
    data class Etf(val ticker: String) : Ecra

    /** Vendas, mais-valias por ano e posições fechadas (ponte v4). */
    data object Vendas : Ecra

    /** Cada ação contra o mesmo dinheiro no S&P 500 (ponte v5). */
    data object Indice : Ecra

    /** Onde pôr o dinheiro novo do mês, pela regra 10 da folha. */
    data object Reforco : Ecra

    /**
     * Registar uma transação ou um dividendo. O reforço do mês preenche as unidades e o preço e marca
     * [doReforco], para a app descontar a compra do que falta investir.
     */
    data class Registar(
        val modo: ModoRegisto,
        val ticker: String? = null,
        val tipo: String? = null,
        val unidades: Double? = null,
        val preco: Double? = null,
        val doReforco: Boolean = false,
    ) : Ecra

    /** Gravar o património de um mês na folha (mes: "aaaa-mm"; null = o que a app sugere). */
    /** soTotal: só o total do mês, à mão (para corrigir um mês antigo), em vez de fechar o mês com os saldos. */
    data class AtualizarPatrimonio(val mes: String? = null, val soTotal: Boolean = false) : Ecra
    data object Definicoes : Ecra
    data object Alertas : Ecra
}

enum class ModoRegisto { TRANSACAO, DIVIDENDO }

/** Os separadores da barra de baixo, pela ordem: abrir um deles começa a pilha de novo. */
val SEPARADORES: List<Ecra> = listOf(Ecra.Resumo, Ecra.Posicoes, Ecra.Desempenho, Ecra.Patrimonio, Ecra.Mais)

/** Escolhas que facilitam o uso (guardadas no telemóvel). */
data class Preferencias(
    /** O separador que abre ao entrar: Hoje, Carteira, Desempenho ou Património. */
    val ecraInicial: Ecra = Ecra.Resumo,
    /** Valor habitual do reforço, em euros (0 = o do plano da folha). */
    val reforcoValor: Double = 0.0,
    val reforcoFracoes: Boolean = false,
    /** O ETF do dinheiro novo ("" = automático). */
    val etfReforco: String = "",
    /** A ordem das posições da Carteira (fica para a próxima vez). */
    val ordemPosicoes: String = "Valor",
    /** A Carteira em cartões ("Lista"), só o peso de cada posição ("Pesos") ou as camadas e os setores ("Camadas"). */
    val vistaPosicoes: String = "Lista",
    /** Na vista Pesos, o total sobre que se calcula o peso: "Ações", "Ações + ETFs" ou "Tudo" (ver BasePesos). */
    val basePesos: String = BasePesos.CARTEIRA.rotulo,
    /** Descontar os 28% de IRS (taxa liberatória) dos dividendos e juros nos rendimentos do separador Património. */
    val irsRendimentos: Boolean = true,
    /** Nos rendimentos no futuro, o dinheiro novo vai todo para o ETF global de acumulação (e não pelas metas). */
    val novoNoEtf: Boolean = false,
    /** A moeda do ecrã Objetivos (e do widget dos objetivos): "Em euros" ou "Em dólares". */
    val moedaObjetivos: String = MoedaComparacao.EUR.rotulo,
    /** Comparar só as ações com os índices (Objetivos e Rentabilidade por ano). */
    val soAcoes: Boolean = false,
)

/** Ecrãs que podem abrir ao entrar na app. */
val ECRAS_INICIAIS = listOf(
    "Hoje" to Ecra.Resumo,
    "Carteira" to Ecra.Posicoes,
    "Desempenho" to Ecra.Desempenho,
    "Património" to Ecra.Patrimonio,
)

/** O que o utilizador escolheu para os alertas (guardado no telemóvel). */
data class DefinicoesAlertas(
    val ativo: Boolean = false,
    val compras: Boolean = true,
    val watchlist: Boolean = true,
    val vendas: Boolean = false,
    val soPreco: Boolean = true,
    val variacao: Boolean = true,
    val limiar: Double = 0.05,
    val intervaloHoras: Int = 2,
    val soMercadoAberto: Boolean = true,
)

data class Estado(
    val dados: Dados? = null,
    val aCarregar: Boolean = false,
    val erro: String? = null,
    val configurado: Boolean = false,
    /** Mensagem curta para a barra de avisos (consumida pelo ecrã). */
    val mensagem: String? = null,
    val aEnviar: Boolean = false,
    val pilha: List<Ecra> = listOf(Ecra.Resumo),
    /** Histórico de alertas, do mais recente para o mais antigo. */
    val alertas: List<Alerta> = emptyList(),
    val alertasNaoVistos: Int = 0,
    /** Os preços escolhidos nas posições e nos ETFs. */
    val alertasPreco: List<AlertaPreco> = emptyList(),
    val defAlertas: DefinicoesAlertas = DefinicoesAlertas(),
    val aVerificarAlertas: Boolean = false,
    /** Mostrar no ecrã inicial o convite para ativar os alertas. */
    val conviteAlertas: Boolean = false,
    /** Empresa da watchlist a abrir e mostrar (vinda de um alerta). */
    val destaqueWatchlist: String? = null,
    /** Os tickers da Watchlist marcados com a estrela (guardados no telemóvel). */
    val favoritos: Set<String> = emptySet(),
    /** Se há uma versão nova da app e em que ponto está a instalação dela (Definições). */
    val atualizacao: Atualizacao = Atualizacao.PorProcurar,
    /** Modo privado: os valores em dinheiro aparecem escondidos. */
    val privado: Boolean = false,
    /** A parte escolhida no Desempenho (os atalhos do Hoje e da Carteira abrem-no já na parte tocada). */
    val parteDesempenho: Parte = Parte.ACOES,
    val prefs: Preferencias = Preferencias(),
    /** O reforço deste mês: o valor escolhido e as compras que já registaste a partir dele. */
    val reforco: MesReforco = MesReforco(),
) {
    val ecra: Ecra get() = pilha.last()
}

class CarteiraViewModel(
    app: Application,
    private val atualizacoes: FonteAtualizacoes = AtualizacoesGitHub(BuildConfig.REPOSITORIO, ramo = BuildConfig.RAMO_APK),
    private val instalador: Instalador = InstaladorAndroid(app),
    private val criarFonte: (url: String, chave: String) -> FonteDados,
) : AndroidViewModel(app) {
    /** O que o Android usa: a ponte, o GitHub e o instalador a sério. Os testes passam substitutos. */
    constructor(app: Application) : this(app, criarFonte = { url, chave -> Ponte(url, chave) })

    private val repositorio = Repositorio(app)
    private val servico = ServicoAlertas(app)
    private val _estado = MutableStateFlow(Estado())
    val estado: StateFlow<Estado> = _estado.asStateFlow()

    val url: String get() = repositorio.url
    val chave: String get() = repositorio.chave

    init {
        val cache = repositorio.lerCache()
        val configurado = repositorio.configurado
        Formatos.privado = repositorio.privado
        val prefs = lerPreferencias()
        val voltarAsDefinicoes = repositorio.voltarAsDefinicoes
        repositorio.voltarAsDefinicoes = false
        val versaoAnterior = repositorio.versaoAberta
        repositorio.versaoAberta = BuildConfig.VERSION_CODE
        _estado.update {
            it.copy(
                dados = cache,
                configurado = configurado,
                privado = repositorio.privado,
                prefs = prefs,
                favoritos = repositorio.favoritos,
                reforco = MesReforco.deTexto(repositorio.reforcoMes)?.takeIf { r -> r.mes == mesAtual() } ?: MesReforco(mesAtual()),
                pilha = when {
                    !configurado -> listOf(Ecra.Resumo, Ecra.Definicoes)
                    voltarAsDefinicoes -> listOf(Ecra.Mais, Ecra.Definicoes)
                    else -> listOf(prefs.ecraInicial)
                },
                mensagem = if (versaoAnterior in 1 until BuildConfig.VERSION_CODE) {
                    "App atualizada para a versão ${BuildConfig.VERSION_NAME}."
                } else {
                    null
                },
            )
        }
        viewModelScope.launch { InstalacoesFalhadas.mensagens.collect { falhouAInstalacao(it) } }
        carregarAlertas()
        if (configurado) atualizar()
    }

    // ── Navegação ──

    fun irPara(ecra: Ecra) = _estado.update { e ->
        if (ecra in SEPARADORES) e.copy(pilha = listOf(ecra)) else e.copy(pilha = e.pilha + ecra)
    }

    /** Abre o Desempenho já numa parte (Ações, ETFs ou Carteira). */
    fun abrirDesempenho(parte: Parte) {
        _estado.update { it.copy(parteDesempenho = parte) }
        irPara(Ecra.Desempenho)
    }

    fun escolherParteDesempenho(parte: Parte) = _estado.update { it.copy(parteDesempenho = parte) }

    /**
     * Volta ao ecrã de trás; num separador que não é o de abrir, volta a esse (como as apps do Android). Devolve
     * false no separador de abrir (aí o botão Voltar sai da app).
     */
    fun voltar(): Boolean {
        val e = _estado.value
        if (e.pilha.size <= 1) {
            if (e.ecra == e.prefs.ecraInicial) return false
            irPara(e.prefs.ecraInicial)
            return true
        }
        _estado.update { it.copy(pilha = e.pilha.dropLast(1)) }
        return true
    }

    /** Abre o que um alerta (ou uma notificação) aponta: "P:ALFA", "E:MUND", "W:KAPA" ou a lista de alertas. */
    fun abrir(chave: String) {
        // A verificação em segundo plano pode ter juntado alertas entretanto.
        carregarAlertas()
        if (chave.startsWith("ECRA:") && abrirAtalho(chave.removePrefix("ECRA:"))) return
        val d = _estado.value.dados
        val ticker = chave.substringAfter(':', "")
        when {
            chave.startsWith("P:") && d?.posicoes?.any { it.ticker == ticker } == true -> irPara(Ecra.Posicao(ticker))
            chave.startsWith("E:") && d?.etfs?.any { it.ticker == ticker } == true -> irPara(Ecra.Etf(ticker))
            // A watchlist está no Mais: o Voltar leva lá.
            chave.startsWith("W:") -> _estado.update {
                it.copy(pilha = listOf(Ecra.Mais, Ecra.Watchlist), destaqueWatchlist = ticker)
            }
            else -> irPara(Ecra.Alertas)
        }
    }

    /**
     * Atalhos do ícone da app e dos widgets ("ECRA:Reforco", "ECRA:Registar", "ECRA:Dividendo", "ECRA:Posicoes",
     * "ECRA:Indice", "ECRA:Vendas", "ECRA:Objetivos", "ECRA:Regras", "ECRA:Dividendos", "ECRA:Hoje",
     * "ECRA:AtualizarPatrimonio:aaaa-mm"): abrem por cima do separador a que pertencem (Hoje, Desempenho, Património ou
     * Mais), para o Voltar levar lá.
     */
    private fun abrirAtalho(nome: String): Boolean {
        // Sem a ponte ligada fica-se nas Definições.
        if (!_estado.value.configurado) return true
        // O património de um mês por gravar (widget "Fazer agora"): "AtualizarPatrimonio:2026-10".
        if (nome.startsWith("AtualizarPatrimonio")) {
            val mes = nome.substringAfter(':', "").takeIf { Regex("\\d{4}-\\d{2}").matches(it) }
            _estado.update { it.copy(pilha = listOf(Ecra.Patrimonio, Ecra.AtualizarPatrimonio(mes))) }
            return true
        }
        val pilha = when (nome) {
            "Reforco" -> listOf(Ecra.Resumo, Ecra.Reforco)
            "Registar" -> listOf(Ecra.Resumo, Ecra.Registar(ModoRegisto.TRANSACAO))
            "Dividendo" -> listOf(Ecra.Resumo, Ecra.Registar(ModoRegisto.DIVIDENDO))
            "Indice" -> listOf(Ecra.Desempenho, Ecra.Indice)
            "Vendas" -> listOf(Ecra.Desempenho, Ecra.Vendas)
            "Posicoes" -> listOf(Ecra.Posicoes)
            "Objetivos" -> listOf(Ecra.Mais, Ecra.Objetivos)
            "Regras" -> listOf(Ecra.Mais, Ecra.Regras)
            "Dividendos" -> listOf(Ecra.Mais, Ecra.Dividendos)
            "Hoje" -> listOf(Ecra.Resumo)
            else -> return false
        }
        _estado.update { it.copy(pilha = pilha) }
        return true
    }

    fun destaqueMostrado() = _estado.update { it.copy(destaqueWatchlist = null) }

    // ── Preferências ──

    private fun lerPreferencias() = Preferencias(
        ecraInicial = ECRAS_INICIAIS.firstOrNull { (_, e) -> nomeDoEcra(e) == repositorio.ecraInicial }?.second
            // O antigo separador Evolução abria no património.
            ?: if (repositorio.ecraInicial == "Evolucao") Ecra.Patrimonio else Ecra.Resumo,
        reforcoValor = repositorio.reforcoValor,
        reforcoFracoes = repositorio.reforcoFracoes,
        etfReforco = repositorio.etfReforco,
        ordemPosicoes = repositorio.ordemPosicoes,
        vistaPosicoes = repositorio.vistaPosicoes,
        basePesos = repositorio.basePesos,
        irsRendimentos = repositorio.irsRendimentos,
        novoNoEtf = repositorio.novoNoEtf,
        moedaObjetivos = MoedaComparacao.de(repositorio.moedaObjetivos).rotulo,
        soAcoes = repositorio.compararSoAcoes,
    )

    private fun nomeDoEcra(e: Ecra) = when (e) {
        Ecra.Posicoes -> "Posicoes"
        Ecra.Desempenho -> "Desempenho"
        Ecra.Patrimonio -> "Patrimonio"
        else -> "Resumo"
    }

    fun definirPreferencias(nova: Preferencias) {
        repositorio.ecraInicial = nomeDoEcra(nova.ecraInicial)
        repositorio.reforcoValor = nova.reforcoValor
        repositorio.reforcoFracoes = nova.reforcoFracoes
        repositorio.etfReforco = nova.etfReforco
        repositorio.ordemPosicoes = nova.ordemPosicoes
        repositorio.vistaPosicoes = nova.vistaPosicoes
        repositorio.basePesos = nova.basePesos
        repositorio.irsRendimentos = nova.irsRendimentos
        repositorio.novoNoEtf = nova.novoNoEtf
        repositorio.moedaObjetivos = nova.moedaObjetivos
        repositorio.compararSoAcoes = nova.soAcoes
        _estado.update { it.copy(prefs = nova) }
        // O reforço habitual, as frações, o ETF e a moeda mudam o que os widgets mostram.
        Widgets.atualizarTodos(getApplication())
    }

    fun escolherOrdemPosicoes(ordem: String) = definirPreferencias(_estado.value.prefs.copy(ordemPosicoes = ordem))

    fun escolherVistaPosicoes(vista: String) = definirPreferencias(_estado.value.prefs.copy(vistaPosicoes = vista))

    fun escolherBasePesos(base: String) = definirPreferencias(_estado.value.prefs.copy(basePesos = base))

    fun escolherIrsRendimentos(comIrs: Boolean) = definirPreferencias(_estado.value.prefs.copy(irsRendimentos = comIrs))

    fun escolherNovoNoEtf(noEtf: Boolean) = definirPreferencias(_estado.value.prefs.copy(novoNoEtf = noEtf))

    fun compararSoAcoes(sim: Boolean) = definirPreferencias(_estado.value.prefs.copy(soAcoes = sim))

    fun escolherMoedaObjetivos(moeda: MoedaComparacao) = definirPreferencias(_estado.value.prefs.copy(moedaObjetivos = moeda.rotulo))

    /** As empresas com ★ na folha entram nos favoritos (uma vez: o que mudares no telemóvel fica). */
    private fun juntarFavoritosDaFolha(dados: Dados) {
        val agora = Favoritos.daFolha(dados.watchlist) ?: return
        val antes = repositorio.favoritosDaFolha
        if (agora == antes) return
        _estado.update { it.copy(favoritos = Favoritos.juntar(it.favoritos, antes, agora)) }
        repositorio.favoritos = _estado.value.favoritos
        repositorio.favoritosDaFolha = agora
    }

    /** Junta uma empresa da Watchlist aos favoritos ou, se já lá está, tira-a. */
    fun alternarFavorito(ticker: String) {
        _estado.update { it.copy(favoritos = if (ticker in it.favoritos) it.favoritos - ticker else it.favoritos + ticker) }
        repositorio.favoritos = _estado.value.favoritos
    }

    // ── Atualizar a app ──

    private var instalarAoEncontrar = false

    private fun mudarAtualizacao(nova: Atualizacao) = _estado.update { it.copy(atualizacao = nova) }

    /** Vê se há uma versão mais recente do que esta (não interrompe uma que já esteja a chegar). */
    fun procurarAtualizacao() {
        val agora = _estado.value.atualizacao
        if (agora is Atualizacao.AProcurar || agora is Atualizacao.ADescarregar) return
        mudarAtualizacao(Atualizacao.AProcurar)
        viewModelScope.launch {
            val resultado = try {
                val versao = atualizacoes.maisRecente()
                if (versao.codigo > BuildConfig.VERSION_CODE) Atualizacao.Disponivel(versao) else Atualizacao.EmDia
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Atualizacao.SemResposta(mensagemDaAtualizacao(e))
            }
            mudarAtualizacao(resultado)
            val instalar = instalarAoEncontrar
            instalarAoEncontrar = false
            if (instalar) atualizarApp()
        }
    }

    /** O Android já deixa a Carteira instalar apps? (Autoriza-se uma vez.) */
    fun podeInstalarApps(): Boolean = instalador.autorizado()

    /** O ecrã do Android onde se autoriza. */
    fun pedirAutorizacao(): Intent {
        repositorio.voltarAsDefinicoes = true
        return instalador.autorizacao()
    }

    /** De volta desse ecrã: se já autoriza, segue logo com a atualização. */
    fun voltarDaAutorizacao() {
        repositorio.voltarAsDefinicoes = false
        if (!podeInstalarApps()) return
        if (_estado.value.atualizacao is Atualizacao.Disponivel) {
            atualizarApp()
        } else {
            // A app foi fechada entretanto e está outra vez a procurar.
            instalarAoEncontrar = true
            procurarAtualizacao()
        }
    }

    /** Descarrega a versão nova, confirma que chegou inteira e entrega-a ao Android, que fecha a app para a trocar. */
    fun atualizarApp() {
        val versao = (_estado.value.atualizacao as? Atualizacao.Disponivel)?.versao ?: return
        mudarAtualizacao(Atualizacao.ADescarregar(versao))
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val apk = instalador.preparar(versao)
                    var mostrados = 0L
                    atualizacoes.descarregar(versao, apk) { recebidos ->
                        // De 1% em 1% chega para a barra.
                        if (recebidos - mostrados >= versao.tamanho / 100) {
                            mostrados = recebidos
                            mudarAtualizacao(Atualizacao.ADescarregar(versao, recebidos))
                        }
                    }
                    if (!versao.bateCertoCom(apk)) throw ErroAtualizacao("O ficheiro chegou incompleto ou estragado. Tenta outra vez.")
                    mudarAtualizacao(Atualizacao.AInstalar(versao))
                    repositorio.atualizacaoPedida = true
                    instalador.instalar(apk)
                }
                // Se correu bem, a app já fechou. Se ainda aqui está ao fim de dois minutos, ficou a meio.
                delay(120_000)
                falhouAInstalacao("A instalação não chegou ao fim. Tenta outra vez.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                repositorio.atualizacaoPedida = false
                mudarAtualizacao(Atualizacao.Disponivel(versao, mensagemDaAtualizacao(e)))
            }
        }
    }

    private fun falhouAInstalacao(mensagem: String) {
        val agora = _estado.value.atualizacao as? Atualizacao.AInstalar ?: return
        repositorio.atualizacaoPedida = false
        mudarAtualizacao(Atualizacao.Disponivel(agora.versao, mensagem))
    }

    private fun mensagemDaAtualizacao(e: Exception): String = when (e) {
        is ErroAtualizacao -> e.message ?: "Não consegui atualizar a app."
        is java.net.UnknownHostException -> "Sem ligação à internet."
        is java.net.SocketTimeoutException -> "A ligação demorou demasiado. Tenta outra vez."
        else -> "Não consegui atualizar a app: ${e.message ?: e.javaClass.simpleName}"
    }

    // ── Reforço do mês ──

    private fun mesAtual(): String = LocalDate.now().toString().take(7)

    private fun guardarReforco(novo: MesReforco) {
        repositorio.reforcoMes = novo.paraTexto()
        _estado.update { it.copy(reforco = novo) }
        Widgets.atualizarTodos(getApplication())
    }

    /** O reforço de outro mês fica para trás: este começa do zero. */
    private fun reforcoDoMes(): MesReforco =
        _estado.value.reforco.takeIf { it.mes == mesAtual() } ?: MesReforco(mesAtual()).also { guardarReforco(it) }

    fun verificarMesReforco() {
        reforcoDoMes()
    }

    /** O valor deste mês (null = o habitual das Definições ou, sem ele, o reforço mensal do plano da folha). */
    fun definirMontanteReforco(valor: Double?) = guardarReforco(reforcoDoMes().copy(montanteEur = valor))

    fun definirFracoesReforco(ligado: Boolean) = definirPreferencias(_estado.value.prefs.copy(reforcoFracoes = ligado))

    /**
     * Uma compra registada a partir do reforço: desconta-se do que falta investir. Guarda as unidades que o ticker
     * tinha antes, para saber quando é que a folha já a mostra (ver Reforco.porRefletir).
     */
    fun reforcoRegistado(ticker: String, unidades: Double, custoEur: Double) {
        val antes = _estado.value.dados?.let { Reforco.quantidade(it, ticker) } ?: 0.0
        val r = reforcoDoMes()
        guardarReforco(r.copy(registados = r.registados + RegistoReforco(ticker, unidades, custoEur, antes)))
    }

    /** Esquece as compras registadas deste mês (não mexe na folha). */
    fun recomecarReforco() = guardarReforco(MesReforco(mesAtual(), reforcoDoMes().montanteEur))

    /** Liga ou desliga o modo privado (fica guardado no telemóvel). */
    fun alternarPrivacidade() {
        val novo = !_estado.value.privado
        repositorio.privado = novo
        Formatos.privado = novo
        _estado.update { it.copy(privado = novo) }
        // Os widgets escondem os valores como a app.
        Widgets.atualizarTodos(getApplication())
    }

    /** Só apaga se ainda for a mesma mensagem (entretanto pode ter chegado outra). */
    fun mensagemMostrada(mensagem: String) =
        _estado.update { if (it.mensagem == mensagem) it.copy(mensagem = null) else it }

    fun mostrar(mensagem: String) = _estado.update { it.copy(mensagem = mensagem) }

    // ── Dados ──

    /** Quando se pediram dados pela última vez nesta sessão (relógio do telemóvel, em milissegundos). */
    private var ultimoPedido = 0L

    /** De volta à app: se os dados já têm mais de um quarto de hora, pede outros (o Android pode guardá-la dias). */
    fun aoVoltar(agora: Long = System.currentTimeMillis()) {
        if (repositorio.configurado && ultimoPedido > 0 && agora - ultimoPedido > IDADE_MAXIMA_MS) atualizar()
    }

    fun atualizar() {
        if (!repositorio.configurado) {
            _estado.update { it.copy(erro = "Liga a app à folha nas Definições.") }
            return
        }
        if (_estado.value.aCarregar) return
        ultimoPedido = System.currentTimeMillis()
        _estado.update { it.copy(aCarregar = true, erro = null) }
        viewModelScope.launch {
            try {
                val texto = criarFonte(repositorio.url, repositorio.chave).dados()
                val dados = Leitor.lerResposta(texto)
                repositorio.guardarCache(texto)
                juntarFavoritosDaFolha(dados)
                _estado.update { it.copy(dados = dados, aCarregar = false, erro = null) }
                Widgets.atualizarTodos(getApplication())
                repositorio.mudarAlertasPreco { AlertasPreco.acertarCambio(it, dados) }
                carregarAlertas()
                if (repositorio.precisaDeVerificar) procurarAlertas(dados)
            } catch (e: Exception) {
                _estado.update { it.copy(aCarregar = false, erro = mensagemDe(e)) }
            }
        }
    }

    /** Testa o link e a chave; se responderem, guarda-os e carrega os dados. */
    fun testarEGuardar(url: String, chave: String, aoTerminar: (Boolean, String) -> Unit) {
        val u = url.trim()
        val c = chave.trim()
        if (!u.startsWith("https://")) {
            aoTerminar(false, "O link tem de começar por https:// (é o URL da aplicação Web).")
            return
        }
        if (c.isEmpty()) {
            aoTerminar(false, "Falta a chave.")
            return
        }
        viewModelScope.launch {
            try {
                val folha = Leitor.lerPing(criarFonte(u, c).ping())
                val mudou = u != repositorio.url || c != repositorio.chave
                repositorio.url = u
                repositorio.chave = c
                if (mudou) {
                    repositorio.apagarCache()
                    repositorio.apagarAlertas()
                    // Outra folha: as estrelas dela contam todas como novas.
                    repositorio.favoritosDaFolha = emptySet()
                }
                _estado.update { it.copy(configurado = true, dados = if (mudou) null else it.dados) }
                if (mudou) carregarAlertas()
                VerificadorAlertas.agendar(getApplication())
                atualizar()
                aoTerminar(true, "Ligada à folha \"$folha\".")
            } catch (e: Exception) {
                aoTerminar(false, mensagemDe(e))
            }
        }
    }

    // ── Alertas ──

    private fun carregarAlertas() {
        val historico = servico.historico()
        val vistos = repositorio.alertasVistosAte
        _estado.update {
            it.copy(
                alertas = historico,
                alertasNaoVistos = historico.count { a -> a.quando > vistos },
                alertasPreco = repositorio.alertasPreco,
                defAlertas = DefinicoesAlertas(
                    ativo = repositorio.alertasAtivos,
                    compras = repositorio.alertaCompras,
                    watchlist = repositorio.alertaWatchlist,
                    vendas = repositorio.alertaVendas,
                    soPreco = repositorio.alertaSoPreco,
                    variacao = repositorio.alertaVariacao,
                    limiar = repositorio.limiarVariacao,
                    intervaloHoras = repositorio.intervaloHoras,
                    soMercadoAberto = repositorio.soMercadoAberto,
                ),
                conviteAlertas = !repositorio.alertasAtivos && !repositorio.conviteAlertasDispensado,
            )
        }
    }

    /** Com a app aberta: compara os dados acabados de ler com a última verificação. */
    private fun procurarAlertas(dados: Dados) {
        viewModelScope.launch {
            val novos = runCatching { servico.processar(Mercado.de(dados)) }.getOrDefault(emptyList())
            if (novos.isNotEmpty()) {
                carregarAlertas()
                mostrar(if (novos.size == 1) "Alerta: ${novos[0].titulo}" else "${novos.size} alertas novos — toca no sino para os ver")
            }
        }
    }

    fun definirAlertas(nova: DefinicoesAlertas) {
        val antes = _estado.value.defAlertas
        repositorio.alertasAtivos = nova.ativo
        repositorio.alertaCompras = nova.compras
        repositorio.alertaWatchlist = nova.watchlist
        repositorio.alertaVendas = nova.vendas
        repositorio.alertaSoPreco = nova.soPreco
        repositorio.alertaVariacao = nova.variacao
        repositorio.limiarVariacao = nova.limiar
        repositorio.intervaloHoras = nova.intervaloHoras
        repositorio.soMercadoAberto = nova.soMercadoAberto
        _estado.update { it.copy(defAlertas = nova, conviteAlertas = it.conviteAlertas && !nova.ativo) }
        VerificadorAlertas.agendar(getApplication())
        // Ao ligar, regista já o ponto de partida: a próxima verificação compara com ele.
        val d = _estado.value.dados
        if (nova.ativo && !antes.ativo && d != null) {
            viewModelScope.launch { runCatching { servico.processar(Mercado.de(d)) } }
        }
    }

    /** Guarda um alerta de preço; devolve false se o preço não serve. */
    fun criarAlertaPreco(chave: String, nivel: Double, comAviso: Boolean): Boolean {
        val agora = _estado.value.dados?.let { AlertasPreco.precoAgora(it, chave) } ?: return false
        val novo = AlertasPreco.criar(System.currentTimeMillis(), chave, nivel, agora) ?: return false
        mudarAlertasPreco { lista -> lista.filterNot { it.chave == chave && it.nivel == nivel } + novo }
        val preco = Formatos.preco(nivel, agora.moeda)
        mostrar(
            if (comAviso) {
                "Aviso-te quando ${novo.ticker} ${if (novo.acima) "subir" else "descer"} a $preco."
            } else {
                "Alerta guardado, mas sem autorização para notificações: só o vês na app (no sino)."
            },
        )
        return true
    }

    /** Volta a pôr à espera um alerta que já avisou; o sentido sai do preço de agora. */
    fun religarAlertaPreco(id: Long) {
        val a = _estado.value.alertasPreco.firstOrNull { it.id == id } ?: return
        val agora = _estado.value.dados?.let { AlertasPreco.precoAgora(it, a.chave) } ?: return
        val novo = AlertasPreco.criar(id, a.chave, a.nivel, agora) ?: return mostrar("O preço está agora mesmo nesse valor.")
        mudarAlertasPreco { lista -> lista.map { if (it.id == id) novo else it } }
        mostrar("Aviso-te quando ${a.ticker} ${if (novo.acima) "subir" else "descer"} a ${Formatos.preco(a.nivel, a.moeda)}.")
    }

    fun apagarAlertaPreco(id: Long) = mudarAlertasPreco { lista -> lista.filterNot { it.id == id } }

    private fun mudarAlertasPreco(mudar: (List<AlertaPreco>) -> List<AlertaPreco>) {
        val depois = repositorio.mudarAlertasPreco(mudar)
        _estado.update { it.copy(alertasPreco = depois) }
        VerificadorAlertas.agendar(getApplication())
    }

    fun verificarAlertasAgora() {
        if (_estado.value.aVerificarAlertas) return
        if (!repositorio.configurado) {
            mostrar("Liga primeiro a app à folha.")
            return
        }
        _estado.update { it.copy(aVerificarAlertas = true) }
        viewModelScope.launch {
            try {
                val novos = servico.verificar(criarFonte(repositorio.url, repositorio.chave))
                Notificacoes.mostrar(getApplication(), novos)
                carregarAlertas()
                mostrar(
                    when (novos.size) {
                        0 -> "Sem alertas novos. A partir de agora aviso-te das mudanças."
                        1 -> "1 alerta novo: ${novos[0].titulo}"
                        else -> "${novos.size} alertas novos"
                    },
                )
            } catch (e: Exception) {
                mostrar(mensagemDe(e))
            } finally {
                _estado.update { it.copy(aVerificarAlertas = false) }
            }
        }
    }

    fun notificacaoDeTeste() {
        if (!Notificacoes.mostrarTeste(getApplication())) {
            mostrar("O Android não deixa a app mostrar notificações. Autoriza-as nas definições do telemóvel.")
        }
    }

    fun marcarAlertasVistos() {
        val ultimo = _estado.value.alertas.firstOrNull()?.quando ?: return
        repositorio.alertasVistosAte = ultimo
        _estado.update { it.copy(alertasNaoVistos = 0) }
    }

    fun dispensarConviteAlertas() {
        repositorio.conviteAlertasDispensado = true
        _estado.update { it.copy(conviteAlertas = false) }
    }

    // ── Registos ──

    fun registarTransacao(
        data: String,
        tipo: String,
        classe: String,
        ticker: String,
        unidades: Double,
        preco: Double,
        comissao: Double,
        cambio: Double?,
        aoTerminar: (Boolean) -> Unit,
    ) {
        val pedido = JSONObject()
            .put("acao", "transacao")
            .put("data", data)
            .put("tipo", tipo)
            .put("classe", classe)
            .put("ticker", ticker)
            .put("unidades", unidades)
            .put("preco", preco)
            .put("comissao", comissao)
        if (cambio != null) pedido.put("cambio", cambio)
        enviar(pedido, aoTerminar)
    }

    fun registarDividendo(data: String, ticker: String, valor: Double, moeda: String, aoTerminar: (Boolean) -> Unit) {
        val pedido = JSONObject()
            .put("acao", "dividendo")
            .put("data", data)
            .put("ticker", ticker)
            .put("valor", valor)
            .put("moeda", moeda)
        enviar(pedido, aoTerminar)
    }

    /** Grava o património (net worth) de um mês na tab Evolução Patrimonial. */
    fun registarPatrimonio(mes: String, valor: Double, aoTerminar: (Boolean) -> Unit) {
        val pedido = JSONObject()
            .put("acao", "patrimonio")
            .put("mes", mes)
            .put("valor", valor)
        enviar(pedido, aoTerminar)
    }

    /** Grava os saldos mudados na tab Investimentos (ponte v12). */
    fun gravarSaldos(alteracoes: List<AlteracaoSaldo>, aoTerminar: (Boolean) -> Unit) {
        enviar(JSONObject().put("acao", "saldos").put("alteracoes", paraPonte(alteracoes)), aoTerminar)
    }

    /** Grava os saldos e fecha o mês com eles (ponte v12). */
    fun fecharMes(mes: String, alteracoes: List<AlteracaoSaldo>, aoTerminar: (Boolean) -> Unit) {
        enviar(JSONObject().put("acao", "fecharMes").put("mes", mes).put("alteracoes", paraPonte(alteracoes)), aoTerminar)
    }

    private fun paraPonte(alteracoes: List<AlteracaoSaldo>) = JSONArray(
        alteracoes.map { a ->
            JSONObject()
                .put("grupo", a.saldo.grupo ?: JSONObject.NULL)
                .put("nome", a.saldo.nome)
                .put("campo", a.campo.ponte)
                .put("antes", a.antes ?: JSONObject.NULL)
                .put("depois", a.depois)
        },
    )

    private fun enviar(pedido: JSONObject, aoTerminar: (Boolean) -> Unit) {
        if (_estado.value.aEnviar) return
        _estado.update { it.copy(aEnviar = true) }
        viewModelScope.launch {
            try {
                val resposta = Leitor.lerRegisto(criarFonte(repositorio.url, repositorio.chave).enviar(pedido))
                val texto = listOfNotNull(resposta.mensagem, resposta.aviso).joinToString(" ")
                _estado.update { it.copy(aEnviar = false, mensagem = texto) }
                aoTerminar(resposta.ok)
                if (resposta.ok) atualizar()
            } catch (e: Exception) {
                _estado.update { it.copy(aEnviar = false, mensagem = mensagemDe(e)) }
                aoTerminar(false)
            }
        }
    }

    private fun mensagemDe(e: Exception): String = when (e) {
        is app.carteira.dados.ErroPonte -> e.message ?: "Erro na ponte"
        is java.net.UnknownHostException -> "Sem ligação à internet."
        is java.net.SocketTimeoutException -> "A folha demorou demasiado a responder. Tenta outra vez."
        else -> "Não consegui falar com a folha: ${e.message ?: e.javaClass.simpleName}"
    }
}

/** Passado este tempo, os dados pedem-se outra vez ao voltar à app. */
internal const val IDADE_MAXIMA_MS = 15 * 60 * 1000L
