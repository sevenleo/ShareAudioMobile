# Como Compilar o Projeto (BUILD.md)

Este guia explica como compilar o código-fonte do **ShareAudioMobile** localmente no Windows utilizando o script de automação **`build.bat`**. 

O processo está configurado para gerar APKs **altamente otimizados (tamanho reduzido de ~52.7 MB para ~5.3 MB)** através de minificação de código (R8) e divisão por arquitetura (ABI Splits).

---

## 🛠️ Requisitos Prévios

1. **Java JDK 17** ou superior instalado e configurado no seu sistema.
   * *Dica: Se você tiver o Android Studio instalado, o JDK já está disponível.*
2. **Variável de Ambiente `JAVA_HOME`** configurada apontando para o seu JDK (opcional, mas recomendado).
3. **Conexão com a Internet** (apenas na primeira compilação para baixar as dependências e o Gradle).

---

## ⌨️ Como Compilar

Abra o terminal (PowerShell ou Prompt de Comando) na raiz do projeto e execute os comandos abaixo:

### 1. Compilação Otimizada de Release (Recomendada)
Esta opção gera os APKs finais minificados e divididos por arquitetura para consumir o menor espaço possível no dispositivo.

```powershell
.\build.bat
```
*(ou `.\build.bat release`)*

### 2. Compilação de Debug (Desenvolvimento)
Use esta opção apenas para testar e debugar rapidamente no emulador ou cabo USB. Ela não aplica otimizações de tamanho.

```powershell
.\build.bat debug
```

---

## 📦 O que o `build.bat` faz automaticamente?

1. **Verificação de Ambiente**: Verifica se o Java está disponível e se o Gradle está configurado. Se o wrapper (`gradlew.bat`) estiver ausente, ele baixa a versão correta do Gradle de forma automática para a pasta `.tools/`.
2. **Minificação & Shrinking (R8)**: Remove todo o código e recursos não utilizados das bibliotecas importadas (como o pacote pesado de ícones do Material Design), reduzindo drasticamente o tamanho final do APK.
3. **Divisão por Arquitetura (ABI Splits)**: Gera APKs individuais para cada processador, evitando que pacotes de arquivos de outras arquiteturas fiquem guardados no dispositivo sem necessidade.
4. **Assinatura Local**: Assina os pacotes de Release com a chave `debug.keystore` do projeto de forma automática caso não haja chaves de produção definidas.

---

## 📂 Arquivos Gerados (`apks/`)

Após a conclusão da compilação de **Release**, todos os APKs otimizados serão copiados para a pasta **`apks/`** na raiz do projeto:

| Arquivo | Descrição / Arquitetura | Tamanho Médio |
| :--- | :--- | :---: |
| **`ShareAudioMobile-universal.apk`** | Compatível com todos os aparelhos (Fallback universal). | **~5.33 MB** |
| **`ShareAudioMobile-arm64-v8a.apk`** | Otimizado para processadores ARM 64-bit modernos (celulares e TVs). | **~5.31 MB** |
| **`ShareAudioMobile-armeabi-v7a.apk`** | Otimizado para processadores ARM 32-bit (TVs mais antigas). | **~5.31 MB** |
| **`ShareAudioMobile-x86.apk`** | Otimizado para emuladores e dispositivos Intel 32-bit. | **~5.31 MB** |
| **`ShareAudioMobile-x86_64.apk`** | Otimizado para emuladores e dispositivos Intel 64-bit. | **~5.31 MB** |

> [!TIP]
> Para economizar o máximo de espaço na sua Android TV, instale a versão específica da arquitetura do seu processador (geralmente `arm64-v8a` ou `armeabi-v7a`).

---

## 🔒 Configurando Assinatura de Produção (Opcional)

Se você preferir assinar a versão de Release com sua própria chave de produção em vez da chave de debug padrão, defina as seguintes variáveis de ambiente no terminal antes de executar o script:

```powershell
$env:KEYSTORE_PATH = "C:\caminho\para\sua\chave.jks"
$env:STORE_PASSWORD = "senha-da-keystore"
$env:KEY_PASSWORD = "senha-da-chave"
.\build.bat
```
