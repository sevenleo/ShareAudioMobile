# Como Compilar o Projeto em APK (BUILD.md)

Este guia prático e direto explica as melhores formas de compilar o código-fonte do **ShareAudioLite** em um arquivo instalável (**APK**) para uso no seu celular Android.

---

## 🛠️ Método 1: Gerando o APK no Google AI Studio (Nuvem)

Se você estiver editando o projeto pelo navegador no **Google AI Studio**, você pode gerar o APK diretamente pela plataforma sem precisar instalar nada no seu computador:

1. No menu superior direito (geralmente sob a engrenagem ou menu de configurações/opções do projeto).
2. Clique na opção **"Generate APK / AAB"** ou similar.
3. O servidor em nuvem compilará o aplicativo e oferecerá um botão para **Download** direto do arquivo `.apk`.
4. Transfira o arquivo para o seu celular e instale (permita a instalação de fontes desconhecidas se solicitado).

---

## 💻 Método 2: Compilação Local com Android Studio (Recomendado)

Esta é a melhor forma para quem deseja desenvolver localmente, rodar em emuladores próprios ou fazer alterações profundas no código.

### Pré-requisitos
* **Android Studio** (versão Ladybug ou superior instalada).
* **JDK 17** ou superior configurada.

### Passo a Passo:
1. Baixe o código-fonte como arquivo ZIP (clicando no botão de exportação no topo do AI Studio) ou faça um clone do repositório Git.
2. Extraia o conteúdo e abra o **Android Studio**.
3. Selecione a opção **"Open"** (Abrir) e selecione a pasta raiz do projeto que contém o arquivo `settings.gradle.kts`.
4. Aguarde a sincronização inicial do Gradle (pode levar alguns minutos na primeira execução para baixar as dependências).
5. No menu superior do Android Studio, clique em:
   * `Build` -> `Build Bundle(s) / APK(s)` -> `Build APK(s)`.
6. Após a conclusão, uma notificação aparecerá no canto inferior direito. Clique em **"locate"** para abrir a pasta com o arquivo **`app-debug.apk`** pronto para instalar.

---

## ⌨️ Método 3: Compilação via Linha de Comando (Terminal)

Se você preferir compilar usando apenas o terminal, sem abrir a interface pesada do Android Studio:

### Passo a Passo:
1. Abra o terminal na pasta raiz do projeto.
2. Certifique-se de que a variável de ambiente `JAVA_HOME` está apontando para o JDK 17+.
3. Execute o comando de compilação:

#### No Linux / macOS:
```bash
./gradlew assembleDebug
```

#### No Windows (Command Prompt ou PowerShell):
```powershell
gradlew.bat assembleDebug
```

### Onde encontrar o APK gerado?
Após o terminal exibir `BUILD SUCCESSFUL`, o seu arquivo APK estará localizado no seguinte caminho a partir da raiz do projeto:
```
app/build/outputs/apk/debug/app-debug.apk
```

---

## 🔒 Gerando uma Versão de Produção (Release Assinado)

Para distribuir o aplicativo ou instalar de forma definitiva com otimizações de tamanho de código, compile uma versão de **Release**:

```bash
# Terminal local
./gradlew assembleRelease
```

O arquivo gerado estará em:
```
app/build/outputs/apk/release/app-release-unsigned.apk
```

*Nota: Para instalar um APK de Release no celular, ele precisa ser assinado digitalmente com uma chave de segurança própria utilizando o utilitário `apksigner` do Android SDK ou configurando o assistente de assinatura visual em `Build -> Generate Signed Bundle / APK` no Android Studio.*
