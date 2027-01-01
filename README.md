# Carteira

App Android pessoal para ver a carteira e registar compras, vendas e dividendos a partir do telemóvel.
A folha Google "Portefolio Principal Melhorado" continua a fazer todas as contas: a app só mostra o que
a folha calcula e escreve lá o que registas.

## Como funciona

```
App Android  ⇄  ponte (Apps Script, na folha)  ⇄  folha Google
```

- **Ponte** (`ponte/Codigo.gs`, versão 13): aplicação Web do Google Apps Script, publicada a partir da folha.
  `GET ?acao=dados` devolve a carteira em JSON (com a evolução mensal, o plano do património até 2030 —
  reforço e taxas assumidos e as metas de referência, base e alargada de cada mês —, os objetivos, o
  património, a comparação com o S&P 500 e os setores; e, desde a versão 4, todas as compras e vendas da tab
  Transações, os dividendos por empresa da tab Dividendos Anuais e a tab Vendas; e, desde a versão 5, o preço
  do S&P 500 (VUAA e SPY) em cada compra e venda, os dividendos de cada empresa mês a mês e o câmbio de cada
  mês; e, desde a versão 6, a rentabilidade de cada mês da carteira e do S&P 500 da tab Evolução
  Patrimonial; e, desde a versão 7, o património por tipo de ativo da tab Investimentos, com as contas que têm
  várias coisas — cripto, ETFs, ações e dinheiro na mesma corretora — repartidas; e, desde a versão 8, as ações
  sozinhas mês a mês da tab Ações Histórico e a alocação ideal do património da tab Investimentos, com a reserva e
  o teste de queda; e, desde a versão 9, a linha toda de cada empresa da Watchlist — números de 5 anos, moat,
  porquê, «Comprar quando» e camada mantida —, os limites de Core A e Core B da tab Regras
  da Carteira (secção 1) e, em cada posição, a validação das camadas da mesma tab (secção 4: números de 5 anos,
  camada pelos números e atribuída, revisões seguidas a falhar e notas); e, desde a versão 10, a rentabilidade de
  cada ano da tab Evolução Patrimonial — a carteira (sem o dinheiro que entrou ou saiu), o S&P 500 e o mundo com
  dividendos e a taxa sem risco, em dólares e em euros, e desde set/2022 por ano e acumulado); `GET ?acao=alertas`
  devolve só preços e sinais,
  para os alertas; `POST` regista uma transação (tab Transações), um dividendo (tab Dividendos Mensais) ou o
  património de um mês (coluna Net Worth (€) da tab Evolução Patrimonial).
  Todos os pedidos levam uma chave secreta. Se uma tab mudar de forma, a resposta traz o resto e um aviso.
  A Google não deixa ler o GOOGLEFINANCE histórico fora do browser (dá #N/A), por isso as colunas «Preço SPY
  na Data», «Preço VUAA na Data» e «Preço VWCE na Data» da tab Transações estão em valores (a do VWCE desde a versão 13); a ponte guarda o preço de cada dia
  (nas propriedades do script) e, a partir do dia seguinte, passa a valor o preço das transações novas. Pela
  mesma razão, os meses fechados da tab Ações Histórico (o valor só das ações no fim de cada mês, reconstruído
  com os fechos do GOOGLEFINANCE) só contam em valor: passam-se a valor uma vez, no computador (copiar e colar
  só os valores, com a «Diferença» do fim da tab perto de 0%), e depois a ponte guarda o valor das ações de cada
  dia (o total da Carteira, ao vivo) e fixa cada fim de mês com o dos últimos 7 dias do mês, depois da última
  compra ou venda de ações desse mês.
- **App** (Kotlin + Jetpack Compose): cinco separadores, cada um com uma pergunta. **Hoje** (o que faço hoje?):
  o património, o dia e o mês, as ações hoje (quanto valem, quanto mexeram, o S&P 500 no mesmo dia e, num
  toque, o valor e o dia de cada uma — `dados/DiaDasAcoes.kt`; o S&P 500 vem da célula por baixo do título
  «S&P 500 hoje (%)» da Dashboard, que a ponte já manda nos indicadores), «Fazer agora» (o reforço do mês, o património por gravar, quem paga dividendos
  este mês e o que as regras pedem), os sinais de compra e as partes da carteira contra o S&P 500. **Carteira**
  (o que tenho?): as ações e os ETFs no topo e as posições em Lista, Pesos, Camadas ou Lucro. **Desempenho** (como
  estou a ir?): só as ações, só os ETFs e a carteira toda. **Património** (quanto tenho?): o total e quanto rende
  por dia, por mês e por ano, o total mês a mês face ao plano da folha (e quanto mudou cada mês), o registo do mês, os marcos, o ano a ano,
  a composição, a alocação ideal face à de hoje (com a reserva contra o mínimo e a queda num crash como o de 2008
  contra a que aceitas, da tab Investimentos), os rendimentos e quanto a carteira rendeu em cada ano. **Mais**:
  Objetivos (onde me situo: a carteira por
  ano desde set/2022 contra o S&P 500, o mundo e a taxa sem risco, os objetivos da folha, cada ano lado a lado, a
  diferença de cada ano e quanto valem 100 investidos no início, em euros ou em dólares — `dados/Objetivos.kt`;
  precisa da ponte 10), Dividendos, Vendas (as mesmas do Desempenho),
  Watchlist (com procura no topo: pelo ticker, com ou sem a bolsa, pelo nome ou pelo setor, sem acentos e com
  letras trocadas se nada bater à letra; se a empresa não está na watchlist mas é uma posição, diz que está na
  carteira — `dados/Procura.kt`; com uma estrela em cada empresa, na lista e nos detalhes, para guardar favoritos,
  que ficam no telemóvel (as ★ da coluna «Seguir» da folha entram sozinhas, ponte v11 — `dados/Favoritos.kt`), e o filtro «★ Favoritos» para ver só esses; e, em cada empresa, «Ver detalhes e
  checklist»: cada critério de Core A e de Core
  B com o valor e onde passa ou falha, o porquê do limite ao tocar, e no fim a classificação, com as mesmas contas
  da coluna Camada potencial da folha (`dados/ChecklistCamadas.kt`, incluindo a exceção do goodwill e a camada
  mantida pela regra 14), mais o preço face ao valor justo e o intervalo de 52 semanas; a checklist precisa da ponte 9), Regras (todas as verificações da tab Regras da Carteira), Alertas e
  Definições. No detalhe de cada posição há a mesma checklist, da secção 4 das Regras, com a camada pelos números
  ao lado da atribuída (a que conta, que só muda com 2 revisões seguidas e desce uma camada de cada vez — regra 9), o
  que isso quer dizer (a vigiar e sem compras, desce, sobe) e as notas e a perspetiva da folha. O «+» da barra de
  cima (no Hoje e na Carteira) regista uma compra ou venda, um dividendo ou o património do mês. Cada posição
  mostra os preços de comprar e vender que contam para a sua camada (as regras do Sinal da folha): na lista
  («compra ≤ … · vende ≥ …») e no detalhe, com uma régua do preço de hoje face a esses preços. As saídas, as
  residuais e as apostas não compram, mas também mostram os preços da avaliação (a zona de compra apagada, manter,
  reduzir e vender), para se ver em que zona estão. Cada posição
  mostra também a rentabilidade total desde a primeira compra (valor de hoje + vendas + dividendos − compras,
  com comissões; em euros com o câmbio de cada transação e em dólares sem o câmbio). O ganho da lista e do cartão
  «A tua posição» é só o preço; nas posições que já receberam dividendos, a lista mostra por baixo «c/ div.» e o
  cartão as linhas «Ganho + dividendos» (o ganho das que tens mais os dividendos brutos) e, se já vendeste, «Lucro
  total (com vendas e dividendos)» — o lucro real, igual ao Lucro total —, e a ordem «Ganho c/ div.» ordena
  por ele. O ecrã Vendas (no Desempenho e no Mais) tem uma procura por ticker ou nome (sem acentos, filtra as
  vendas, as posições fechadas e a opção «De borla») e lista as vendas com uma linha por empresa (sem repetidos: as vendas do mesmo ticker juntam-se, com as unidades e o preço
  médio; «Ver as N vendas» mostra cada uma), separadas por «se as tivesses mantido, hoje davam lucro» ou
  «continuavam em prejuízo». Cada empresa mostra lado a lado o custo (FIFO, como no IRS), por quanto vendeste (e a
  mais-valia) e quanto valeriam hoje (em euros ao câmbio de hoje, com os preços da tab Vendas), e o selo «vendeste
  bem / quase igual / devias ter mantido» compara as duas últimas em euros. Seguem-se as mais-valias por ano e as posições
  fechadas.
  Só a título informativo, a opção «De borla» desse ecrã (e uma linha no detalhe) mostra que posições já se
  pagaram com o lucro — as mais-valias das vendas e os dividendos pagam o que custaram as ações que ainda tens
  (o custo das ações vendidas é só o teu dinheiro a voltar e não conta) — e quanto falta às outras; ao tocar
  numa posição, mostra de onde vem esse lucro (cada venda e os dividendos de cada ano) e o que ele tem de pagar
  (cada compra que ainda tens). Não entra nas regras de comprar e vender.
  O **Desempenho** (`dados/Desempenho.kt`) faz as contas do detalhe de cada posição só com as ações (as tuas
  escolhas), só com os ETFs e com a carteira toda: o valor, o lucro desde a primeira compra, a TIR e a diferença
  para o mesmo dinheiro no S&P 500 (VUAA) e no mundo (VWCE, da tab Validação S&P 500), em euros; de onde vem a
  diferença, por camada (as vendidas juntas; toca numa camada para ver as posições); as ações que tens mais à
  frente e mais atrás; e as obrigações contra o dinheiro sem risco (os certificados e depósitos da tab
  Investimentos, pelo que rendem hoje), porque estão lá para amortecer as quedas e não para bater o S&P 500. Os
  dividendos que a folha não liga a nenhuma empresa contam nas ações, como na tab Validação S&P 500, por isso a
  diferença da carteira para o VUAA é a da folha. Nas ações, com a ponte v8, também as ações sozinhas mês a mês
  face ao S&P 500 (YTD, 1A, 3A, Tudo) e o risco delas ao lado do da carteira (a maior queda, a volatilidade e o
  beta); enquanto houver meses por passar a valor na folha (ou se parecerem colados com os preços de compra), o
  cartão diz como os fixar. Na carteira toda, também o mês a mês face ao S&P 500, o risco, os objetivos e os
  últimos movimentos.
  O gráfico mês a mês do Desempenho tem a opção YTD, como no Google Finance: este ano a partir de 0%
  no fim de dezembro, mês a mês, sem contar o dinheiro que entrou ou saiu (a rentabilidade de cada mês da
  folha, encadeada, como a tabela por ano dela; em dólares e sem dividendos).
  Com a ponte v5, o detalhe compara cada posição com o mesmo dinheiro no S&P 500 (VUAA) nas mesmas datas —
  como a tab Validação S&P 500, mas ação a ação — e mostra a rentabilidade por ano (TIR, só quando o dinheiro
  está lá, em média, há mais de um ano); o ecrã «Contra o S&P 500» (atalho no Desempenho) põe todas lado a
  lado. O simulador de venda do detalhe (o penúltimo cartão) diz o que recebes ao preço de agora, o custo pelo FIFO, a mais-valia
  e o IRS estimado (28% do saldo do ano), e começa na sugestão da folha quando ela diz para reduzir.
  No Desempenho, a TIR de cada parte — todas as compras e vendas, os dividendos de cada mês e o valor de hoje,
  em euros — aparece ao lado da TIR do mesmo dinheiro no VUAA.
  O Património tem o total no topo e quatro vistas: Evolução (mês a mês, ano a ano, rentabilidade por ano e o registo do
  mês), Plano (face ao plano e marcos), Ativos (composição, alocação ideal e segurança) e Rendimento. Nesta, o cartão
  «Quanto rende hoje» (`dados/Rendimentos.kt`) diz quanto o património rende por mês, por ano e por dia (primeiro o que fica depois do IRS e, por baixo, o bruto) e separa os dividendos (ações e ETFs), os juros
  (certificados, depósitos e saldos das contas), o P2P e o resto, com o total por mês, em % do património e (com
  IRS) depois dos 28%. A base é a coluna Rendimento Anual da tab Investimentos; os ETFs que lá estão a 0% mas pagam
  distribuições contam pelo que pagaram nos últimos 12 meses. Mostra também os dividendos recebidos nos últimos
  12 meses e no ano.
  Na Evolução, **Rentabilidade da carteira por ano** (`dados/RentabilidadeAnual.kt`), diz quanto as ações e os
  ETFs renderam de 1 de janeiro a 31 de dezembro de cada ano, em euros ou em dólares. A percentagem é a da tabela
  «Rentabilidade ano a ano» da folha (ponte v10): com dividendos e sem contar o dinheiro que entrou ou saiu. Por
  baixo, o ganho em dinheiro: o valor no fim do ano menos o do início, menos os reforços, mais os dividendos (em
  euros, o início e o fim ao câmbio do BCE do fim de cada ano, por isso o ganho inclui o que o dólar mexeu).
  «Só ações» (`dados/SoAcoes.kt`), nos Objetivos e na Rentabilidade por ano, troca a carteira pelas ações sozinhas: o valor
  de cada fim de mês da tab Ações Histórico, sem os ETFs, com os dividendos delas e cada compra ou venda pesada pelos
  dias (Modified Dietz), contra os mesmos índices.
  O cartão **Rendimentos no futuro** (`dados/Projecoes.kt`) projeta o rendimento em dinheiro daqui a 1, 3, 5, 10,
  20 e 30 anos como os simuladores de reforma e as calculadoras de dividendos: Monte Carlo (2 000 percursos de
  mercado, mês a mês, retornos lognormais, semente fixa) com a mediana e o intervalo dos percentis 10 a 90,
  IRS à escolha e valores em euros de hoje (2% de inflação; nominais à escolha). Com os 28% de IRS (taxa
  liberatória, por omissão), os dividendos reinvestem-se líquidos e os valores são o que fica depois do imposto;
  sem IRS, reinvestem-se por inteiro e tudo fica bruto. A escolha fica guardada e vale também para o cartão
  «Quanto rende hoje». O dinheiro novo conta como indo todo para o ETF global de acumulação, que não paga
  dividendos; em «Mudar» pode dividir-se pelas metas das ações (peso alvo × yield).
  Ajusta-se sozinho à tua evolução: parte do património e das taxas de hoje (tab Investimentos), usa o teu
  reforço real (a média dos últimos 12 meses fechados; o do plano à escolha) e a volatilidade da tua carteira
  (Dashboard). A rendibilidade mediana é a do cenário base do plano (linha 3 da tab Evolução Patrimonial), e não a
  do teu passado: o TWR real aparece só para comparar. O que já tens rende a previsão de dividendos do próximo
  ano (tab Dividendos, já sem as vendas do plano); o dinheiro novo rende o que pagam as tuas metas (peso alvo ×
  yield), com o resto no ETF de acumulação, que não paga; certificados, P2P e saldos capitalizam à sua taxa
  (líquida, com IRS), sem reforços. No fim, quanto daria levantar 3,5% a 4% ao ano do património mediano. Num
  ecrã estreito ou com letra grande, a tabela passa a duas linhas por horizonte, para o ano e os intervalos não
  ficarem cortados.
  A Carteira tem quatro vistas (a escolhida fica guardada): Lista, com os cartões (quem é e quanto vale, o ganho, o sinal e o dia, e o resto em pequeno por baixo); Camadas, com o peso de cada
  camada face ao ideal e os setores face ao limite; Lucro (`dados/LucroComDividendos.kt`), que responde «estou em
  lucro sem os dividendos? e com eles?»: duas colunas alinhadas, sem e com dividendos (o lucro total: o que vale +
  vendas − compras, com comissões; a única diferença entre as duas são os dividendos brutos), por camada com as
  cores das outras vistas e quantas estão em lucro de cada forma, e as posições em três grupos (em lucro mesmo sem
  dividendos, só com eles, em prejuízo mesmo com eles), com a procura e o filtro da Lista; e Pesos, com o peso de cada
  posição e ETF numa barra à mesma escala, o traço no peso máximo da camada, o alvo ao lado, a concentração das
  5 e das 10 maiores, e o peso a âmbar acima do máximo e a vermelho acima de 1,25 × o máximo. Os Pesos têm três
  bases (`dados/Pesos.kt`; a escolhida também fica guardada): **Ações**, só o portefólio de ações, sem os ETFs;
  **Ações + ETFs**, a carteira, que é a base das regras; e **Tudo**, o património inteiro, com o resto da tab
  Investimentos (certificados, PPR, P2P, cripto, saldos e as ações e ETFs fora da Carteira) no fim, sem barra;
  com a ponte v7 o resto vem por tipo de ativo, como o cartão Composição do Património, e a cripto e os ETFs de uma
  corretora deixam de contar como dinheiro. Os alvos e máximos da folha são % da
  carteira e passam para a base escolhida com o mesmo valor em euros, por isso o âmbar e o vermelho não mudam
  de base. No topo, uma barra mostra a base inteira pelas cores das camadas: nas Ações, o peso de cada camada;
  nas outras, ações contra ETFs (e o resto).
  O **Reforço do mês** (`dados/Reforco.kt`) diz onde pôr o dinheiro novo pela regra 10 da folha: primeiro os
  core (Core A e Core B) em 🟢 e abaixo do alvo, cada um até ao Ajuste sugerido, e o resto no ETF global; com
  ações inteiras ou com frações. Quando a linha «Peso das ações na carteira» da folha está a ⚠ (ações acima do alvo
  + 5 pp), vai tudo para o ETF: decide o Estado da folha, que compara os valores exatos, e não os textos arredondados. Cada compra abre o Registar já preenchido, e as que registas saem do que falta
  investir até ao fim do mês.
  Estas contas fazem-se na app (`dados/Historico.kt` e `dados/Tir.kt`), a partir das transações da folha.
  Para facilitar: atalhos no ícone da app (carregar sem largar), a ordem da Carteira numa lista (guardada),
  cada ecrã fica como o deixaste ao voltar de outro, o Voltar num separador leva ao de entrada antes de sair, e
  nas Definições escolhe-se o separador de entrada, o valor habitual do reforço, as frações e o ETF do
  dinheiro novo. A app **atualiza-se a si mesma** nas Definições (`atualizacao/`): procura a última versão publicada
  no ramo `apk`, mostra o que traz, descarrega o APK, confirma o tamanho e o sha256 e entrega-o ao Android, que troca
  a app sem apagar nada. O Android pede uma vez para autorizar a Carteira a instalar apps; a partir do Android 12
  não volta a perguntar (salvo se o telemóvel o exigir). O olho no topo
  esconde os valores em dinheiro (modo privado). Os cartões mostram só o necessário: como se calcula, de onde
  vêm os dados e as ressalvas ficam num ⓘ ao lado do título ou da linha (`Dica` em `ui/Componentes.kt`), que abre
  uma caixa com o texto. Guarda a última cópia dos dados para abrir sem rede. Com uma
  ponte antiga, o que é novo fica de fora. Segue o tema claro ou escuro do telemóvel; o texto colorido usa
  tons com contraste de pelo menos 4,5:1 (WCAG AA) nos dois temas, e os gráficos podem mudar de mês com
  setas de 48 dp ou, no TalkBack, com as ações "Mês anterior" e "Mês seguinte".
- **Widgets** do ecrã inicial (`widgets/`, RemoteViews, sem bibliotecas novas): **Património** (o total, o dia e o
  mês, como o topo do Hoje), **Onde me situo** (a carteira por ano contra o S&P 500, o mundo e a taxa sem risco,
  na moeda do ecrã Objetivos) e **Fazer agora** (o reforço, o património por gravar, os dividendos do mês e o que
  as regras pedem, com mais ou menos linhas conforme a altura). Desenham-se com a última cópia dos dados (a mesma
  da app), seguem o modo privado e o tema do telemóvel, e cada toque abre o ecrã certo. A app redesenha-os quando
  lê a folha; o ↻ pede dados novos à ponte e, com algum widget no ecrã, pedem-se sozinhos de 3 em 3 horas.
- **Alertas**: uma verificação em segundo plano (WorkManager) compara a folha com a verificação anterior
  e avisa quando o **sinal** de uma posição passa a compra (o sinal já aplica as regras da folha), quando
  uma empresa da watchlist passa a subvalorizada e quando há variações grandes de preço (na watchlist, só nas
  favoritas). Avisa também, só para saber, quando o preço entra em compra forte ou em venda e as regras não mandam
  agir (`Sinais.soPreco`; no Hoje é o cartão «Só pelo preço»). Cada empresa dá um aviso por verificação e vários
  avisos juntam-se numa notificação.
- **Alertas de preço**: em cada posição, ETF e empresa da Watchlist escolhe-se um preço, na moeda da cotação, e a app avisa uma vez quando
  lá chega (`alertas/AlertasPreco.kt`). Ficam só no telemóvel, funcionam com os outros alertas desligados e, enquanto
  houver algum à espera, a verificação corre de 30 em 30 minutos. A resposta leve da ponte só traz dólares nas ações:
  o câmbio de cada alerta acerta-se sempre que a app lê a folha toda.

## Instalar a ponte (uma vez)

1. Na folha: **Extensões > Apps Script**. Cola `ponte/Codigo.gs`, troca `__CHAVE__` pela tua chave e guarda.
2. **Implementar > Nova implementação > Aplicação Web**: executar como *Eu*, acesso *Qualquer pessoa*.
3. Na app, em Definições, cola o URL da aplicação Web (acaba em `/exec`) e a chave.

Para atualizar a ponte sem mudar o URL: **Implementar > Gerir implementações > lápis > Nova versão**.

## APK

O que cada versão traz escreve-se no `novidades.txt` (a mais recente em cima); o CI junta-o ao tamanho e ao sha256 do
APK no `versao.json` (`.github/versao.py`), que a app lê para se atualizar.

Cada envio para o `main` corre os testes (com capturas de cada ecrã, também num ecrã estreito com letra
grande e no tema escuro, no ramo `screenshots`) e gera o APK no CI. O APK fica no ramo `apk` e nos artefactos
do workflow. Vem assinado com uma chave de depuração fixa (`app/debug.keystore`, pública), para cada
versão se instalar por cima da anterior sem perder as definições.
