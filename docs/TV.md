# 📺 Problema de Visibilidade do Ícone no Android TV

Este documento detalha o problema de invisibilidade do ícone/banner do **ShareAudioMobile** ao ser instalado em Smart TVs rodando Android TV / Google TV, reunindo o histórico de tentativas de solução e as principais hipóteses técnicas de falha para auxiliar um desenvolvedor experiente a solucioná-lo.

---

## 🔍 Descrição do Problema

Quando o APK do aplicativo (seja compilação debug ou release minificada) é instalado em dispositivos Android TV / Google TV, o atalho do aplicativo na tela inicial do sistema (Leanback Launcher) ou na gaveta de aplicativos (App Drawer) fica **totalmente invisível** (exibindo um bloco vazio/preto) ou o ícone/banner simplesmente **não aparece** na lista de aplicativos disponíveis para inicialização rápida.

---

## ✅ Correção Aplicada

A correção atual troca o banner vetorial XML por assets PNG rasterizados por densidade, mantendo o comportamento mobile intacto:

- `ic_tv_banner.png` em `mipmap-mdpi`, `mipmap-hdpi`, `mipmap-xhdpi`, `mipmap-xxhdpi` e `mipmap-xxxhdpi`, com proporção 16:9 e texto `ShareAudioMobile` dentro da imagem.
- `ic_tv_icon.png` nas mesmas densidades, com proporção 1:1 para launchers que usam ícone em vez de banner.
- `MainActivity` continua com `LAUNCHER` para celulares/tablets.
- `.TvLauncherActivity` foi adicionada como `activity-alias` para `LEANBACK_LAUNCHER`, apontando para a mesma `MainActivity`.

Essa abordagem segue as exigências do Android TV: banner 16:9, imagem rasterizada por densidade, texto no banner e ícone quadrado mínimo para o launcher.

---

## 🛠️ Histórico de Soluções Já Tentadas

Realizamos diversas tentativas de alinhamento com as especificações da API do Android TV no arquivo `AndroidManifest.xml` e nos recursos do aplicativo:

### 1. Declaração de Recursos de Hardware no Manifest
Declaramos explicitamente no nível do `<manifest>` que o recurso de tela de toque (touchscreen) e o ambiente Leanback não são obrigatórios para permitir que o aplicativo seja instalado e compatibilizado como um aplicativo híbrido (celular + TV):
```xml
<uses-feature android:name="android.hardware.touchscreen" android:required="false" />
<uses-feature android:name="android.software.leanback" android:required="false" />
```

### 2. Separação de Entry Points Mobile e TV
Inicialmente, as categorias `LAUNCHER` (celular) e `LEANBACK_LAUNCHER` (TV) foram declaradas na `MainActivity`. Para preservar o launcher mobile e isolar os metadados do Android TV, a entrada TV foi movida para um `activity-alias`:
```xml
<activity
    android:name=".MainActivity"
    android:exported="true"
    android:label="@string/app_name"
    android:theme="@style/Theme.MyApplication"
    android:banner="@mipmap/ic_tv_banner"
    android:configChanges="orientation|screenSize|keyboardHidden">
    <intent-filter>
        <action android:name="android.intent.action.MAIN" />
        <category android:name="android.intent.category.LAUNCHER" />
    </intent-filter>
</activity>

<activity-alias
    android:name=".TvLauncherActivity"
    android:targetActivity=".MainActivity"
    android:exported="true"
    android:label="@string/app_name"
    android:icon="@mipmap/ic_tv_icon"
    android:banner="@mipmap/ic_tv_banner">
    <intent-filter>
        <action android:name="android.intent.action.MAIN" />
        <category android:name="android.intent.category.LEANBACK_LAUNCHER" />
    </intent-filter>
</activity-alias>
```

### 3. Substituição do Banner Vetorial por PNG
- O banner vetorial XML em `res/drawable/ic_tv_banner.xml` era tecnicamente válido como drawable, mas alguns launchers de TV falham ao renderizar vetores no tile.
- Foram adicionados PNGs reais em `res/mipmap-*`, com o nome do app no banner e tamanhos oficiais (`320x180 px` em `xhdpi`).
- O manifesto agora aponta `android:banner` para `@mipmap/ic_tv_banner` e `android:icon` do alias TV para `@mipmap/ic_tv_icon`.

### 4. Compilação e Minificação
- Testamos a instalação com APKs gerados nos modos Debug e Release (esta última com R8/Proguard habilitado para encolhimento de código e remoção de recursos não utilizados).

---

## 💡 Hipóteses Técnicas de Falha Resolvidas ou Mantidas

Abaixo estão listadas as principais suspeitas e o status atual:

### 1. Incompatibilidade com Banners Vetoriais (XML)
A especificação tradicional do Leanback Launcher do Android TV exige imagens rasterizadas em formato bitmap físico (`.png` ou `.jpg` estático) em vez de vetores XML para o banner da tela inicial. Algumas versões do sistema operacional do Android TV (ou launchers customizados de marcas como Xiaomi, TCL, etc.) falham silenciosamente ao tentar renderizar um recurso XML `<vector>` como banner.
- **Status**: Corrigido com PNGs reais em `res/mipmap-*`.

### 2. Restrições do Tema da Atividade Principal
A `MainActivity` do ShareAudioMobile é baseada em Jetpack Compose e utiliza o tema semântico padrão `Theme.MyApplication`. Algumas versões antigas ou específicas do Android TV esperam que atividades vinculadas à categoria `LEANBACK_LAUNCHER` apliquem um tema herdado ou compatível com a biblioteca Leanback (`Theme.Leanback` ou similar), ou exigem metadados específicos para aceitar a renderização da janela de visualização do banner.
- **Status**: Mitigado por `activity-alias`; nenhuma tela ou tema separado de TV foi criado nesta correção para não alterar o comportamento mobile.

### 3. Mecanismos de Caching do Launcher do Android TV
O inicializador do Android TV faz cache de banners e ícones de forma muito agressiva. Mesmo desinstalando e reinstalando o aplicativo via ADB, o cache pode persistir impedindo a exibição do novo banner.
- **Status**: Ainda pode afetar validação manual. Se o tile antigo persistir, limpe cache/dados do launcher ou reinicie o aparelho após desinstalar a versão anterior.

---

## 📋 Estado atual da integração

O manifesto atual mantém a entrada móvel em `.MainActivity` com `MAIN` + `LAUNCHER` e declara uma segunda entrada `.TvLauncherActivity` como `activity-alias`, apontando para a mesma atividade e usando `MAIN` + `LEANBACK_LAUNCHER`. O alias recebe `@mipmap/ic_tv_icon` e `@mipmap/ic_tv_banner`; a aplicação e a atividade principal também declaram `android:banner="@mipmap/ic_tv_banner"`.

O aplicativo não exige touchscreen, microfone ou Leanback: os três `uses-feature` correspondentes são opcionais. A captura de áudio, porém, exige Android 10/API 29 ou superior, refletido em `minSdk = 29`. A tela Compose oferece navegação por `NavigationRail` em paisagem, foco visual para controle remoto e a mesma `MainActivity` para celular e TV; não existe uma tela TV separada.

### Roteiro de validação manual

1. Desinstalar a versão anterior e instalar o APK release compatível com a ABI da TV.
2. Confirmar que o banner 16:9 e o ícone quadrado aparecem no Leanback Launcher.
3. Abrir o app pelo tile TV e verificar foco remoto nas abas `Transmitter`, `Receiver` e `Settings`.
4. Iniciar o transmissor, permitir áudio/projeção e confirmar a URL exibida.
5. Conectar um navegador ou receptor nativo na mesma LAN.
6. Se o tile estiver invisível, limpar dados/cache do launcher ou reiniciar a TV antes de concluir que o APK falhou.
