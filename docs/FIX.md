# 🧰 Lista de tarefas de correção de código

Este arquivo foi criado durante a auditoria documental solicitada. As tarefas abaixo são problemas ou riscos observados na implementação; nenhum código foi alterado nesta revisão. Cada item inclui a localização, o comportamento observado, o impacto e um critério de aceite para o agente responsável pela implementação.

## Prioridade alta

### [ ] FIX-001 — Tornar o cliente Web independente da Internet

- **Localização:** `app/src/main/java/com/sevenleo/shareaudiomobile/AudioStreamingService.kt`, função `getReceiverHtml()`, referências próximas às linhas 715–720.
- **Problema:** o HTML servido pela LAN carrega Tailwind por `https://cdn.tailwindcss.com`, Inter por `fonts.googleapis.com` e Material Symbols por Google Fonts. O áudio é local, mas a página pode perder estilo, ícones ou legibilidade quando o dispositivo não tem Internet.
- **Impacto:** contradiz a expectativa de funcionamento totalmente local e o item pendente de `docs/PLAN.md`; também torna o primeiro carregamento dependente de serviços externos.
- **Tarefa:** substituir as dependências remotas por CSS/ícones/fontes empacotados ou por recursos nativos mínimos, preservando o layout e os estados atuais.
- **Aceite:** abrir `/` em um navegador sem acesso externo, verificar que layout, tema, ícones, conexão PCM/Opus e mensagens continuam funcionais.

### [ ] FIX-002 — Não bloquear todos os clientes por causa de uma escrita lenta

- **Localização:** `AudioStreamingService.kt`, funções `broadcastPacket()` e `broadcastPcmPacket()`.
- **Problema:** o `clientMutex` permanece adquirido durante `getOutputStream()`, `write()` e `flush()` de cada cliente. Um cliente TCP lento ou travado bloqueia a transmissão para os demais e pode atrasar o loop de captura/encoder.
- **Impacto:** estalos, aumento de latência e falsa indisponibilidade para todos os receptores quando apenas um cliente está com problema.
- **Tarefa:** separar o snapshot/atualização da coleção protegida da escrita de rede, ou criar uma fila por cliente com política explícita de descarte e remoção após erro. A correção deve manter o contador consistente e fechar clientes órfãos.
- **Aceite:** simular um cliente que não consome dados e confirmar que outro cliente continua recebendo áudio dentro da latência esperada; confirmar que o cliente lento é removido sem derrubar o restante.

## Prioridade média

### [ ] FIX-003 — Selecionar e anunciar a interface LAN correta

- **Localização:** `AudioStreamingService.kt`, função `getLocalIpAddress()`.
- **Problema:** a função retorna o primeiro IPv4 não-loopback encontrado, ignorando prioridade de Wi-Fi, interfaces VPN, Ethernet secundária, hotspot, emulador e outras interfaces virtuais. Apenas o prefixo `10.0.2.*` é filtrado.
- **Impacto:** a GUI, a notificação e o QR Code podem anunciar um IP inacessível ao receptor, apesar de o servidor estar ativo.
- **Tarefa:** definir uma seleção determinística da interface de serviço desejada, preferindo uma rota LAN válida; tratar múltiplos endereços e manter fallback explícito quando a plataforma não expuser a interface esperada.
- **Aceite:** testar aparelho com Wi-Fi + VPN, hotspot e múltiplas interfaces; a URL anunciada deve ser alcançável por outro dispositivo na LAN selecionada.

### [ ] FIX-004 — Tornar a detecção HTTP/SAL1 independente de `InputStream.available()`

- **Localização:** `NetworkSyncManager.kt`, função `detectClientProtocol()`.
- **Problema:** a decisão de ler os quatro bytes depende de `available()`. Esse método não representa de forma geral a quantidade de bytes que chegará pela rede; em implementações diferentes pode retornar zero mesmo quando a leitura bloqueante seria válida.
- **Impacto:** clientes HTTP podem ser classificados como nativos ou ter o prefixo lido de maneira incompleta; clientes nativos podem aguardar o SAL1 sem uma política clara de timeout de leitura.
- **Tarefa:** usar leitura com timeout real no socket, ou uma camada de probing que preserve exatamente os bytes lidos, mantendo a janela de 150 ms e o suporte a cabeçalho parcial.
- **Aceite:** testar envio fragmentado de `GET ` (um byte por vez), envio atrasado e conexão nativa silenciosa; o resultado deve ser determinístico e sem perda do prefixo.

### [ ] FIX-005 — Formalizar a negociação SAL1 do receptor Android

- **Localização:** `AudioReceiverService.kt`, sonda inicial em `startReceiver()`.
- **Problema:** o receptor Android sempre envia `GET /info`. Portanto, contra o transmissor Android atual, ele negocia HTTP; o ramo que interpreta `SAL1` só é exercitado se outro servidor responder SAL1 mesmo após essa sonda ou se houver uma implementação externa compatível.
- **Impacto:** a documentação pode sugerir uma simetria que o código não garante, e a compatibilidade Mobile-to-Mobile por socket nativo fica sem um caminho de seleção explícito.
- **Tarefa:** decidir e implementar um contrato único: manter a sonda HTTP e documentar SAL1 como fallback externo, ou adicionar uma sonda nativa/estratégia de negociação que permita solicitar SAL1 sem ambiguidade. Preservar compatibilidade com Desktop.
- **Aceite:** demonstrar em teste automatizado ou manual os pares Android→Android, Android→Desktop e Desktop→Android, identificando claramente HTTP ou SAL1 em cada caso.

### [ ] FIX-006 — Validar rotas HTTP por caminho exato

- **Localização:** `AudioStreamingService.kt`, `handleClientConnection()`.
- **Problema:** o teste `path.startsWith("/stream")` aceita caminhos como `/stream-invalid` como se fossem o stream. A rota `/info` também não aceita query string, enquanto `/` aceita `/?...` explicitamente.
- **Impacto:** clientes ou scanners podem receber uma resposta de stream para uma rota inválida, dificultando diagnóstico e ampliando a superfície de comportamento não especificado.
- **Tarefa:** normalizar caminho e query, aceitar apenas `/stream` e `/info` conforme contrato e responder 404 para variações não documentadas.
- **Aceite:** `/stream` funciona; `/stream-invalid`, `/stream/extra` e outras rotas não contratadas retornam 404; query strings têm comportamento documentado e testado.

## Prioridade baixa / validação

### [ ] FIX-007 — Adicionar testes de contrato para protocolo e estados

- **Localização:** testes em `app/src/test` e, quando necessário, `app/src/androidTest`.
- **Problema:** os testes existentes cobrem preferências e exemplos, mas não há uma suíte visível para `/info`, framing Opus, cabeçalho SAL1, fragmentação TCP, múltiplos clientes, reconexão ou reinício de modo.
- **Impacto:** divergências entre documentação, servidor e clientes podem reaparecer sem falha automática.
- **Tarefa:** criar o menor conjunto de testes que cubra construção/validação SAL1, valores dos três modos, parsing de frames parciais, rotas HTTP, estados `Stopped/Starting/Streaming/Error` e reconexão.
- **Aceite:** os testes falham quando se altera magic, endianness, campos de `/info`, tamanho dos frames ou intervalo de reconexão.

### [ ] FIX-008 — Verificar suporte real ao encoder/decoder Opus por dispositivo

- **Localização:** `AudioStreamingService.kt`, configuração do encoder; `AudioReceiverService.kt` e `OpusCodecConfig.kt`, configuração do decoder.
- **Problema:** a pipeline depende de suporte de `MediaCodec` do dispositivo e de CSD/frames sem cabeçalho Ogg. A implementação registra o erro, mas a compatibilidade efetiva não está garantida por um teste de hardware.
- **Impacto:** Efficient pode iniciar, mas não produzir PCM em determinados aparelhos; o usuário recebe falha tardia ou silêncio.
- **Tarefa:** validar em dispositivos Android reais, registrar capacidade do codec e exibir erro acionável quando o modo não puder ser inicializado; manter Balanced/Fast como fallback de usuário.
- **Aceite:** testar Mobile-to-Mobile e Desktop-to-Mobile, confirmar áudio audível, frames decodificados e comportamento explícito em aparelho sem codec compatível.

### [ ] FIX-009 — Revisar política de escrita e memória do player Web

- **Localização:** HTML/JavaScript em `getReceiverHtml()`, funções `readStream()` e `playAudioBuffer()`.
- **Problema:** `readStream()` concatena `Uint8Array` a cada leitura e agenda `AudioBufferSourceNode` sem limite explícito de quantidade de nós ou de crescimento do atraso.
- **Impacto:** sob rede rápida, o custo de cópia pode crescer e muitos nós agendados podem aumentar memória/latência antes que o `dropThreshold` descarte dados.
- **Tarefa:** medir o comportamento real e, se necessário, usar um acumulador/queue com limite de memória e política de descarte alinhada aos três modos. Não trocar o algoritmo sem evidência de regressão.
- **Aceite:** teste prolongado em cada modo mantém memória e latência bounded, e o player se recupera de jitter sem crescimento ilimitado.
