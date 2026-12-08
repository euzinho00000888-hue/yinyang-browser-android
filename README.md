# ☯ YIN&YANG BROWSER

Navegador Android em Kotlin, preto e branco, seguro e equilibrado. Baseado no **G Browser** (Mercandalli): reaproveita a ideia de WebView leve, bloqueador por lista de hosts (`hosts.txt`), temas claro/escuro e motores de busca — reescrito sem Firebase, Fabric e compras, com Gradle/AGP modernos.

## Recursos
**Visual**: tema Yin (branco), Yang (preto), sistema ou *Equilíbrio* (muda com a hora); ícone yin-yang; símbolo que gira enquanto a página carrega; página inicial com frase taoísta e barra de equilíbrio (Yang bloqueou × Yin permitiu); modo Zen.
**Segurança**: somente HTTPS (com aviso de fallback), erros de certificado bloqueados por padrão, Safe Browsing, sem mistura de conteúdo, sem acesso a arquivos, nenhuma ponte JS exposta às páginas (exceto a do compartilhamento de tela, só em HTTPS e com dupla confirmação), pop-ups bloqueados, links para outros apps bloqueados, permissões (câmera/microfone/local) sempre perguntadas, cookies de terceiros bloqueados, DNT + Global Privacy Control, limpeza de `utm_*`/`fbclid`/`gclid`, bloqueio do app por biometria/PIN, FLAG_SECURE em abas privadas.
**Bloqueador**: ~2.400 domínios + lista extra + sua própria lista, filtro cosmético, pausa por site (Escudo Yang), contador por página.
**Extensões**: pacotes `.zip/.yyext` (`manifest.json` + `content.js/css`), userscripts `.user.js`, editor interno; 5 embutidas (Escuro universal, Monocromo, Sem banners de cookies, Copiar livre, Sem autoplay). Extensões do Chrome não rodam em WebView.
**Novidades 1.1**: puxar para recarregar com o yin-yang girando e toque duplo no símbolo para alternar Yin/Yang; **modo paranoico** (JavaScript só nos sites liberados, sem conteúdo de terceiros, sem WebRTC); **botão de pânico** (menu, atalho no ícone do app ou agitar o celular); **backup** de configurações, favoritos e extensões (JSON) e favoritos em HTML; **gerenciador de downloads próprio** com pausa, retomada, notificação e salvar em Downloads.
**Novidades 1.2**: **compartilhamento de tela** para sites (polyfill de `getDisplayMedia` + MediaProjection, só vídeo, serviço em primeiro plano, barra de aviso, opção em Configurações); **Yin Yang Fóruns** em `browser://foruns` (Firebase Auth usuário/senha + Firestore, posts, comentários e imagens). Veja `firestore.rules` e "Fóruns" abaixo.
**Navegação**: abas, abas Yang (privadas, perfil isolado quando o WebView suporta), favoritos, histórico, downloads, buscar na página, modo leitura, site desktop, imprimir/PDF, compartilhar, upload de arquivos, vídeo em tela cheia, restaurar abas, Pausa Zen.
**Busca**: DuckDuckGo (padrão), Brave, Startpage, Ecosia, Qwant, Google, Bing e **mecanismo personalizado** (URL com `%s`) em Configurações → Busca.

## Compilar
Abra a pasta no Android Studio (Koala+ / JDK 17) e rode, ou: `./gradlew assembleDebug`.
Requisitos: compileSdk 34, minSdk 24.

## Estrutura de extensão
```
manifest.json  → {"id":"minha-ext","name":"...","matches":["*://*.site.com/*"],"run_at":"document_end","css":"content.css","js":"content.js"}
content.css / content.js
```

## Fóruns (Firebase)
No console do projeto `yinyangforuns`: Authentication → Método de login → **E-mail/senha** (ligar); Firestore Database → criar; Regras → colar o conteúdo de `firestore.rules` e publicar. Para ser admin: crie sua conta no app, copie seu UID em Authentication e crie no Firestore o documento `admins/<UID>` (qualquer campo). O app usa `usuario@yinyangforuns.web.app` como e-mail interno; imagens são JPEGs reduzidos guardados no próprio Firestore (sem Storage).
