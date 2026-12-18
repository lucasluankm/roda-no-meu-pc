# Roda no meu PC? — código-fonte do APK

App Android standalone, sem Gradle e sem bibliotecas externas.
A interface e toda a lógica vivem em HTML/CSS/JS (`assets/`); o Java é só a casca.

**v2.0 (17/12/2026)** — paridade com a versão Muse congelada:

- **4 abas**: Laudo | Roda bem | Simulação | Atualizações (navbar em uma linha).
- **Catálogo congelado** em `assets/catalog.js`: **105 jogos** com âncoras reais
  por GPU (GTX 1060 3GB, RTX 3070 e RX 6750 XT, sempre com i5-12400F/16GB),
  incluindo os **50 pesados recentes**. Critério da lista "Catálogo e filtros":
  rodar **bem ou liso em 1080p no preset médio ou acima**
  (GTX 1060 3GB = 38 jogos, RTX 3070 = 104, RX 6750 XT = 105;
  pesados bem/liso no médio = 3/49/50).
  Jogos sem âncora numa config foram derivados escalando a âncora mais próxima
  pela razão de força da tabela de scores (`derived: true`, selo ESTIMADO,
  sem fonte nova). Capas vêm do CDN público da Steam
  (`cdn.akamai.steamstatic.com/steam/apps/{appid}/header.jpg`).
- **Laudo**: busca na Steam com sugestões, veredito
  (RODA LISO/BEM/NO SUFOCO/NEM TENTA/SEM REQUISITOS/NÃO É JOGO), score,
  FPS nativo 900p/1080p por preset (Mínimo/Baixo/Médio/Alto/Ultra, abre no Médio),
  selo **MEDIDO/CALIBRADO/ESTIMADO** com fonte, comparação peça por peça
  (GPU/VRAM/CPU/RAM × mínimo/recomendado), receita, controle e gargalo.
  Jogo do catálogo usa as âncoras/selos reais; fora do catálogo, estima dos
  requisitos oficiais da Steam (selo ESTIMADO).
- **Roda bem e Simulação** no mesmo padrão: specs completas no cabeçalho,
  sub-abas "Pesados recentes | Catálogo e filtros", filtros
  Gênero/Franquia/Estúdio/Publisher (painel em grade alfabético com contagem,
  Todos, busca curta e Limpar), busca na lista, ordenação
  (Nota maior/menor, FPS médio, Mais novos/antigos, Nome A-Z),
  paginação de 12 com Mostrar mais/menos e contador, selo de filtro ativo
  nos Pesados. Clique num card abre o laudo na própria aba.
- **Simulação**: painel editável + atalhos RTX 3070 8GB e RX 6750 XT 12GB
  (trocam só GPU/VRAM), busca com laudo rotulado SIMULAÇÃO. Nada é salvo.
- **Editor Meu PC**: 88 GPUs e 61 CPUs agrupadas, VRAM, RAM e controle.
  Specs padrão **neutras** para quem instala
  (GTX 1660 Super 6GB / i5-12400F / 16GB / Teclado e mouse); quem já tem
  `rodaSpecs` salvo mantém o PC dele ao instalar por cima.
- **Histórico** local (`rodaHistory`) com snapshot das specs da consulta,
  remover/limpar. Sem registro manual de FPS, sem mods, sem tradução.

Desenvolvido por Luke e Mirajane

## Estrutura

```
AndroidManifest.xml                  pacote, permissões, Activity, provider do instalador
src/com/lucas/rodanomeupc/
  MainActivity.java                  WebView + ponte Steam (Android.fetchJson)
                                     + ponte de atualização (checkUpdates/downloadUpdate)
  ApkProvider.java                   expõe só cache/updates/*.apk ao instalador
  VersionCompare.java                compara versões v1.2.3 / 1.2
assets/
  index.html                         UI HUD + motor de estimativa + abas
  catalog.js                         catálogo congelado (105 jogos, âncoras por GPU)
  fonts/*.woff2                      Orbitron, Rajdhani, JetBrains Mono (subsets latin)
res/mipmap-*/ic_launcher.png         ícone do app (linha editorial sobre papel creme)
build.sh                             aapt2 → javac → d8 → zipalign → apksigner
```

## Como funciona

1. O WebView carrega `assets/index.html` (que carrega `assets/catalog.js`).
2. Busca/detalhes da Steam vão pela ponte `Android.fetchJson(url, callbackId)`:
   o Java faz o HTTPS com `HttpURLConnection` (só aceita
   `store.steampowered.com`) e devolve o JSON via `window.__nativeCallback`,
   evitando o bloqueio de CORS do WebView. Endpoints: `storesearch` e
   `appdetails` com `l=brazilian&cc=BR`. Em navegador (teste), cai para
   `fetch` direto.
3. Para jogo do catálogo, o laudo usa a âncora da GPU mais próxima e escala
   pela força relativa (tabela de scores: GTX 1060 6GB = 100; CPU:
   i5-12400F = 100), com ajustes contidos de VRAM/CPU/RAM. Na placa exata da
   âncora, os números são os reais gravados, sem escala.
4. Fora do catálogo, o motor estima dos requisitos oficiais
   (recomendado ≈ 60 FPS em 1080p alto; mínimo ≈ 30 FPS em 1080p baixo).
   FPS sempre em **faixas**, resolução nativa, sem upscaling.
5. Histórico e specs em `localStorage` (chaves `rodaHistory` e `rodaSpecs`,
   as mesmas desde a v1.0 — formatos antigos são migrados sem apagar nada).

## Atualização automática (GitHub Releases)

Mesmo padrão do Piano Virtual. Ao abrir, o app verifica em silêncio
`https://api.github.com/repos/lucasluankm/roda-no-meu-pc/releases/latest`;
na aba Atualizações há o botão **"Buscar atualizações"**. Havendo release
nova com asset `.apk`, aparece o aviso com **Baixar e instalar**:
`downloadUpdate(url)` só aceita asset `.apk` das releases deste repositório
e, nos redirecionamentos, apenas hosts oficiais do GitHub
(`github.com`, `objects.githubusercontent.com`,
`release-assets.githubusercontent.com`). O APK baixa para `cache/updates`
e o instalador abre via `ApkProvider` (não usa `res/xml/file_paths.xml`:
o provider próprio só expõe esse arquivo). Permissão
`REQUEST_INSTALL_PACKAGES` no manifesto; se o Android bloquear, o app
oferece abrir a tela de permissão.

Mesmo pacote (`com.lucas.rodanomeupc`), mesma chave de assinatura e
`versionCode` maior: instalar por cima preserva histórico e specs.
Não desinstale antes, senão os dados locais somem.

## Ícone

O ícone final é o gabinete em linha editorial sobre papel creme, escolhido
em 17/12/2026. Para trocar no futuro,
substitua o PNG em cada densidade, mantendo o nome:

```
res/mipmap-mdpi/ic_launcher.png      (48×48)
res/mipmap-hdpi/ic_launcher.png      (72×72)
res/mipmap-xhdpi/ic_launcher.png     (96×96)
res/mipmap-xxhdpi/ic_launcher.png    (144×144)
res/mipmap-xxxhdpi/ic_launcher.png   (192×192)
```

O manifesto já aponta `@mipmap/ic_launcher` (ícone e roundIcon); não precisa
mexer em código. Depois é só rodar `./build.sh` de novo.

## Como compilar

Pré-requisitos em `~/workspace/tools` (fora do projeto):
JDK 17 (Temurin), Android platform 34 e build-tools 34.0.0.

```bash
./build.sh
```

Saída: `~/workspace/your_files/roda-no-meu-pc-apk/RodaNoMeuPC.apk`
(assinado com a chave debug em `~/workspace/tools/debug.keystore` — fora do
repositório; manter a mesma chave é o que permite atualizar por cima sem
perder os dados). Versão atual: `versionCode 6`, `versionName 2.0.2`.
Ao subir a versão, seguir o checklist no topo do `build.sh`
(manifesto + build.sh + `APP_VERSION`/notas no `assets/index.html` + esta linha).
A checagem de atualização lê o `versionName` instalado via `PackageManager`
— não há constante de versão no Java (foi a causa do loop de aviso na v2.0.1).
