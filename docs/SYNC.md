# 📡 Guia Técnico de Conexão e Sincronização (SYNC.md)

Este documento detalha o funcionamento da conexão, do pareamento e da desconexão entre os dispositivos no **ShareAudioMobile**, além de indicar como localizar e customizar esses parâmetros para estudos ou testes futuros.

Toda a lógica de sincronização de rede foi centralizada em **[`NetworkSyncManager.kt`](../app/src/main/java/com/sevenleo/shareaudiomobile/NetworkSyncManager.kt)**, enquanto os valores públicos de `AudioMode` (`balanced`, `fast`, `efficient`) ficam em **[`AudioMode.kt`](../app/src/main/java/com/sevenleo/shareaudiomobile/AudioMode.kt)**.

---

## 🛠️ 1. Localização dos Parâmetros no Código

Para alterar qualquer parâmetro de sincronização ou pareamento, modifique as constantes no arquivo **[`NetworkSyncManager.kt`](../app/src/main/java/com/sevenleo/shareaudiomobile/NetworkSyncManager.kt)**:

| Constante | Valor Padrão | Descrição |
| :--- | :--- | :--- |
| `PORT` | `33777` | Porta TCP do servidor de streaming e sonda. |
| `PROBE_TIMEOUT_MS` | `3000` (3s) | Tempo limite para a sonda inicial (`/info`). |
| `CONNECTION_TIMEOUT_MS` | `5000` (5s) | Tempo limite para conectar à rota de áudio (`/stream`). |
| `SERVER_DETECTION_DELAY_MS` | `150L` (150ms) | Janela de detecção silenciosa do cliente no transmissor (Evita NSO/Socket Tainting). |
| `STREAM_BUFFER_SIZE_OPUS` | `512` bytes | Buffer de leitura de rede para o decodificador Opus móvel. |
| `STREAM_BUFFER_SIZE_PCM` | `8192` bytes | Buffer de leitura de rede para fluxos PCM. |
| `SAL1_HEADER_SIZE` | `16` bytes | Tamanho em bytes do cabeçalho binário customizado `SAL1`. |

---

## 📡 2. Como Funciona a Conexão (Fluxo Completo)

A negociação de protocolo e pareamento entre dispositivos ocorre em 4 fases:

```
  RECEPTOR (Mobile/Desktop)                     TRANSMISSOR (Mobile/Desktop)
           │                                                │
           │ ─── 1. Sonda HTTP: GET /info (Porta 33777) ──> │
           │                                                │ (Lógica available() 150ms)
           │ <── 2. Resposta HTTP JSON (Ex: codec=pcm) ──── │
           │                                                │
           │ ─── 3. Inicia Fluxo: GET /stream ────────────> │
           │                                                │ (Adiciona à lista de clientes)
           │ <── 4. Transmissão Contínua (PCM/Opus) ─────── │
```

### Fase 1: A Sonda (Probe / Handshake)
O receptor inicia conectando-se à porta `33777` e enviando um cabeçalho simples: `"GET /info HTTP/1.1\r\n\r\n"`.
- O Transmissor recebe a conexão e aguarda até **`SERVER_DETECTION_DELAY_MS`** (150ms) sem bloquear o soquete por timeout.
- Como o transmissor recebe dados imediatamente (`"GET "`), ele identifica o cliente como HTTP.
- O transmissor responde enviando o JSON de metadados (`sampleRate`, `channels`, `codec`, `audioMode`, `bitrate`, `chunkSize`) e fecha a conexão da sonda imediatamente.

### Fase 2: Configuração de Áudio Local
O receptor analisa os metadados do JSON:
- Instancia e inicia o decodificador **`MediaCodec`** se o codec for `"opus"`, usando `OpusHead` em `csd-0`, atraso de codec em `csd-1`, seek-preroll de 80ms em `csd-2` e timestamps monotônicos de 20ms por frame.
- Instancia a saída física **`AudioTrack`** utilizando o método helper `NetworkSyncManager.createAudioTrack(...)`.
  - **Tamanho do Buffer:** O buffer do `AudioTrack` é alocado como `(minBufferSize * 2).coerceAtLeast(16384)`. Essa configuração garante estabilidade do driver físico do Android, impedindo que a pilha de áudio injete atrasos automáticos de proteção.

### Fase 3: Conexão do Stream
O receptor inicia uma segunda conexão HTTP à rota `http://<IP>:33777/stream`:
- O Transmissor aceita a conexão, escreve os cabeçalhos HTTP com suporte a controle de cache (`Cache-Control: no-cache, no-store...`) e adiciona a conexão à lista de clientes ativos (`activeClients`).
- A partir desse momento, o áudio capturado e processado é enviado continuamente ao receptor.

---

## 💾 3. Detalhes do Cabeçalho Binário `SAL1`

Para clientes nativos silenciados (incluindo o Desktop em C++ nativo mantido em outro repositório e conectado sem requisição HTTP), o pareamento é binário direto:
1. O transmissor aceita a conexão e, após 150ms de silêncio do cliente, envia o cabeçalho binário `SAL1` de 16 bytes:
   * **Bytes 0-3:** Magic Bytes `"SAL1"`
   * **Byte 4:** Versão do Protocolo (`1`)
   * **Byte 5:** Modo (`1 = balanced`, `2 = fast`, `3 = efficient`)
   * **Byte 6:** Codec (`1 = PCM`, `2 = Opus`)
   * **Byte 7:** Canais (`2` estéreo)
   * **Byte 8:** Bytes por amostra (`2` para 16-bit)
   * **Bytes 9-10:** Tamanho do pacote (Big-Endian uint16: `2048` Balanced, `1024` Fast, `4096` Efficient/Opus)
   * **Byte 11:** Reservado (`0`)
   * **Bytes 12-15:** Taxa de amostragem (Big-Endian uint32, fixado em `48000`)
2. O receptor valida o cabeçalho com `NetworkSyncManager.validateSal1Header` e passa a consumir a stream nativa.

---

## 🚫 4. Fluxo de Desconexão e Limpeza

Tanto em conexões HTTP quanto Socket TCP puro, a desconexão é detectada pelo receptor se o fluxo de dados parar ou o socket retornar EOF (`-1` bytes lidos).

1. **Receptor (`AudioReceiverService.kt`):**
   - Interrompe a leitura de rede.
   - Para Opus, drena o `MediaCodec` até `INFO_TRY_AGAIN_LATER`, registra mudanças de formato de saída e escreve o PCM no `AudioTrack` com loop de escrita completa.
   - Dispara a limpeza física (`cleanupAudio`): para e libera o `AudioTrack` e o `MediaCodec` da memória.
   - Atualiza o estado da UI para `Connecting` e tenta reconectar em loop a cada 2 segundos.
2. **Transmissor (`AudioStreamingService.kt`):**
   - Se ocorrer falha ou queda de escrita no socket de um cliente ativo, o transmissor captura a exceção de I/O, remove o cliente da lista `activeClients`, atualiza o contador e fecha o socket do cliente com segurança.

---

## ✅ 5. Contrato efetivamente implementado

O receptor Android atual sempre inicia a sonda enviando `GET /info HTTP/1.1\r\n\r\n`. Assim, ao falar com o transmissor Android deste repositório, a negociação normal é HTTP; a ramificação SAL1 do receptor existe para servidores que aceitam uma conexão silenciosa e respondem com o cabeçalho binário. Em uma segunda conexão, o receptor HTTP chama `GET /stream`; em uma conexão SAL1, abre um socket novo, consome 16 bytes e só então lê o áudio.

### Campos de `/info`

Quando o transmissor está ativo, a resposta JSON é construída com estes campos:

| Campo | Tipo | Valores atuais |
| :--- | :--- | :--- |
| `status` | string | `streaming` |
| `connectedClients` | inteiro | quantidade atual de clientes registrados |
| `sampleRate` | inteiro | `48000` |
| `channels` | inteiro | `2` |
| `codec` | string | `pcm` ou `opus` |
| `audioMode` | string | `balanced`, `fast` ou `efficient` |
| `bitrate` | inteiro | `1536000` para PCM ou `128000` para Opus |
| `chunkSize` | inteiro | `2048`, `1024` ou `4096` |

`chunkSize` é um parâmetro de descrição do modo. Para Opus, o fluxo não é dividido pelo valor como PCM: cada pacote é precedido pelo tamanho real do frame em dois bytes Big-Endian. Para PCM, o receptor deve tratar o TCP como fluxo contínuo e não presumir que cada chamada de `read()` corresponda a um chunk completo.

### Contrato de leitura

- HTTP `/stream`: consumir exatamente o corpo binário após os cabeçalhos; não interpretar `Content-Length`, porque a resposta é contínua.
- PCM: agrupar bytes até múltiplo de 4, pois cada amostra estéreo 16-bit ocupa 4 bytes.
- Opus: acumular até possuir os 2 bytes de comprimento e o payload integral; um `read()` parcial é normal.
- SAL1: validar `SAL1`, versão, codec, canais, bytes por amostra e taxa de amostragem antes de tocar o fluxo.
- Em todas as conexões: tratar EOF e erro de escrita/leitura como desconexão, liberar recursos e aplicar a política de reconexão do cliente.

### Observação sobre buffers

`STREAM_BUFFER_SIZE_OPUS = 512` e `STREAM_BUFFER_SIZE_PCM = 8192` são buffers de leitura de rede do receptor, não o tamanho do frame de áudio nem o tamanho do buffer de `AudioTrack`. O `AudioTrack` é criado com `(getMinBufferSize * 2).coerceAtLeast(16384)`.
