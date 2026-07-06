# DESIGN.md - Arquitetura e Engenharia do ShareAudioLite

Este documento detalha as decisões de engenharia, a estrutura do software e a arquitetura técnica adotada no desenvolvimento do **ShareAudioLite** para garantir máxima fidelidade de áudio e latências de transmissão sub-10 milissegundos.

---

## 🏛️ Visão Geral da Arquitetura

O sistema é dividido em duas frentes independentes que operam de forma assíncrona e desacoplada:

1. **Android Host App (Servidor):** Captura o áudio do sistema, empacota em tempo real e serve via conexões de soquete TCP concorrentes.
2. **Web Receiver Client (Reprodutor):** Interface universal baseada em HTML5 que se conecta ao host, consome o fluxo de dados em formato de stream contínuo, decodifica e reproduz de maneira síncrona com tratamento ativo de desvio de relógio (jitter).

```
[Áudio do Sistema] 
       │ (Android Loopback API)
       ▼
[AudioRecord Capture] ────► [Opcional: MediaCodec Opus Encoder]
       │                                  │
       ▼ (PCM Cru)                        ▼ (Opus Packets)
┌────────────────────────────────────────────────────────┐
│             ServerSocket (TCP Port 8080)               │
└────────────────────────────────────────────────────────┘
       │                              │
       ▼ (Wi-Fi Local)                ▼ (Wi-Fi Local)
[HTML5 AudioContext]           [AudioDecoder WebCodecs]
       │                              │
       └──────────────► 🛠️ ◄──────────┘
                  (Jitter Buffer)
                        │
                        ▼
                 [Alto-falantes]
```

---

## 📱 Componentes do Aplicativo Android

### 1. `AudioStreamingService` (Serviço de Segundo Plano)
Executado como um **Foreground Service** do Android para evitar que o sistema operacional interrompa a captura ou encerre as conexões de rede em situações de pouca memória ou tela bloqueada.
* **Ciclo de Vida:** Utiliza um escopo de Coroutines (`CoroutineScope` estruturado) com `SupervisorJob` para garantir resiliência diante de desconexões abruptas de clientes ou falhas individuais de codecs.
* **Segurança:** Requer permissões de Captura de Áudio e permissões de Projeção de Mídia (`MediaProjection`), fornecendo transparência total para o usuário de que o áudio está sendo gravado e transmitido.

### 2. Captura de Áudio Loopback Nativo
O Android proíbe a gravação direta de áudio interno sem a cooperação do sistema operacional por razões de privacidade. Contornamos isso usando a API `AudioPlaybackCaptureConfiguration` lançada no Android 10:
* Filtramos e capturamos áudio das categorias `USAGE_MEDIA`, `USAGE_GAME` e `USAGE_UNKNOWN`.
* O gravador (`AudioRecord`) é configurado a **48,000 Hz, Estéreo, 16 bits Linear PCM**, que é o padrão da indústria para alta fidelidade e elimina a necessidade de reamostragem (resampling) pesada de CPU.

### 3. Pipeline de Encodificação e Modos de Streaming
Dependendo do modo selecionado pelo usuário, o pipeline assume comportamentos específicos:

* **Modo Qualidade:**
  * O áudio PCM capturado é enviado à fila de entrada de um codificador de hardware `MediaCodec` configurado com a string MIME `"audio/opus"`.
  * O encoder produz pacotes comprimidos em formato Opus com taxa de bits constante (CBR) de 128kbps.
  * Cada pacote gerado é prefixado com um cabeçalho de 2 bytes descrevendo o tamanho exato do frame, permitindo o particionamento direto e limpo do lado do cliente web sem a necessidade de um container pesado de mídia (como OGG ou WebM).
* **Modos Equilibrado e Ultrafast:**
  * O áudio PCM é transmitido em seu estado bruto original diretamente.
  * O Modo Equilibrado agrupa dados em blocos de **2048 bytes (10.6ms)**.
  * O Modo Ultrafast agrupa dados em blocos de **1024 bytes (5.3ms)** para reduzir ao mínimo o atraso de montagem de pacote.

---

## 🌐 Componentes do Reprodutor Web (Client)

O reprodutor web utiliza APIs nativas e modernas do ecossistema do navegador para garantir máxima eficiência de CPU e baixa latência:

### 1. Web Audio API & Jitter Buffer Adaptativo
A peça fundamental para obter atrasos imperceptíveis é o algoritmo de **Jitter Buffer Adaptativo** escrito em JavaScript puro:
* O navegador mantém uma referência precisa do tempo de reprodução atual do relógio de áudio (`audioContext.currentTime`).
* Sincronizamos os blocos recebidos agendando-os para o futuro (`nextPlayTime`).
* **Tratamento de Congestionamento:** Se a diferença entre a reprodução atual e a próxima hora agendada exceder o limite aceitável de tolerância (definido dinamicamente por modo), descartamos os pacotes acumulados de forma instantânea para trazer o usuário de volta ao "tempo real" sem acumular atraso de forma cumulativa.

| Parâmetro | Modo Qualidade | Modo Equilibrado | Modo Ultrafast |
| :--- | :--- | :--- | :--- |
| **Codec de Rede** | Opus (Compressed) | PCM Raw (Bruto) | PCM Raw (Bruto) |
| **Banda de Rede** | Muito Baixa (~16 KB/s) | Alta (~192 KB/s) | Alta (~192 KB/s) |
| **Alvo de Latência Web** | 15ms | 10ms | 3ms |
| **Descarte Máximo (Drop)** | 100ms | 45ms | 20ms |

### 2. WebCodecs (Opus Decoding)
Para o Modo Qualidade, a decodificação tradicional de Opus em navegadores costumava requerer bibliotecas pesadas em WebAssembly. O ShareAudioLite utiliza a nova e nativa API **WebCodecs** (`AudioDecoder`), decodificando pacotes Opus diretamente por hardware no próprio navegador do cliente, reduzindo o consumo de bateria no notebook ou smartphone receptor a níveis desprezíveis.

---

## 🎨 Design de Interface e Ergonomia (Material 3)

A interface móvel adota estritamente os padrões visuais do **Material Design 3 (M3)**:
* **Cores Dinâmicas:** A paleta de cores se adapta elegantemente ao tema do dispositivo (Suporte total a Light/Dark Theme).
* **Feedback Visual de Status:** Cartões decorados com sombras e bordas finas indicam claramente o estado do serviço (Servidor Parado vs Servidor Ativo).
* **Usabilidade e Acessibilidade:** Botões de ação principais possuem áreas de toque expandidas de pelo menos 48dp, descrições claras para leitores de tela e contrastes que facilitam o uso sob luz solar direta.
