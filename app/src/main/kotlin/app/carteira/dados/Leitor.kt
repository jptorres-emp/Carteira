package app.carteira.dados

import org.json.JSONArray
import org.json.JSONObject

/** Converte o JSON da ponte nos modelos da app. Tolera campos em falta ou com texto ("—"). */
object Leitor {

    /** Lê a resposta de `acao=dados`. Lança um erro legível se a ponte respondeu com erro. */
    fun lerResposta(texto: String): Dados {
        val raiz = objeto(texto)
        if (!raiz.optBoolean("ok", false)) throw ErroPonte(raiz.texto("erro") ?: "A ponte não devolveu dados")
        val d = raiz.optJSONObject("dados") ?: throw ErroPonte("A resposta da ponte não tem dados")
        return lerDados(d, raiz.optInt("versaoPonte", 1))
    }

    /**
     * Preços e sinais para os alertas. Aceita a resposta leve de `acao=alertas` (ponte v2) ou a
     * resposta completa de `acao=dados`.
     */
    fun lerMercado(texto: String): Mercado {
        val raiz = objeto(texto)
        if (!raiz.optBoolean("ok", false)) throw ErroPonte(raiz.texto("erro") ?: "A ponte respondeu com erro")
        raiz.optJSONObject("dados")?.let { return Mercado.de(lerDados(it, raiz.optInt("versaoPonte", 1))) }
        val a = raiz.optJSONObject("alertas") ?: throw ErroPonte("A resposta da ponte não tem preços")
        val meta = a.optJSONObject("meta") ?: JSONObject()
        return Mercado(
            hoje = meta.texto("hoje") ?: "",
            atualizadoEm = meta.texto("atualizadoEm") ?: "",
            cotacoes = a.lista("posicoes") {
                Cotacao(
                    TipoCotacao.POSICAO, it.texto("ticker") ?: "?", it.texto("empresa") ?: it.texto("ticker") ?: "?",
                    it.num("precoUsd"), "USD", it.num("varDiaPct"), it.texto("zona"), it.texto("sinal"), it.texto("camada"),
                )
            } + a.lista("etfs") {
                Cotacao(
                    TipoCotacao.ETF, it.texto("ticker") ?: "?", it.texto("nome") ?: it.texto("ticker") ?: "?",
                    it.num("precoEur"), "EUR", it.num("varDiaPct"), null, null, "ETFs",
                )
            } + a.lista("watchlist") {
                Cotacao(
                    TipoCotacao.WATCHLIST, it.texto("ticker") ?: "?", it.texto("empresa") ?: it.texto("ticker") ?: "?",
                    it.num("preco"), null, null, null, it.texto("sinal"), it.texto("tabela"),
                    it.num("valorJusto"), it.num("margem"), it.texto("testeTroca"),
                )
            },
        )
    }

    fun lerRegisto(texto: String): RespostaRegisto {
        val raiz = objeto(texto)
        val ok = raiz.optBoolean("ok", false)
        return RespostaRegisto(
            ok = ok,
            mensagem = if (ok) raiz.texto("mensagem") ?: "Registado." else raiz.texto("erro") ?: "Erro desconhecido",
            aviso = raiz.texto("aviso"),
        )
    }

    /** Resposta de `acao=ping`: nome da folha. */
    fun lerPing(texto: String): String {
        val raiz = objeto(texto)
        if (!raiz.optBoolean("ok", false)) throw ErroPonte(raiz.texto("erro") ?: "A ponte respondeu com erro")
        return raiz.texto("folha") ?: "folha"
    }

    private fun objeto(texto: String): JSONObject {
        val t = texto.trim()
        if (t.startsWith("<")) {
            throw ErroPonte(
                "A ponte respondeu com uma página em vez de dados. Na implementação do Apps Script, " +
                    "confirma \"Quem tem acesso: Qualquer pessoa\" e usa o URL que acaba em /exec."
            )
        }
        return try {
            JSONObject(t)
        } catch (e: Exception) {
            throw ErroPonte("Resposta da ponte ilegível: ${t.take(80)}")
        }
    }

    fun lerDados(d: JSONObject, versaoPonte: Int = 1): Dados {
        val meta = d.optJSONObject("meta") ?: JSONObject()
        val cambio = d.optJSONObject("cambio") ?: JSONObject()
        return Dados(
            meta = Meta(
                folha = meta.texto("folha") ?: "",
                atualizadoEm = meta.texto("atualizadoEm") ?: "",
                hoje = meta.texto("hoje") ?: "",
                avisos = meta.textos("avisos"),
            ),
            versaoPonte = versaoPonte,
            evolucao = d.lista("evolucao") { o ->
                o.num("carteiraUsd")?.let { carteira ->
                    PontoEvolucao(
                        mes = o.texto("mes") ?: "",
                        carteiraUsd = carteira,
                        investidoUsd = o.num("investidoUsd"),
                        sp500Usd = o.num("sp500Usd"),
                        netWorthEur = o.num("netWorthEur"),
                        reforcoEur = o.num("reforcoEur"),
                        metaBaseEur = o.num("metaBaseEur"),
                        metaReferenciaEur = o.num("metaReferenciaEur"),
                        metaAlargadaEur = o.num("metaAlargadaEur"),
                        netWorthFolhaEur = o.num("netWorthFolhaEur"),
                        rorMensal = o.num("rorMensal"),
                        rorComDividendos = o.num("rorComDividendos"),
                        sp500Mensal = o.num("sp500Mensal"),
                    )
                }
            }.filterNotNull().filter { it.mes.length >= 7 },
            plano = d.optJSONObject("plano")?.let { p ->
                Plano(
                    reforcoMensalEur = p.num("reforcoMensalEur"),
                    taxaReferencia = p.num("taxaReferencia"),
                    taxaBase = p.num("taxaBase"),
                    taxaAlargada = p.num("taxaAlargada"),
                    meses = p.lista("meses") { o ->
                        MesPlano(
                            mes = o.texto("mes") ?: "",
                            referenciaEur = o.num("referenciaEur"),
                            baseEur = o.num("baseEur"),
                            alargadaEur = o.num("alargadaEur"),
                            historicaEur = o.num("historicaEur"),
                        )
                    }.filter { it.mes.length >= 7 },
                )
            }?.takeIf { it.meses.isNotEmpty() },
            objetivos = d.lista("objetivos") { o ->
                o.num("real")?.let { real ->
                    Objetivo(
                        objetivo = o.texto("objetivo") ?: "",
                        meta = o.num("meta"),
                        real = real,
                        metaTexto = o.texto("metaTexto"),
                        realTexto = o.texto("realTexto"),
                        diferencaTexto = o.texto("diferencaTexto"),
                        estado = o.texto("estado") ?: "",
                    )
                }
            }.filterNotNull(),
            patrimonio = d.optJSONObject("patrimonio")?.let { p ->
                Patrimonio(
                    totalEur = p.num("totalEur"),
                    classes = p.lista("classes") { o ->
                        o.num("valorEur")?.let { valor ->
                            ClassePatrimonio(
                                classe = o.texto("classe") ?: "?",
                                investidoEur = o.num("investidoEur"),
                                valorEur = valor,
                                valorizacao = o.num("valorizacao"),
                                rendimentoAnualEur = o.num("rendimentoAnualEur"),
                            )
                        }
                    }.filterNotNull(),
                )
            },
            fechos = d.lista("fechos") { o ->
                val mes = o.texto("mes")
                val tipos = o.lista("tipos") { t ->
                    val tipo = t.texto("tipo")
                    val valor = t.num("valorEur")
                    if (tipo == null || valor == null) null else TipoPatrimonio(tipo, t.num("investidoEur"), valor, null)
                }.filterNotNull()
                if (mes == null || tipos.isEmpty()) null else FechoMes(mes, tipos)
            }.filterNotNull().sortedBy { it.mes },
            saldos = d.lista("saldos") { o ->
                val nome = o.texto("nome")
                val valor = o.num("valorEur")
                if (nome == null || valor == null) null else Saldo(
                    grupo = o.texto("grupo"),
                    nome = nome,
                    valorEur = valor,
                    investidoEur = o.num("investidoEur"),
                    taxa = o.num("taxa"),
                    valorEditavel = o.optBoolean("valorEditavel"),
                    ligado = o.optBoolean("ligado"),
                    investidoEditavel = o.optBoolean("investidoEditavel"),
                    taxaEditavel = o.optBoolean("taxaEditavel"),
                )
            }.filterNotNull(),
            patrimonioPorTipo = d.optJSONObject("patrimonioPorTipo")?.let { p ->
                PatrimonioPorTipo(
                    totalEur = p.num("totalEur"),
                    tipos = p.lista("tipos") { o ->
                        val tipo = o.texto("tipo")
                        val valor = o.num("valorEur")
                        if (tipo == null || valor == null) null else TipoPatrimonio(
                            tipo = tipo,
                            investidoEur = o.num("investidoEur"),
                            valorEur = valor,
                            rendimentoAnualEur = o.num("rendimentoAnualEur"),
                        )
                    }.filterNotNull(),
                )
            }?.takeIf { it.tipos.isNotEmpty() },
            serieAcoes = d.optJSONObject("serieAcoes")?.let { s ->
                SerieAcoes(
                    meses = s.lista("meses") { o ->
                        val mes = o.texto("mes")
                        if (mes == null || !Regex("""\d{4}-\d{2}.*""").matches(mes)) null
                        else MesAcoes(mes.take(7), o.num("valorUsd"), o.num("fluxoUsd"), o.num("ror"))
                    }.filterNotNull().sortedBy { it.mes },
                    porFixar = s.optInt("porFixar", 0),
                    celulasPorFixar = s.texto("celulasPorFixar"),
                    carteiraUsd = s.num("carteiraUsd"),
                )
            }?.takeIf { it.meses.isNotEmpty() },
            alocacao = d.optJSONObject("alocacao")?.let { a ->
                Alocacao(
                    totalEur = a.num("totalEur"),
                    classes = a.lista("classes") { o ->
                        o.texto("classe")?.let { classe ->
                            ClasseAlocacao(
                                classe = classe,
                                parte = o.optBoolean("parte", false),
                                idealPct = o.num("idealPct"),
                                idealEur = o.num("idealEur"),
                                hojeEur = o.num("hojeEur"),
                                hojePct = o.num("hojePct"),
                                diferencaEur = o.num("diferencaEur"),
                                regra = o.texto("regra"),
                            )
                        }
                    }.filterNotNull(),
                    acoesNaCarteiraAlvo = a.num("acoesNaCarteiraAlvo"),
                    acoesNaCarteiraHoje = a.num("acoesNaCarteiraHoje"),
                    despesasMensaisEur = a.num("despesasMensaisEur"),
                    mesesFundo = a.num("mesesFundo"),
                    reservaMinima = a.num("reservaMinima"),
                    quedaMaxima = a.num("quedaMaxima"),
                    quedaIdeal = a.num("quedaIdeal"),
                    quedaHoje = a.num("quedaHoje"),
                    quedaEstado = a.texto("quedaEstado"),
                )
            }?.takeIf { it.classes.isNotEmpty() },
            comparacoes = d.lista("comparacoes") { o ->
                o.num("diferencaEur")?.let { dif ->
                    Comparacao(
                        comparacao = o.texto("comparacao") ?: "",
                        carteiraEur = o.num("carteiraEur"),
                        indiceEur = o.num("indiceEur"),
                        diferencaEur = dif,
                        leitura = o.texto("leitura"),
                        principal = o.optBoolean("principal", false),
                    )
                }
            }.filterNotNull(),
            setores = d.lista("setores") { o ->
                o.num("valorEur")?.let { valor ->
                    Setor(
                        setor = o.texto("setor") ?: "?",
                        valorEur = valor,
                        pesoAcoes = o.num("pesoAcoes"),
                        numero = o.num("numero"),
                        limite = o.num("limite"),
                        estado = o.texto("estado"),
                    )
                }
            }.filterNotNull(),
            cambio = Cambio(cambio.num("usdEur"), cambio.num("gbpUsd")),
            totaisAcoes = d.optJSONObject("totaisAcoes")?.let {
                TotaisAcoes(
                    custoUsd = it.num("custoUsd"),
                    valorUsd = it.num("valorUsd"),
                    ganhoUsd = it.num("ganhoUsd"),
                    ganhoPct = it.num("ganhoPct"),
                    dividendosAnoUsd = it.num("dividendosAnoUsd"),
                    custoEur = it.num("custoEur"),
                    valorEur = it.num("valorEur"),
                    ajusteSugeridoEur = it.num("ajusteSugeridoEur"),
                )
            },
            totaisEtfs = d.optJSONObject("totaisEtfs")?.let {
                TotaisEtfs(it.num("custoEur"), it.num("valorEur"), it.num("ganhoEur"), it.num("ganhoPct"))
            },
            camadas = d.lista("camadas") {
                Camada(
                    camada = it.texto("camada") ?: "",
                    numero = it.num("numero"),
                    numeroIdeal = it.num("numeroIdeal"),
                    pesoHoje = it.num("pesoHoje"),
                    pesoIdeal = it.num("pesoIdeal"),
                    valorEur = it.num("valorEur"),
                    diferencaEur = it.num("diferencaEur"),
                )
            },
            indicadores = d.lista("indicadores", ::lerIndicador),
            regras = d.lista("regras") {
                Regra(
                    regra = it.texto("regra") ?: "",
                    hoje = it.texto("hoje") ?: "",
                    limite = it.texto("limite") ?: "",
                    estado = it.texto("estado") ?: "",
                    nota = it.texto("nota"),
                )
            },
            posicoes = d.lista("posicoes", ::lerPosicao),
            etfs = d.lista("etfs") {
                Etf(
                    ticker = it.texto("ticker") ?: "?",
                    nome = it.texto("nome"),
                    quantidade = it.num("quantidade") ?: 0.0,
                    precoCompraEur = it.num("precoCompraEur"),
                    precoEur = it.num("precoEur"),
                    varDiaPct = it.num("varDiaPct"),
                    custoEur = it.num("custoEur"),
                    valorEur = it.num("valorEur"),
                    ganhoEur = it.num("ganhoEur"),
                    ganhoPct = it.num("ganhoPct"),
                    pesoEtfs = it.num("pesoEtfs"),
                )
            },
            tickers = d.lista("tickers") {
                TickerInfo(
                    ticker = it.texto("ticker") ?: "?",
                    nome = it.texto("nome"),
                    classe = it.texto("classe") ?: "Ação",
                    quantidade = it.num("quantidade") ?: 0.0,
                )
            },
            dividendos = lerDividendos(d.optJSONObject("dividendos") ?: JSONObject()),
            watchlist = d.lista("watchlist") {
                ItemWatchlist(
                    tabela = it.texto("tabela") ?: "",
                    ticker = it.texto("ticker") ?: "?",
                    empresa = it.texto("empresa"),
                    nota = it.texto("nota"),
                    preco = it.num("preco"),
                    intervalo52s = it.texto("intervalo52s"),
                    pe = it.num("pe"),
                    peJusto = it.num("peJusto"),
                    valorJusto = it.num("valorJusto"),
                    margem = it.num("margem"),
                    sinal = it.texto("sinal"),
                    prioridade = it.texto("prioridade"),
                    moat = it.texto("moat"),
                    camadaPotencial = it.texto("camadaPotencial"),
                    crescimento = it.num("crescimento"),
                    fcfYield = it.num("fcfYield"),
                    testeTroca = it.texto("testeTroca"),
                    eps = it.num("eps"),
                    dividendYield = it.num("dividendYield"),
                    ameaca = it.texto("ameaca"),
                    tendenciaMoat = it.texto("tendenciaMoat"),
                    roic5a = it.num("roic5a"),
                    roicSemGoodwill = it.num("roicSemGoodwill"),
                    conversaoFcf = it.num("conversaoFcf"),
                    dividaEbitda = it.num("dividaEbitda"),
                    receitas5a = it.num("receitas5a"),
                    rendIndicativa = it.num("rendIndicativa"),
                    substituiria = it.texto("substituiria"),
                    rendIndicativaDela = it.num("rendIndicativaDela"),
                    custoFiscalTroca = it.num("custoFiscalTroca"),
                    porque = it.texto("porque"),
                    comprarQuando = it.texto("comprarQuando"),
                    camadaMantida = it.texto("camadaMantida"),
                    seguir = if (it.isNull("seguir")) null else it.optBoolean("seguir"),
                )
            },
            criteriosCamadas = d.optJSONObject("criteriosCamadas")?.let { lerCriteriosCamadas(it) },
            anoAAno = d.optJSONObject("anoAAno")?.let { lerAnoAAno(it) },
            transacoes = d.lista("transacoes") {
                Transacao(
                    linha = it.num("linha")?.toInt() ?: 0,
                    data = it.texto("data"),
                    tipo = it.texto("tipo"),
                    classe = it.texto("classe"),
                    ticker = it.texto("ticker") ?: "?",
                    unidades = it.num("unidades"),
                    preco = it.num("preco"),
                    moeda = it.texto("moeda"),
                    valor = it.num("valor"),
                    comissao = it.num("comissao"),
                )
            },
            movimentos = d.lista("movimentos", ::lerMovimento).filterNotNull(),
            dividendosPorEmpresa = d.optJSONObject("dividendosPorEmpresa")?.let { o ->
                DividendosPorEmpresa(
                    periodos = o.textos("periodos"),
                    empresas = o.lista("empresas") { e ->
                        e.texto("ticker")?.let { t -> DividendosDaEmpresa(t, e.num("totalUsd") ?: 0.0, e.numeros("porPeriodo")) }
                    }.filterNotNull(),
                )
            },
            analiseVendas = d.lista("analiseVendas") { a ->
                a.texto("ticker")?.let { t ->
                    AnaliseVenda(
                        data = a.texto("data"),
                        ticker = t,
                        empresa = a.texto("empresa"),
                        unidades = a.num("unidades"),
                        precoVenda = a.num("precoVenda"),
                        valorRecebido = a.num("valorRecebido"),
                        precoAtual = a.num("precoAtual"),
                        valorSeMantivesse = a.num("valorSeMantivesse"),
                        dividendosPerdidos = a.num("dividendosPerdidos"),
                        diferenca = a.num("diferenca"),
                        diferencaPct = a.num("diferencaPct"),
                        veredito = a.texto("veredito"),
                    )
                }
            }.filterNotNull(),
            indice = d.optJSONObject("indice")?.let { o ->
                o.num("vuaaEur")?.takeIf { it > 0 }?.let { IndiceHoje(o.texto("data"), it, o.num("spyUsd")) }
            },
            dividendosPorMes = d.lista("dividendosPorMes") { x ->
                val t = x.texto("ticker")
                val mes = x.texto("mes")?.takeIf { MES.matches(it) }
                val usd = x.num("usd")
                if (t != null && mes != null && usd != null) DividendoMes(t, mes, usd) else null
            }.filterNotNull(),
            cambioMensal = d.optJSONObject("cambioMensal")?.let { o ->
                o.keys().asSequence().mapNotNull { k ->
                    o.num(k)?.takeIf { MES.matches(k) && it > 0.3 && it < 3 }?.let { k to it }
                }.toMap()
            }.orEmpty(),
        )
    }

    private val MES = Regex("\\d{4}-\\d{2}")

    /** Uma compra ou venda; fica de fora se faltar o essencial (data, ticker, unidades ou valores). */
    private fun lerMovimento(o: JSONObject): Movimento? {
        val tipo = o.texto("tipo")?.takeIf { it == "Compra" || it == "Venda" } ?: return null
        val unidades = o.num("unidades")?.takeIf { it > 0 } ?: return null
        return Movimento(
            linha = o.num("linha")?.toInt() ?: 0,
            data = o.texto("data") ?: return null,
            tipo = tipo,
            classe = o.texto("classe"),
            ticker = o.texto("ticker") ?: return null,
            unidades = unidades,
            preco = o.num("preco"),
            moeda = o.texto("moeda"),
            valor = o.num("valor") ?: return null,
            cambio = o.num("cambio"),
            valorEur = o.num("valorEur") ?: return null,
            comissaoEur = o.num("comissaoEur") ?: 0.0,
            precoIndiceEur = o.num("precoIndiceEur")?.takeIf { it > 0 },
            precoSpy = o.num("precoSpy")?.takeIf { it > 0 },
        )
    }

    private fun lerIndicador(o: JSONObject) = Indicador(
        rotulo = o.texto("rotulo") ?: "",
        valor = o.num("valor") ?: 0.0,
        texto = o.texto("texto") ?: "",
    )

    private fun lerPosicao(o: JSONObject) = Posicao(
        ticker = o.texto("ticker") ?: "?",
        empresa = o.texto("empresa"),
        setor = o.texto("setor"),
        camada = o.texto("camada"),
        quantidade = o.num("quantidade") ?: 0.0,
        precoCompraUsd = o.num("precoCompraUsd"),
        precoUsd = o.num("precoUsd"),
        varDiaPct = o.num("varDiaPct"),
        pe = o.num("pe"),
        custoUsd = o.num("custoUsd"),
        valorUsd = o.num("valorUsd"),
        ganhoUsd = o.num("ganhoUsd"),
        ganhoPct = o.num("ganhoPct"),
        pesoAcoes = o.num("pesoAcoes"),
        divAnualPorAcaoUsd = o.num("divAnualPorAcaoUsd"),
        yieldPct = o.num("yieldPct"),
        yieldCustoPct = o.num("yieldCustoPct"),
        frequencia = o.texto("frequencia"),
        risco = o.num("risco"),
        rating = o.texto("rating"),
        custoEur = o.num("custoEur"),
        valorEur = o.num("valorEur"),
        ganhoEur = o.num("ganhoEur"),
        pesoTotal = o.num("pesoTotal"),
        pesoAlvo = o.num("pesoAlvo"),
        pesoMaximo = o.num("pesoMaximo"),
        zona = o.texto("zona"),
        sinal = o.texto("sinal"),
        ajusteSugeridoEur = o.num("ajusteSugeridoEur"),
        avaliacao = o.optJSONObject("avaliacao")?.let { a ->
            Avaliacao(
                moeda = a.texto("moeda"),
                precoLocal = a.num("precoLocal"),
                rendImplicita = a.num("rendImplicita"),
                hurdle = a.num("hurdle"),
                valorIntrinseco = a.num("valorIntrinseco"),
                potencial = a.num("potencial"),
                reforcarForteAbaixo = a.num("reforcarForteAbaixo"),
                reforcarAbaixo = a.num("reforcarAbaixo"),
                comprarAbaixo = a.num("comprarAbaixo"),
                reduzirAcima = a.num("reduzirAcima"),
                venderAcima = a.num("venderAcima"),
                pesoVsMaximo = a.texto("pesoVsMaximo"),
                temaIa = a.optBoolean("temaIa", false),
                tese = a.texto("tese"),
                alarme = a.texto("alarme"),
                fiscalidade = a.texto("fiscalidade"),
                fonte = a.texto("fonte"),
            )
        },
        checklist = o.optJSONObject("checklist")?.let { c ->
            ChecklistPosicao(
                roic5a = c.num("roic5a"),
                conversaoFcf = c.num("conversaoFcf"),
                dividaEbitda = c.num("dividaEbitda"),
                receitas5a = c.num("receitas5a"),
                moat = c.texto("moat"),
                ameaca = c.texto("ameaca"),
                tendenciaMoat = c.texto("tendenciaMoat"),
                crescimento = c.num("crescimento"),
                camadaNumeros = c.texto("camadaNumeros"),
                camadaAtribuida = c.texto("camadaAtribuida"),
                coerente = c.texto("coerente"),
                notas = c.texto("notas"),
                revisoesAFalhar = c.num("revisoesAFalhar")?.toInt(),
            )
        },
    )

    private fun lerDividendos(o: JSONObject) = Dividendos(
        indicadores = o.lista("indicadores", ::lerIndicador),
        previsaoAno = o.num("previsaoAno")?.toInt(),
        calendario = o.lista("calendario") {
            MesCalendario(
                mes = it.texto("mes") ?: "",
                previstoBrutoUsd = it.num("previstoBrutoUsd"),
                previstoLiquidoEur = it.num("previstoLiquidoEur"),
                recebidoAnoAnteriorUsd = it.num("recebidoAnoAnteriorUsd"),
                recebidoAnoUsd = it.num("recebidoAnoUsd"),
                quemPaga = it.texto("quemPaga"),
            )
        },
        anos = o.lista("anos") {
            AnoDividendos(
                ano = it.num("ano")?.toInt() ?: 0,
                meses = it.numeros("meses"),
                totalUsd = it.num("totalUsd"),
            )
        },
        esteAno = o.optJSONObject("esteAno")?.let { e ->
            EsteAno(
                ano = e.num("ano")?.toInt() ?: 0,
                empresas = e.lista("empresas") {
                    DividendoEmpresa(
                        ticker = it.texto("ticker") ?: "?",
                        empresa = it.texto("empresa"),
                        meses = it.numeros("meses"),
                        totalUsd = it.num("totalUsd") ?: 0.0,
                    )
                },
            )
        },
    )

    /** Os limites das camadas (ponte v9); um critério em falta fica com o valor da folha a 10/10/2026. */
    private fun lerCriteriosCamadas(c: JSONObject): CriteriosCamadas {
        val base = CriteriosCamadas()
        fun limite(k: String, omissao: LimiteCamada): LimiteCamada {
            val o = c.optJSONObject(k) ?: return omissao
            return LimiteCamada(o.num("coreA") ?: omissao.coreA, o.num("coreB") ?: omissao.coreB, o.texto("porque"))
        }
        return CriteriosCamadas(
            roic = limite("roic", base.roic),
            fcf = limite("fcf", base.fcf),
            divida = limite("divida", base.divida),
            receitas = limite("receitas", base.receitas),
            crescimento = limite("crescimento", base.crescimento),
            porqueMoat = c.optJSONObject("moat")?.texto("porque"),
        )
    }

    /** A rentabilidade ano a ano (ponte v10); null se não tiver nenhum ano com a carteira. */
    private fun lerAnoAAno(o: JSONObject): AnoAAno? {
        fun usd(x: JSONObject) = Retornos(x.num("carteiraUsd"), x.num("sp500Usd"), x.num("mundoUsd"), x.num("semRiscoUsd"))
        fun eur(x: JSONObject) = Retornos(x.num("carteiraEur"), x.num("sp500Eur"), x.num("mundoEur"), x.num("semRiscoEur"))
        val anos = o.lista("anos") { a ->
            a.num("ano")?.toInt()?.takeIf { it in 2000..2099 }?.let { ano ->
                AnoComparado(ano, a.texto("periodo"), usd(a), eur(a), a.num("cambioFim"))
            }
        }.filterNotNull().filter { it.usd.carteira != null }.sortedBy { it.ano }
        if (anos.isEmpty()) return null
        val porAno = o.optJSONObject("porAno")
        val acumulado = o.optJSONObject("acumulado")
        return AnoAAno(
            anos = anos,
            porAnoUsd = porAno?.let { usd(it) },
            porAnoEur = porAno?.let { eur(it) },
            acumuladoUsd = acumulado?.let { usd(it) },
            acumuladoEur = acumulado?.let { eur(it) },
            desde = o.texto("desde"),
            nota = o.texto("nota"),
        )
    }

    // ── Ajudas: org.json devolve "null" em texto e NaN em números; aqui ficam null. ──

    private fun JSONObject.texto(k: String): String? {
        if (!has(k) || isNull(k)) return null
        val v = opt(k)
        return if (v is String) v.trim().ifEmpty { null } else v?.toString()
    }

    private fun JSONObject.num(k: String): Double? {
        if (!has(k) || isNull(k)) return null
        val v = opt(k)
        return if (v is Number) v.toDouble().takeIf { it.isFinite() } else null
    }

    private fun JSONObject.numeros(k: String): List<Double> {
        val a = optJSONArray(k) ?: return emptyList()
        return (0 until a.length()).map { i -> (a.opt(i) as? Number)?.toDouble() ?: 0.0 }
    }

    private fun JSONObject.textos(k: String): List<String> {
        val a = optJSONArray(k) ?: return emptyList()
        return (0 until a.length()).mapNotNull { i -> (a.opt(i) as? String)?.trim()?.ifEmpty { null } }
    }

    private fun <T> JSONObject.lista(k: String, ler: (JSONObject) -> T): List<T> {
        val a: JSONArray = optJSONArray(k) ?: return emptyList()
        return (0 until a.length()).mapNotNull { i -> a.optJSONObject(i)?.let(ler) }
    }
}

/** Erro com uma mensagem que se pode mostrar tal e qual. */
class ErroPonte(mensagem: String) : Exception(mensagem)
