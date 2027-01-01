/**
 * PONTE DA APP "CARTEIRA"
 *
 * Liga a app Android à folha "Portefolio Principal Melhorado". A folha continua a fazer todas as
 * contas: a ponte só lê o que lá está e escreve as compras, vendas e dividendos que registares na app
 * (nas tabs Transações e Dividendos Mensais).
 *
 * Instalar (uma vez, no computador):
 *  1. Na folha: Extensões > Apps Script. Apaga o que lá estiver, cola este ficheiro inteiro e guarda.
 *  2. Implementar > Nova implementação > tipo "Aplicação Web".
 *     Executar como: Eu · Quem tem acesso: Qualquer pessoa. Implementar e autorizar o acesso.
 *  3. Copia o "URL da aplicação Web" e cola-o na app (Definições), com a chave abaixo.
 * Se mudares este código: Implementar > Gerir implementações > lápis > Versão: Nova versão.
 * Assim o URL mantém-se.
 *
 * A chave impede que alguém com o URL leia a carteira. Se a mudares aqui, muda-a também na app.
 */
const CHAVE = '__CHAVE__';
// v4: todas as compras e vendas, os dividendos por empresa e a tab Vendas (vendas e rentabilidade na app).
// v5: o preço do S&P 500 (VUAA) em cada compra e venda, que a ponte fixa na folha, e os dividendos de cada
//     empresa mês a mês (cada ação contra o índice e a rentabilidade por ano na app).
// v6: a rentabilidade de cada mês da carteira e do S&P 500 (tab Evolução Patrimonial), para o YTD na app.
// v7: o património por tipo de ativo (tab Investimentos), com as contas mistas repartidas (cripto, ETFs, ações
//     e dinheiro de uma corretora em linhas separadas), para a Composição e os Pesos da app.
// v8: as ações sozinhas mês a mês (tab Ações Histórico, com cada fim de mês fixado em valor pela ponte) e a
//     alocação ideal do património, com a reserva e o teste de queda (tab Investimentos), para o Desempenho e o
//     Património da app.
// v9: todas as colunas de cada empresa da Watchlist (os números de 5 anos, o moat, a rendibilidade indicativa, a
//     troca, o porquê e a camada mantida) e os limites de Core A e Core B da tab Regras da Carteira (secção 1),
//     para o ecrã de detalhes de cada empresa na app, com a checklist das camadas; e a checklist de cada posição
//     (tab Regras da Carteira, secção 4: os números de 5 anos, a camada pelos números e a atribuída, as revisões
//     seguidas a falhar e as notas), no detalhe de cada posição.
// v10: a rentabilidade de cada ano contra o S&P 500, o mundo e a taxa sem risco, em dólares e em euros (tab Evolução
//     Patrimonial, secção «Rentabilidade ano a ano»), para o ecrã Objetivos e os widgets da app.
// v11: a coluna «Seguir» (★) da Watchlist, que a app mostra nos favoritos.
// v12: os saldos da tab Investimentos (contas, certificados, PPR…) para os editar na app, e o fecho do mês numa só vez:
//     grava os saldos, o Net Worth, o Portefólio ($) e o S&P500 ($) do mês; em dezembro também o câmbio e os fechos do ano.
//     Cada fecho guarda também quanto havia em cada tipo de ativo (tab «Fechos do Mês», que a ponte cria), para a app
//     mostrar o que mudou de um mês para o outro.
// v13: o preço do ETF mundial (VWCE) em cada compra e venda, que a ponte fixa na folha como já fazia com o S&P 500;
//     e deixa de enviar o teste de troca da Watchlist, que a app já não mostra.
const VERSAO_PONTE = 13;

const MESES = ['Janeiro', 'Fevereiro', 'Março', 'Abril', 'Maio', 'Junho', 'Julho', 'Agosto',
  'Setembro', 'Outubro', 'Novembro', 'Dezembro'];

// ───────────────────────────── Pedidos ─────────────────────────────

function doGet(e) {
  return responder_(function () {
    const p = (e && e.parameter) || {};
    verificarChave_(p.chave);
    const acao = p.acao || 'dados';
    if (acao === 'ping') {
      return { ok: true, versaoPonte: VERSAO_PONTE, folha: SpreadsheetApp.getActive().getName() };
    }
    if (acao === 'dados') {
      const indice = prepararIndice_(true);
      indice.avisos = indice.avisos.concat(prepararAcoes_(true));
      return { ok: true, versaoPonte: VERSAO_PONTE, dados: lerTudo_(indice) };
    }
    if (acao === 'alertas') {
      prepararIndice_(false);
      prepararAcoes_(false);
      return { ok: true, versaoPonte: VERSAO_PONTE, alertas: lerParaAlertas_() };
    }
    throw new Error('Ação desconhecida: ' + acao);
  });
}

function doPost(e) {
  return responder_(function () {
    const texto = (e && e.postData && e.postData.contents) || '{}';
    const p = JSON.parse(texto);
    verificarChave_(p.chave);
    const tranca = LockService.getDocumentLock();
    tranca.waitLock(20000);
    try {
      let r;
      if (p.acao === 'transacao') r = registarTransacao_(p);
      else if (p.acao === 'dividendo') r = registarDividendo_(p);
      else if (p.acao === 'patrimonio') r = registarPatrimonio_(p);
      else if (p.acao === 'saldos') r = gravarSaldos_(p);
      else if (p.acao === 'fecharMes') r = fecharMes_(p);
      else throw new Error('Ação desconhecida: ' + p.acao);
      r.ok = true;
      r.versaoPonte = VERSAO_PONTE;
      return r;
    } finally {
      tranca.releaseLock();
    }
  });
}

function responder_(fn) {
  let saida;
  try {
    saida = fn();
  } catch (err) {
    saida = { ok: false, erro: String((err && err.message) || err) };
  }
  return ContentService.createTextOutput(JSON.stringify(saida))
    .setMimeType(ContentService.MimeType.JSON);
}

function verificarChave_(c) {
  if (!c || String(c) !== CHAVE) throw new Error('Chave inválida. Confirma a chave nas Definições da app.');
}

// ───────────────────────────── Ajudas ─────────────────────────────

let FUSO_ = null;
function fuso_() {
  if (!FUSO_) FUSO_ = SpreadsheetApp.getActive().getSpreadsheetTimeZone();
  return FUSO_;
}

function norm_(s) {
  return String(s === null || s === undefined ? '' : s).replace(/\s+/g, ' ').trim();
}

/** Valor pronto para JSON: datas em aaaa-mm-dd, células vazias e erros como null. */
function v_(x) {
  if (x === '' || x === null || x === undefined) return null;
  if (x instanceof Date) return Utilities.formatDate(x, fuso_(), 'yyyy-MM-dd');
  if (typeof x === 'number') return isFinite(x) ? x : null;
  if (typeof x === 'string') {
    const t = x.trim();
    if (t === '' || /^#(N\/A|REF!|VALUE!|DIV\/0!|NAME\?|NUM!|ERROR!|NULL!)/.test(t)) return null;
    return t;
  }
  return x;
}

function num_(x) {
  return typeof x === 'number' && isFinite(x) ? x : null;
}

/** {cabeçalho normalizado: índice} de uma linha de cabeçalhos. */
function indice_(linha) {
  const m = {};
  linha.forEach(function (v, i) {
    const k = norm_(v);
    if (k && !(k in m)) m[k] = i;
  });
  return m;
}

/** Lê a coluna "nome" de uma linha; devolve null se a coluna não existir (por ex. se lhe mudares o nome). */
function campo_(linha, mapa, nome) {
  const i = mapa[norm_(nome)];
  return i === undefined ? null : v_(linha[i]);
}

/** Como campo_, para cabeçalhos compridos: o primeiro que começa por "inicio" (ex.: "Camada mantida (regra 14…)"). */
function campoComeca_(linha, mapa, inicio) {
  const k = norm_(inicio);
  for (const nome in mapa) if (nome.indexOf(k) === 0) return v_(linha[mapa[nome]]);
  return null;
}

/** Índice da primeira linha (a partir de "desde") que tem todos os textos pedidos. */
function acharLinha_(dados, textos, desde) {
  for (let r = desde || 0; r < dados.length; r++) {
    const linha = dados[r].map(norm_);
    if (textos.every(function (t) { return linha.indexOf(t) >= 0; })) return r;
  }
  return -1;
}

function folha_(nome) {
  const sh = SpreadsheetApp.getActive().getSheetByName(nome);
  if (!sh) throw new Error('Não encontrei a tab "' + nome + '"');
  return sh;
}

function grelha_(sh, maxLinhas, comTextos) {
  const n = Math.min(sh.getLastRow(), maxLinhas || 1000);
  const c = sh.getLastColumn();
  if (n < 1 || c < 1) return { valores: [], textos: [] };
  const rg = sh.getRange(1, 1, n, c);
  return { valores: rg.getValues(), textos: comTextos ? rg.getDisplayValues() : [] };
}

/**
 * Quadros "rótulo por cima, valor por baixo" (Dashboard e Dividendos): devolve todos os pares
 * em que a célula de baixo tem um número, com o texto tal como a folha o mostra.
 */
function indicadores_(g, maxLinha, soMaiusculas) {
  const out = [];
  const vistos = {};
  const n = Math.min(g.valores.length - 1, maxLinha || g.valores.length);
  for (let r = 0; r < n; r++) {
    for (let c = 0; c < g.valores[r].length; c++) {
      const rot = g.valores[r][c];
      if (typeof rot !== 'string') continue;
      const t = norm_(rot);
      if (!t || t.length > 60 || vistos[t]) continue;
      if (soMaiusculas && t !== t.toUpperCase()) continue;
      if (!/[A-Za-zÀ-ÿ]/.test(t)) continue;
      const abaixo = g.valores[r + 1][c];
      if (typeof abaixo !== 'number' || !isFinite(abaixo)) continue;
      vistos[t] = true;
      out.push({ rotulo: t, valor: abaixo, texto: norm_(g.textos[r + 1][c]) });
    }
  }
  return out;
}

function hojeIso_() {
  return Utilities.formatDate(new Date(), fuso_(), 'yyyy-MM-dd');
}

// ───────────────────────────── Leitura ─────────────────────────────

function lerTudo_(indice) {
  indice = indice || { hoje: null, registo: {}, avisos: [] };
  const ss = SpreadsheetApp.getActive();
  const cart = lerCarteira_();
  const aval = lerAvaliacao_();
  cart.posicoes.forEach(function (p) { p.avaliacao = aval[p.ticker] || null; });
  // Secções da visão geral: se uma tab mudar de forma, a app recebe o resto e um aviso.
  const avisos = indice.avisos.slice();
  const ev = opcional_(avisos, 'Evolução Patrimonial', lerEvolucaoEPlano_, { evolucao: [], plano: null });
  const objetivos = opcional_(avisos, 'Objetivos', lerObjetivos_, []);
  const patrimonio = opcional_(avisos, 'Investimentos', lerPatrimonio_, null);
  // Ponte v7: o mesmo património por tipo de ativo (a tabela de dados da tab Investimentos).
  const patrimonioPorTipo = opcional_(avisos, 'Investimentos (por tipo de ativo)', lerPatrimonioPorTipo_, null);
  const comparacoes = opcional_(avisos, 'Validação S&P 500', lerComparacoes_, []);
  const setores = opcional_(avisos, 'Distribuição', lerSetores_, []);
  // Ponte v4: a app calcula a rentabilidade de cada ação e as mais-valias de cada venda.
  const movimentos = opcional_(avisos, 'Transações (compras e vendas)', function () { return lerMovimentos_(indice.registo); }, []);
  const dividendosPorEmpresa = opcional_(avisos, 'Dividendos Anuais (por empresa)', lerDividendosPorEmpresa_, null);
  const analiseVendas = opcional_(avisos, 'Vendas', lerAnaliseVendas_, []);
  // Ponte v5: cada ação contra o S&P 500 e a rentabilidade por ano.
  const dividendosPorMes = opcional_(avisos, 'Dividendos Mensais (por empresa e mês)', lerDividendosPorMes_, []);
  const cambioMensal = opcional_(avisos, 'Validação S&P 500 (câmbio de cada mês)', lerCambioMensal_, {});
  // Ponte v8: as ações sozinhas mês a mês e a alocação ideal do património.
  const serieAcoes = opcional_(avisos, 'Ações Histórico', lerSerieAcoes_, null);
  const alocacao = opcional_(avisos, 'Investimentos (alocação ideal)', lerAlocacao_, null);
  // Ponte v12: os saldos que se podem editar na app.
  const saldos = opcional_(avisos, 'Investimentos (saldos)', lerSaldos_, []);
  const fechos = opcional_(avisos, 'Fechos do Mês', lerFechos_, []);
  // Ponte v9: os limites de cada critério das camadas, para a checklist das empresas da Watchlist e das posições.
  const criteriosCamadas = opcional_(avisos, 'Regras da Carteira (critérios das camadas)', lerCriteriosCamadas_, null);
  const checklistPosicoes = opcional_(avisos, 'Regras da Carteira (camadas das posições)', lerChecklistPosicoes_, {});
  cart.posicoes.forEach(function (p) { p.checklist = checklistPosicoes[p.ticker] || null; });
  // Ponte v10: cada ano contra os índices e a taxa sem risco, para o ecrã Objetivos.
  const anoAAno = opcional_(avisos, 'Evolução Patrimonial (rentabilidade ano a ano)', lerAnoAAno_, null);
  return {
    meta: {
      folha: ss.getName(),
      atualizadoEm: Utilities.formatDate(new Date(), fuso_(), "yyyy-MM-dd'T'HH:mm:ssXXX"),
      hoje: hojeIso_(),
      avisos: avisos
    },
    evolucao: ev.evolucao,
    plano: ev.plano,
    objetivos: objetivos,
    patrimonio: patrimonio,
    patrimonioPorTipo: patrimonioPorTipo,
    comparacoes: comparacoes,
    setores: setores,
    cambio: cart.cambio,
    totaisAcoes: cart.totais,
    totaisEtfs: cart.totaisEtfs,
    camadas: cart.camadas,
    indicadores: lerIndicadores_(),
    regras: lerRegras_(),
    posicoes: cart.posicoes,
    etfs: cart.etfs,
    tickers: cart.tickers,
    dividendos: lerDividendos_(),
    watchlist: lerWatchlist_(),
    transacoes: lerTransacoes_(15),
    movimentos: movimentos,
    dividendosPorEmpresa: dividendosPorEmpresa,
    analiseVendas: analiseVendas,
    indice: indice.hoje,
    dividendosPorMes: dividendosPorMes,
    cambioMensal: cambioMensal,
    serieAcoes: serieAcoes,
    alocacao: alocacao,
    saldos: saldos,
    fechos: fechos,
    criteriosCamadas: criteriosCamadas,
    anoAAno: anoAAno
  };
}

function lerCarteira_() {
  const sh = folha_('Carteira');
  const g = grelha_(sh, 200);
  const d = g.valores;

  const cambio = { usdEur: null, gbpUsd: null };
  d.forEach(function (linha) {
    const rot = norm_(linha[0]);
    if (rot === 'Taxa de câmbio USD/EUR') cambio.usdEur = num_(linha[1]);
    if (rot === 'Taxa de câmbio GBP/USD') cambio.gbpUsd = num_(linha[1]);
  });

  // Ações
  const hA = acharLinha_(d, ['Ticker', 'Nº Ações']);
  if (hA < 0) throw new Error('Não encontrei o cabeçalho das ações na Carteira');
  const mA = indice_(d[hA]);
  const posicoes = [];
  const tickers = [];
  let totais = null;
  let r = hA + 1;
  for (; r < d.length; r++) {
    const linha = d[r];
    const primeira = norm_(linha[0]);
    if (primeira.indexOf('TOTAL') === 0) {
      totais = {
        custoUsd: campo_(linha, mA, 'Custo Base ($)'),
        valorUsd: campo_(linha, mA, 'Valor Mercado ($)'),
        ganhoUsd: campo_(linha, mA, 'Ganho/Perda ($)'),
        ganhoPct: campo_(linha, mA, 'Ganho/Perda (%)'),
        dividendosAnoUsd: campo_(linha, mA, 'Div. Anual/Ação ($)'),
        custoEur: campo_(linha, mA, 'Custo Base em EUR (câmbio real p/ transação)'),
        valorEur: campo_(linha, mA, 'Valor (€)'),
        ajusteSugeridoEur: campo_(linha, mA, 'Ajuste sugerido (€)')
      };
      break;
    }
    const ticker = campo_(linha, mA, 'Ticker');
    if (!ticker) continue;
    const qtd = num_(linha[mA[norm_('Nº Ações')]]) || 0;
    tickers.push({ ticker: ticker, nome: campo_(linha, mA, 'Empresa'), classe: 'Ação', quantidade: qtd });
    if (qtd <= 0) continue;
    const custoEur = campo_(linha, mA, 'Custo Base em EUR (câmbio real p/ transação)');
    const valorEur = campo_(linha, mA, 'Valor (€)');
    posicoes.push({
      ticker: ticker,
      empresa: campo_(linha, mA, 'Empresa'),
      setor: campo_(linha, mA, 'Setor'),
      camada: campo_(linha, mA, 'Camada'),
      quantidade: qtd,
      precoCompraUsd: campo_(linha, mA, 'Preço Compra ($)'),
      precoUsd: campo_(linha, mA, 'Preço Mercado ($)'),
      varDiaPct: num_(campo_(linha, mA, 'Var. Dia %')),
      pe: num_(campo_(linha, mA, 'P/E')),
      custoUsd: campo_(linha, mA, 'Custo Base ($)'),
      valorUsd: campo_(linha, mA, 'Valor Mercado ($)'),
      ganhoUsd: campo_(linha, mA, 'Ganho/Perda ($)'),
      ganhoPct: campo_(linha, mA, 'Ganho/Perda (%)'),
      pesoAcoes: campo_(linha, mA, '% Carteira Ações'),
      divAnualPorAcaoUsd: num_(campo_(linha, mA, 'Div. Anual/Ação ($)')),
      yieldPct: num_(campo_(linha, mA, 'Yield (%)')),
      yieldCustoPct: num_(campo_(linha, mA, 'Yield on Cost (%)')),
      frequencia: campo_(linha, mA, 'Freq. Pagamento'),
      risco: num_(campo_(linha, mA, 'Risco (1-7)')),
      rating: campo_(linha, mA, 'Rating'),
      custoEur: num_(custoEur),
      valorEur: num_(valorEur),
      ganhoEur: num_(valorEur) !== null && num_(custoEur) !== null ? valorEur - custoEur : null,
      pesoTotal: num_(campo_(linha, mA, 'Peso na carteira total')),
      pesoAlvo: num_(campo_(linha, mA, 'Peso alvo')),
      pesoMaximo: num_(campo_(linha, mA, 'Peso máximo')),
      zona: campo_(linha, mA, 'Zona (preço)'),
      sinal: campo_(linha, mA, 'O que fazer (regras + peso)'),
      ajusteSugeridoEur: num_(campo_(linha, mA, 'Ajuste sugerido (€)'))
    });
  }

  // ETFs
  const hE = acharLinha_(d, ['Ticker', 'Nº Unidades'], r);
  const etfs = [];
  let totaisEtfs = null;
  if (hE >= 0) {
    const mE = indice_(d[hE]);
    for (let k = hE + 1; k < d.length; k++) {
      const linha = d[k];
      if (norm_(linha[0]).indexOf('TOTAL') === 0) {
        totaisEtfs = {
          custoEur: campo_(linha, mE, 'Custo Base (€)'),
          valorEur: campo_(linha, mE, 'Valor Mercado (€)'),
          ganhoEur: campo_(linha, mE, 'Ganho/Perda (€)'),
          ganhoPct: campo_(linha, mE, 'Ganho/Perda (%)')
        };
        break;
      }
      const ticker = campo_(linha, mE, 'Ticker');
      if (!ticker) continue;
      const qtd = num_(linha[mE[norm_('Nº Unidades')]]) || 0;
      tickers.push({ ticker: ticker, nome: campo_(linha, mE, 'Nome'), classe: 'ETF', quantidade: qtd });
      if (qtd <= 0) continue;
      etfs.push({
        ticker: ticker,
        nome: campo_(linha, mE, 'Nome'),
        quantidade: qtd,
        precoCompraEur: campo_(linha, mE, 'Preço Compra (€)'),
        precoEur: campo_(linha, mE, 'Preço Mercado (€)'),
        varDiaPct: num_(campo_(linha, mE, 'Var. Dia %')),
        custoEur: campo_(linha, mE, 'Custo Base (€)'),
        valorEur: campo_(linha, mE, 'Valor Mercado (€)'),
        ganhoEur: campo_(linha, mE, 'Ganho/Perda (€)'),
        ganhoPct: campo_(linha, mE, 'Ganho/Perda (%)'),
        pesoEtfs: campo_(linha, mE, '% Carteira ETFs')
      });
    }
  }

  // Peso por camada (hoje vs ideal)
  const camadas = [];
  const hC = acharLinha_(d, ['Camada', 'Nº hoje']);
  if (hC >= 0) {
    const mC = indice_(d[hC]);
    for (let k = hC + 1; k < d.length; k++) {
      const nome = campo_(d[k], mC, 'Camada');
      if (!nome || String(nome).indexOf('TOTAL') === 0) break;
      if (num_(campo_(d[k], mC, 'Nº hoje')) === null) continue;
      camadas.push({
        camada: nome,
        numero: num_(campo_(d[k], mC, 'Nº hoje')),
        numeroIdeal: num_(campo_(d[k], mC, 'Nº ideal')),
        pesoHoje: num_(campo_(d[k], mC, '% hoje')),
        pesoIdeal: num_(campo_(d[k], mC, '% ideal')),
        valorEur: num_(campo_(d[k], mC, 'Valor hoje (€)')),
        diferencaEur: num_(campo_(d[k], mC, 'Diferença (€)'))
      });
    }
  }

  return { cambio: cambio, posicoes: posicoes, etfs: etfs, tickers: tickers, totais: totais,
    totaisEtfs: totaisEtfs, camadas: camadas };
}

function lerAvaliacao_() {
  const g = grelha_(folha_('Avaliação e Zonas'), 200);
  const d = g.valores;
  const h = acharLinha_(d, ['Ticker', '★ Preço ao vivo']);
  const out = {};
  if (h < 0) return out;
  const m = indice_(d[h]);
  for (let r = h + 1; r < d.length; r++) {
    const ticker = campo_(d[r], m, 'Ticker');
    if (!ticker) break;
    out[ticker] = {
      moeda: campo_(d[r], m, 'Moeda'),
      precoLocal: num_(campo_(d[r], m, '★ Preço ao vivo')),
      rendImplicita: num_(campo_(d[r], m, '★ Rend. implícita')),
      hurdle: num_(campo_(d[r], m, '★ Hurdle de compra')),
      valorIntrinseco: num_(campo_(d[r], m, '★ Valor intrínseco (ponderado)')),
      potencial: num_(campo_(d[r], m, '★ Potencial até ao valor intrínseco')),
      reforcarForteAbaixo: num_(campo_(d[r], m, 'Reforçar forte abaixo de')),
      reforcarAbaixo: num_(campo_(d[r], m, 'Reforçar abaixo de')),
      comprarAbaixo: num_(campo_(d[r], m, '★ Comprar abaixo de')),
      reduzirAcima: num_(campo_(d[r], m, 'Manter até / reduzir acima de')),
      venderAcima: num_(campo_(d[r], m, 'Vender acima de')),
      pesoVsMaximo: campo_(d[r], m, 'Peso vs máximo'),
      temaIa: campo_(d[r], m, 'Tema IA-capex') === 'Sim',
      tese: campo_(d[r], m, 'Tese / leitura'),
      alarme: campo_(d[r], m, 'Indicador a vigiar (alarme)'),
      fiscalidade: campo_(d[r], m, 'Fiscalidade (PT)'),
      fonte: campo_(d[r], m, 'Fonte / data')
    };
  }
  return out;
}

function lerIndicadores_() {
  const g = grelha_(folha_('Dashboard'), 104, true);
  return indicadores_(g, 103, false);
}

function lerRegras_() {
  const g = grelha_(folha_('Regras da Carteira'), 200, true);
  const d = g.valores;
  const h = acharLinha_(d, ['Regra', 'Hoje', 'Limite', 'Estado']);
  const out = [];
  if (h < 0) return out;
  const m = indice_(d[h]);
  for (let r = h + 1; r < d.length; r++) {
    const regra = campo_(d[r], m, 'Regra');
    if (!regra) break;
    const t = g.textos[r];
    out.push({
      regra: regra,
      hoje: norm_(t[m.Hoje]),
      limite: norm_(t[m.Limite]),
      estado: norm_(t[m.Estado]),
      nota: m.Nota === undefined ? null : v_(t[m.Nota])
    });
  }
  return out;
}

function lerDividendos_() {
  const sh = folha_('Dividendos');
  const g = grelha_(sh, 400, true);
  const d = g.valores;
  const out = {
    indicadores: indicadores_(g, d.length - 1, true),
    previsaoAno: null,
    calendario: [],
    anos: [],
    esteAno: null
  };
  for (let r = 0; r < d.length; r++) {
    const t = norm_(d[r][0]);
    const m = t.match(/^PREVISÃO DE DIVIDENDOS (\d{4})/);
    if (m) { out.previsaoAno = Number(m[1]); break; }
  }
  const hC = acharLinha_(d, ['Mês', 'Previsto bruto ($)']);
  if (hC >= 0) {
    const mC = indice_(d[hC]);
    for (let r = hC + 1; r < d.length && out.calendario.length < 12; r++) {
      const mes = campo_(d[r], mC, 'Mês');
      if (!mes || MESES.indexOf(mes) < 0) break;
      out.calendario.push({
        mes: mes,
        previstoBrutoUsd: num_(campo_(d[r], mC, 'Previsto bruto ($)')),
        previstoLiquidoEur: num_(campo_(d[r], mC, 'Previsto líquido (€)')),
        recebidoAnoAnteriorUsd: num_(d[r][mC[norm_('Recebido em ' + (out.previsaoAno - 1) + ' ($)')]]),
        recebidoAnoUsd: num_(d[r][mC[norm_('Recebido em ' + out.previsaoAno + ' ($)')]]),
        quemPaga: campo_(d[r], mC, 'Quem paga')
      });
    }
  }

  // Recebido por ano e mês (Dividendos Anuais)
  const ga = grelha_(folha_('Dividendos Anuais'), 60).valores;
  const hA = acharLinha_(ga, ['Ano', 'Total Ano']);
  if (hA >= 0) {
    const mA = indice_(ga[hA]);
    for (let r = hA + 1; r < ga.length; r++) {
      const ano = num_(ga[r][mA.Ano]);
      if (ano === null) break;
      const meses = [];
      for (let k = 0; k < 12; k++) meses.push(num_(ga[r][mA.Ano + 1 + k]) || 0);
      out.anos.push({ ano: ano, meses: meses, totalUsd: num_(campo_(ga[r], mA, 'Total Ano')) });
    }
  }

  // Recebido este ano, por empresa (Dividendos Mensais)
  const ano = Number(hojeIso_().slice(0, 4));
  const tab = tabelaDoAno_(folha_('Dividendos Mensais'), ano);
  if (tab) {
    const linhas = [];
    tab.dados.forEach(function (l) {
      const meses = l.meses.map(function (x) { return num_(x) || 0; });
      const total = meses.reduce(function (a, b) { return a + b; }, 0);
      if (total > 0) linhas.push({ ticker: l.ticker, empresa: l.empresa, meses: meses, totalUsd: total });
    });
    linhas.sort(function (a, b) { return b.totalUsd - a.totalUsd; });
    out.esteAno = { ano: ano, empresas: linhas };
  }
  return out;
}

/** Tabela "DIVIDENDOS RECEBIDOS EM <ano>" de Dividendos Mensais: linhas de dados e posição. */
function tabelaDoAno_(sh, ano) {
  const n = sh.getLastRow();
  const d = sh.getRange(1, 1, n, 15).getValues();
  let titulo = -1;
  for (let r = 0; r < n; r++) {
    if (norm_(d[r][0]).indexOf('DIVIDENDOS RECEBIDOS EM ' + ano) === 0) { titulo = r; break; }
  }
  if (titulo < 0) return null;
  const cab = titulo + 1;
  let total = -1;
  for (let r = cab + 1; r < n; r++) {
    if (norm_(d[r][0]) === 'TOTAL MENSAL') { total = r; break; }
  }
  if (total < 0) return null;
  const dados = [];
  for (let r = cab + 1; r < total; r++) {
    const t = norm_(d[r][0]);
    if (!t) continue;
    dados.push({ linha: r + 1, ticker: t, empresa: v_(d[r][1]), meses: d[r].slice(2, 14) });
  }
  // linhas de folha (1-based)
  return { primeira: cab + 2, total: total + 1, dados: dados };
}

function lerWatchlist_() {
  const d = grelha_(folha_('Watchlist'), 400).valores;
  const out = [];
  for (let h = 0; h < d.length; h++) {
    if (norm_(d[h][0]) !== 'Ticker') continue;
    const m = indice_(d[h]);
    if (m[norm_('Valor Justo')] === undefined) continue;
    let tabela = '';
    for (let k = h - 1; k >= 0 && k >= h - 3; k--) {
      const t = norm_(d[k][0]);
      if (t.indexOf('TABELA') === 0) {
        const mm = t.match(/^TABELA \d+\s*[—-]\s*([^:(]+)/);
        tabela = mm ? norm_(mm[1]) : t;
        break;
      }
    }
    for (let r = h + 1; r < d.length; r++) {
      const ticker = campo_(d[r], m, 'Ticker');
      if (!ticker || String(ticker).indexOf('TABELA') === 0) break;
      out.push({
        tabela: tabela,
        ticker: ticker,
        empresa: campo_(d[r], m, 'Empresa'),
        nota: campo_(d[r], m, 'Setor / Nota'),
        preco: num_(campo_(d[r], m, 'Preço Atual')),
        intervalo52s: campo_(d[r], m, 'Posição no Intervalo 52 Semanas'),
        pe: num_(campo_(d[r], m, 'P/E Atual')),
        peJusto: num_(campo_(d[r], m, 'P/E Justo (a tua estimativa)')),
        valorJusto: num_(campo_(d[r], m, 'Valor Justo')),
        margem: num_(campo_(d[r], m, 'Margem (Justo vs Atual)')),
        sinal: campo_(d[r], m, 'Sinal'),
        prioridade: campo_(d[r], m, 'Prioridade / motivo'),
        moat: campo_(d[r], m, 'Moat'),
        camadaPotencial: campo_(d[r], m, 'Camada potencial'),
        crescimento: num_(campo_(d[r], m, 'Crescimento esperado (2 anos)')),
        fcfYield: num_(campo_(d[r], m, 'FCF yield hoje')),
        // Ponte v9: o resto da linha, para os detalhes da empresa na app.
        eps: num_(campo_(d[r], m, 'EPS (ttm)')),
        dividendYield: num_(campoComeca_(d[r], m, 'Dividend Yield')),
        ameaca: campo_(d[r], m, 'Ameaça estrutural'),
        tendenciaMoat: campo_(d[r], m, 'Tendência do moat'),
        roic5a: num_(campo_(d[r], m, 'ROIC médio 5 anos')),
        roicSemGoodwill: num_(campoComeca_(d[r], m, 'ROIC sem goodwill')),
        conversaoFcf: num_(campo_(d[r], m, 'Conversão de FCF')),
        dividaEbitda: num_(campo_(d[r], m, 'DL ÷ EBITDA')),
        receitas5a: num_(campo_(d[r], m, 'Receitas (CAGR 5 anos)')),
        porque: campo_(d[r], m, 'Porquê'),
        comprarQuando: campoComeca_(d[r], m, 'Comprar quando'),
        camadaMantida: campoComeca_(d[r], m, 'Camada mantida'),
        // Ponte v11: true/false; null se a tabela não tiver a coluna (a app não mexe nos favoritos).
        seguir: m[norm_('Seguir')] === undefined ? null : /^(★|⭐|✓|x$|s$|sim$|true$|1$)/i.test(norm_(campo_(d[r], m, 'Seguir')))
      });
    }
  }
  return out;
}

/**
 * Ponte v9: os limites de Core A e Core B da tab Regras da Carteira (secção 1, a tabela "Critério (5 anos +
 * perspetiva)"), os mesmos que a coluna Camada potencial da Watchlist usa. Cada critério vem com o porquê.
 */
function lerCriteriosCamadas_() {
  const d = grelha_(folha_('Regras da Carteira'), 80).valores;
  let h = -1;
  for (let r = 0; r < d.length && h < 0; r++) {
    const mm = indice_(d[r]);
    if (norm_(d[r][0]).indexOf('Critério') === 0 && mm['Core A'] !== undefined && mm['Core B'] !== undefined) h = r;
  }
  if (h < 0) throw new Error('não encontrei a tabela dos critérios das camadas');
  const m = indice_(d[h]);
  const iA = m['Core A'], iB = m['Core B'];
  const iP = m['Porquê este limite'];
  const chaves = [
    ['ROIC', 'roic'], ['Conversão de FCF', 'fcf'], ['Dívida líquida', 'divida'],
    ['Crescimento das receitas', 'receitas'], ['Crescimento esperado', 'crescimento'], ['Moat', 'moat']
  ];
  const out = {};
  for (let r = h + 1; r < d.length; r++) {
    const rotulo = norm_(d[r][0]);
    if (!rotulo || rotulo.indexOf('Parâmetros') === 0) break;
    const c = chaves.find(function (k) { return rotulo.indexOf(k[0]) === 0; });
    if (!c) continue;
    out[c[1]] = {
      criterio: rotulo,
      coreA: v_(d[r][iA]),
      coreB: v_(d[r][iB]),
      porque: iP === undefined ? null : v_(d[r][iP])
    };
  }
  return out;
}

/**
 * Ponte v9: a checklist das camadas de cada posição (tab Regras da Carteira, secção 4 — a tabela com "Camada pelos
 * números" e "Camada atribuída"), por ticker. A camada pelos números é a da folha (a mesma conta da Watchlist, mais
 * "Aposta" sem histórico); a atribuída é a da Avaliação, que só muda com 2 revisões seguidas (regras 9 e 14).
 */
function lerChecklistPosicoes_() {
  const d = grelha_(folha_('Regras da Carteira'), 260).valores;
  const h = acharLinha_(d, ['Ticker', 'Camada pelos números', 'Camada atribuída']);
  if (h < 0) throw new Error('não encontrei a tabela da validação das camadas (secção 4)');
  const m = indice_(d[h]);
  const out = {};
  for (let r = h + 1; r < d.length; r++) {
    const ticker = norm_(d[r][m.Ticker]);
    // Acaba na primeira linha sem ticker ou com texto (a nota da fonte, logo a seguir à tabela).
    if (!ticker || /\s/.test(ticker)) break;
    const revisoes = campoComeca_(d[r], m, 'Revisões seguidas a falhar');
    out[ticker] = {
      roic5a: num_(campo_(d[r], m, 'ROIC médio 5 anos')),
      conversaoFcf: num_(campoComeca_(d[r], m, 'Conversão de FCF')),
      dividaEbitda: num_(campo_(d[r], m, 'DL ÷ EBITDA')),
      receitas5a: num_(campo_(d[r], m, 'Receitas (CAGR 5 anos)')),
      moat: campoComeca_(d[r], m, 'Moat'),
      ameaca: campo_(d[r], m, 'Ameaça estrutural'),
      tendenciaMoat: campo_(d[r], m, 'Tendência do moat'),
      crescimento: num_(campo_(d[r], m, 'Crescimento esperado (2 anos)')),
      camadaNumeros: campo_(d[r], m, 'Camada pelos números'),
      camadaAtribuida: campo_(d[r], m, 'Camada atribuída'),
      coerente: campo_(d[r], m, 'Coerente?'),
      notas: campoComeca_(d[r], m, 'Notas e perspetiva'),
      revisoesAFalhar: num_(revisoes) !== null ? revisoes : (revisoes !== null && isFinite(Number(revisoes)) ? Number(revisoes) : null)
    };
  }
  return out;
}

// ───────────────────────────── Visão geral (ponte v2) ─────────────────────────────

/** Corre uma leitura opcional; se falhar, guarda o motivo em "avisos" e devolve "vazio". */
function opcional_(avisos, nome, fn, vazio) {
  try {
    return fn();
  } catch (err) {
    avisos.push(nome + ': ' + String((err && err.message) || err));
    return vazio;
  }
}

/** Primeiro número de uma linha a partir da coluna "desde". */
function primeiroNumero_(linha, desde) {
  for (let c = desde; c < linha.length; c++) if (num_(linha[c]) !== null) return linha[c];
  return null;
}

/**
 * Tab Evolução Patrimonial, lida uma só vez:
 *  - evolucao: os meses já vividos (carteira, investido, S&P 500, património, reforço e metas) e, desde a
 *    v6, a rentabilidade de cada mês da carteira (RoR Mensal, sem e com dividendos) e do S&P 500 (preço,
 *    SPY), como a folha as calcula: a app encadeia-as para o YTD, como a tabela por ano da folha;
 *  - plano: o reforço e as taxas assumidas (linha 3) e as 4 metas de cada mês, também as futuras (até 2030).
 */
function lerEvolucaoEPlano_() {
  const d = grelha_(folha_('Evolução Patrimonial'), 400).valores;
  const h = acharLinha_(d, ['Mês', 'Portefólio ($)', 'Investido ($)']);
  if (h < 0) throw new Error('não encontrei a tabela EVOLUÇÃO MENSAL');
  const m = indice_(d[h]);
  // A linha de "preenchimento rápido" tem os valores de agora, para o mês que ainda não fechou.
  let netWorthAgora = null;
  let spyAgora = null;
  for (let r = 0; r < h; r++) {
    for (let c = 0; c < d[r].length; c++) {
      const t = norm_(d[r][c]);
      if (t === 'Net Worth Atual (€)') netWorthAgora = primeiroNumero_(d[r], c + 1);
      if (t.indexOf('SPY Equiv.') === 0) spyAgora = primeiroNumero_(d[r], c + 1);
    }
  }
  // Parâmetros do plano, por cima da tabela: "Reforço Mensal Assumido (€)" e as três taxas anuais.
  const plano = { reforcoMensalEur: null, taxaReferencia: null, taxaBase: null, taxaAlargada: null, meses: [] };
  for (let r = 0; r < h; r++) {
    for (let c = 0; c < d[r].length; c++) {
      const t = norm_(d[r][c]);
      if (t === 'Reforço Mensal Assumido (€)') plano.reforcoMensalEur = num_(primeiroNumero_(d[r], c + 1));
      if (t.indexOf('Taxa Anual') === 0) {
        const taxa = num_(primeiroNumero_(d[r], c + 1));
        if (t.indexOf('Refer') >= 0) plano.taxaReferencia = taxa;
        else if (t.indexOf('Base') >= 0) plano.taxaBase = taxa;
        else if (t.indexOf('Alargada') >= 0) plano.taxaAlargada = taxa;
      }
    }
  }
  const out = [];
  for (let r = h + 1; r < d.length; r++) {
    const data = d[r][m['Mês']];
    if (!(data instanceof Date)) break;
    const mes = Utilities.formatDate(data, fuso_(), 'yyyy-MM');
    const metas = {
      referenciaEur: num_(campo_(d[r], m, 'Meta Referência (€)')),
      baseEur: num_(campo_(d[r], m, 'Meta Base (€)')),
      alargadaEur: num_(campo_(d[r], m, 'Meta Alargada (€)')),
      historicaEur: num_(campo_(d[r], m, 'Meta Histórica (TTWROR real, €)'))
    };
    if (metas.referenciaEur !== null || metas.baseEur !== null || metas.alargadaEur !== null || metas.historicaEur !== null) {
      plano.meses.push({
        mes: mes, referenciaEur: metas.referenciaEur, baseEur: metas.baseEur,
        alargadaEur: metas.alargadaEur, historicaEur: metas.historicaEur
      });
    }
    const carteira = num_(campo_(d[r], m, 'Portefólio ($)'));
    if (carteira === null) continue; // meses futuros: só têm as metas
    out.push({
      mes: mes,
      carteiraUsd: carteira,
      investidoUsd: num_(campo_(d[r], m, 'Investido ($)')),
      sp500Usd: num_(campo_(d[r], m, 'S&P500 ($)')),
      netWorthEur: num_(campo_(d[r], m, 'Net Worth (€)')),
      // O que está escrito na célula; o netWorthEur do mês corrente pode vir do valor de agora.
      netWorthFolhaEur: num_(campo_(d[r], m, 'Net Worth (€)')),
      reforcoEur: num_(campo_(d[r], m, 'Reforço (€)')),
      rorMensal: num_(campo_(d[r], m, 'RoR Mensal')),
      rorComDividendos: num_(campo_(d[r], m, 'RoR c/ dividendos')),
      sp500Mensal: num_(campo_(d[r], m, 'S&P 500 mensal (preço, SPY)')),
      metaBaseEur: metas.baseEur,
      metaReferenciaEur: metas.referenciaEur,
      metaAlargadaEur: metas.alargadaEur
    });
  }
  const ultimo = out[out.length - 1];
  if (ultimo && ultimo.mes === hojeIso_().slice(0, 7)) {
    if (ultimo.sp500Usd === null) ultimo.sp500Usd = num_(spyAgora);
    if (ultimo.netWorthEur === null) ultimo.netWorthEur = num_(netWorthAgora);
  }
  return { evolucao: out, plano: plano.meses.length ? plano : null };
}

/** "Estou no caminho?" (tab Evolução Patrimonial), com os textos tal como a folha os mostra. */
function lerObjetivos_() {
  const g = grelha_(folha_('Evolução Patrimonial'), 40, true);
  const d = g.valores;
  const h = acharLinha_(d, ['Objetivo', 'Meta', 'Real', 'Estado']);
  if (h < 0) throw new Error('não encontrei a tabela de objetivos');
  const m = indice_(d[h]);
  const out = [];
  for (let r = h + 1; r < d.length; r++) {
    const objetivo = campo_(d[r], m, 'Objetivo');
    if (!objetivo) break;
    const real = num_(d[r][m.Real]);
    const estado = campo_(d[r], m, 'Estado');
    if (real === null || !estado) continue; // linhas de parâmetros
    const t = g.textos[r];
    out.push({
      objetivo: objetivo,
      meta: num_(d[r][m.Meta]),
      real: real,
      metaTexto: norm_(t[m.Meta]),
      realTexto: norm_(t[m.Real]),
      diferencaTexto: m['Diferença'] === undefined ? null : norm_(t[m['Diferença']]),
      estado: estado
    });
  }
  return out;
}

/**
 * A rentabilidade de cada ano contra os índices e a taxa sem risco (tab Evolução Patrimonial, ponte v10): a carteira
 * (ações e ETFs, com dividendos, sem contar o dinheiro que entra ou sai), o S&P 500 e o mundo com dividendos e o dinheiro
 * sem risco, em dólares e em euros. O ano corrente vai até hoje; os anos ainda sem dados ficam de fora. Por baixo, as
 * linhas "Desde … · por ano" e "Desde … · acumulado" e a nota "Como se lê".
 */
function lerAnoAAno_() {
  const d = grelha_(folha_('Evolução Patrimonial'), 400).valores;
  const h = acharLinha_(d, ['Ano', 'Período', 'Carteira ($)', 'S&P 500 ($)']);
  if (h < 0) throw new Error('não encontrei a tabela da rentabilidade ano a ano');
  const m = indice_(d[h]);
  const cAno = m[norm_('Ano')];
  const valores = function (l) {
    return {
      carteiraUsd: num_(campo_(l, m, 'Carteira ($)')),
      sp500Usd: num_(campo_(l, m, 'S&P 500 ($)')),
      mundoUsd: num_(campo_(l, m, 'Mundo ($)')),
      semRiscoUsd: num_(campo_(l, m, 'Sem risco ($)')),
      carteiraEur: num_(campo_(l, m, 'Carteira (€)')),
      sp500Eur: num_(campo_(l, m, 'S&P 500 (€)')),
      mundoEur: num_(campo_(l, m, 'Mundo (€)')),
      semRiscoEur: num_(campo_(l, m, 'Sem risco (€)'))
    };
  };
  const out = { anos: [], porAno: null, acumulado: null, desde: null, nota: null };
  for (let r = h + 1; r < Math.min(d.length, h + 40); r++) {
    const a = d[r][cAno];
    const rotulo = norm_(a);
    if (typeof a === 'number' && a >= 2000 && a < 2100) {
      const l = valores(d[r]);
      if (l.carteiraUsd === null) continue; // ano ainda sem dados
      l.ano = a;
      l.periodo = campo_(d[r], m, 'Período');
      l.cambioFim = num_(campo_(d[r], m, '€ por $ no fim'));
      out.anos.push(l);
    } else if (rotulo.indexOf('Desde') === 0) {
      if (!out.desde) out.desde = norm_(rotulo.replace(/^Desde\s+/, '').split('·')[0]);
      if (rotulo.indexOf('por ano') >= 0) out.porAno = valores(d[r]);
      else if (rotulo.indexOf('acumulado') >= 0) out.acumulado = valores(d[r]);
    } else if (rotulo.indexOf('Como se lê') === 0) {
      out.nota = rotulo.replace(/^Como se lê:\s*/, '');
      break;
    } else if (!rotulo) {
      break;
    }
  }
  if (!out.anos.length) throw new Error('a tabela da rentabilidade ano a ano não tem anos com dados');
  return out;
}

/** Património por classe de ativo (tab Investimentos). */
function lerPatrimonio_() {
  const d = grelha_(folha_('Investimentos'), 60).valores;
  const h = acharLinha_(d, ['Classe', 'Valor Atual (EUR)']);
  if (h < 0) throw new Error('não encontrei o património por classe');
  const m = indice_(d[h]);
  const classes = [];
  let total = null;
  for (let r = h + 1; r < d.length; r++) {
    const classe = campo_(d[r], m, 'Classe');
    if (!classe) break;
    const valor = num_(campo_(d[r], m, 'Valor Atual (EUR)'));
    if (String(classe).toUpperCase().indexOf('TOTAL') === 0) { total = valor; break; }
    if (valor === null) continue;
    classes.push({
      classe: classe,
      investidoEur: num_(campo_(d[r], m, 'Investido (EUR)')),
      valorEur: valor,
      valorizacao: num_(campo_(d[r], m, 'Valorização')),
      rendimentoAnualEur: num_(campo_(d[r], m, 'Rendimento Anual (EUR)'))
    });
  }
  return { totalEur: total, classes: classes };
}

/**
 * O património por tipo de ativo (ponte v7): a tabela de dados da tab Investimentos com o cabeçalho "Tipo de ativo",
 * em que uma conta com várias coisas (por ex. cripto, ETFs, ações e dinheiro na mesma corretora) aparece repartida.
 * As linhas "… (Carteira)" são as ações e os ETFs da tab Carteira; as outras de ações ou ETFs estão fora dela.
 */
function lerPatrimonioPorTipo_() {
  const d = grelha_(folha_('Investimentos'), 200).valores;
  const h = acharLinha_(d, ['Tipo de ativo', 'Valor atual (€)']);
  if (h < 0) throw new Error('não encontrei a tabela por tipo de ativo');
  const m = indice_(d[h]);
  const tipos = [];
  let total = null;
  for (let r = h + 1; r < d.length; r++) {
    const tipo = campo_(d[r], m, 'Tipo de ativo');
    if (!tipo) break;
    const valor = num_(campo_(d[r], m, 'Valor atual (€)'));
    if (String(tipo).toUpperCase().indexOf('TOTAL') === 0) { total = valor; break; }
    if (valor === null) continue;
    tipos.push({
      tipo: String(tipo),
      investidoEur: num_(campo_(d[r], m, 'Investido (€)')),
      valorEur: valor,
      rendimentoAnualEur: num_(campo_(d[r], m, 'Rendimento anual estimado (€)'))
    });
  }
  return { totalEur: total, tipos: tipos };
}

/**
 * A alocação ideal do património (tab Investimentos, ponte v8): cada classe com o ideal e o de hoje, em % e em euros,
 * a diferença e a regra (as linhas recuadas são partes da de cima: as ações e os ETFs da carteira); e, por baixo, as
 * ações dentro da carteira (alvo e hoje), a reserva mínima, a queda máxima que aceitas e a queda estimada num crash
 * como o de 2008 (com a alocação ideal e com a de hoje).
 */
function lerAlocacao_() {
  const d = grelha_(folha_('Investimentos'), 80).valores;
  const h = acharLinha_(d, ['Classe', 'Ideal (% do património)', 'Hoje (%)']);
  if (h < 0) throw new Error('não encontrei a alocação ideal do património');
  const m = indice_(d[h]);
  const iClasse = m[norm_('Classe')];
  const classes = [];
  let total = null;
  let r = h + 1;
  for (; r < d.length; r++) {
    const bruto = d[r][iClasse];
    const classe = norm_(bruto);
    if (!classe) break;
    if (classe.toUpperCase().indexOf('TOTAL') === 0) { total = num_(campo_(d[r], m, 'Hoje (€)')); break; }
    const ideal = num_(campo_(d[r], m, 'Ideal (% do património)'));
    const hoje = num_(campo_(d[r], m, 'Hoje (€)'));
    if (ideal === null && hoje === null) continue;
    classes.push({
      classe: classe,
      parte: /^\s/.test(String(bruto)),
      idealPct: ideal,
      idealEur: num_(campo_(d[r], m, 'Ideal (€)')),
      hojeEur: hoje,
      hojePct: num_(campo_(d[r], m, 'Hoje (%)')),
      diferencaEur: num_(campo_(d[r], m, 'Diferença (€)')),
      regra: campo_(d[r], m, 'Regra')
    });
  }
  if (!classes.length) throw new Error('a alocação ideal está vazia');
  // Os parâmetros e o teste de queda: pelo início do texto da 1.ª coluna, nas linhas a seguir à tabela.
  const linha = function (texto) {
    for (let k = r; k < Math.min(d.length, r + 25); k++) if (norm_(d[k][iClasse]).indexOf(texto) === 0) return d[k];
    return null;
  };
  const ideal = function (l) { return l ? num_(campo_(l, m, 'Ideal (% do património)')) : null; };
  const hojeDe = function (l) { return l ? num_(campo_(l, m, 'Hoje (%)')) : null; };
  const acoes = linha('Ações dentro da carteira');
  const queda = linha('Queda estimada');
  return {
    totalEur: total,
    classes: classes,
    acoesNaCarteiraAlvo: ideal(acoes),
    acoesNaCarteiraHoje: hojeDe(acoes),
    despesasMensaisEur: ideal(linha('Despesas mensais')),
    mesesFundo: ideal(linha('Meses de fundo')),
    reservaMinima: ideal(linha('Reserva mínima')),
    quedaMaxima: ideal(linha('Queda máxima')),
    quedaIdeal: ideal(queda),
    quedaHoje: hojeDe(queda),
    quedaEstado: queda ? campo_(queda, m, 'Regra') : null
  };
}

/**
 * As ações sozinhas mês a mês (tab Ações Histórico, ponte v8): o valor no fim de cada mês e o dinheiro que entrou ou
 * saiu (sem os ETFs e sem dividendos), e a rentabilidade de cada mês, calculada aqui. Os meses fechados só contam com
 * o valor fixado (sem fórmula): a fórmula usa o GOOGLEFINANCE histórico, que fora do browser dá #N/A e cai no preço
 * de compra. O mês em curso usa o total das ações da Carteira, que é ao vivo. porFixar: os meses fechados que ainda
 * têm a fórmula, e as células a passar a valor.
 */
function lerSerieAcoes_() {
  const t = tabelaAcoes_();
  if (!t) throw new Error('não encontrei a tabela do valor de cada mês');
  const mesAtual = Utilities.formatDate(new Date(), fuso_(), 'yyyy-MM');
  const meses = [];
  const porFixar = [];
  for (let r = t.h + 1; r < t.d.length; r++) {
    const mes = mesDaLinha_(t, r);
    if (!mes || mes > mesAtual) break;
    const atual = mes === mesAtual;
    const formula = !!t.formulas[r - t.h - 1];
    let valor = num_(t.d[r][t.cValor]);
    if (atual) valor = t.carteiraUsd;
    else if (formula) {
      valor = null;
      porFixar.push(r + 1);
    } else if (valor === null) break;
    meses.push({ mes: mes, valorUsd: valor, fluxoUsd: num_(t.d[r][t.cFluxo]), ror: null });
  }
  if (!meses.length) throw new Error('sem meses');
  for (let k = 1; k < meses.length; k++) {
    const antes = meses[k - 1].valorUsd;
    const v = meses[k].valorUsd;
    if (v !== null && antes !== null && antes > 0) meses[k].ror = (v - (meses[k].fluxoUsd || 0)) / antes - 1;
  }
  const letra = String.fromCharCode(65 + t.cValor);
  return {
    meses: meses,
    porFixar: porFixar.length,
    celulasPorFixar: !porFixar.length ? null : letra + porFixar[0] +
      (porFixar.length > 1 ? ':' + letra + porFixar[porFixar.length - 1] : ''),
    carteiraUsd: t.carteiraUsd
  };
}

/**
 * A tabela da tab Ações Histórico: os valores, a fórmula (ou não) da coluna do valor em cada linha de dados e o total
 * das ações da Carteira (a linha de controlo "Carteira: total das ações", ao vivo). Null sem a tab ou sem a tabela.
 */
function tabelaAcoes_() {
  const sh = SpreadsheetApp.getActive().getSheetByName('Ações Histórico');
  if (!sh) return null;
  const n = Math.min(sh.getLastRow(), 400);
  if (n < 2) return null;
  const d = sh.getRange(1, 1, n, Math.min(sh.getLastColumn(), 8)).getValues();
  const h = acharLinha_(d, ['Mês', 'Fim do mês', 'Valor só ações ($)']);
  if (h < 0 || h + 1 >= n) return null;
  const m = indice_(d[h]);
  const cValor = m[norm_('Valor só ações ($)')];
  const formulas = sh.getRange(h + 2, cValor + 1, n - h - 1, 1).getFormulas().map(function (l) { return l[0]; });
  let carteiraUsd = null;
  for (let r = h + 1; r < n; r++) {
    if (norm_(d[r][0]).indexOf('Carteira: total das ações') === 0) carteiraUsd = num_(primeiroNumero_(d[r], 1));
  }
  return {
    sh: sh, d: d, h: h, formulas: formulas, carteiraUsd: carteiraUsd,
    cMes: m[norm_('Mês')], cFim: m[norm_('Fim do mês')], cValor: cValor, cFluxo: m[norm_('Fluxo do mês ($)')]
  };
}

/** "aaaa-mm" da linha r (0-based) da tabela, pela coluna Mês ou, sem ela, pelo Fim do mês; null fora da tabela. */
function mesDaLinha_(t, r) {
  const a = t.cMes !== undefined ? t.d[r][t.cMes] : null;
  const b = t.d[r][t.cFim];
  const data = a instanceof Date ? a : (b instanceof Date ? b : null);
  return data ? Utilities.formatDate(data, fuso_(), 'yyyy-MM') : null;
}

/** A carteira contra o mesmo dinheiro no índice (tab Validação S&P 500). */
function lerComparacoes_() {
  const d = grelha_(folha_('Validação S&P 500'), 40).valores;
  const h = acharLinha_(d, ['Comparação', 'Diferença (€)']);
  if (h < 0) throw new Error('não encontrei a tabela de comparação');
  const m = indice_(d[h]);
  const out = [];
  for (let r = h + 1; r < d.length; r++) {
    const comparacao = campo_(d[r], m, 'Comparação');
    if (!comparacao) break;
    const diferenca = num_(campo_(d[r], m, 'Diferença (€)'));
    if (diferenca === null) continue;
    out.push({
      comparacao: comparacao,
      carteiraEur: num_(campo_(d[r], m, 'A tua carteira hoje (€)')),
      indiceEur: num_(campo_(d[r], m, 'Mesmo dinheiro no índice (€)')),
      diferencaEur: diferenca,
      leitura: campo_(d[r], m, 'Leitura'),
      principal: String(campo_(d[r], m, 'Nota') || '').indexOf('MEDIDA PRINCIPAL') >= 0
    });
  }
  return out;
}

/**
 * Câmbio médio de cada mês (euros por dólar), da tabela "Os teus dividendos — € por $ (média de cada mês)"
 * da tab Validação S&P 500 (ponte v5): {"2024-03": 0.9265, ...}. A app passa os dividendos de cada mês a
 * euros com ele, como a folha.
 */
function lerCambioMensal_() {
  const d = grelha_(folha_('Validação S&P 500'), 150).valores;
  const h = acharLinha_(d, ['Os teus dividendos — € por $ (média de cada mês)', 'Jan', 'Dez']);
  if (h < 0) throw new Error('não encontrei a tabela do câmbio de cada mês');
  const out = {};
  for (let r = h + 1; r < d.length; r++) {
    const ano = parseInt(norm_(d[r][0]), 10);
    if (!(ano >= 2000 && ano < 2100)) break;
    for (let mes = 0; mes < 12; mes++) {
      const x = num_(d[r][1 + mes]);
      if (x && x > 0.3 && x < 3) out[ano + '-' + ('0' + (mes + 1)).slice(-2)] = x;
    }
  }
  return out;
}

/** Peso de cada setor nas ações e o limite da tab Distribuição. */
function lerSetores_() {
  const d = grelha_(folha_('Distribuição'), 80).valores;
  const h = acharLinha_(d, ['Setor', 'Valor (EUR)', 'Limite (Setor)', 'Estado']);
  if (h < 0) throw new Error('não encontrei a alocação por setor');
  const m = indice_(d[h]);
  const out = [];
  for (let r = h + 1; r < d.length; r++) {
    const setor = campo_(d[r], m, 'Setor');
    const valor = num_(campo_(d[r], m, 'Valor (EUR)'));
    if (!setor || valor === null) break;
    out.push({
      setor: setor,
      valorEur: valor,
      pesoAcoes: num_(campo_(d[r], m, '% Ações')),
      numero: num_(campo_(d[r], m, 'Nº Posições')),
      limite: num_(campo_(d[r], m, 'Limite (Setor)')),
      estado: campo_(d[r], m, 'Estado')
    });
  }
  return out;
}

/** Resposta leve para a verificação de alertas do telemóvel: preços, variação, zona e sinal. */
function lerParaAlertas_() {
  const cart = lerCarteira_();
  return {
    meta: {
      atualizadoEm: Utilities.formatDate(new Date(), fuso_(), "yyyy-MM-dd'T'HH:mm:ssXXX"),
      hoje: hojeIso_()
    },
    posicoes: cart.posicoes.map(function (p) {
      return {
        ticker: p.ticker, empresa: p.empresa, camada: p.camada, precoUsd: p.precoUsd,
        varDiaPct: p.varDiaPct, zona: p.zona, sinal: p.sinal
      };
    }),
    etfs: cart.etfs.map(function (e) {
      return { ticker: e.ticker, nome: e.nome, precoEur: e.precoEur, varDiaPct: e.varDiaPct };
    }),
    watchlist: lerWatchlist_().map(function (w) {
      return {
        tabela: w.tabela, ticker: w.ticker, empresa: w.empresa, preco: w.preco, valorJusto: w.valorJusto,
        margem: w.margem, sinal: w.sinal, prioridade: w.prioridade
      };
    })
  };
}

/** Cabeçalho e bloco de linhas da tab Transações (as linhas livres já têm as fórmulas). */
function blocoTransacoes_(sh) {
  const n = Math.min(sh.getLastRow(), 2000);
  const d = sh.getRange(1, 1, n, sh.getLastColumn()).getValues();
  const h = acharLinha_(d, ['Data', 'Tipo', 'Ticker', 'Nº Unidades']);
  if (h < 0) throw new Error('Não encontrei o cabeçalho da tab Transações');
  const m = indice_(d[h]);
  const cMoeda = m.Moeda;
  if (cMoeda === undefined) throw new Error('Não encontrei a coluna Moeda em Transações');
  const formulas = sh.getRange(h + 2, cMoeda + 1, n - h - 1, 1).getFormulas();
  let fim = h + 1; // última linha (1-based) do bloco com fórmulas
  for (let i = 0; i < formulas.length; i++) {
    if (formulas[i][0]) fim = h + 2 + i;
    else if (d[h + 1 + i][m.Ticker] === '' && d[h + 1 + i][m.Data] === '') break;
  }
  return { dados: d, cab: h + 1, mapa: m, fim: fim };
}

function lerTransacoes_(quantas) {
  const sh = folha_('Transações');
  const b = blocoTransacoes_(sh);
  const out = [];
  for (let r = b.fim - 1; r >= b.cab && out.length < quantas; r--) {
    const l = b.dados[r];
    if (!v_(l[b.mapa.Ticker])) continue;
    out.push({
      linha: r + 1,
      data: campo_(l, b.mapa, 'Data'),
      tipo: campo_(l, b.mapa, 'Tipo'),
      classe: campo_(l, b.mapa, 'Classe'),
      ticker: campo_(l, b.mapa, 'Ticker'),
      unidades: num_(campo_(l, b.mapa, 'Nº Unidades')),
      preco: num_(campo_(l, b.mapa, 'Preço Unitário')),
      moeda: campo_(l, b.mapa, 'Moeda'),
      valor: num_(campo_(l, b.mapa, 'Valor Total')),
      comissao: num_(campo_(l, b.mapa, 'Comissão'))
    });
  }
  return out;
}

/**
 * Todas as compras e vendas da tab Transações, pela ordem da folha (ponte v4). "valor" vem na moeda da
 * linha (dólares nas ações, euros nos ETF); "valorEur" é a coluna Custo em EUR (com o câmbio desse dia).
 */
function lerMovimentos_(registo) {
  const b = blocoTransacoes_(folha_('Transações'));
  const out = [];
  for (let r = b.cab; r < b.fim; r++) {
    const l = b.dados[r];
    const tipo = campo_(l, b.mapa, 'Tipo');
    const ticker = campo_(l, b.mapa, 'Ticker');
    if (!ticker || (tipo !== 'Compra' && tipo !== 'Venda')) continue;
    const data = campo_(l, b.mapa, 'Data');
    const cambio = num_(campo_(l, b.mapa, 'Câmbio USD/EUR'));
    // Preço do índice nesse dia: o da folha (colunas R e S); se ainda for a fórmula, o que a ponte registou.
    let spy = num_(campo_(l, b.mapa, 'Preço SPY na Data ($)'));
    let vuaa = num_(campo_(l, b.mapa, 'Preço VUAA na Data (€)'));
    if ((spy === null || vuaa === null) && registo && typeof data === 'string') {
      const p = precoNoRegisto_(registo, data);
      if (p) {
        if (spy === null) spy = p[0];
        if (vuaa === null && cambio) vuaa = p[1] * cambio;
      }
    }
    out.push({
      linha: r + 1,
      data: data,
      tipo: tipo,
      classe: campo_(l, b.mapa, 'Classe'),
      ticker: String(ticker),
      unidades: num_(campo_(l, b.mapa, 'Nº Unidades')),
      preco: num_(campo_(l, b.mapa, 'Preço Unitário')),
      moeda: campo_(l, b.mapa, 'Moeda'),
      valor: num_(campo_(l, b.mapa, 'Valor Total')),
      cambio: cambio,
      valorEur: num_(campo_(l, b.mapa, 'Custo em EUR')),
      comissaoEur: num_(campo_(l, b.mapa, 'Comissão')),
      precoSpy: spy,
      precoIndiceEur: vuaa
    });
  }
  return out;
}

/**
 * Dividendos recebidos por empresa, em dólares brutos (tabela da direita de Dividendos Anuais, ponte v4).
 * "periodos" são os cabeçalhos das colunas de cada ano, como "2023 (Mai-Dez)".
 */
function lerDividendosPorEmpresa_() {
  const d = grelha_(folha_('Dividendos Anuais'), 150).valores;
  const h = acharLinha_(d, ['Ticker', 'Total']);
  if (h < 0) throw new Error('Não encontrei a tabela de dividendos por empresa');
  const m = indice_(d[h]);
  const cTicker = m.Ticker;
  const cTotal = m.Total;
  const colunas = [];
  for (let c = cTicker + 1; c < cTotal; c++) colunas.push(c);
  const empresas = [];
  for (let r = h + 1; r < d.length; r++) {
    const ticker = norm_(d[r][cTicker]);
    const total = num_(d[r][cTotal]);
    if (!ticker || total === null) break; // acaba na linha vazia ou na nota de baixo
    empresas.push({
      ticker: ticker,
      totalUsd: total,
      porPeriodo: colunas.map(function (c) { return num_(d[r][c]) || 0; })
    });
  }
  return { periodos: colunas.map(function (c) { return norm_(d[h][c]); }), empresas: empresas };
}

/**
 * Dividendos de cada empresa em cada mês, em dólares brutos (todas as tabelas "DIVIDENDOS RECEBIDOS EM
 * <ano>" de Dividendos Mensais, ponte v5). Só os meses com pagamento: [{ticker, mes: "2024-03", usd}].
 */
function lerDividendosPorMes_() {
  const sh = folha_('Dividendos Mensais');
  const n = sh.getLastRow();
  if (n < 1) return [];
  const d = sh.getRange(1, 1, n, 14).getValues();
  const out = [];
  for (let r = 0; r < n; r++) {
    const titulo = /^DIVIDENDOS RECEBIDOS EM (\d{4})/.exec(norm_(d[r][0]).toUpperCase());
    if (!titulo) continue;
    const ano = titulo[1];
    for (let k = r + 2; k < n; k++) {
      const t = norm_(d[k][0]);
      if (t.toUpperCase() === 'TOTAL MENSAL' || /^DIVIDENDOS RECEBIDOS EM/.test(t.toUpperCase())) break;
      if (!t || t === 'Ticker') continue;
      for (let mes = 0; mes < 12; mes++) {
        const x = num_(d[k][2 + mes]);
        if (x) out.push({ ticker: t, mes: ano + '-' + ('0' + (mes + 1)).slice(-2), usd: x });
      }
    }
  }
  return out;
}

// ─────────────────────── Valor só das ações em cada fim de mês ───────────────────────
//
// A tab Ações Histórico reconstrói o valor só das ações em cada fim de mês com o GOOGLEFINANCE histórico, que a
// Google não deixa ler fora do browser: pela ponte essas células dão #N/A e a tab cai no preço de compra. Por isso:
//  1. sempre que a app pede dados ou verifica alertas, a ponte guarda o valor de hoje das ações (o total da
//     Carteira, que é ao vivo e se lê bem);
//  2. quando a app pede dados, cada mês fechado que ainda tem a fórmula passa a ter o valor que a ponte guardou no
//     último dia em que a viu nesse mês: nos últimos 7 dias do mês e depois da última compra ou venda de ações (um
//     valor que daria mais de 35% de ganho ou perda nesse mês é posto de parte: é uma cotação por carregar);
//  3. os meses de antes da ponte v8 fixam-se uma vez no computador: copiar a coluna do valor e colar só os valores.

const CHAVE_REGISTO_ACOES = 'valorAcoes';
const DIAS_REGISTO_ACOES = 70;
const DIAS_FIM_DE_MES = 7;
const MES_MAXIMO_ACOES = 0.35;

/** Regista o valor de hoje das ações e (se fixar) passa a valor os meses fechados. Devolve avisos. */
function prepararAcoes_(fixar) {
  const avisos = [];
  try {
    const t = tabelaAcoes_();
    if (!t) return avisos;
    const registo = registarValorAcoes_(t.carteiraUsd);
    if (fixar) fixarMesesAcoes_(t, registo);
  } catch (err) {
    avisos.push('Valor das ações no fim do mês: ' + String((err && err.message) || err));
  }
  return avisos;
}

/** O registo dos últimos dias ("aaaa-mm-dd" → valor das ações em dólares), com o de hoje. */
function registarValorAcoes_(valor) {
  const props = PropertiesService.getScriptProperties();
  let registo = {};
  try { registo = JSON.parse(props.getProperty(CHAVE_REGISTO_ACOES) || '{}') || {}; } catch (e) { registo = {}; }
  if (valor > 0) {
    const hoje = hojeIso_();
    const agora = Math.round(valor * 100) / 100;
    if (registo[hoje] !== agora) {
      registo[hoje] = agora;
      const dias = Object.keys(registo).sort();
      dias.slice(0, Math.max(0, dias.length - DIAS_REGISTO_ACOES)).forEach(function (k) { delete registo[k]; });
      props.setProperty(CHAVE_REGISTO_ACOES, JSON.stringify(registo));
    }
  }
  return registo;
}

/**
 * O dia do registo que serve para o fim do mês [fim] ("aaaa-mm-dd"): o último dentro dos últimos 7 dias do mês, não
 * antes da última compra ou venda de ações desse mês ([ultimaTroca], "aaaa-mm-dd" ou null) e com um valor que [aceita].
 * Null se não houver.
 */
function diaParaFimDeMes_(registo, fim, ultimaTroca, aceita) {
  const t = Date.UTC(+fim.slice(0, 4), +fim.slice(5, 7) - 1, +fim.slice(8, 10));
  const desde = new Date(t - (DIAS_FIM_DE_MES - 1) * 86400000).toISOString().slice(0, 10);
  const dias = Object.keys(registo).filter(function (dia) {
    return dia >= desde && dia <= fim && registo[dia] > 0 && (!ultimaTroca || dia >= ultimaTroca);
  }).sort().reverse();
  for (let k = 0; k < dias.length; k++) {
    if (!aceita || aceita(registo[dias[k]])) return dias[k];
  }
  return null;
}

/** "aaaa-mm" → o último dia ("aaaa-mm-dd") com compras ou vendas de ações nesse mês (tab Transações). */
function ultimasTrocasDeAcoes_() {
  const b = blocoTransacoes_(folha_('Transações'));
  const cClasse = b.mapa[norm_('Classe')];
  const out = {};
  for (let r = b.cab; r < b.dados.length; r++) {
    const l = b.dados[r];
    const data = v_(l[b.mapa.Data]);
    if (typeof data !== 'string' || !/^\d{4}-\d{2}-\d{2}$/.test(data)) continue;
    if (cClasse !== undefined && norm_(l[cClasse]) !== 'Ação') continue;
    const mes = data.slice(0, 7);
    if (!out[mes] || data > out[mes]) out[mes] = data;
  }
  return out;
}

/** Passa a valor (com uma nota) os meses fechados que ainda têm a fórmula e têm um dia no registo. */
function fixarMesesAcoes_(t, registo) {
  if (!Object.keys(registo).length) return [];
  const mesAtual = Utilities.formatDate(new Date(), fuso_(), 'yyyy-MM');
  const pendentes = [];
  for (let r = t.h + 1; r < t.d.length; r++) {
    const mes = mesDaLinha_(t, r);
    if (!mes || mes >= mesAtual) break;
    if (t.formulas[r - t.h - 1]) pendentes.push(r);
  }
  if (!pendentes.length) return [];
  const fixados = [];
  const tranca = LockService.getDocumentLock();
  if (!tranca.tryLock(5000)) return fixados; // outro pedido está a escrever: fica para a próxima
  try {
    const trocas = ultimasTrocasDeAcoes_();
    const hoje = hojeIso_();
    pendentes.forEach(function (r) {
      const fim = t.d[r][t.cFim];
      if (!(fim instanceof Date)) return;
      const fimIso = Utilities.formatDate(fim, fuso_(), 'yyyy-MM-dd');
      // O mês anterior já em valor: um fim de mês que daria mais de 35% de ganho ou perda é uma cotação por carregar.
      const antes = r - 1 > t.h && !t.formulas[r - 1 - t.h - 1] ? num_(t.d[r - 1][t.cValor]) : null;
      const fluxo = num_(t.d[r][t.cFluxo]) || 0;
      const aceita = function (v) { return !(antes > 0) || Math.abs((v - fluxo) / antes - 1) <= MES_MAXIMO_ACOES; };
      const dia = diaParaFimDeMes_(registo, fimIso, trocas[fimIso.slice(0, 7)] || null, aceita);
      if (!dia) return;
      t.sh.getRange(r + 1, t.cValor + 1).setValue(registo[dia]).setNote('Fixado pela ponte a ' + hoje + ' com o valor ' +
        'das ações (Carteira) que registou a ' + dia + ': o GOOGLEFINANCE histórico da fórmula não se lê fora do browser. ' +
        'Para voltar à fórmula, copia a da linha do mês em curso.');
      t.d[r][t.cValor] = registo[dia];
      t.formulas[r - t.h - 1] = '';
      fixados.push(fimIso.slice(0, 7));
    });
    if (fixados.length) SpreadsheetApp.flush();
  } finally {
    tranca.releaseLock();
  }
  return fixados;
}

// ─────────────────────── Preço do S&P 500 (VUAA) em cada transação ───────────────────────
//
// (Desde a v13, também o do ETF mundial, VWCE, na coluna "Preço VWCE na Data".)
// A Google não deixa a ponte ler o GOOGLEFINANCE histórico: fora do browser as colunas "Preço SPY na Data"
// e "Preço VUAA na Data" da tab Transações dão #N/A, e a comparação com o S&P 500 sai errada. Por isso:
//  1. sempre que a app pede dados ou verifica alertas, a ponte guarda o preço de hoje do SPY e do VUAA
//     (as células "Preço Atual" no topo da tab Transações, que são ao vivo e se leem bem);
//  2. quando a app pede dados, as transações dos dias anteriores que ainda têm a fórmula passam a ter o
//     valor: o da própria fórmula, se a folha o tiver, ou o preço que a ponte guardou desse dia.

const CHAVE_REGISTO_INDICE = 'precosIndice';
const DIAS_NO_REGISTO = 150;

/** Preços de hoje, registo dos últimos dias e (se fixar) transações passadas com o preço já em valor. */
function prepararIndice_(fixar) {
  const res = { hoje: null, registo: {}, avisos: [] };
  try {
    res.hoje = precosDeHoje_();
    res.registo = registarPrecosIndice_(res.hoje);
  } catch (err) {
    res.avisos.push('Preço do S&P 500 de hoje: ' + String((err && err.message) || err));
  }
  if (!fixar) return res;
  try {
    const f = fixarPrecosIndice_(res.registo);
    if (f.semPreco.length) {
      const quais = f.semPreco.slice(0, 6).join(', ') + (f.semPreco.length > 6 ? '…' : '');
      res.avisos.push('Transações: ' + f.semPreco.length + (f.semPreco.length === 1 ? ' linha' : ' linhas') +
        ' sem preço do S&P 500 (' + quais + '). Abre a folha no computador, copia as colunas R e S dessas ' +
        'linhas e cola só os valores (Ctrl+Shift+V).');
    }
  } catch (err) {
    res.avisos.push('Preço do S&P 500 nas transações: ' + String((err && err.message) || err));
  }
  return res;
}

/** Preço atual do SPY (dólares), do VUAA (euros e dólares) e do VWCE (dólares; null se faltar), do topo da tab Transações. */
function precosDeHoje_() {
  const sh = folha_('Transações');
  const topo = sh.getRange(1, 1, 5, Math.min(sh.getLastColumn(), 12)).getValues();
  let spy = null;
  let vuaaEur = null;
  let vwceEur = null;
  topo.forEach(function (l) {
    for (let c = 0; c < l.length - 1; c++) {
      const t = norm_(l[c]);
      if (t === 'Preço Atual SPY ($)') spy = num_(l[c + 1]);
      if (t === 'Preço Atual VUAA (€)') vuaaEur = num_(l[c + 1]);
      if (t === 'Preço Atual VWCE (€)') vwceEur = num_(l[c + 1]);
    }
  });
  let usdEur = null;
  folha_('Carteira').getRange(1, 1, 12, 2).getValues().forEach(function (l) {
    if (norm_(l[0]) === 'Taxa de câmbio USD/EUR') usdEur = num_(l[1]);
  });
  if (!(spy > 0) || !(vuaaEur > 0)) throw new Error('não encontrei "Preço Atual SPY ($)" e "Preço Atual VUAA (€)" no topo da tab Transações');
  return { data: hojeIso_(), spyUsd: spy, vuaaEur: vuaaEur, vuaaUsd: usdEur > 0 ? vuaaEur / usdEur : null,
    vwceUsd: usdEur > 0 && vwceEur > 0 ? vwceEur / usdEur : null, usdEur: usdEur };
}

/** Guarda o preço de hoje (o último do dia fica) e devolve o registo {aaaa-mm-dd: [spy $, vuaa $, vwce $]}. */
function registarPrecosIndice_(hoje) {
  const props = PropertiesService.getScriptProperties();
  let registo = {};
  try { registo = JSON.parse(props.getProperty(CHAVE_REGISTO_INDICE) || '{}') || {}; } catch (e) { registo = {}; }
  if (hoje && hoje.spyUsd > 0 && hoje.vuaaUsd > 0) {
    const antes = registo[hoje.data];
    const agora = [Math.round(hoje.spyUsd * 100) / 100, Math.round(hoje.vuaaUsd * 10000) / 10000,
      hoje.vwceUsd > 0 ? Math.round(hoje.vwceUsd * 10000) / 10000 : null];
    if (!antes || antes[0] !== agora[0] || antes[1] !== agora[1] || antes[2] !== agora[2]) {
      registo[hoje.data] = agora;
      const dias = Object.keys(registo).sort();
      dias.slice(0, Math.max(0, dias.length - DIAS_NO_REGISTO)).forEach(function (k) { delete registo[k]; });
      props.setProperty(CHAVE_REGISTO_INDICE, JSON.stringify(registo));
    }
  }
  return registo;
}

/**
 * [spy $, vuaa $, dia, vwce $ (null antes da v13)] registados nesse dia ou, se não houver (fim de semana, feriado, app sem uso), no
 * primeiro dia seguinte, até 6 (como a fórmula, que usa o primeiro fecho da semana).
 */
function precoNoRegisto_(registo, data) {
  if (!registo || !/^\d{4}-\d{2}-\d{2}$/.test(data)) return null;
  const t0 = Date.UTC(+data.slice(0, 4), +data.slice(5, 7) - 1, +data.slice(8, 10));
  for (let k = 0; k <= 6; k++) {
    const dia = new Date(t0 + k * 86400000);
    const chave = dia.getUTCFullYear() + '-' + ('0' + (dia.getUTCMonth() + 1)).slice(-2) + '-' + ('0' + dia.getUTCDate()).slice(-2);
    const p = registo[chave];
    if (p && p[0] > 0 && p[1] > 0) return [p[0], p[1], chave, p[2] || null];
  }
  return null;
}

/**
 * Passa a valor o preço do SPY e do VUAA das transações de dias anteriores que ainda têm a fórmula. Usa o
 * valor da fórmula se a folha o tiver; senão o preço que a ponte registou nesse dia (VUAA em euros = preço
 * em dólares × câmbio da linha, como na fórmula). Devolve as linhas que ficaram sem preço.
 */
function fixarPrecosIndice_(registo) {
  const res = { fixadas: [], semPreco: [] };
  const tranca = LockService.getDocumentLock();
  if (!tranca.tryLock(5000)) return res; // outro pedido está a escrever: fica para a próxima
  try {
    const sh = folha_('Transações');
    const b = blocoTransacoes_(sh);
    const cSpy = b.mapa[norm_('Preço SPY na Data ($)')];
    const cVuaa = b.mapa[norm_('Preço VUAA na Data (€)')];
    const cVwce = b.mapa[norm_('Preço VWCE na Data (€)')]; // pode não existir
    const cCambio = b.mapa[norm_('Câmbio USD/EUR')];
    if (cSpy === undefined || cVuaa === undefined || cCambio === undefined) return res;
    const primeira = b.cab + 1; // 1.ª linha de dados (1-based)
    const n = b.fim - b.cab;
    if (n <= 0) return res;
    const fSpy = sh.getRange(primeira, cSpy + 1, n, 1).getFormulas();
    const fVuaa = sh.getRange(primeira, cVuaa + 1, n, 1).getFormulas();
    const fVwce = cVwce === undefined ? null : sh.getRange(primeira, cVwce + 1, n, 1).getFormulas();
    const hoje = hojeIso_();
    for (let i = 0; i < n; i++) {
      // O ETF mundial à parte: sem preço, fica a fórmula e as outras duas colunas seguem na mesma.
      if (fVwce && fVwce[i][0]) {
        const lw = b.dados[b.cab + i];
        const dw = v_(lw[b.mapa.Data]);
        if (norm_(lw[b.mapa.Ticker]) && typeof dw === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(dw) && dw < hoje) {
          const pw = precoNoRegisto_(registo, dw);
          const fx = num_(lw[cCambio]);
          let w = num_(lw[cVwce]);
          if (w === null && pw && pw[3] && fx) w = Math.round(pw[3] * fx * 1e6) / 1e6;
          if (w !== null) {
            sh.getRange(primeira + i, cVwce + 1).setValue(w);
            res.fixadas.push(primeira + i);
          }
        }
      }
      if (!fSpy[i][0] && !fVuaa[i][0]) continue;
      const l = b.dados[b.cab + i];
      if (!norm_(l[b.mapa.Ticker])) continue;
      const data = v_(l[b.mapa.Data]);
      if (typeof data !== 'string' || !/^\d{4}-\d{2}-\d{2}$/.test(data) || data >= hoje) continue;
      let spy = num_(l[cSpy]);
      let vuaa = num_(l[cVuaa]);
      let doRegisto = null;
      if (spy === null || vuaa === null) {
        const p = precoNoRegisto_(registo, data);
        const cambio = num_(l[cCambio]);
        if (p && cambio) {
          if (spy === null) spy = p[0];
          if (vuaa === null) vuaa = Math.round(p[1] * cambio * 1e6) / 1e6;
          doRegisto = p[2];
        }
      }
      const linha = primeira + i;
      if (spy === null || vuaa === null) { res.semPreco.push(linha); continue; }
      if (fSpy[i][0]) sh.getRange(linha, cSpy + 1).setValue(spy);
      if (fVuaa[i][0]) sh.getRange(linha, cVuaa + 1).setValue(vuaa);
      if (doRegisto) {
        sh.getRange(linha, cVuaa + 1).setNote('Fixado pela ponte a ' + hoje + ' com o preço que registou a ' + doRegisto +
          ' (a fórmula GOOGLEFINANCE histórica não se lê fora do browser). Para voltar à fórmula, copia a de uma linha livre.');
      }
      l[cSpy] = spy;
      l[cVuaa] = vuaa;
      res.fixadas.push(linha);
    }
    if (res.fixadas.length) SpreadsheetApp.flush();
  } finally {
    tranca.releaseLock();
  }
  return res;
}

/** A tab Vendas: cada venda comparada com o preço de hoje ("Vendeste bem" / "Devias ter mantido"), ponte v4. */
function lerAnaliseVendas_() {
  const d = grelha_(folha_('Vendas'), 600).valores;
  const h = acharLinha_(d, ['Data Venda', 'Ticker', 'Veredito']);
  if (h < 0) throw new Error('Não encontrei o cabeçalho da tab Vendas');
  const m = indice_(d[h]);
  // "Dividendos Perdidos (preenche tu, opcional)": procura pelo início, o resto do nome pode mudar.
  let cDiv = -1;
  Object.keys(m).forEach(function (k) { if (k.indexOf('Dividendos Perdidos') === 0) cDiv = m[k]; });
  const out = [];
  for (let r = h + 1; r < d.length; r++) {
    if (norm_(d[r][0]).indexOf('TOTAL') === 0) break;
    const ticker = campo_(d[r], m, 'Ticker');
    if (!ticker) continue;
    out.push({
      data: campo_(d[r], m, 'Data Venda'),
      ticker: String(ticker),
      empresa: campo_(d[r], m, 'Empresa'),
      unidades: num_(campo_(d[r], m, 'Unidades')),
      precoVenda: num_(campo_(d[r], m, 'Preço Venda')),
      valorRecebido: num_(campo_(d[r], m, 'Valor Recebido')),
      precoAtual: num_(campo_(d[r], m, 'Preço Atual')),
      valorSeMantivesse: num_(campo_(d[r], m, 'Valor se Tivesse Mantido')),
      dividendosPerdidos: cDiv >= 0 ? num_(d[r][cDiv]) : null,
      diferenca: num_(campo_(d[r], m, 'Diferença')),
      diferencaPct: num_(campo_(d[r], m, 'Diferença %')),
      veredito: campo_(d[r], m, 'Veredito')
    });
  }
  return out;
}

// ───────────────────────────── Escrita ─────────────────────────────

function lerData_(texto) {
  const t = String(texto || '');
  if (!/^\d{4}-\d{2}-\d{2}$/.test(t)) throw new Error('Data inválida: ' + t);
  const d = Utilities.parseDate(t, fuso_(), 'yyyy-MM-dd');
  if (Utilities.formatDate(d, fuso_(), 'yyyy-MM-dd') !== t) throw new Error('Data inválida: ' + t);
  const amanha = new Date(Date.now() + 36 * 3600 * 1000);
  if (d > amanha) throw new Error('A data não pode ser no futuro');
  return d;
}

function quantidadeNaCarteira_(ticker) {
  const c = lerCarteira_();
  const t = c.tickers.filter(function (x) { return x.ticker === ticker; })[0];
  return t ? { quantidade: t.quantidade, nome: t.nome, classe: t.classe } : null;
}

function registarTransacao_(p) {
  const tipo = p.tipo === 'Compra' || p.tipo === 'Venda' ? p.tipo : null;
  if (!tipo) throw new Error('O tipo tem de ser Compra ou Venda');
  const classe = p.classe === 'Ação' || p.classe === 'ETF' ? p.classe : null;
  if (!classe) throw new Error('A classe tem de ser Ação ou ETF');
  const ticker = String(p.ticker || '').trim().toUpperCase();
  if (!/^[A-Z0-9.:\-]{1,15}$/.test(ticker)) throw new Error('Ticker inválido: ' + p.ticker);
  const unidades = Number(p.unidades);
  const preco = Number(p.preco);
  const comissao = p.comissao === undefined || p.comissao === null || p.comissao === '' ? 0 : Number(p.comissao);
  if (!(unidades > 0)) throw new Error('O número de unidades tem de ser maior que zero');
  if (!(preco > 0)) throw new Error('O preço tem de ser maior que zero');
  if (!(comissao >= 0)) throw new Error('A comissão não pode ser negativa');
  const data = lerData_(p.data);

  const cart = lerCarteira_();
  const naCarteira = cart.tickers.filter(function (x) { return x.ticker === ticker; })[0] || null;
  if (tipo === 'Venda') {
    const tem = naCarteira ? naCarteira.quantidade : 0;
    if (unidades > tem + 1e-9) {
      throw new Error('Só tens ' + tem + ' de ' + ticker + ': não dá para vender ' + unidades);
    }
  }
  let cambio = p.cambio === undefined || p.cambio === null || p.cambio === '' ? null : Number(p.cambio);
  if (cambio === null) cambio = cart.cambio.usdEur;
  if (!(cambio > 0.3 && cambio < 3)) throw new Error('Câmbio USD/EUR inválido: ' + p.cambio);

  const sh = folha_('Transações');
  const b = blocoTransacoes_(sh);
  const m = b.mapa;
  const nCol = sh.getLastColumn();

  // Primeira linha livre do bloco (sem data nem ticker); se não houver, abre-se uma no fim.
  let linha = -1;
  for (let r = b.cab; r < b.fim; r++) {
    const l = b.dados[r];
    if (l[m.Ticker] === '' && l[m.Data] === '') { linha = r + 1; break; }
  }
  if (linha < 0) {
    // Insere dentro do bloco, para as fórmulas com intervalos fixos (até à última linha) crescerem,
    // e mantém a ordem: a última transação desce uma linha e a nova fica no fim.
    sh.insertRowBefore(b.fim);
    sh.getRange(b.fim + 1, 1, 1, nCol).copyTo(sh.getRange(b.fim, 1, 1, nCol));
    linha = b.fim + 1;
  }

  const escrever = function (nome, valor) {
    const c = m[norm_(nome)];
    if (c === undefined) throw new Error('Não encontrei a coluna "' + nome + '" em Transações');
    sh.getRange(linha, c + 1).setValue(valor);
  };
  escrever('Data', data);
  escrever('Tipo', tipo);
  escrever('Classe', classe);
  escrever('Ticker', ticker);
  escrever('Nº Unidades', unidades);
  escrever('Preço Unitário', preco);
  escrever('Câmbio USD/EUR', cambio);
  escrever('Comissão', comissao);
  SpreadsheetApp.flush();

  const depois = quantidadeNaCarteira_(ticker);
  const moeda = classe === 'Ação' ? '$' : '€';
  let msg = (tipo === 'Compra' ? 'Compra' : 'Venda') + ' registada na linha ' + linha + ' de Transações: ' +
    fmt_(unidades) + ' ' + ticker + ' a ' + fmt_(preco) + ' ' + moeda + '.';
  let aviso = null;
  if (!naCarteira) {
    aviso = ticker + ' ainda não está na tab Carteira. Junta-o lá (e na Avaliação e Zonas) para entrar nos totais.';
  } else if (depois) {
    msg += ' Agora tens ' + fmt_(depois.quantidade) + '.';
  }
  return { mensagem: msg, aviso: aviso, linha: linha };
}

function registarDividendo_(p) {
  const ticker = String(p.ticker || '').trim().toUpperCase();
  if (!/^[A-Z0-9.:\-]{1,15}$/.test(ticker)) throw new Error('Ticker inválido: ' + p.ticker);
  const valor = Number(p.valor);
  if (!(valor > 0)) throw new Error('O valor tem de ser maior que zero');
  const moeda = p.moeda || 'USD';
  const data = lerData_(p.data);
  const ano = Number(Utilities.formatDate(data, fuso_(), 'yyyy'));
  const mes = Number(Utilities.formatDate(data, fuso_(), 'M'));

  const cart = lerCarteira_();
  let usd;
  if (moeda === 'USD') usd = valor;
  else if (moeda === 'EUR') usd = valor / cart.cambio.usdEur;
  else if (moeda === 'GBP') usd = valor * cart.cambio.gbpUsd;
  else throw new Error('Moeda não suportada: ' + moeda);
  if (!(usd > 0) || !isFinite(usd)) throw new Error('Não consegui converter o valor para dólares');
  usd = Math.round(usd * 100) / 100;

  const sh = folha_('Dividendos Mensais');
  let tab = tabelaDoAno_(sh, ano);
  if (!tab) throw new Error('Não há a tabela "DIVIDENDOS RECEBIDOS EM ' + ano + '" em Dividendos Mensais');

  let alvo = tab.dados.filter(function (l) { return l.ticker.toUpperCase() === ticker; })[0];
  let novaLinha = false;
  if (!alvo) {
    // Linha nova dentro da tabela (antes da última), para os totais e as referências crescerem sozinhos.
    if (!tab.dados.length) throw new Error('A tabela de ' + ano + ' não tem linhas');
    const ultima = tab.dados[tab.dados.length - 1].linha;
    sh.insertRowBefore(ultima);
    sh.getRange(ultima + 1, 1, 1, 15).copyTo(sh.getRange(ultima, 1, 1, 15), { formatOnly: true });
    const info = cart.tickers.filter(function (x) { return x.ticker === ticker; })[0];
    sh.getRange(ultima, 1, 1, 2).setValues([[ticker, info ? info.nome : ticker]]);
    sh.getRange(ultima, 15).setFormula('=SUM(C' + ultima + ':N' + ultima + ')');
    novaLinha = true;
    alvo = { linha: ultima };
  }
  const celula = sh.getRange(alvo.linha, 2 + mes);
  if (celula.getFormula()) throw new Error('A célula de ' + MESES[mes - 1] + ' de ' + ticker + ' tem uma fórmula: regista-o na folha');
  const antes = num_(celula.getValue()) || 0;
  const depois = Math.round((antes + usd) * 100) / 100;
  celula.setValue(depois);
  const quando = Utilities.formatDate(new Date(), fuso_(), 'dd/MM/yyyy');
  const extra = moeda === 'USD' ? '' : ' (' + fmt_(valor) + ' ' + moeda + ')';
  const nota = celula.getNote();
  celula.setNote((nota ? nota + '\n' : '') + 'App ' + quando + ': +' + fmt_(usd) + ' $' + extra);
  SpreadsheetApp.flush();

  let msg = 'Dividendo de ' + ticker + ' registado em ' + MESES[mes - 1] + ' de ' + ano + ': +' + fmt_(usd) + ' $';
  if (antes > 0) msg += ' (o mês fica com ' + fmt_(depois) + ' $)';
  msg += '.';
  return {
    mensagem: msg,
    aviso: novaLinha ? ticker + ' não tinha linha na tabela de ' + ano + ': criei-a.' : null
  };
}

/**
 * Grava o património (net worth) de um mês na coluna Net Worth (€) da tab Evolução Patrimonial, na
 * linha desse mês — o que se fazia à mão a partir do "Preenchimento rápido". Não mexe em células com
 * fórmulas nem em meses que ainda não chegaram; deixa uma nota na célula.
 */
function registarPatrimonio_(p) {
  const mes = String(p.mes || '');
  if (!/^\d{4}-(0[1-9]|1[0-2])$/.test(mes)) throw new Error('Mês inválido: ' + p.mes);
  const valor = Math.round(Number(p.valor) * 100) / 100;
  if (!(valor > 0) || !(valor < 1e9)) throw new Error('O valor tem de ser maior que zero');
  const nome = MESES[Number(mes.slice(5, 7)) - 1].toLowerCase() + ' de ' + mes.slice(0, 4);
  if (mes > Utilities.formatDate(new Date(), fuso_(), 'yyyy-MM')) throw new Error('Ainda não chegou ' + nome + '.');

  const sh = folha_('Evolução Patrimonial');
  const d = grelha_(sh, 400).valores;
  const h = acharLinha_(d, ['Mês', 'Portefólio ($)', 'Investido ($)']);
  if (h < 0) throw new Error('Não encontrei a tabela EVOLUÇÃO MENSAL em Evolução Patrimonial');
  const m = indice_(d[h]);
  const cMes = m[norm_('Mês')];
  const cValor = m[norm_('Net Worth (€)')];
  if (cValor === undefined) throw new Error('Não encontrei a coluna "Net Worth (€)" em Evolução Patrimonial');
  let linha = -1;
  for (let r = h + 1; r < d.length; r++) {
    const data = d[r][cMes];
    if (!(data instanceof Date)) break;
    if (Utilities.formatDate(data, fuso_(), 'yyyy-MM') === mes) { linha = r + 1; break; }
  }
  if (linha < 0) throw new Error('Não encontrei a linha de ' + nome + ' em Evolução Patrimonial');

  const celula = sh.getRange(linha, cValor + 1);
  if (celula.getFormula()) throw new Error('O Net Worth de ' + nome + ' tem uma fórmula: muda-o na folha');
  const antes = num_(celula.getValue());
  celula.setValue(valor);
  const quando = Utilities.formatDate(new Date(), fuso_(), 'dd/MM/yyyy');
  const nota = celula.getNote();
  celula.setNote((nota ? nota + '\n' : '') + 'App ' + quando + ': ' + eur_(valor) + (antes !== null ? ' (antes ' + eur_(antes) + ')' : ''));
  SpreadsheetApp.flush();

  let msg = 'Património de ' + nome + ' gravado na folha: ' + eur_(valor) + '.';
  if (antes !== null && antes !== valor) msg += ' Antes: ' + eur_(antes) + '.';
  return { mensagem: msg, aviso: null, linha: linha };
}

// ───────────────────────── Saldos e fecho do mês (ponte v12) ─────────────────────────

/** As duas tabelas da tab Investimentos com saldos à mão: a principal e a da conta repartida por categorias. */
const TABELAS_SALDOS = [
  { nome: 'Classe', investido: 'Investido (EUR)', valor: 'Valor Atual (EUR)', taxa: 'Yield Anual (%)' },
  { nome: 'Categoria', investido: 'Investido (€)', valor: 'Valor Atual (€)', taxa: 'Taxa anual' }
];

/**
 * Cada linha de saldos, com o que se pode editar: só as células sem fórmula. Quando o valor atual é uma fórmula que copia
 * o investido da mesma linha (contas à ordem), há um saldo só: "ligado". O grupo é o título da tabela repartida.
 */
function linhasSaldos_() {
  const sh = folha_('Investimentos');
  const n = Math.min(sh.getLastRow(), 200);
  const rg = sh.getRange(1, 1, n, sh.getLastColumn());
  const d = rg.getValues();
  const f = rg.getFormulas();
  const out = [];
  TABELAS_SALDOS.forEach(function (t, i) {
    const h = acharLinha_(d, [t.nome, t.investido, t.valor]);
    if (h < 0) return;
    const m = indice_(d[h]);
    const cN = m[t.nome], cI = m[t.investido], cV = m[t.valor], cT = m[t.taxa];
    let grupo = null;
    if (i > 0) {
      for (let r = h - 1; r >= Math.max(0, h - 4) && !grupo; r--) {
        const titulo = norm_(d[r][0]);
        if (titulo && titulo === titulo.toUpperCase()) grupo = titulo.split(' — ')[0];
      }
      grupo = grupo || t.nome;
    }
    for (let r = h + 1; r < d.length; r++) {
      const nome = norm_(d[r][cN]);
      if (!nome || /^(SUB)?TOTAL/.test(nome.toUpperCase())) break;
      const valor = num_(d[r][cV]);
      if (valor === null) continue;
      const copia = new RegExp('^=\\$?' + letraColuna_(cI) + '\\$?' + (r + 1) + '$').test(f[r][cV]);
      const investidoLivre = !f[r][cI];
      out.push({
        sh: sh, linha: r + 1, cInvestido: cI + 1, cValor: cV + 1, cTaxa: cT === undefined ? null : cT + 1,
        grupo: grupo, nome: nome, valorEur: valor, investidoEur: num_(d[r][cI]),
        taxa: cT === undefined ? null : num_(d[r][cT]),
        valorEditavel: !f[r][cV] || (copia && investidoLivre),
        ligado: copia,
        investidoEditavel: investidoLivre && !copia,
        taxaEditavel: cT !== undefined && !f[r][cT]
      });
    }
  });
  return out;
}

function letraColuna_(c) {
  let s = '';
  for (let n = c + 1; n > 0; n = Math.floor((n - 1) / 26)) s = String.fromCharCode(65 + (n - 1) % 26) + s;
  return s;
}

function lerSaldos_() {
  return linhasSaldos_().map(function (l) {
    return {
      grupo: l.grupo, nome: l.nome, valorEur: l.valorEur, investidoEur: l.investidoEur, taxa: l.taxa,
      valorEditavel: l.valorEditavel, ligado: l.ligado, investidoEditavel: l.investidoEditavel, taxaEditavel: l.taxaEditavel
    };
  });
}

/**
 * Escreve as alterações aos saldos: [{ grupo, nome, campo: 'valor' | 'investido' | 'taxa', antes, depois }]. Confirma tudo
 * antes de escrever alguma coisa: a linha existe, não é fórmula e ainda tem o valor que a app mostrava.
 */
function aplicarSaldos_(alteracoes) {
  if (!alteracoes || !alteracoes.length) return 0;
  const linhas = linhasSaldos_();
  const porEscrever = [];
  alteracoes.forEach(function (a) {
    const nome = norm_(a.nome);
    const grupo = a.grupo || null;
    const iguais = linhas.filter(function (l) { return l.nome === nome && l.grupo === grupo; });
    if (iguais.length !== 1) throw new Error('Não encontrei "' + nome + '" na tab Investimentos. Atualiza os dados e tenta outra vez.');
    const l = iguais[0];
    const taxa = a.campo === 'taxa';
    const depois = typeof a.depois === 'number' ? Math.round(a.depois * (taxa ? 1e6 : 100)) / (taxa ? 1e6 : 100) : NaN;
    if (!isFinite(depois) || depois < 0 || depois >= (taxa ? 1 : 1e9)) throw new Error('Valor inválido em "' + nome + '"');
    let editavel, coluna, agora;
    if (a.campo === 'valor') { editavel = l.valorEditavel; coluna = l.ligado ? l.cInvestido : l.cValor; agora = l.valorEur; }
    else if (a.campo === 'investido') { editavel = l.investidoEditavel; coluna = l.cInvestido; agora = l.investidoEur; }
    else if (taxa) { editavel = l.taxaEditavel; coluna = l.cTaxa; agora = l.taxa; }
    else throw new Error('Campo desconhecido: ' + a.campo);
    if (!editavel) throw new Error('"' + nome + '" tem uma fórmula: muda-o na folha');
    const folga = taxa ? 0.00005 : 0.006;
    if (agora !== null && Math.abs(agora - depois) < folga / 10) return;
    if (typeof a.antes === 'number' && Math.abs((agora || 0) - a.antes) > folga) {
      throw new Error('"' + nome + '" mudou na folha entretanto (' + (taxa ? fmt_(agora * 100) + '%' : eur_(agora || 0)) +
        '). Não gravei nada: atualiza os dados e tenta outra vez.');
    }
    porEscrever.push({ celula: l.sh.getRange(l.linha, coluna), depois: depois, agora: agora, taxa: taxa });
  });
  const quando = Utilities.formatDate(new Date(), fuso_(), 'dd/MM/yyyy');
  porEscrever.forEach(function (e) {
    e.celula.setValue(e.depois);
    const texto = function (x) { return x === null ? 'vazio' : (e.taxa ? fmt_(x * 100) + '%' : eur_(x)); };
    // Fica a nota que já lá estava e só as últimas 6 alterações da app, para não crescer sem fim.
    const antigas = String(e.celula.getNote() || '').split('\n').filter(function (x) { return x !== ''; });
    const daApp = antigas.filter(function (x) { return x.indexOf('App ') === 0; }).slice(-5);
    const outras = antigas.filter(function (x) { return x.indexOf('App ') !== 0; });
    e.celula.setNote(outras.concat(daApp, ['App ' + quando + ': ' + texto(e.depois) + ' (antes ' + texto(e.agora) + ')']).join('\n'));
  });
  SpreadsheetApp.flush();
  return porEscrever.length;
}

function contarSaldos_(n) {
  return n === 1 ? '1 valor gravado' : n + ' valores gravados';
}

/** Só os saldos, sem fechar o mês. */
function gravarSaldos_(p) {
  const n = aplicarSaldos_(p.alteracoes);
  return { mensagem: n ? contarSaldos_(n) + ' na tab Investimentos.' : 'Não havia nada para mudar.', aviso: null };
}

/**
 * Fecha o mês: grava os saldos e, com eles, o Net Worth (€) do mês; e o Portefólio ($) e o S&P500 ($), que a folha pedia
 * para colar à mão. Só o mês corrente ou o anterior. O Portefólio e o S&P 500 usam os preços de agora, por isso no mês
 * anterior só se gravam até ao dia 5 e se ainda estiverem vazios. Fechar outra vez o mês corrente substitui o fecho.
 */
function fecharMes_(p) {
  const mes = String(p.mes || '');
  if (!/^\d{4}-(0[1-9]|1[0-2])$/.test(mes)) throw new Error('Mês inválido: ' + p.mes);
  const hoje = hojeIso_();
  const corrente = hoje.slice(0, 7);
  const ano = Number(mes.slice(0, 4)), nMes = Number(mes.slice(5, 7));
  const seguinte = nMes === 12 ? (ano + 1) + '-01' : ano + '-' + ('0' + (nMes + 1)).slice(-2);
  if (mes !== corrente && seguinte !== corrente) throw new Error('Só dá para fechar o mês corrente ou o anterior.');
  const eCorrente = mes === corrente;
  const dia = Number(hoje.slice(8, 10));
  // Antes de escrever: a linha do mês tem de existir e o Net Worth não pode ser uma fórmula.
  celulaDoMes_(mes, 'Net Worth (€)', true);

  const n = aplicarSaldos_(p.alteracoes);
  const total = lerPatrimonio_().totalEur;
  if (!(total > 0)) throw new Error((n ? 'Os saldos ficaram gravados, mas' : 'Não fechei:') + ' o total do património não tem um número (preços por carregar?). Tenta outra vez.');
  const r = registarPatrimonio_({ mes: mes, valor: total });

  const extras = [];
  const avisos = [];
  try { guardarFecho_(mes); }
  catch (err) { avisos.push('Detalhe por tipo de ativo: ' + String((err && err.message) || err)); }
  if (eCorrente || dia <= 5) {
    const agora = valoresDeAgora_();
    [['Portefólio ($)', agora.portefolioUsd], ['S&P500 ($)', agora.spyUsd]].forEach(function (x) {
      if (!(x[1] > 0)) { avisos.push('Não consegui ler o ' + x[0] + ' de agora.'); return; }
      if (escreverFecho_(celulaDoMes_(mes, x[0], false), Math.round(x[1] * 100) / 100, eCorrente)) extras.push(x[0]);
    });
    if (nMes === 12) {
      try { if (fecharAno_(ano, eCorrente)) extras.push('câmbio e fechos do ano'); }
      catch (err) { avisos.push('Valores de fim de ano: ' + String((err && err.message) || err)); }
    }
  } else {
    avisos.push('O Portefólio ($) e o S&P500 ($) só se gravam até ao dia 5, porque usam os preços de hoje.');
  }
  SpreadsheetApp.flush();
  const nome = MESES[nMes - 1] + ' de ' + ano;
  let msg = nome + ' fechado: ' + eur_(total) + '.';
  if (n) msg += ' ' + contarSaldos_(n) + '.';
  if (extras.length) msg += ' Também gravei: ' + extras.join(', ') + '.';
  if (eCorrente) {
    const faltam = new Date(ano, nMes, 0).getDate() - dia;
    if (faltam > 0) avisos.push('Faltam ' + faltam + (faltam === 1 ? ' dia' : ' dias') + ' para o fim do mês: podes fechar outra vez até lá.');
  }
  return { mensagem: msg, aviso: avisos.length ? avisos.join(' ') : null, linha: r.linha };
}

const TAB_FECHOS = 'Fechos do Mês';
const COLUNAS_FECHOS = ['Mês', 'Tipo de ativo', 'Valor (€)', 'Investido (€)', 'Fechado a'];

/** Guarda quanto havia em cada tipo de ativo; fechar o mesmo mês outra vez substitui as linhas dele. */
function guardarFecho_(mes) {
  const tipos = lerPatrimonioPorTipo_().tipos;
  if (!tipos.length) throw new Error('a tabela por tipo de ativo está vazia');
  const ss = SpreadsheetApp.getActive();
  let sh = ss.getSheetByName(TAB_FECHOS);
  if (!sh) {
    sh = ss.insertSheet(TAB_FECHOS, ss.getSheets().length);
    sh.getRange(1, 1, 1, COLUNAS_FECHOS.length).setValues([COLUNAS_FECHOS]).setFontWeight('bold');
    sh.setFrozenRows(1);
    sh.getRange('A:A').setNumberFormat('@');
    sh.getRange('C:D').setNumberFormat('#,##0.00');
  }
  const n = sh.getLastRow();
  const antigas = n > 1 ? sh.getRange(2, 1, n - 1, COLUNAS_FECHOS.length).getValues() : [];
  const outras = antigas.filter(function (l) { return mesDoFecho_(l[0]) !== mes && l[1] !== ''; });
  const agora = Utilities.formatDate(new Date(), fuso_(), 'dd/MM/yyyy HH:mm');
  const novas = tipos.map(function (x) { return [mes, x.tipo, x.valorEur, x.investidoEur === null ? '' : x.investidoEur, agora]; });
  const todas = outras.concat(novas);
  sh.getRange(2, 1, todas.length, COLUNAS_FECHOS.length).setValues(todas);
  // Se este fecho tem menos linhas do que o que substituiu, limpa o que sobrou no fim.
  if (antigas.length > todas.length) sh.getRange(2 + todas.length, 1, antigas.length - todas.length, COLUNAS_FECHOS.length).clearContent();
}

/** O mês escrito como texto ("2026-12") ou, se a folha o tiver passado a data, a data. */
function mesDoFecho_(x) {
  return x instanceof Date ? Utilities.formatDate(x, fuso_(), 'yyyy-MM') : norm_(x);
}

function lerFechos_() {
  const sh = SpreadsheetApp.getActive().getSheetByName(TAB_FECHOS);
  if (!sh || sh.getLastRow() < 2) return [];
  const porMes = {};
  sh.getRange(2, 1, sh.getLastRow() - 1, COLUNAS_FECHOS.length).getValues().forEach(function (l) {
    const mes = mesDoFecho_(l[0]);
    const valor = num_(l[2]);
    if (!/^\d{4}-\d{2}$/.test(mes) || valor === null || !norm_(l[1])) return;
    (porMes[mes] = porMes[mes] || []).push({ tipo: norm_(l[1]), valorEur: valor, investidoEur: num_(l[3]) });
  });
  return Object.keys(porMes).sort().map(function (m) { return { mes: m, tipos: porMes[m] }; });
}

/** A célula de uma coluna da tabela EVOLUÇÃO MENSAL na linha do mês. */
function celulaDoMes_(mes, coluna, semFormula) {
  const sh = folha_('Evolução Patrimonial');
  const d = grelha_(sh, 400).valores;
  const h = acharLinha_(d, ['Mês', 'Portefólio ($)', 'Investido ($)']);
  if (h < 0) throw new Error('Não encontrei a tabela EVOLUÇÃO MENSAL em Evolução Patrimonial');
  const m = indice_(d[h]);
  const c = m[norm_(coluna)];
  if (c === undefined) throw new Error('Não encontrei a coluna "' + coluna + '" em Evolução Patrimonial');
  for (let r = h + 1; r < d.length; r++) {
    const data = d[r][m[norm_('Mês')]];
    if (!(data instanceof Date)) break;
    if (Utilities.formatDate(data, fuso_(), 'yyyy-MM') !== mes) continue;
    const celula = sh.getRange(r + 1, c + 1);
    if (semFormula && celula.getFormula()) throw new Error('A célula ' + coluna + ' desse mês tem uma fórmula: muda-a na folha');
    return celula;
  }
  throw new Error('Não encontrei a linha de ' + mes + ' em Evolução Patrimonial');
}

const MARCA_FECHO = 'Fecho pela app';

/** Escreve um valor de fecho se a célula estiver vazia ou com a fórmula ao vivo; o de um fecho anterior só no mês corrente. */
function escreverFecho_(celula, valor, eCorrente) {
  const vazia = !!celula.getFormula() || celula.getValue() === '';
  const nota = String(celula.getNote() || '');
  if (!vazia && !(eCorrente && nota.indexOf(MARCA_FECHO) >= 0)) return false;
  celula.setValue(valor);
  const outras = nota.split('\n').filter(function (x) { return x !== '' && x.indexOf(MARCA_FECHO) !== 0; });
  celula.setNote(outras.concat([MARCA_FECHO + ' a ' + Utilities.formatDate(new Date(), fuso_(), 'dd/MM/yyyy') + ', com os preços desse dia']).join('\n'));
  return true;
}

/** Ações + ETFs e o mesmo dinheiro no SPY, em dólares, das linhas de preenchimento rápido. */
function valoresDeAgora_() {
  const d = grelha_(folha_('Evolução Patrimonial'), 40).valores;
  const out = { portefolioUsd: null, spyUsd: null };
  d.forEach(function (l) {
    l.forEach(function (x, c) {
      const t = norm_(x);
      if (t.indexOf('Total Ações + ETFs Atual') === 0) out.portefolioUsd = num_(primeiroNumero_(l, c + 1));
      if (t.indexOf('SPY Equiv.') === 0) out.spyUsd = num_(primeiroNumero_(l, c + 1));
    });
  });
  return out;
}

/** Em dezembro: o câmbio e os fechos do SPY e do VWRA na linha do ano, a base da comparação do ano seguinte. */
function fecharAno_(ano, eCorrente) {
  const t = grelha_(folha_('Transações'), 6).valores;
  const preco = function (rotulo) {
    for (let r = 0; r < t.length; r++) for (let c = 0; c < t[r].length; c++) if (rotulo.test(norm_(t[r][c]))) return num_(t[r][c + 1]);
    return null;
  };
  const cambio = lerCarteira_().cambio.usdEur;
  const spy = preco(/^Preço Atual SPY/);
  const mundoEur = preco(/^Preço Atual VW.* \(€\)$/);
  if (!(cambio > 0) || !(spy > 0) || !(mundoEur > 0)) throw new Error('faltam preços de agora');
  const sh = folha_('Evolução Patrimonial');
  const d = grelha_(sh, 400).valores;
  const cols = ['€ por $ (BCE)', 'SPY: fecho ($)', 'VWRA: fecho ($)'];
  const h = acharLinha_(d, ['Ano'].concat(cols));
  if (h < 0) throw new Error('não encontrei a tabela dos valores de base');
  const m = indice_(d[h]);
  for (let r = h + 1; r < d.length && norm_(d[r][m['Ano']]) !== ''; r++) {
    if (Number(d[r][m['Ano']]) !== ano) continue;
    const valores = [Math.round(cambio * 1e6) / 1e6, spy, Math.round(mundoEur / cambio * 100) / 100];
    return cols.map(function (c, i) {
      return escreverFecho_(sh.getRange(r + 1, m[norm_(c)] + 1), valores[i], eCorrente);
    }).some(function (x) { return x; });
  }
  throw new Error('não encontrei a linha de ' + ano);
}

/** 12345.6 → "12 345,60 €". */
function eur_(n) {
  const partes = fmt_(n).split(',');
  return partes[0].replace(/\B(?=(\d{3})+(?!\d))/g, ' ') + (partes[1] ? ',' + partes[1] : '') + ' €';
}

function fmt_(n) {
  const r = Math.round(Number(n) * 100) / 100;
  let s = String(r);
  if (s.indexOf('.') >= 0) {
    const partes = s.split('.');
    s = partes[0] + ',' + (partes[1].length === 1 ? partes[1] + '0' : partes[1]);
  }
  return s;
}

/** Para testar no editor: Executar > testarPonte (mostra o resumo nos registos). */
function testarPonte() {
  const d = lerTudo_();
  Logger.log('Posições: %s · ETFs: %s · Watchlist: %s · Regras: %s · Indicadores: %s',
    d.posicoes.length, d.etfs.length, d.watchlist.length, d.regras.length, d.indicadores.length);
  Logger.log(JSON.stringify(d).slice(0, 2000));
}
