# ShareAudioLite - Transmissão de Áudio em Tempo Real via Rede Local (LAN)

O **ShareAudioLite** é uma solução de alta performance em Kotlin para Android projetada para capturar o áudio interno do sistema (músicas, jogos, vídeos) e transmiti-lo em tempo real, com latência ultra-baixa, para qualquer dispositivo (navegador web ou outro aplicativo receptor nativo) conectado na mesma rede Wi-Fi local.

---

## 🚀 Arquitetura Geral do Sistema

O ecossistema é baseado em um modelo **Cliente-Servidor (Bidirecional)** que opera totalmente de forma local, eliminando a necessidade de servidores externos ou conexão com a Internet.

```
       [Dispositivo Transmissor] (Server: Porta 8080)
                   │
                   ├───> Captura Áudio Interno (AudioPlaybackCapture)
                   ├───> Codifica em tempo real (MediaCodec Opus ou PCM Bruto)
                   │
                   ▼  (Protocolo HTTP com Keep-Alive / Fluxo Binário)
        ┌─────────────────────────────────────────────────────────┐
        │  /stream ──> Envio Contínuo de Pacotes                  │
        │  /info   ──> Metadados do Codec e Status do Servidor    │
        │  /       ──> Página Web de Recepção (HTML5/WebAudio)    │
        └─────────────────────────────────────────────────────────┘
                   │
                   ├───> [Cliente Web] (Qualquer Navegador modernizado via Web Audio API)
                   └───> [Cliente Nativo] (Outro Android rodando AudioReceiverService)
```

---

## ⚡ Especificações Técnicas de Modos e Variáveis de Transmissão

O aplicativo oferece **3 modos de transmissão** finamente ajustados para equilibrar latência, largura de banda e resiliência de rede:

### 1. 🎨 Quality Mode (Opus Codec)
* **Tecnologia de Compressão:** Codificação ativa usando o codec **Opus** via `MediaCodec` nativo do Android.
* **Taxa de Bits (Bitrate):** `128.000 bps` (128 kbps) com Taxa de Bits Constante (CBR).
* **Complexidade do Codec:** Configurada em nível `5` (perfeito equilíbrio entre qualidade, baixa latência e consumo mínimo de bateria).
* **Taxa de Amostragem & Canais:** 48.000 Hz, Estéreo (2 canais), PCM Linear de 16-bits.
* **Tamanho do Bloco do Codificador:** `3840 bytes` de PCM bruto (exatamente 960 amostras estéreo, equivalendo a 20ms de áudio) alimentados de forma acumulada e constante no codificador.
* **Regra de Descarte de Metadados (CRITICAL):** Sinais do tipo `BUFFER_FLAG_CODEC_CONFIG` contendo cabeçalhos como `OpusHead`, `OpusTags` ou `CSD` são imediatamente filtrados e descartados na origem, de modo a enviar somente frames comprimidos de áudio puro aos receptores.
* **Estrutura de Rede:** Envio de pacotes estruturados via TCP composto por:
  $$\text{[Cabeçalho de 2 Bytes (Big-Endian representando tamanho do frame)]} + \text{[Frame Opus Comprimido]}$$
* **Regra de Sobreposição no Receptor:** Se o cliente encontrar `"codec": "opus"` no JSON `/info`, ele **deve** ignorar quaisquer tamanhos de chunk informados e forçar sua decodificação inteiramente para o pipeline Opus Quality de pacotes emoldurados de 20ms.
* **Buffer do Receptor Web:** ~15ms (latência total fim-a-fim de ~40ms).
* **Caso de Uso:** Audição de música em alta fidelidade, filmes e transmissões onde a integridade acústica e a estabilidade de rede são prioritárias.

### 2. ⚖️ Balanced Mode (PCM Direto)
* **Tecnologia:** Transmissão de áudio digital sem compressão (PCM Linear de 16-bits assinado).
* **Taxa de Amostragem & Canais:** 48.000 Hz, Estéreo (2 canais).
* **Tamanho do Bloco de Captura (Chunk Size):** `2048 bytes` (~10.6ms de áudio).
* **Estrutura de Rede:** Envio contínuo e sem cabeçalhos do fluxo de bytes PCM bruto diretamente através da conexão TCP.
* **Buffer do Receptor Web:** ~10ms (latência total fim-a-fim de ~20ms).
* **Caso de Uso:** O ponto ideal de equilíbrio. Oferece latência perceptivelmente menor sem os estalos ou interrupções comuns em transmissões instáveis.

### 3. ⚡ Ultrafast Mode (PCM Direto Micro-Buffer)
* **Tecnologia:** PCM Linear bruto sem processamento intermediário e com micro-agrupamento de buffers de baixíssima dimensão.
* **Taxa de Amostragem & Canais:** 48.000 Hz, Estéreo (2 canais).
* **Tamanho do Bloco de Captura (Chunk Size):** `1024 bytes` (~5.3ms de áudio).
* **Estrutura de Rede:** Envio imediato dos blocos PCM de 1024 bytes assim que são lidos do hardware de captura.
* **Buffer do Receptor Web:** ~3ms (latência total fim-a-fim sub-10ms).
* **Caso de Uso:** Jogos competitivos e monitoramento de áudio ao vivo. Requer uma conexão Wi-Fi extremamente estável e de forte sinal (5 GHz recomendado) para evitar "pops" ou estalos causados por variações de jitter na rede local.

---

## 🛠️ Funcionamento do Servidor de Envio (Transmitter / Server)

O transmissor é orquestrado por um serviço em segundo plano persistente do Android (`AudioStreamingService`), rodando como um **Foreground Service** do tipo `mediaProjection`.

### 1. Fluxo de Captura de Som do Sistema
O áudio é capturado utilizando a API **AudioPlaybackCaptureConfiguration** introduzida no Android 10 (API 29+).
* O serviço solicita acesso ao sistema através do gerenciador de projeção (`MediaProjectionManager`).
* Após aprovação em tempo real pelo usuário, configura o `AudioRecord` usando um filtro para capturar apenas mídias de áudio normais (`USAGE_MEDIA`), jogos (`USAGE_GAME`) e canais não definidos (`USAGE_UNKNOWN`).
* Áudios protegidos por políticas restritivas do aplicativo de origem (DRM) são filtrados automaticamente pelo kernel do Android.

### 2. Infraestrutura do Servidor e Detecção Híbrida (Option C)
O aplicativo inicia uma instância nativa de `ServerSocket` atrelada à porta padrão **`8080`**:
* **Otimização de Rede:** O `ServerSocket` possui a propriedade `reuseAddress = true` habilitada para evitar conflitos de reaproveitamento de portas em reinicializações rápidas.
* **Desativação do Algoritmo de Nagle (`tcpNoDelay = true`):** Cada conexão de cliente aceita desativa o agrupamento padrão do TCP. Isso garante que os pequenos pacotes de áudio (sejam de 1024 bytes ou frames Opus comprimidos) sejam enviados imediatamente pela placa de rede, reduzindo a latência à escala física.
* **Buffer de Envio Estendido:** O tamanho do buffer de envio do Socket é ajustado para `65.536 bytes` para evitar gargalos sob alta carga.
* **Detecção Automática do Tipo de Cliente:** Ao receber uma nova conexão, o servidor temporariamente ajusta o timeout do socket para `150ms` e realiza uma leitura peek (PushbackInputStream) dos primeiros 4 bytes:
  - Se os primeiros bytes forem `"GET "` (indicando protocolo HTTP/1.1), o socket é tratado como uma requisição web para servir a página de reprodução (`/`), o endpoint de metadados (`/info`) ou o stream (`/stream`).
  - Se ocorrer timeout ou os bytes não corresponderem a uma requisição HTTP, o servidor identifica o cliente como um **Receptor Nativo** (ex: o cliente Desktop C++ ou outro receptor nativo Android). Ele reconfigura o socket, envia imediatamente o cabeçalho binário `SAL1` de 16 bytes e passa a transmitir os frames de áudio de forma direta, sem qualquer overhead HTTP.

### 3. Rotas HTTP Implementadas (Clientes Web / HTTP)
Para clientes identificados no modo HTTP, o servidor responde a requisições através do método de processamento de fluxos assíncronos em corrotinas Kotlin (`Dispatchers.IO`):

* **`GET /`**: Retorna uma página HTML5 ultra-leve embarcada no código da aplicação. Esta página utiliza a **Web Audio API** do navegador cliente para se conectar ao stream de áudio, decodificar os blocos (ou frame-by-frame se Opus) e reproduzi-los com sincronia fina de clock.
* **`GET /info`**: Fornece um payload JSON com metadados do estado atual da transmissão. Exemplo de retorno:
  ```json
  {
    "status": "streaming",
    "connectedClients": 2,
    "sampleRate": 48000,
    "channels": 2,
    "codec": "opus"
  }
  ```
* **`GET /stream`**: O canal contínuo de áudio. Retorna o cabeçalho HTTP de fluxo contínuo binário e mantém a conexão aberta (`Connection: keep-alive` com `Content-Type: application/octet-stream`). A partir daqui, a corrotina injeta ciclicamente os blocos de áudio para todos os clientes ativos.

### 4. Protocolo Binário de Socket Puro (Clientes Nativos / SAL1)
Para clientes identificados como nativos (via timeout de silêncio ou dados não-HTTP), o servidor envia o cabeçalho unificado **`SAL1`** de 16 bytes:
* **Magic Bytes (4 bytes):** `"SAL1"`
* **Versão (1 byte):** `0x01`
* **Modo de Áudio (1 byte):** `1` = Balanced, `2` = Ultrafast, `3` = Quality
* **Codec (1 byte):** `1` = PCM Linear, `2` = Opus Comprimido
* **Canais (1 byte):** `0x02` (Estéreo)
* **Bytes por Amostra (1 byte):** `0x02` (16-bit)
* **Tamanho do Pacote (2 bytes Big-Endian):** Tamanho do bloco em bytes (ex: `2048` ou `1024`). `0` em modo Opus.
* **Reservado (1 byte):** `0x00`
* **Taxa de Amostragem (4 bytes Big-Endian):** `48000` (`0x0000BB80`)

O fluxo de dados de áudio bruto segue imediatamente o cabeçalho. No caso de Opus, cada frame é precedido por 2 bytes Big-Endian especificando seu tamanho exato. No caso de PCM, os blocos brutos de tamanho fixo são enviados diretamente.

---

## 📡 Funcionamento do Receptor (Receiver / Client)

O aplicativo do ShareAudioLite também pode atuar como um receptor nativo de alto desempenho rodando no segundo plano através do `AudioReceiverService`.

### 1. Handshake e Conexão Inicial
1. **Verificação de Loopback (Prevenção de Eco):** Antes de iniciar o soquete de conexão, o aplicativo avalia o IP inserido pelo usuário. Se o IP corresponder a um endereço local do próprio dispositivo (`localhost`, `127.0.0.1` ou o IP atual das interfaces de rede Wi-Fi locais do aparelho), a conexão é **bloqueada** com um aviso seguro ao usuário. Isso evita loops de feedback infinitos que poderiam gerar picos catastróficos de CPU ou ruídos de microfonia intensos.
2. **Requisição de Metadados:** O cliente faz uma requisição HTTP rápida ao endpoint `http://<IP_DO_SERVIDOR>:8080/info` para determinar automaticamente qual o codec de áudio que o servidor está utilizando no momento (`opus` ou `pcm`).
3. **Iniciação de Serviços:**
   * Se o codec for **PCM**, o áudio é repassado diretamente para a escrita rápida.
   * Se o codec for **Opus**, o receptor inicializa uma instância do decodificador `MediaCodec` utilizando as definições de inicialização do Opus (`csd-0` contendo os bytes mágicos do cabeçalho de inicialização do decodificador Opus: `0x4f, 0x70, 0x75, 0x73, 0x48, 0x65, 0x61, 0x64...`).

### 2. Loop de Leitura do Stream
O cliente estabelece um canal TCP estável em `http://<IP_DO_SERVIDOR>:8080/stream`:
* **Fluxo Opus:** 
  1. O leitor lê os primeiros **2 bytes** para obter o tamanho exato do próximo frame binário codificado em Opus (usando deslocamento de bits Big-Endian: `(byte[0] << 8) | byte[1]`).
  2. Aloca o buffer de leitura dinâmico exatamente para esse tamanho de payload.
  3. Consome o payload binário do stream de rede.
  4. Encaminha o frame comprimido para a fila de decodificação do `MediaCodec` (`dequeueInputBuffer` / `queueInputBuffer`).
  5. Obtém os buffers decodificados do `MediaCodec` contendo áudio PCM de 16-bits nativo.
  6. Escreve diretamente no `AudioTrack` configurado em modo stream para reprodução imediata.
* **Fluxo PCM:** 
  1. O leitor lê blocos PCM binários de tamanho dinâmico (buffer padrão de leitura de 4096 bytes).
  2. Os dados de áudio bruto são gravados em tempo real diretamente na fila ativa de reprodução do `AudioTrack` do sistema Android.

### 3. Execução em Segundo Plano Robusta
O `AudioReceiverService` é executado como um **Foreground Service** utilizando a categoria `mediaPlayback` introduzida no Android 14. Uma notificação permanente é mantida ativa para evitar que o garbage collector do sistema operacional pause a recepção de áudio, garantindo continuidade suave do stream mesmo com a tela do dispositivo bloqueada ou em multitarefa.

---

## 🔒 Tratamento de Falhas e Resiliência

* **Loop de Reconexão Contínua (Receptor Nativo):** O `AudioReceiverService` executa todo o seu ciclo de vida em uma corrotina resiliente. Caso ocorra qualquer falha de rede (`IOException`, timeout, ou encerramento do servidor), o cliente transiciona de forma limpa para o estado de **Reconectando** (`State.Connecting`), atualiza a notificação de serviço e tenta se reconectar a cada 2 segundos. O serviço em segundo plano permanece ativo no Android sem interromper o fluxo do aplicativo.
* **Ciclo de Vida Independente (Server-Client Independence):**
  * O encerramento voluntário ou inesperado do servidor transmissor **não finaliza** o receptor nativo; o receptor aguarda pacientemente até que o servidor volte a ficar ativo.
  * O fechamento ou reinicialização do cliente **não interfere** na transmissão ou no funcionamento contínuo do servidor transmissor.
* **Gestão de Sockets Desconectados:** Se um cliente cair inesperadamente (devido a perda de sinal de Wi-Fi, fechamento do navegador, etc.), o loop de escrita do servidor captura a exceção de entrada/saída (`IOException`), fecha o soquete residual de forma limpa e remove o cliente da lista ativa sem interromper a transmissão para os demais dispositivos conectados.
* **Tratamento de Mudanças de Rede:** O servidor utiliza mecanismos de captura e tratamento estruturados para reiniciar o pipeline de áudio automaticamente caso o hardware do dispositivo sofra uma interrupção rápida ou o IP local seja alterado pela rede Wi-Fi.
