# MARINI — Aplicativo Android Nativo

Container Android nativo em **Kotlin** + **Jetpack Compose** que carrega exclusivamente `https://marini.ct.ws/` em uma `WebView` de tela cheia.

## O que está configurado
- Tela cheia com `enableEdgeToEdge()` e `WindowInsets.safeDrawing` (sem menus, dashboard ou abas próprias).
- Carregamento automático de `https://marini.ct.ws/`.
- JavaScript, DOM Storage, cookies e sessões persistentes (`CookieManager.flush()`).
- Upload de arquivos (simples, múltiplo e captura de câmera via `FileProvider`).
- Downloads nativos via `DownloadManager` (com cookies da sessão) e suporte a links `blob:`.
- Câmera, microfone e geolocalização solicitados somente quando o site exigir e apenas para `https://marini.ct.ws/`.
- Links externos (`tel:`, `mailto:`, `whatsapp:`, `intent:` e outros domínios) abertos fora da WebView.
- Botão/gesto Voltar do Android integrado ao histórico da WebView (`BackHandler`).
- Tela simples de carregamento na abertura inicial e tela de erro de conexão com botão **Tentar novamente**.
- Suporte a orientação vertical e horizontal sem recarregar a página.
- HTTPS obrigatório (`usesCleartextTraffic="false"`, `MIXED_CONTENT_NEVER_ALLOW`, bloqueio de erro SSL e `safeBrowsingEnabled`).

## Opção 1: Gerar o APK automaticamente no GitHub (sem Android Studio)
1. Crie um repositório no GitHub e envie os arquivos desta pasta (incluindo `.github/workflows/build-apk.yml`).
2. Abra a aba **Actions** do repositório — o workflow **Build MARINI APK** inicia automaticamente no push para `main`/`master` (ou manualmente em **Run workflow**).
3. Ao finalizar, abra a execução concluída e baixe o artefato **MARINI-debug-apk**.
4. Extraia o ZIP do artefato e instale o `app-debug.apk` no seu dispositivo Android.

## Opção 2: Executar e gerar o APK no Android Studio
1. Extraia o arquivo ZIP em uma pasta local (ex.: `MARINI`).
2. Abra o **Android Studio** (Ladybug ou mais recente) e selecione **Open** apontando para a pasta `MARINI`.
3. Aguarde a sincronização automática do Gradle (o Android Studio baixa o Gradle 8.10.2 e as dependências automaticamente).
4. Selecione um emulador (API 24–35) ou um dispositivo físico com depuração USB ativada e clique em **Run**.
5. Para gerar o APK: **Build → Build Bundle(s) / APK(s) → Build APK(s)** (ou **Generate Signed Bundle / APK** para release assinado).

## Observação sobre atualização do site
O aplicativo não contém cópia local nem dados fictícios do site: qualquer atualização publicada em `https://marini.ct.ws/` aparece automaticamente no app sem precisar gerar uma nova versão do APK.
