# Filler para Android

<!-- languages -->
Idiomas: [English](README.md) - [Русский](README_ru.md) - [Українська](README_uk.md) - [Deutsch](README_de.md) - [Italiano](README_it.md) - [Español](README_es.md) - [Français](README_fr.md) - Português - [العربية](README_ar.md) - [हिन्दी](README_hi.md) - [বাংলা](README_bn.md) - [اردو](README_ur.md) - [简体中文](README_zh.md)
<!-- /languages -->

O Filler preenche o espaço livre de um dispositivo de armazenamento com arquivos temporários e depois os apaga novamente. Você escolhe o armazenamento interno, um cartão de memória ou uma pasta nele; o Filler mostra o espaço livre medido e a parte mantida livre para o sistema, grava até a quantidade confirmada exibindo o volume gravado, a porcentagem e o tempo restante e apaga cada arquivo que gravou - após concluir, parar, ocorrer erro de gravação, reiniciar ou remover o cartão. Seus próprios arquivos permanecem intocados. No celular, o preenchimento também funciona por agendamento: na hora de início e no intervalo definidos com o app fechado, mesmo após reiniciar, mantendo livre a reserva escolhida (1 GB por padrão) e listando cada execução no histórico, além de um widget redimensionável na tela inicial com contagem ativa, último status, próximas execuções, Executar tudo e Pausar/Retomar. Um único identificador de aplicativo, `com.sza.filler`, cobre o app Android e o app Wear OS.

É o Filler de armazenamento local do FastMediaSorter como um app próprio e um produto independente: não compartilha código de aplicativo com os outros produtos da família, apenas os contratos publicados.

No celular, toque em Usar pasta do app para voltar à pasta do Filler.

## Compilação

Com o JDK e o Android SDK instalados, `./gradlew :phone:assembleDebug :wear:assembleDebug` compila os APKs de depuração do app do telefone e do app do relógio. De onde veio o produto: [docs/PLAN_BOOTSTRAP_HANDOFF.md](docs/PLAN_BOOTSTRAP_HANDOFF.md).

## Privacidade

O desenvolvedor não recebe nenhum dado seu: sem conta, sem análise de uso, sem publicidade, sem rastreamento. O Filler não tem acesso à internet, portanto nada sai do dispositivo; o app do telefone pede somente o que permite executar um preenchimento agendado na hora com o app fechado, e o app do relógio somente o que mantém um preenchimento em andamento enquanto a tela dele está apagada. A política completa: [política de privacidade](https://serzhyale.github.io/Filler_Android/privacy-pt.html).

## Como instalar o APK do GitHub Releases ou do SourceForge

Os APKs assinados do telefone e do relógio publicados fora do Google Play fazem o Android pedir para permitir apps desconhecidos de uma fonte e podem mostrar um aviso do Play Protect sobre o desenvolvedor. O que é cada aviso, por que aparece e onde exatamente tocar está no [guia de instalação](docs/INSTALL_TRUST-pt.md). O mesmo app no Google Play é assinado pelo Play App Signing e não passa por nenhum desses avisos.

Para acompanhar automaticamente os APKs assinados para telefone do GitHub Releases com o [Obtainium](https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22com.sza.filler%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FSerZhyAle%2FFiller_Android%22%2C%22author%22%3A%22SerZhyAle%22%2C%22name%22%3A%22Filler%3A%20Fill%20Storage%20Space%22%2C%22additionalSettings%22%3A%22%7B%5C%22apkFilterRegEx%5C%22%3A%5C%22%5Efiller-phone-.%2A%5C%5C%5C%5C.apk%24%5C%22%2C%5C%22invertAPKFilter%5C%22%3Afalse%2C%5C%22verifyLatestTag%5C%22%3Atrue%2C%5C%22fallbackToOlderReleases%5C%22%3Atrue%7D%22%7D), adicione `https://github.com/SerZhyAle/Filler_Android` com o filtro de APK `^filler-phone-.*\.apk$` (ou `^filler-wear-.*\.apk$` no Wear OS). Veja o [guia de instalação](docs/INSTALL_TRUST-pt.md) para os avisos do Android sobre apps desconhecidos e Play Protect.

## Contato

E-mail [sza@ukr.net](mailto:sza@ukr.net), GitHub [SerZhyAle](https://github.com/SerZhyAle). Perguntas e relatos de erros são bem-vindos como [issues no GitHub](https://github.com/SerZhyAle/Filler_Android/issues).

Este projeto é desenvolvido com forte auxílio de IA; o autor revisa cada alteração.

## Licença

MIT - consulte [LICENSE](LICENSE).

<!-- Rendered by tools/locale/render-translations.ps1 from README.md and tools/locale/dictionaries/pt.json. Never edit it by hand. -->
