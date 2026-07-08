# Especificação Técnica de Sincronização Mobile-Desktop (SYNC-MOBILE.md)

Este documento fornece a especificação técnica formal e detalhada do contrato de rede, protocolos de handshake, formatos de payloads de áudio e regras de sincronização do **ShareAudioLite**. Ele é projetado para garantir compatibilidade binária absoluta (100%) entre as implementações **Android (Mobile)** e **Desktop (Windows/Linux/macOS)** em todos os modos de transmissão.

---

## 🎵 1. Formato Base do Fluxo de Áudio

Antes de qualquer compressão ou transmissão, o sinal de áudio analógico capturado pelo transmissor e reproduzido pelo receptor deve seguir rigorosamente estes parâmetros digitais:

* **Taxa de Amostragem (Sample Rate):** `48000` Hz (48 kHz)
* **Canais:** `2` (Estéreo)
* **Formato de Amostra (Bit Depth):** PCM Linear de 16-bits Assinado (`s16le` / Short)
* **Ordenação de Bytes (Endianness):** **Little-Endian** (padrão de sistemas x86 e ARM)
* **Intercalação (Interleaving):** Layout intercalado (`Left` primeiro, depois `Right`):
  $$\text{Payload} = [L_0, R_0, L_1, R_1, \dots, L_n, R_n]$$
* **Tamanho do Frame:** $1 \text{ frame completo} = 2 \text{ canais} \times 2 \text{ bytes/amostra} = 4 \text{ bytes}$.

---

## 📡 2. Protocolos de Handshake e Conectividade

O servidor ShareAudioLite exposto na porta **`8080`** suporta conexões usando dois fluxos de handshake distintos através do algoritmo de **Detecção Automática (Option C)**: **Socket TCP Puro (`SAL1`)** e **Endpoints HTTP/1.1 (`/info` e `/stream`)**.

### 2.1. Handshake Binário Nativo: Cabeçalho `SAL1` (16 Bytes)

Sempre que uma conexão de soquete TCP puro for detectada (ou após o silêncio inicial de 150ms do cliente), o transmissor envia imediatamente este cabeçalho fixo de 16 bytes:

#### Mapa de Bytes do Cabeçalho

| Deslocamento (Bytes) | Campo | Tipo de Dado | Valor Hex / Faixa | Descrição |
| :--- | :--- | :--- | :--- | :--- |
| `0 - 3` | **Magic** | `char[4]` | `0x53 0x41 0x4C 0x31` | String ASCII `"SAL1"` |
| `4` | **Versão** | `uint8_t` | `0x01` | Versão do Protocolo (atualmente `1`) |
| `5` | **Modo de Áudio** | `uint8_t` | `0x01` - `0x03` | `1` = Balanced, `2` = Ultrafast, `3` = Quality |
| `6` | **Codec** | `uint8_t` | `0x01` - `0x02` | `1` = PCM Linear (s16le), `2` = Opus |
| `7` | **Canais** | `uint8_t` | `0x02` | Canais de áudio (fixado em `2` para Estéreo) |
| `8` | **Bytes por Amostra**| `uint8_t` | `0x02` | Tamanho da amostra (fixado em `2` para s16) |
| `9 - 10` | **Tamanho do Bloco** | `uint16_t` | Variável (**Big-Endian**)| Tamanho em bytes para modos PCM. `0` no modo Quality (Opus). |
| `11` | **Reservado** | `uint8_t` | `0x00` | Preenchimento reservado para expansão |
| `12 - 15` | **Taxa de Amostragem**| `uint32_t` | `0x00 0x00 0xBB 0x80` | Taxa (**Big-Endian**): Fixada em `48000` |

#### Regras do Soquete Nativo
1. **Transmissor**: Deve enviar este cabeçalho binário de 16 bytes antes de despejar qualquer frame de áudio.
2. **Receptor**: Deve ler exatamente os primeiros 16 bytes. Se os bytes mágicos não forem `"SAL1"`, ou os parâmetros de hardware não coincidirem, a conexão deve ser abortada imediatamente.

---

### 2.2. Handshake HTTP/1.1 (`/info` + `/stream`)

Utilizado principalmente por clientes navegadores web e receptores baseados em requisições de rede padrão.

#### A. Endpoint `GET /info` (Estado do Servidor)
Fornece metadados cruciais para que o receptor configure previamente seu hardware e decodificadores de áudio.
- **Cabeçalhos de Resposta**:
  ```http
  HTTP/1.1 200 OK
  Content-Type: application/json
  Connection: close
  ```
- **Payload JSON**:
  ```json
  {
    "status": "streaming",
    "connectedClients": 1,
    "sampleRate": 48000,
    "channels": 2,
    "codec": "opus",
    "bitrate": 128000,
    "chunkSize": 4096
  }
  ```

- **⚠️ REGRA CRÍTICA DE SOBREPOSIÇÃO (CLIENT-SIDE OVERRIDE)**:
  Se o cliente consultar o JSON e encontrar `"codec": "opus"`, **ele deve ignorar o valor de `chunkSize` para inferência de modo (por exemplo, assumindo Balanced por ser 4096) e forçar a sua pipeline inteira para o modo Quality/Opus**. O campo `codec` é a fonte absoluta de verdade.

#### B. Endpoint `GET /stream` (Fluxo de Áudio)
Abastece o cliente com o fluxo binário contínuo e infinito de áudio.
- **Cabeçalhos de Resposta**:
  ```http
  HTTP/1.1 200 OK
  Content-Type: application/octet-stream
  Connection: keep-alive
  Cache-Control: no-cache, no-store, must-revalidate
  Pragma: no-cache
  Access-Control-Allow-Origin: *
  ```
  *Nota*: **NÃO deve ser utilizado `Transfer-Encoding: chunked`**. A resposta HTTP deve enviar os bytes limpos de áudio diretamente, sem wrappers de encapsulamento HTTP chunked, permitindo que o leitor de socket leia os pacotes de áudio crus sequencialmente.

---

## ⚡ 3. Modos de Transmissão e Estrutura de Pacotes

O ShareAudioLite suporta três modos de latência e compactação:

### 3.1. Balanced Mode (PCM Bruto)
- **Modo no Cabeçalho SAL1**: `0x01`
- **Codec no Cabeçalho / JSON**: `0x01` / `"pcm"`
- **Tamanho do Bloco (Chunk Size)**: `2048` bytes (`0x08 0x00`)
- **Amostras por Bloco**: $2048 \text{ bytes} \div 4 \text{ bytes/frame} = 512 \text{ amostras estéreo}$.
- **Duração do Bloco**: $512 \div 48000 \text{ Hz} \approx 10.67\text{ ms}$
- **Modelo de Rede**: Transmissão contínua de blocos de 2048 bytes. Sem prefixos ou separadores. O receptor consome exatamente 2048 bytes por ciclo.

### 3.2. Ultrafast Mode (PCM Bruto, Baixíssima Latência)
- **Modo no Cabeçalho SAL1**: `0x02`
- **Codec no Cabeçalho / JSON**: `0x01` / `"pcm"`
- **Tamanho do Bloco (Chunk Size)**: `1024` bytes (`0x04 0x00`)
- **Amostras por Bloco**: $1024 \text{ bytes} \div 4 \text{ bytes/frame} = 256 \text{ amostras estéreo}$.
- **Duração do Bloco**: $256 \div 48000 \text{ Hz} \approx 5.33\text{ ms}$
- **Modelo de Rede**: Transmissão contínua de blocos de 1024 bytes brutos.

### 3.3. Quality Mode (Opus Comprimido)
- **Modo no Cabeçalho SAL1**: `0x03`
- **Codec no Cabeçalho / JSON**: `0x02` / `"opus"`
- **Tamanho do Bloco (Chunk Size)**: `0` (SAL1) ou `4096` (JSON)
- **Janela de Áudio do Codificador**: `20 ms` de áudio.
- **Bytes de PCM Bruto Alimentados**: $960 \text{ amostras} \times 4 \text{ bytes/amostra} = 3840 \text{ bytes}$.
- **Bitrate**: `128000` bps (128 kbps), Constant Bitrate (CBR), VBR desabilitado.
- **🚫 REGRA DE DESCARTE DE BUFFER DE CONFIGURAÇÃO (CRITICAL)**:
  Qualquer buffer gerado pelo codificador contendo a flag `BUFFER_FLAG_CODEC_CONFIG` (geralmente gerados na inicialização contendo dados como OpusHead, OpusTags ou metadados de codec) **DEVE ser descartado na origem e nunca enviado para a rede**. O receptor espera estritamente pacotes Opus que representem payloads de áudio reais decodificáveis.
- **Estrutura de Framing do Pacote Opus**:
  Como o Opus gera pacotes compactados de tamanho variável, cada pacote transmitido no TCP deve ser prefixado com um cabeçalho curto de **2 bytes contendo o tamanho do payload em Big-Endian (Network Byte Order)**.
  ```
  +--------------------------------+--------------------------------+
  |    Byte 0: Comprimento Alto    |    Byte 1: Comprimento Baixo   |
  +--------------------------------+--------------------------------+
  |                    Payload Opus Comprimido                      |
  |                    (Exatamente N bytes)                         |
  +-----------------------------------------------------------------+
  ```
- **Fluxo de Decodificação no Receptor**:
  1. Lê exatamente 2 bytes do stream.
  2. Reconstrói o tamanho $N$: $N = (\text{byte}[0] \ll 8) \mid \text{byte}[1]$.
  3. Lê exatamente $N$ bytes do soquete para recuperar o frame Opus.
  4. Envia o frame comprimido de $N$ bytes diretamente para a API do decodificador (`libopus` ou `MediaCodec`), obtendo os `3840` bytes de PCM estéreo decodificados prontos para reprodução.

---

## 🔄 4. Cenários de Fluxos e Interoperabilidade

O servidor suporta a **Detecção Automática de Cliente (Option C)** com timeout de 150ms.

```
                    Nova Conexão Recebida no Servidor
                                   │
                    Aguardar leitura peek (150ms)
                                   │
          ┌────────────────────────┴────────────────────────┐
          ▼ (Dados lidos começam com "GET ")                ▼ (Silêncio / Sem Dados)
    Tratar como Cliente HTTP                          Tratar como Receptor Nativo
    (Servir /, /info, /stream)                        Enviar cabeçalho binário "SAL1"
                                                      Transmitir áudio formatado
```

### 4.1. Cenário A: Mobile para Mobile (Dois Dispositivos Android)
1. **Transmissor (Mobile 1)**: Inicializa o `AudioStreamingService` na rede Wi-Fi local.
2. **Receptor (Mobile 2)**: Conecta-se à porta `8080` do Transmissor.
3. **Fluxo**:
   - O receptor executa `GET /info` HTTP para verificar os metadados. Ele configura seu decodificador `MediaCodec` se o codec for `"opus"`.
   - Conecta a `GET /stream` e consome os frames de áudio. Em caso de quedas ou oscilações de rede, entra em loop automático de reconexão a cada 1.5s, silenciando o som para evitar ruídos residuais.

### 4.2. Cenário B: Mobile para Desktop (Android -> Windows/Linux/macOS)
1. **Mobile Server**: Servindo na porta `8080`.
2. **Desktop Client**: Conecta-se e escolhe uma de duas formas de handshake:
   - **Conexão Nativa Silenciosa**: Conecta e aguarda sem enviar bytes. Após 150ms, o celular transiciona o socket para o pipeline nativo, envia os 16 bytes do cabeçalho `SAL1` (`53 41 4C 31 01 03 02 02 02 10 00 00 00 00 BB 80` em modo Quality) e começa a despejar os pacotes de áudio com os cabeçalhos de tamanho. O Desktop lê o cabeçalho, configura a `libopus` e toca o áudio.
   - **Conexão HTTP**: O Desktop faz chamadas de rede padrão a `/info` e `/stream` para ler e decodificar o fluxo contínuo.

### 4.3. Cenário C: Desktop para Mobile (Desktop -> Android)
1. **Desktop Server**: Captura o mix de som local (ex: WASAPI loopback, PipeWire) e converte-o para 48kHz Estéreo 16-bit. O Desktop expõe um servidor na porta `8080` implementando as rotas `/info`, `/stream` e a lógica Option C.
2. **Mobile Client**: Conecta-se ao IP do Desktop através do `AudioReceiverService`.
3. **Fluxo**: O receptor móvel lê os dados por HTTP, decodifica no `MediaCodec` nativo e renderiza no hardware do telefone Android em tempo real através do `AudioTrack`.
