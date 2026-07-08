# Plano de Sincronização e Compatibilidade Total (PLAN-FULL-SYNC.md)

Este documento estabelece o **Plano de Trabalho e Especificação Formal** para unificação de protocolos entre as versões **Android (Mobile)** e **Desktop (C++20/Windows/Linux)** do **ShareAudioLite**.

Após análise minuciosa e feedback mútuo dos desenvolvedores das plataformas, confirma-se o **alinhamento de 100% de sintonia** e a aprovação técnica para a implementação do **Protocolo Híbrido com Detecção Automática (Opção C)**.

---

## 🎯 1. Visão Geral do Acordo Técnico

Para garantir que ambos os projetos conversem de forma nativa e bidirecional, sem perda de performance e mantendo todas as valências (incluindo o suporte ao player web via navegador), as equipes concordaram em:

1. **Implementar a Detecção Automática de Cliente no Servidor (Opção C):** O servidor (tanto Mobile quanto Desktop) decidirá dinamicamente se o cliente conectado é um navegador/cliente HTTP ou um receptor nativo (TCP bruto).
2. **Unificar o Pipeline Opus:** Manter os mesmos parâmetros de compressão que já se mostraram equivalentes (CBR, 128 kbps, complexidade 5, frames de 20ms / 960 amostras por canal, prefixados por 2 bytes Big-Endian de tamanho no TCP).
3. **Otimizações Simétricas de Socket:** Configurar Sockets com os mesmos padrões de desempenho (`TCP_NODELAY = true`, `SO_REUSEADDR = true`, e buffers de 64KB).

---

## 🧠 2. O Algoritmo de Detecção Híbrida (Opção C)

Este é o cerne da compatibilidade bidirecional. O Servidor aceita a conexão TCP e realiza uma escuta preliminar curta.

### Fluxo Lógico do Servidor (Transmissor):

```
                     Novo Cliente Conectado via TCP
                                   │
                     Aguardar dados por até 150ms
                                   │
         ┌─────────────────────────┴─────────────────────────┐
         ▼ (Dados recebidos < 150ms)                         ▼ (Timeout / Silêncio)
    Primeiros 4 bytes == "GET "?                        Assumir Cliente Nativo Desktop
         │                                                   │
    ┌────┴───────────────┐                                   │
    ▼ Sim                ▼ Não                               ▼
Tratar como HTTP      Tratar como Nativo             Enviar Header "SAL1" (16B)
(Servir /, /info,     Enviar Header "SAL1"           Iniciar Stream de Áudio Bruto
 /stream)             Iniciar Stream Bruto
```

### Detalhes Técnicos do Servidor:
* **Timeout recomendado:** `150ms` (tempo suficiente para que pacotes HTTP de negociação de handshake cheguem à placa de rede local, mas pequeno o suficiente para que conexões de receptores nativos silenciosos não sofram atraso perceptível).
* **Buffer de Inspeção:** Apenas os primeiros 4 bytes (`0x47 0x45 0x54 0x20` - `"GET "`) precisam ser analisados.

### Fluxo Lógico do Cliente (Receptor):

Para garantir robustez máxima, o receptor móvel e desktop podem operar de duas maneiras compatíveis:

1. **Receptor Nativo Silencioso:** Conecta e aguarda o recebimento de bytes sem enviar nada. O servidor estourará o timeout de 150ms e enviará o cabeçalho binário `SAL1` de 16 bytes. O receptor analisa os 16 bytes e entra no loop de decodificação.
2. **Receptor Híbrido Baseado em HTTP:** Envia um request HTTP `GET /info` e `GET /stream`. Se conectar a um servidor mais antigo que responda apenas em TCP puro (enviando `SAL1` imediatamente), o parser de cabeçalho do cliente detecta os bytes mágicos `SAL1` e faz o desvio (fallback) automático do parser HTTP para o decodificador binário bruto.

---

## 📐 3. O Cabeçalho Binário unificado `SAL1` (16 Bytes)

Sempre que a transmissão nativa (TCP Puro) for estabelecida, o transmissor deve enviar o seguinte cabeçalho de 16 bytes imediatamente:

| Offset (Bytes) | Campo | Tipo de Dado | Valor Esperado / Significado |
| :--- | :--- | :--- | :--- |
| `0 - 3` | **Magic** | `char[4]` | `0x53 0x41 0x4C 0x31` (`"SAL1"`) |
| `4` | **Versão** | `uint8_t` | `0x01` |
| `5` | **Modo de Áudio** | `uint8_t` | `1` = Balanced, `2` = Ultrafast, `3` = Quality |
| `6` | **Codec** | `uint8_t` | `1` = PCM Linear, `2` = Opus Comprimido |
| `7` | **Canais** | `uint8_t` | `0x02` (Estéreo) |
| `8` | **Bytes por Amostra** | `uint8_t` | `0x02` (16-bit) |
| `9 - 10` | **Tamanho do Bloco** | `uint16_t` | **Big-Endian**. Tamanho em bytes (ex: `2048` ou `1024`). `0` em modo Opus. |
| `11` | **Reservado** | `uint8_t` | `0x00` |
| `12 - 15` | **Taxa de Amostragem**| `uint32_t` | **Big-Endian**. Fixado em `48000` (`0x0000BB80`) |

---

## 📅 4. Cronograma de Sincronização de Mudanças

Para que as alterações ocorram sem que os aplicativos atuais deixem de funcionar para seus respectivos usuários durante o desenvolvimento, dividiremos a compatibilidade em fases coordenadas.

### Fase A: Adaptação das Camadas do Transmissor (Server-Side)
* **No Android (`AudioStreamingService.kt`):**
  * Modificar o manipulador de conexões do `ServerSocket`.
  * Adicionar uma fila de leitura de 150ms usando corrotinas Kotlin (`withTimeoutOrNull(150)`).
  * Se receber dados e os mesmos contiverem `"GET "`, encaminhar para o pipeline HTTP atual (mantendo o player HTML5 em `/`, o JSON de metadados em `/info` e a transmissão multipart em `/stream`).
  * Se ocorrer timeout ou os dados iniciais forem nulos/não-HTTP, alternar imediatamente para o **Modo de Transmissão Bruta TCP**:
    * Gerar os 16 bytes correspondentes ao cabeçalho `SAL1` com base no modo selecionado (Quality, Balanced, Ultrafast).
    * Enviar o cabeçalho binário pelo socket.
    * Iniciar a transmissão contínua de blocos (PCM cru ou Opus emoldurado com 2 bytes Big-Endian de tamanho).
* **No Desktop (C++ / Asio):**
  * Implementar o detector assíncrono de socket com timer de 150ms utilizando `asio::steady_timer` e `async_read`.
  * Implementar as rotas básicas HTTP para que ele também responda aos endpoints `/info`, `/stream` e `/` (devolvendo metadados em JSON e stream compatível com navegadores).

### Fase B: Adaptação das Camadas do Receptor (Client-Side)
* **No Android (`AudioReceiverService.kt`):**
  * Atualizar a conexão inicial para tentar obter o `/info` HTTP.
  * Caso o primeiro bloco recebido do servidor comece com `"SAL1"`, abortar o parser HTTP de forma limpa, ler os 16 bytes do cabeçalho binário e configurar a reprodução (`AudioTrack`) baseada no codec especificado pelo binário (`PCM` ou `Opus`).
* **No Desktop (C++):**
  * O cliente desktop tentará por padrão conectar de forma silenciosa (aguardando o cabeçalho `SAL1` após 150ms).
  * Opcionalmente, pode tentar enviar requisições HTTP para obter os dados de `/info` caso queira suportar servidores HTTP puros.

### Fase C: Validação de Formato do Codec Opus e Configuração
* **Unificação Completa do Frame:**
  * O codificador e decodificador Opus do Android está configurado para comprimir frames PCM de 20ms (960 amostras por canal, estéreo, totalizando exatamente `3840` bytes por bloco PCM), gerando blocos comprimidos prefixados por 2 bytes Big-Endian indicando o tamanho do payload.
  * O transmissor de Desktop e o transmissor Mobile devem **descartar imediatamente quaisquer pacotes com flag `BUFFER_FLAG_CODEC_CONFIG`** (como OpusHead/OpusTags), garantindo que apenas payloads de áudio reais emoldurados por tamanho de 2 bytes (Big-Endian `uint16_t`) sejam transmitidos.
  * **Regra de Sobrescrita do Codec:** Se o cliente ler `/info` e o campo `"codec"` retornar `"opus"`, ele deve configurar sua pipeline para o decodificador Opus no modo Quality, desconsiderando se o `"chunkSize"` retornar qualquer valor de PCM (como `4096`).
  * O transmissor e receptor de Desktop usarão exatamente esse mesmo alinhamento de 20ms e prefixo de tamanho de 2 bytes para transmissão.

---

## 🛡️ 5. Checklist de Testes de Compatibilidade Cruzada

Após as implementações, os seguintes cenários de testes devem ser cobertos:

| Teste | Transmissor (Server) | Receptor (Client) | Resultado Esperado | Status do Protocolo |
| :---: | :--- | :--- | :--- | :--- |
| **TC-01** | Android Mobile (Opção C) | Web Browser (Chrome/Firefox)| Carrega player web via HTTP. Som toca perfeitamente com latência de buffer configurada. | **HTTP** |
| **TC-02** | Android Mobile (Opção C) | Desktop Client (C++20) | O desktop conecta silenciosamente, Android detecta timeout de 150ms, envia `SAL1` e transmite áudio de alta performance. | **TCP Puro / SAL1** |
| **TC-03** | Desktop Server (Opção C) | Android Mobile Receiver | Mobile envia `GET /info`, Desktop responde HTTP. Mobile começa a receber `/stream` e toca áudio no segundo plano. | **HTTP** |
| **TC-04** | Desktop Server (Opção C) | Desktop Client (C++20) | Conexão TCP bruta direta e silenciosa sob protocolo `SAL1` imediato após 150ms. | **TCP Puro / SAL1** |

---

## 🚀 Conclusão

A escolha pela **Opção C (Protocolo Híbrido)** representa o ápice da engenharia para o **ShareAudioLite**. Ela resolve de forma elegante e definitiva as limitações de comunicação entre as linguagens Kotlin e C++, sem comprometer os recursos legados (player de navegador) e desbloqueando taxas de latência sub-10ms em conexões de socket diretas para aplicações nativas.

Este plano servirá de mapa de implementação para ambas as frentes de desenvolvimento, assegurando compatibilidade bidirecional estável de longo prazo.
