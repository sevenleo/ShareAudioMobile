# ShareAudioMobile - Documentação Unificada
## (Manual do Desenvolvedor, Arquitetura, UI & Sincronização)

O **ShareAudioMobile** é uma solução de alta performance em Kotlin para Android projetada para capturar o áudio interno do sistema (músicas, jogos, vídeos) e transmiti-lo em tempo real, com latência ultra-baixa, para qualquer dispositivo (navegador web ou outro aplicativo receptor nativo) conectado na mesma rede Wi-Fi local.

Este documento unifica e consolida o **Manual de Arquitetura**, as **decisões de UI/design** incorporadas anteriormente em documentação separada, e o **Plano de Sincronização Cross-Platform** com o cliente Desktop (C++20).

---

## 🏛️ 1. Arquitetura Geral do Sistema

O ecossistema é baseado em um modelo **Cliente-Servidor (Bidirecional)** que opera totalmente de forma local, eliminando a necessidade de servidores externos ou conexão com a Internet.

O sistema é desacoplado em três frentes principais operando de forma assíncrona:
1. **Android Host App (Servidor):** Captura o fluxo de áudio de loopback do sistema, empacota os blocos em tempo real e os serve de forma concorrente em sockets TCP.
2. **Cliente Receptor Web (Player):** Uma interface HTML5 leve que consome o fluxo de alta frequência, decodifica os pacotes dinamicamente e agenda a reprodução com um algoritmo ativo de controle de desvio de clock (jitter buffer).
3. **Android Native Receiver (Cliente Nativo):** Um serviço em segundo plano no Android (`AudioReceiverService`) que consome o fluxo TCP bruto diretamente do servidor, fornecendo máxima resiliência e estabilidade.

### Diagrama de Fluxo de Áudio e Rede:

```
[Áudio Interno do Sistema]
          │ (Android Loopback API)
          ▼
[AudioRecord Capture] ────► [Codificador MediaCodec Opus (Efficient Mode)]
          │                                        │
          ▼ (PCM Bruto)                            ▼ (Pacotes Opus)
 ┌────────────────────────────────────────────────────────┐
 │           ServerSocket (Porta TCP 33777)               │
 └────────────────────────────────────────────────────────┘
          │ (Rede Wi-Fi Local)            │ (Rede Wi-Fi Local)
          ▼                               ▼
 ┌────────────────────────────────┐ ┌────────────────────────────────┐
 │     Receptor Web (HTML5)       │ │    Receptor Nativo (Android)   │
 │   - Web Audio API              │ │   - AudioReceiverService       │
 │   - AudioDecoder WebCodecs     │ │   - Decodificador MediaCodec   │
 │   - Adaptive Jitter Buffer     │ │   - AudioTrack (Modo Stream)   │
 └────────────────────────────────┘ └────────────────────────────────┘
          │                               │
          ▼                               ▼
     Alto-falantes                  Alto-falantes
```

---

## ⚡ 2. Especificações Técnicas de Modos de Transmissão

O aplicativo oferece **3 modos de transmissão** finamente ajustados para equilibrar latência, largura de banda e resiliência de rede:

### 1. 🎨 Efficient Mode (Opus Codec)
* **Tecnologia de Compressão:** Codificação ativa usando o codec **Opus** via `MediaCodec` nativo do Android.
* **Taxa de Bits (Bitrate):** `128.000 bps` (128 kbps) com Taxa de Bits Constante (CBR).
* **Complexidade do Codec:** Configurada em nível `5` (perfeito equilíbrio entre qualidade, baixa latência e consumo mínimo de bateria).
* **Taxa de Amostragem & Canais:** 48.000 Hz, Estéreo (2 canais), PCM Linear de 16-bits.
* **Tamanho do Bloco do Codificador:** `3840 bytes` de PCM bruto (exatamente 960 amostras estéreo, equivalendo a 20ms de áudio) alimentados de forma acumulada e constante no codificador.
* **Regra de Descarte de Metadados (CRITICAL):** Sinais do tipo `BUFFER_FLAG_CODEC_CONFIG` contendo cabeçalhos como `OpusHead`, `OpusTags` ou `CSD` são imediatamente filtrados e descartados na origem, de modo a enviar somente frames comprimidos de áudio puro aos receptores.
* **Estrutura de Rede:** Envio de pacotes estruturados via TCP composto por:
  $$\text{[Cabeçalho de 2 Bytes (Big-Endian representando tamanho do frame)]} + \text{[Frame Opus Comprimido]}$$
* **Regra de Sobreposição no Receptor:** Se o cliente encontrar `"codec": "opus"` no JSON `/info`, ele **deve** ignorar quaisquer tamanhos de chunk informados e forçar sua decodificação inteiramente para o pipeline Opus Efficient de pacotes emoldurados de 20ms.
* **Buffer do Receptor Web:** ~15ms (latência total fim-a-fim de ~40ms).
* **Caso de Uso:** Audição de música em alta fidelidade, filmes e transmissões onde a integridade acústica e a estabilidade de rede são prioritárias.

### 2. ⚖️ Balanced Mode (PCM Direto)
* **Tecnologia:** Transmissão de áudio digital sem compressão (PCM Linear de 16-bits assinado).
* **Taxa de Amostragem & Canais:** 48.000 Hz, Estéreo (2 canais).
* **Tamanho do Bloco de Captura (Chunk Size):** `2048 bytes` (~10.6ms de áudio).
* **Estrutura de Rede:** Envio contínuo e sem cabeçalhos do fluxo de bytes PCM bruto diretamente através da conexão TCP.
* **Buffer do Receptor Web:** ~10ms (latência total fim-a-fim de ~20ms).
* **Caso de Uso:** O ponto ideal de equilíbrio. Oferece latência perceptivelmente menor sem os estalos ou interrupções comuns em transmissões instáveis.

### 3. ⚡ Fast Mode (PCM Direto Micro-Buffer)
* **Tecnologia:** PCM Linear bruto sem processamento intermediário e com micro-agrupamento de buffers de baixíssima dimensão.
* **Taxa de Amostragem & Canais:** 48.000 Hz, Estéreo (2 canais).
* **Tamanho do Bloco de Captura (Chunk Size):** `1024 bytes` (~5.3ms de áudio).
* **Estrutura de Rede:** Envio imediato dos blocos PCM de 1024 bytes assim que são lidos do hardware de captura.
* **Buffer do Receptor Web:** ~3ms (latência total fim-a-fim sub-10ms).
* **Caso de Uso:** Jogos competitivos e monitoramento de áudio ao vivo. Requer uma conexão Wi-Fi extremamente estável e de forte sinal (5 GHz recomendado) para evitar "pops" ou estalos causados por variações de jitter na rede local.

### Resumo Comparativo de Parâmetros:

| Parâmetro / Modo | 🎨 Efficient Mode | ⚖️ Balanced Mode | ⚡ Fast Mode |
| :--- | :---: | :---: | :---: |
| **Codec Utilizado** | Opus (Comprimido) | PCM (Não comprimido) | PCM (Não comprimido) |
| **Taxa de Amostragem**| 48.000 Hz (Estéreo) | 48.000 Hz (Estéreo) | 48.000 Hz (Estéreo) |
| **Consumo de Banda** | Baixo (~16 KB/s) | Alto (~192 KB/s) | Alto (~192 KB/s) |
| **Tamanho do Chunk** | Dinâmico (Opus frames) | 2048 bytes (10.6ms) | 1024 bytes (5.3ms) |
| **Buffer Alvo (Web)** | ~15ms | ~10ms | ~3ms |
| **Tolerância Máxima** | 100ms | 45ms | 20ms |

---

## 🛠️ 3. Funcionamento Detalhado do Transmissor (Server)

O transmissor é orquestrado por um serviço em segundo plano persistente do Android (`AudioStreamingService`), rodando como um **Foreground Service** do tipo `mediaProjection` para garantir que o sistema operacional não mate o serviço sob restrições de baixo consumo.

### 1. Fluxo de Captura de Som do Sistema
O áudio é capturado utilizando a API **AudioPlaybackCaptureConfiguration** introduzida no Android 10 (API 29+):
* O serviço solicita acesso ao sistema através do gerenciador de projeção (`MediaProjectionManager`).
* Após aprovação em tempo real pelo usuário, configura o `AudioRecord` usando um filtro para capturar apenas mídias de áudio normais (`USAGE_MEDIA`), jogos (`USAGE_GAME`) e canais não definidos (`USAGE_UNKNOWN`).
* A gravação (`AudioRecord`) é inicializada em 48.000 Hz, Estéreo, PCM Linear de 16 bits para evitar o overhead de reamostragem de CPU.

### 2. Infraestrutura do Servidor e Otimizações de Socket
O transmissor inicia uma instância nativa de `ServerSocket` atrelada à porta padrão **`33777`**:
* **`reuseAddress = true`**: Habilitado para evitar conflitos de reaproveitamento de portas em reinicializações rápidas.
* **`tcpNoDelay = true`**: Desativa o Algoritmo de Nagle. Garante que os pequenos pacotes de áudio (1024 bytes ou frames Opus) sejam enviados imediatamente pela placa de rede, reduzindo a latência à escala física.
* **Buffer de Envio Estendido**: Ajustado para `65.536 bytes` (64KB) para evitar gargalos sob alta carga de rede.

### 3. Algoritmo de Detecção Híbrida (Opção C)
Para garantir compatibilidade bidirecional com clientes HTTP (Navegadores) e Sockets nativos silenciosos, o servidor implementa o seguinte algoritmo de triagem ao aceitar uma conexão:

```
                     Novo Cliente Conectado via TCP
                                    │
                     Aguardar dados por até 150ms
                                    │
         ┌─────────────────────────┴─────────────────────────┐
         ▼ (Dados recebidos < 150ms)                         ▼ (Timeout / Silêncio)
     Primeiros 4 bytes == "GET "?                        Assumir Cliente Nativo
          │                                                   │
     ┌────┴───────────────┐                                   │
     ▼ Sim                ▼ Não                               ▼
Tratar como HTTP      Tratar como Nativo             Enviar Header "SAL1" (16B)
(Servir /, /info,     Enviar Header "SAL1"           Iniciar Stream de Áudio Bruto
 /stream)             Iniciar Stream Bruto
```

* **Leitura Peek (`PushbackInputStream`)**: O servidor realiza a leitura temporária dos primeiros 4 bytes sem consumi-los do buffer principal de rede.
* Se os bytes iniciais forem `"GET "` (HTTP), a conexão é processada como uma requisição Web normal.
* Caso expire o timeout de **150ms** ou os dados não sejam HTTP, o servidor classifica o cliente como **Receptor Nativo** (ex: o cliente Desktop C++ ou o receptor nativo Android), envia imediatamente o cabeçalho binário `SAL1` de 16 bytes e passa a injetar áudio cru direto no canal TCP.

### 4. Respostas HTTP e Cabeçalhos do Servidor Web
Quando um cliente conecta via protocolo HTTP/1.1, o servidor retorna cabeçalhos específicos para cada rota:

#### A. Endpoint do Stream (`GET /stream`)
Fornece a transmissão contínua de blocos binários (PCM ou Opus emoldurado).
```http
HTTP/1.1 200 OK
Content-Type: application/octet-stream
Connection: keep-alive
Cache-Control: no-cache, no-store, must-revalidate
Pragma: no-cache
Access-Control-Allow-Origin: *
```

#### B. Endpoint de Metadados (`GET /info`)
Fornece informações do estado atual do servidor e parâmetros da pipeline em formato JSON.
```http
HTTP/1.1 200 OK
Content-Type: application/json
Content-Length: <tamanho_em_bytes_do_json>
Access-Control-Allow-Origin: *
Connection: close
```
**Payload JSON Retornado:**
```json
{
  "status": "streaming",
  "connectedClients": 1,
  "sampleRate": 48000,
  "channels": 2,
  "codec": "opus",
  "audioMode": "efficient",
  "bitrate": 128000,
  "chunkSize": 4096
}
```

#### C. Página Web de Reprodução (`GET /`)
Entrega a página do player HTML5 embutida no aplicativo.
```http
HTTP/1.1 200 OK
Content-Type: text/html; charset=utf-8
Content-Length: <tamanho_em_bytes_do_html>
Access-Control-Allow-Origin: *
Connection: close
```

#### D. Rotas Inválidas (404 Not Found)
```http
HTTP/1.1 404 Not Found
Content-Length: 0
Connection: close
```

---

## 📐 4. Protocolo Binário e Cabeçalho `SAL1` (16 Bytes)

Sempre que um receptor nativo (TCP bruto) conecta, o servidor transmite o seguinte cabeçalho inicial de 16 bytes:

| Offset (Bytes) | Campo | Tipo de Dado | Valor Esperado / Significado |
| :--- | :--- | :--- | :--- |
| `0 - 3` | **Magic** | `char[4]` | `0x53 0x41 0x4C 0x31` (`"SAL1"`) |
| `4` | **Versão** | `uint8_t` | `0x01` |
| `5` | **Modo de Áudio** | `uint8_t` | `1` = Balanced, `2` = Fast, `3` = Efficient |
| `6` | **Codec** | `uint8_t` | `1` = PCM Linear, `2` = Opus Comprimido |
| `7` | **Canais** | `uint8_t` | `0x02` (Estéreo) |
| `8` | **Bytes por Amostra** | `uint8_t` | `0x02` (16-bit) |
| `9 - 10` | **Tamanho do Bloco** | `uint16_t` | **Big-Endian**. Tamanho em bytes (`2048` Balanced, `1024` Fast, `4096` Efficient/Opus como tamanho máximo de pacote). |
| `11` | **Reservado** | `uint8_t` | `0x00` |
| `12 - 15` | **Taxa de Amostragem**| `uint32_t` | **Big-Endian**. Fixado em `48000` (`0x0000BB80`) |

O fluxo de dados de áudio segue imediatamente o cabeçalho. Em modo Opus, cada frame é prefixado por 2 bytes Big-Endian especificando seu tamanho. Em modo PCM, os blocos são lidos de forma contínua no tamanho estipulado pelo cabeçalho.

---

## 📡 5. Funcionamento Detalhado do Receptor (Receiver / Client)

O aplicativo do ShareAudioMobile também atua como um receptor nativo de alta performance no Android (`AudioReceiverService`) ou via cliente Web HTML5.

### 1. Prevenção de Loopback de Rede (`isLocalIpAddress`)
Para evitar que o usuário conecte o receptor ao transmissor ativo no próprio dispositivo (gerando microfonia extrema e picos destrutivos de CPU), o aplicativo valida o IP inserido:
* O sistema varre as interfaces de rede locais (`java.net.NetworkInterface`) e bloqueia conexões se o destino corresponder a `localhost`, `127.0.0.1`, `::1` ou ao endereço IP ativo das interfaces Wi-Fi do próprio aparelho.

### 2. Fluxo de Conexão e Handshake do Cliente Nativo
O receptor Android nativo (`AudioReceiverService`) segue quatro etapas lógicas rigorosas para estabelecer o canal de áudio:

#### Passo 1: Probing de Sockets (Sonda de Informações)
O cliente abre um soquete TCP temporário direcionado ao IP do servidor na porta 33777. Ele envia a requisição HTTP preliminar `"GET /info HTTP/1.1\r\n\r\n"` e define um tempo limite de leitura (soTimeout) curto de 3.000ms.

#### Passo 2: Análise da Resposta e Detecção do Protocolo
O cliente lê os primeiros 4 bytes retornados da conexão:
* **Se a resposta iniciar com `HTTP` (`0x48 0x54 0x54 0x50`)**: O servidor está rodando em modo HTTP Web normal. O cliente consome o cabeçalho da resposta, lê o corpo JSON contendo as informações e faz o parse do campo `"codec"`. A conexão final de áudio será feita estabelecendo uma conexão HTTP `GET /stream`.
* **Se a resposta iniciar com `SAL1` (`0x53 0x41 0x4C 0x31`)**: O servidor é um socket nativo C++/Android direto. O leitor então consome os 16 bytes do cabeçalho binário `SAL1` e extrai o codec diretamente do byte no Offset 6 (`1` = PCM, `2` = Opus). A conexão final de áudio será aberta estabelecendo um canal Socket bruto direto.

#### Passo 3: Inicialização das Camadas de Hardware e Áudio
Com base nas informações levantadas, os componentes de hardware são criados:
* **`AudioTrack`**: Inicializado no modo de escrita contínua (`AudioTrack.MODE_STREAM`) configurado com Taxa de Amostragem de 48.000 Hz, Canais Estéreo e decodificação PCM Linear de 16-bits. O buffer interno do hardware é ajustado para:
  $$\text{bufferSize} = \max(\text{AudioTrack.getMinBufferSize(...)} \times 2, 16384) \text{ bytes}$$
* **`MediaCodec` (Decodificador Opus)**: Se o codec retornado for Opus, o receptor inicializa um decodificador de áudio nativo `"audio/opus"`. Para que o decodificador entenda as propriedades do áudio, o receptor configura os buffers CSD do Opus: **`csd-0`** com o cabeçalho `OpusHead`, **`csd-1`** com o atraso de codec em nanosegundos e **`csd-2`** com o seek-preroll de 80ms. O `csd-0` injeta os 19 bytes do cabeçalho de assinatura:
  ```kotlin
  val csd0 = byteArrayOf(
      0x4f, 0x70, 0x75, 0x73, 0x48, 0x65, 0x61, 0x64, // "OpusHead"
      1,                                              // Versão
      2,                                              // Canais (Estéreo)
      0, 0,                                           // Pre-skip (0)
      0x80.toByte(), 0xbb.toByte(), 0, 0,             // Sample rate: 48000 Hz (0x0000BB80)
      0, 0,                                           // Output Gain (0)
      0                                               // Channel Mapping Family (0)
  )
  ```
  Cada frame Opus recebido usa timestamp monotônico de 20ms (`0`, `20000`, `40000` microssegundos...) antes de ser entregue ao `MediaCodec`. O receptor drena o decoder até `INFO_TRY_AGAIN_LATER`, trata mudanças de formato de saída e escreve o PCM decodificado no `AudioTrack` com loop de escrita completa.

#### Passo 4: Conexão do Stream Contínuo
* **No modo HTTP**: O cliente abre um canal do tipo `HttpURLConnection` para `http://<IP>:33777/stream` mantendo `Connection: keep-alive` ativo, obtendo o `inputStream`.
* **No modo Socket Nativo**: O cliente abre um novo `Socket` TCP direto na porta 33777 com `tcpNoDelay = true` e buffer de recebimento de `65536 bytes`. Ele consome e ignora os primeiros 16 bytes (cabeçalho `SAL1` do novo socket) e passa a alimentar o pipeline diretamente do `inputStream` do socket.

---

### 3. Receptor Web (JavaScript & HTML5)
O player web utiliza a **Web Audio API** do navegador cliente para renderizar o áudio com latência física imperceptível:

#### A. Algoritmo de Timing e Jitter Buffer Adaptativo
Para impedir o acúmulo de atraso devido a flutuações e atrasos na rede (jitter), o script JavaScript calcula o agendamento em tempo real dos buffers:
* **`currentTime`**: Tempo corrente do relógio de hardware de áudio do navegador (`audioContext.currentTime`).
* **`nextPlayTime`**: Momento agendado no futuro para tocar o próximo buffer.

**Lógica de Sincronização:**
1. Se `nextPlayTime` for menor que `currentTime`, significa que o buffer esgotou (silêncio). Ajustamos o agendamento para o futuro imediato:
   $$\text{nextPlayTime} = \text{currentTime} + \text{latencyTarget}$$
2. O buffer é agendado usando `source.start(nextPlayTime)`.
3. A marca de tempo do próximo bloco é incrementada:
   $$\text{nextPlayTime} = \text{nextPlayTime} + \text{buffer.duration}$$

**Lógica de Descarte (Catch Up):**
Antes de agendar o processamento, o Jitter Buffer avalia se a latência acumulada no canal excedeu a tolerância segura do modo em execução:
$$\text{if } (\text{nextPlayTime} - \text{currentTime} > \text{dropThreshold})$$
Se a condição for verdadeira, o bloco de áudio é **descartado imediatamente** (silenciosamente), trazendo o fluxo de reprodução de volta ao tempo real instantaneamente.

**Valores das Constantes por Modo:**
* **🎨 Efficient Mode**: `latencyTarget = 15ms` (0.015s), `dropThreshold = 100ms` (0.100s).
* **⚖️ Balanced Mode**: `latencyTarget = 10ms` (0.010s), `dropThreshold = 45ms` (0.045s).
* **⚡ Fast Mode**: `latencyTarget = 3ms` (0.003s), `dropThreshold = 20ms` (0.020s).

#### B. Decodificação WebCodecs Opus
No modo Efficient, a página web inicializa o decodificador nativo de navegadores modernizados (`AudioDecoder` da WebCodecs API) configurado com o mesmo cabeçalho de inicialização de 19 bytes (`opusHead` / `csd-0`). Isso redireciona o processamento dos frames compactados de Opus diretamente para o decodificador nativo do sistema operacional, dispensando o uso de WebAssembly e reduzindo o consumo de energia.

#### C. Simplificação e Ajustes de Layout da Página Web
A página web de recepção foi otimizada e simplificada para oferecer uma visualização direta e focada sem exigir rolagem em telas convencionais:
- **Redução de Elementos Visuais**: O cabeçalho H1 com o texto de apresentação foi removido, e a ilustração do podcast teve seu anel decorativo interno retirado para economizar espaço vertical.
- **Remoção de Abas de Navegação**: As abas inferiores de mobile view ("Receiver" e "Settings") foram removidas por não possuírem finalidade de roteamento no navegador.
- **Simplificação do Footer**: O rodapé de copyright e links de privacidade/ajuda foi simplificado para um único link discreto de "About" que aponta diretamente para o repositório de lançamentos no GitHub.
- **Ajuste de Altura de Viewport**: A folha de estilo foi ajustada para definir a altura mínima do corpo como `100dvh` ao invés de forçar alturas mínimas fixas de `884px`, prevenindo qualquer rolagem de tela.

---

## 🔒 6. Tratamento de Falhas e Resiliência

* **Loop de Reconexão Contínua**: Caso ocorra perda de conexão Wi-Fi ou queda do transmissor, o receptor nativo entra automaticamente no estado `Connecting` e tenta restabelecer a conexão a cada 2 segundos. A notificação de segundo plano se mantém ativa.
* **Ciclo de Vida Independente**:
  * Desconectar ou derrubar o receptor **não causa impacto** no transmissor.
  * Se o servidor for finalizado, o cliente nativo aguarda em loop de reconexão até o servidor retornar à rede de forma transparente.
* **Fechamento de Clientes Órfãos**: Se um dispositivo cliente perder sinal ou fechar o navegador abruptamente, o transmissor captura a `IOException` na escrita, limpa as conexões obsoletas e prossegue a transmissão para os demais sem interrupções.

---

## 🎨 7. Interface do Usuário e Design Visual (Branding)

Tanto o aplicativo Android quanto a interface web compartilham de um design moderno de alto padrão alinhado às diretrizes do **Material Design 3 (M3)**:

### 1. Aplicativo Mobile
* **Logotipo Vetorial Soundwave**: Criado um ícone vetorial adaptivo em camadas representando um equalizador de 7 barras (`ic_launcher_foreground.xml`).
* **Tema Visual do Aplicativo**: O logotipo apresenta um gradiente linear fluindo verticalmente do verde-neon (`#1DF09A`) ao azul-ciano (`#00A3FF`). A interface atual usa tema claro slate-white/indigo e tema escuro obsidian/graphite, com estados de selecao e contraste baseados nas cores semanticas do Material 3.
* **Correções de Layout e Telas**:
  - **Tela Start**: Removido o rodapé com copyright e links de privacidade/ajuda para uma estética mais limpa.
  - **Tela Receiver**: Removida a linha de dica sobre reprodução em segundo plano ("Unlike listening in a web browser...") para otimização espacial em modo retrato e paisagem.
  - **Tela Settings**: Removida a seção de diagnósticos do sistema, incluindo em seu lugar uma seção simplificada de "About" que linka para os lançamentos do repositório no GitHub.
* **Compatibilidade e Banner Android TV**:
  - Para integração com telas Android TV e Google TV (que exigem proporções paisagem de 16:9), foi desenhado um banner vetorial premium (`ic_tv_banner.xml`) contendo o logotipo centralizado do soundwave (com escala aumentada de `4x` e gradiente azul-verde original) sobre um fundo escuro obsidian degradê (`#1A233D` a `#121826`).
  - Para evitar que o ícone do aplicativo fique invisível em determinados launchers de Smart TV, a declaração de categorias no [AndroidManifest.xml](file:///d:/GITHUB/ShareAudioMobile/app/src/main/AndroidManifest.xml) foi dividida em **dois blocos independentes de `<intent-filter>`** (um para celular com `LAUNCHER` e outro para TV com `LEANBACK_LAUNCHER`), e o atributo `android:banner` foi definido tanto no escopo da `<application>` quanto diretamente na `<activity>` da `MainActivity`.

### 2. Interface Web Client
* **Visualização Responsiva de Duas Colunas**: Organiza a tela em duas colunas paralelas em desktops para apresentar informações técnicas ao lado dos controles do player, otimizando o espaço e evitando rolagens desnecessárias.
* **Persistência de Tema**: Preferências de Tema Claro e Escuro são salvas localmente no `localStorage` do navegador para experiências de uso contínuas.
* **Otimizações Recentes**:
  - Removido o card de alerta de sucesso que mostrava `"Balanced Latency PCM Active"`, deixando o banner de compatibilidade oculto por padrão na ausência de erros.
  - Adicionada a regra de contraste no tema escuro (`dark:text-white`) nos botões de conexão para que o texto seja legível contra os botões coloridos de ação.
  - Renomeada a propriedade de exibição de `"Latency"` para `"Audio Mode"`, ocultando os milissegundos e exibindo de forma legível apenas o modo conectado (`Fast`, `Balanced` ou `Efficient`).

---

## 📅 8. Plano de Sincronização Cross-Platform (Desktop C++)

O código da versão Desktop escrita em **C++20** fica em outro repositório, mas este projeto mantém a especificação compartilhada porque ambos dependem dos mesmos contratos de sincronização, pareamento e protocolo `SAL1`. Para unificar o protocolo entre a versão Android e a versão Desktop (utilizando bibliotecas de rede assíncronas como a **Asio**), o desenvolvimento foi dividido em fases organizadas de compatibilidade simétrica:

### Cronograma de Implementação:

* **Fase A: Camada do Transmissor (Server-Side)**
  * **Android**: Incorporação do timer assíncrono de 150ms na corrotina Kotlin (`withTimeoutOrNull(150)`) para diferenciar solicitações HTTP (começando com `"GET "`) de conexões de clientes nativos que requerem `SAL1` inicial.
  * **Desktop**: Criação de um detector de socket similar no servidor C++ utilizando temporizadores assíncronos e rotas HTTP básicas para servir o player web.
* **Fase B: Camada do Receptor (Client-Side)**
  * **Android**: Se o receptor móvel detectar um cabeçalho binário `SAL1` direto, ele desvia o fluxo de rede do parser HTTP de forma transparente para rodar a decodificação direta de PCM/Opus.
  * **Desktop**: O cliente de Desktop tenta estabelecer a conexão TCP de forma silenciosa, processando o cabeçalho `SAL1` de 16 bytes que recebe do servidor móvel após 150ms.
* **Fase C: Validação de Pacotes Opus**
  * Ambos os lados descartam frames do tipo `BUFFER_FLAG_CODEC_CONFIG` e utilizam o padrão unificado de frames Opus de 20ms com prefixo de tamanho Big-Endian de 2 bytes.
  * O receptor Android usa `OpusHead` centralizado, `csd-1`/`csd-2`, timestamps monotônicos de 20ms e drain completo do `MediaCodec` antes de escrever PCM no `AudioTrack`.

### Checklist de Testes de Compatibilidade Cruzada:

| Caso de Teste | Transmissor (Servidor) | Receptor (Cliente) | Comportamento Esperado | Tipo de Fluxo |
| :---: | :--- | :--- | :--- | :--- |
| **TC-01** | Android Mobile | Navegador Web (Chrome/Safari) | Carrega player web HTML5 via HTTP. Áudio reproduz estável e sincronizado. | **HTTP** |
| **TC-02** | Android Mobile | Desktop Client (C++20) | Detecção de timeout de 150ms no Mobile, envio do cabeçalho `SAL1` e início do stream bruto TCP. | **TCP Puro / SAL1** |
| **TC-03** | Desktop Server (C++20) | Android Mobile Receiver | Mobile solicita `/info`, servidor C++ responde via HTTP e fornece stream resiliente. | **HTTP** |
| **TC-04** | Desktop Server (C++20) | Desktop Client (C++20) | Handshake e fluxo binário direto estabelecidos imediatamente após o timeout de 150ms. | **TCP Puro / SAL1** |
