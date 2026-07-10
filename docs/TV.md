# 📺 Problema de Visibilidade do Ícone no Android TV

Este documento detalha o problema de invisibilidade do ícone/banner do **ShareAudioMobile** ao ser instalado em Smart TVs ou emuladores rodando Android TV / Google TV, reunindo o histórico de tentativas de solução e as principais hipóteses técnicas de falha para auxiliar um desenvolvedor experiente a solucioná-lo.

---

## 🔍 Descrição do Problema

Quando o APK do aplicativo (seja compilação debug ou release minificada) é instalado em dispositivos Android TV ou emuladores Google TV, o atalho do aplicativo na tela inicial do sistema (Leanback Launcher) ou na gaveta de aplicativos (App Drawer) fica **totalmente invisível** (exibindo um bloco vazio/preto) ou o ícone/banner simplesmente **não aparece** na lista de aplicativos disponíveis para inicialização rápida.

---

## 🛠️ Histórico de Soluções Já Tentadas

Realizamos diversas tentativas de alinhamento com as especificações da API do Android TV no arquivo `AndroidManifest.xml` e nos recursos do aplicativo:

### 1. Declaração de Recursos de Hardware no Manifest
Declaramos explicitamente no nível do `<manifest>` que o recurso de tela de toque (touchscreen) e o ambiente Leanback não são obrigatórios para permitir que o aplicativo seja instalado e compatibilizado como um aplicativo híbrido (celular + TV):
```xml
<uses-feature android:name="android.hardware.touchscreen" android:required="false" />
<uses-feature android:name="android.software.leanback" android:required="false" />
```

### 2. Separação de Categorias de Launcher em Intent-Filters Individuais
Inicialmente, as categorias `LAUNCHER` (celular) e `LEANBACK_LAUNCHER` (TV) foram declaradas no mesmo bloco de `<intent-filter>` na `MainActivity`. Para evitar problemas de compatibilidade e falhas de parsing por parte de determinados launchers de TV, separamos a atividade principal em dois blocos de `<intent-filter>` distintos no arquivo `AndroidManifest.xml`:
```xml
<activity
    android:name=".MainActivity"
    android:exported="true"
    android:label="@string/app_name"
    android:theme="@style/Theme.MyApplication"
    android:banner="@drawable/ic_tv_banner"
    android:configChanges="orientation|screenSize|keyboardHidden">
    <intent-filter>
        <action android:name="android.intent.action.MAIN" />
        <category android:name="android.intent.category.LAUNCHER" />
    </intent-filter>
    <intent-filter>
        <action android:name="android.intent.action.MAIN" />
        <category android:name="android.intent.category.LEANBACK_LAUNCHER" />
    </intent-filter>
</activity>
```

### 3. Criação de Banner Vetorial de Proporção 16:9
- Desenhou-se um banner vetorial XML em `res/drawable/ic_tv_banner.xml` com a proporção de 16:9 (`320dp` x `180dp`), contendo o logotipo centralizado com o gradiente azul-verde sobre um fundo degradê escuro.
- O banner foi devidamente atrelado ao atributo `android:banner="@drawable/ic_tv_banner"` no escopo geral da `<application>` e também diretamente na declaração da `<activity>` correspondente à `MainActivity`.

### 4. Compilação e Minificação
- Testamos a instalação com APKs gerados nos modos Debug e Release (esta última com R8/Proguard habilitado para encolhimento de código e remoção de recursos não utilizados).

---

## 💡 Hipóteses Técnicas de Falha

Abaixo estão listadas as principais suspeitas do porquê o banner continua invisível ou ocultado pelo sistema:

### 1. Incompatibilidade com Banners Vetoriais (XML)
A especificação tradicional do Leanback Launcher do Android TV exige imagens rasterizadas em formato bitmap físico (`.png` ou `.jpg` estático) em vez de vetores XML para o banner da tela inicial. Algumas versões do sistema operacional do Android TV (ou launchers customizados de marcas como Xiaomi, TCL, etc.) falham silenciosamente ao tentar renderizar um recurso XML `<vector>` como banner.
- **Sugestão de Solução**: Criar uma imagem rasterizada `.png` real nas dimensões de `320x180 px` (densidade XHDPI) e colocá-la na pasta de recursos correspondente (ex: `res/drawable-xhdpi/` ou `res/mipmap-xhdpi/`).

### 2. Restrições do Tema da Atividade Principal
A `MainActivity` do ShareAudioMobile é baseada em Jetpack Compose e utiliza o tema semântico padrão `Theme.MyApplication`. Algumas versões antigas ou específicas do Android TV esperam que atividades vinculadas à categoria `LEANBACK_LAUNCHER` apliquem um tema herdado ou compatível com a biblioteca Leanback (`Theme.Leanback` ou similar), ou exigem metadados específicos para aceitar a renderização da janela de visualização do banner.

### 3. Mecanismos de Caching do Launcher do Android TV
O inicializador do Android TV faz cache de banners e ícones de forma muito agressiva. Mesmo desinstalando e reinstalando o aplicativo via ADB, o cache pode persistir impedindo a exibição do novo banner.
