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
* Caso expire o timeout de **150ms** ou os dados não sejam HTTP, o servidor classifica o cliente como **Receptor Nativo** (por exemplo, o cliente Desktop C++ ou outro cliente que conecte silenciosamente), envia imediatamente o cabeçalho binário `SAL1` de 16 bytes e passa a injetar áudio cru direto no canal TCP. O receptor Android atual inicia por `GET /info` e, portanto, negocia HTTP com este transmissor; seu ramo SAL1 atende servidores nativos compatíveis.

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
  - Para integração com telas Android TV e Google TV (que exigem proporções paisagem de 16:9), foram adicionados assets PNG rasterizados por densidade (`ic_tv_banner.png`) contendo o logotipo soundwave, texto `ShareAudioMobile` e fundo escuro obsidian degradê (`#1A233D` a `#121826`).
  - Para evitar que o ícone do aplicativo fique invisível em determinados launchers de Smart TV, a entrada mobile continua diretamente na `MainActivity` com `LAUNCHER`, enquanto a entrada TV usa um `activity-alias` (`.TvLauncherActivity`) com `LEANBACK_LAUNCHER`, `android:icon="@mipmap/ic_tv_icon"` e `android:banner="@mipmap/ic_tv_banner"`.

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
  * **Android**: Incorporação de uma janela de detecção de 150ms na corrotina Kotlin para diferenciar solicitações HTTP (começando com `"GET "`) de conexões de clientes nativos que requerem `SAL1` inicial.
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

---

## ✅ 9. Referência de Implementação Atual (GUI, CLI e contratos públicos)

Esta seção complementa as descrições históricas acima com o comportamento atualmente presente no código-fonte. As notas de layout que descrevem a remoção da navegação inferior pertencem ao cliente Web; a aplicação Android continua oferecendo as telas `Transmitter`, `Receiver` e `Settings` por navegação inferior no modo retrato e por `NavigationRail` no modo paisagem.

### 9.1 GUI Android: fluxo completo do transmissor

1. A tela inicial abre na aba `Transmitter` e observa os fluxos de estado do `AudioStreamingService`: `Stopped`, `Starting`, `Streaming(ipAddress, url)` ou `Error(message)`.
2. Ao tocar em `Start Streaming`, a atividade solicita `RECORD_AUDIO` e, no Android 13/API 33 ou superior, `POST_NOTIFICATIONS`. Se a gravação for autorizada, abre a confirmação do `MediaProjection`.
3. O serviço só inicia a captura depois que o usuário aprova a projeção. A captura é feita a 48 kHz, estéreo e PCM 16-bit, usando os usos `MEDIA`, `GAME` e `UNKNOWN`.
4. Em `Streaming`, a GUI mostra o IP local, a URL base (`http://IP:33777`), a quantidade de clientes conectados, ações para copiar e compartilhar a URL e um QR Code de 320 px renderizado em um cartão de 160 dp. Tocar no QR Code abre a visualização ampliada; `Back` fecha essa visualização.
5. `Stop Streaming` envia `AudioStreamingService.ACTION_STOP`, encerra clientes, captura, codec, projeção e servidor, e devolve o estado para `Stopped`.

### 9.2 GUI Android: configurações e reinício da pipeline

`Settings` apresenta três cartões selecionáveis:

| Opção | Valor persistido | Codec | `chunkSize` público | Uso recomendado |
| :--- | :--- | :--- | ---: | :--- |
| Efficient Mode | `efficient` | Opus | 4096 | Economia de banda e música em LAN estável; 128 kbps. |
| Balanced Mode | `balanced` | PCM 16-bit | 2048 | Equilíbrio entre estabilidade, banda e latência. |
| Fast Mode | `fast` | PCM 16-bit | 1024 | Menor agrupamento; exige Wi-Fi estável. |

O valor é gravado em `SharedPreferences` no arquivo lógico `app_settings`, pela chave `AudioMode`. Valores ausentes ou desconhecidos voltam ao padrão `efficient`. A troca enquanto o transmissor está ativo envia `ACTION_RESTART_PIPELINE`, reaproveitando a autorização de `MediaProjection` salva e reiniciando a pipeline sem nova confirmação visual.

O tema claro/escuro é alternado pelo botão do cabeçalho, salvo pela chave `DarkTheme` e aplicado imediatamente. A seção `About` abre a página de releases do projeto no GitHub.

### 9.3 GUI Android: receptor nativo

Na tela `Receiver`, o usuário informa o IP do transmissor e toca em `Connect & Listen`. O app rejeita campo vazio e impede loopback para `localhost`, `127.0.0.1`, `::1` ou qualquer endereço encontrado nas interfaces locais do próprio aparelho. IPs aceitos são salvos em `receiver_prefs` (`last_ip` e `recent_ips`) e podem ser reutilizados pelo cartão `Recent Devices`; `Clear` remove apenas o conjunto de recentes.

O estado visual acompanha `AudioReceiverService`: `Stopped` (`Receiver Disconnected`), `Connecting`, `Connected(ipAddress, codec)` e `Error(message)`. Ao conectar, o serviço mantém reprodução em foreground, negocia `/info`, cria `AudioTrack`, inicializa `MediaCodec` para Opus quando necessário e reconecta automaticamente após falhas com intervalo de 2 segundos. `Disconnect` envia `ACTION_STOP` e interrompe a reprodução.

### 9.4 Cliente Web incorporado

O HTML do receptor é gerado por `AudioStreamingService.getReceiverHtml()` e entregue em `GET /`. Ele inclui cabeçalho com alternância de tema, indicador de conexão, visualizador animado, botão `Connect Audio`/`Disconnect Audio`, modo de áudio, alerta de compatibilidade e link `About`. O tema é inicializado a partir de `localStorage.theme` ou da preferência do sistema.

O modo Efficient usa `AudioDecoder`/WebCodecs e frames Opus com prefixo de tamanho Big-Endian de 2 bytes. Balanced e Fast interpretam PCM estéreo 16-bit em blocos alinhados a 4 bytes. Todos os modos usam Web Audio a 48 kHz e agendamento por `currentTime`/`nextPlayTime`; o descarte de catch-up usa 100 ms, 45 ms e 20 ms para Efficient, Balanced e Fast, respectivamente.

O cliente Web ainda referencia Tailwind CDN, Google Fonts e Material Symbols. Portanto, o player não é totalmente independente da Internet para estilo e fontes, embora o áudio e os endpoints sejam locais; essa é uma pendência técnica registrada em `PLAN.md`.

### 9.5 CLI de build (`build.bat`)

O script deve ser executado na raiz do repositório:

```powershell
.\build.bat [release|debug]
.\build.bat --help
```

Sem argumento, o modo é `release`. Apenas `release` e `debug` são aceitos; qualquer outro valor imprime ajuda e termina com erro. O script valida Java, usa `gradlew.bat` quando presente ou baixa o Gradle local `9.3.1` para `.tools/gradle`, executa `:app:assembleRelease` ou `:app:assembleDebug`, limpa nomes de APK antigos e copia os artefatos para `apks/`.

No estado atual, o release gera até cinco arquivos conforme as divisões ABI: `ShareAudioMobile-universal.apk`, `ShareAudioMobile-arm64-v8a.apk`, `ShareAudioMobile-armeabi-v7a.apk`, `ShareAudioMobile-x86.apk` e `ShareAudioMobile-x86_64.apk`. O debug usa os nomes equivalentes com sufixo `-debug`. A assinatura de release usa `KEYSTORE_PATH`, `STORE_PASSWORD` e `KEY_PASSWORD` quando configuradas; sem elas, cai para `debug.keystore`, o que é apropriado para testes locais, não para distribuição.

`build.bat help`, `build.bat --help` e `build.bat -h` mostram a mesma ajuda. O modo `debug` é destinado a testes e pode ter restrições em alguns Android TV; o modo `release` é minificado e usa shrinking de recursos.

### 9.6 Estados, ações e extras para integração

| Componente | Ação | Extras | Efeito |
| :--- | :--- | :--- | :--- |
| `AudioStreamingService` | `ACTION_START` | `EXTRA_RESULT_CODE`, `EXTRA_RESULT_DATA` | Inicia foreground, projeção, captura e servidor. |
| `AudioStreamingService` | `ACTION_STOP` | Nenhum | Para toda a pipeline e encerra clientes. |
| `AudioStreamingService` | `ACTION_RESTART_PIPELINE` | Nenhum | Reinicia a pipeline com a autorização salva. |
| `AudioReceiverService` | `ACTION_START` | `EXTRA_IP` | Inicia sonda, negociação e reprodução/reconexão. |
| `AudioReceiverService` | `ACTION_STOP` | Nenhum | Cancela o receptor e libera áudio/rede. |

Essas ações são contratos internos da aplicação, não endpoints públicos; a comunicação de rede pública permanece em `33777`, pelas rotas `/`, `/info` e `/stream` ou pelo cabeçalho nativo `SAL1`.

---

## 📘 10. Referência detalhada da GUI Android e do CLI de build

Esta seção reúne a referência operacional detalhada da GUI e do CLI. A documentação histórica não é substituída: quando um changelog registra uma alteração antiga, ele continua sendo a fonte da evolução temporal; esta seção descreve o comportamento presente no código.

### 10.1 Mapa da interface Android

| Tela ou componente | Fonte principal | Responsabilidade |
| :--- | :--- | :--- |
| `MainActivity` | `app/src/main/java/.../MainActivity.kt` | Permissão, navegação, tema e integração com serviços. |
| `TransmitterScreen` | `MainActivity.kt` | Iniciar/parar captura, exibir estado, IP, URL, clientes e QR Code. |
| `ReceiverScreen` | `MainActivity.kt` | Informar IP, conectar/desconectar, mostrar recentes e dicas de LAN. |
| `SettingsScreen` | `MainActivity.kt` | Escolher Efficient, Balanced ou Fast e abrir About. |
| `BottomNavBar` | `MainActivity.kt` | Navegação inferior no retrato. |
| `NavigationRail` | `MainActivity.kt` | Navegação lateral no paisagem e no uso com TV/controle remoto. |
| `AudioStreamingService` | `AudioStreamingService.kt` | Foreground service de captura e transmissão. |
| `AudioReceiverService` | `AudioReceiverService.kt` | Foreground service de recepção e reprodução. |

### 10.2 Navegação e tema

A aba inicial é `Transmitter`. As três abas são selecionadas pelos valores internos `transmitter`, `receiver` e `settings`. No retrato, `Scaffold` combina `Header`, conteúdo animado e `BottomNavBar`; no paisagem, uma `Row` combina `NavigationRail` e conteúdo animado.

O botão de tema grava um booleano em `AppPreferences`: nome do arquivo de preferências `app_settings`, chave `DarkTheme` e padrão `false`. O conteúdo é recomposto imediatamente. O comportamento é local ao dispositivo e não depende da página Web, que possui seu próprio `localStorage.theme`.

### 10.3 Transmitter: ações do usuário

#### Iniciar

`Start Streaming` executa a seguinte cadeia:

1. Solicita `RECORD_AUDIO`.
2. Solicita também `POST_NOTIFICATIONS` em API 33+.
3. Abre a autorização `MediaProjection`.
4. Em caso de aprovação, inicia `AudioStreamingService` em foreground com `ACTION_START`, `EXTRA_RESULT_CODE` e `EXTRA_RESULT_DATA`.
5. O serviço abre `ServerSocket` na porta `33777`, cria a captura e atualiza a GUI para `Streaming`.

Se o usuário negar gravação, a ação não continua. Se negar a projeção, a interface recebe a mensagem de erro correspondente ao serviço. O serviço não deve ser tratado como iniciado só porque o botão foi pressionado: o estado `Starting` representa a janela entre pedido e disponibilidade real do servidor.

#### Durante o streaming

Quando `State.Streaming` está disponível, a tela mostra:

- `IP ADDRESS`: endereço IPv4 selecionado pelo serviço;
- `STREAM URL`: URL base `http://<ip>:33777` usada para abrir o player Web;
- `Clients Connected`: quantidade de clientes registrados em `/stream` ou no socket SAL1;
- ação de copiar IP e URL para a área de transferência;
- ação de compartilhar a URL por `Intent.ACTION_SEND`;
- QR Code da URL, ampliável por toque.

O cartão QR informa que o cliente deve estar na mesma rede Wi-Fi. O QR Code é criado por ZXing e retorna bitmap nulo se a geração falhar; a interface simplesmente não desenha a imagem nesse caso.

#### Parar

`Stop Streaming` envia `AudioStreamingService.ACTION_STOP`. A limpeza fecha o `ServerSocket`, todos os clientes ativos, `AudioRecord`, `MediaCodec` e `MediaProjection`, além de zerar o contador de clientes. A notificação foreground oferece a mesma ação `Stop`.

### 10.4 Settings: contrato dos modos

Cada cartão grava um `AudioMode` e, se o serviço estiver em `Streaming`, envia `ACTION_RESTART_PIPELINE`. O reinício usa os dados de projeção salvos; não é necessário pedir autorização novamente.

| Modo | `publicValue` | `codec` | `bitrate` | `chunkSize` | SAL1 byte 5 | SAL1 byte 6 |
| :--- | :--- | :--- | ---: | ---: | ---: | ---: |
| Efficient Mode | `efficient` | `opus` | 128000 | 4096 | 3 | 2 |
| Balanced Mode | `balanced` | `pcm` | 1536000 | 2048 | 1 | 1 |
| Fast Mode | `fast` | `pcm` | 1536000 | 1024 | 2 | 1 |

O bitrate PCM é a taxa nominal de 48.000 amostras/s × 2 canais × 2 bytes/amostra × 8 bits, ou 1.536.000 bps. A escolha Efficient alimenta o encoder Opus com blocos de 3.840 bytes (20 ms de PCM estéreo) e publica os frames com prefixo de comprimento de dois bytes; `chunkSize=4096` permanece como parâmetro de pacote máximo/metadado público.

### 10.5 Receiver: conexão, histórico e segurança

O campo aceita o IP do transmissor. O botão não conecta com campo em branco. Antes de criar o serviço, a atividade compara o valor com loopback e com os endereços das interfaces locais para evitar que o receptor se conecte ao próprio transmissor.

Os dados do receptor ficam separados em `receiver_prefs`:

| Chave | Conteúdo |
| :--- | :--- |
| `last_ip` | Último IP salvo, carregado ao abrir a tela. |
| `recent_ips` | Conjunto de IPs anteriores, exibido ordenado. |

Selecionar um item recente apenas preenche o campo. `Clear` remove `recent_ips`, mas não remove `last_ip`; o último IP ainda pode reaparecer no campo ao recriar a tela.

Os estados exibidos são:

| Estado | Texto | Significado |
| :--- | :--- | :--- |
| `Stopped` | Receiver Disconnected | Não há job ativo. |
| `Connecting` | Connecting... | Sonda, preparação ou tentativa de reconexão. |
| `Connected(ip, codec)` | Connected & Listening | Áudio negociado e reprodução iniciada. |
| `Error(message)` | Connection Failed | Falha exibida ao usuário e registrada no serviço. |

Depois de uma perda de rede, o receptor limpa a saída de áudio, atualiza a notificação e aguarda 2 segundos antes de tentar novamente. A ação `Disconnect` cancela esse ciclo.

### 10.6 Página Web servida pelo transmissor

#### Rotas

| Rota | Método | Resposta |
| :--- | :--- | :--- |
| `/` ou `/?...` | `GET` | HTML embutido do player. |
| `/info` | `GET` | JSON de metadados e contagem de clientes; fecha a conexão. |
| `/stream...` | `GET` | Corpo binário contínuo, sem cache, mantendo a conexão aberta. |
| qualquer outra | `GET` | `404` com corpo vazio. |

As rotas HTTP e o protocolo SAL1 compartilham a porta `33777`. O detector do servidor espera até 150 ms por dados; prefixo `GET ` indica HTTP, enquanto silêncio ou uma conexão que não começa com `GET ` é tratada como cliente nativo.

#### Controles Web

O cliente Web mantém `isStreaming`, `audioContext`, `audioDecoder`, `reader`, `nextPlayTime` e o ciclo do visualizador. O botão conecta por `fetch('/stream')`, mostra o hostname na área `Network`, exibe o modo atual em `Audio Mode` e começa a animação de sete barras. Ao desconectar, cancela o reader, fecha decoder/contexto e restaura o estado visual.

O Efficient depende de `AudioDecoder` em contexto HTTP local. Quando a API não existe, o alerta instrui o usuário a trocar para Balanced ou Fast. Balanced e Fast usam PCM e não dependem do `AudioDecoder`.

### 10.7 Ações de serviço para integração local

As ações abaixo são `Intent` internos e não formam uma API pública remota:

```text
AudioStreamingService.ACTION_START
  EXTRA_RESULT_CODE
  EXTRA_RESULT_DATA

AudioStreamingService.ACTION_STOP
AudioStreamingService.ACTION_RESTART_PIPELINE

AudioReceiverService.ACTION_START
  EXTRA_IP

AudioReceiverService.ACTION_STOP
```

O manifesto mantém ambos os serviços não exportados (`android:exported="false"`). Integrações externas devem usar a GUI ou o protocolo de rede; não devem presumir que podem iniciar os serviços de outro aplicativo.

### 10.8 CLI de build e artefatos

```powershell
.\build.bat                 # release padrão
.\build.bat release         # release explícito
.\build.bat debug           # debug
.\build.bat --help         # ajuda
```

O script prepara Gradle 9.3.1, verifica Java, executa a variante selecionada e copia os APKs para `apks`. Em release, os nomes normalizados correspondem ao universal e às quatro ABIs. Em debug, recebem `-debug`. A assinatura de produção depende de `KEYSTORE_PATH`, `STORE_PASSWORD` e `KEY_PASSWORD`; a ausência dessas variáveis usa a chave local de fallback.

### 10.9 Checklist de documentação e validação

- [ ] Confirmar a URL exibida e a URL gerada pelo QR Code na mesma LAN.
- [ ] Confirmar todos os três modos em navegador Chromium compatível.
- [ ] Testar `/info` antes e durante `/stream` e conferir `connectedClients`.
- [ ] Testar receptor nativo Android em HTTP e em servidor SAL1 externo.
- [ ] Testar reconexão após desligar e religar o transmissor.
- [ ] Testar `ACTION_RESTART_PIPELINE` para cada modo enquanto há clientes conectados.
- [ ] Validar os cinco APKs release quando todas as ABIs estiverem disponíveis.
- [ ] Revisar `docs/FIX.md` antes de alterar a implementação.
