# CHANGELOG - ShareAudioLite

Este arquivo registra o histórico de alterações, melhorias, otimizações e correções feitas no ecossistema do aplicativo **ShareAudioLite**.

---

## [v1.2.0] - 2026-07-05 (Atualização Atual)
### 🚀 Adicionado
* **Novo Seletor de Modos de Transmissão (3 Opções):**
  * Substituição do interruptor liga/desliga clássico "Modo Ultrafast" por uma interface limpa, informativa e moderna contendo cartões dinâmicos com seletores para os modos: **Qualidade**, **Equilibrado** e **Ultrafast**.
* **Modo Equilibrado (Balanced Mode):**
  * Criação do modo intermediário focado em balancear estabilidade de conexão e baixíssima latência usando buffers de 2048 bytes e agendador WebAudio dinâmico de 10ms.
* **Modo Qualidade com Opus Codec Reintroduzido:**
  * Reincorporado o encoder nativo `MediaCodec` para Opus a 128kbps, garantindo fidelidade sonora máxima e menor uso de largura de banda.
* **Documentação Oficial:**
  * Criação da pasta de documentação `/docs` contendo os arquivos descritivos `README.md`, `CHANGELOG.md` e `DESIGN.md`.

### ⚡ Otimizações
* **Jitter Buffer Adaptativo Unificado:**
  * O player web (JavaScript) agora ajusta dinamicamente os parâmetros de descarte de pacotes atrasados e o alvo de buffer com base na seleção de modo enviada pelo servidor Android.
* **Reinicio de Pipeline Suave:**
  * Alterações de modos no painel de configurações realizam o reinício imediato e automático do pipeline de captura em segundo plano sem a necessidade de intervenção manual do usuário.

---

## [v1.1.0] - Histórico Recente
### 🚀 Adicionado
* **Suporte Nativo a PCM:**
  * Introdução da transmissão de áudio PCM de 48,000Hz diretamente pela porta HTTP, simplificando os processos e removendo overhead de compressão quando a latência mínima é desejada.
* **Otimização de Buffers:**
  * Redução agressiva no tamanho de buffers internos de leitura do microfone/sistema do Android.

### 🐛 Corrigido
* **Bugs de Concorrência de Threads:**
  * Correção de concorrência ao gerenciar multiplos clientes conectados simultaneamente ao servidor HTTP.

---

## [v1.0.0] - Versão Inicial
### 🚀 Adicionado
* **Captura de Áudio Interno:**
  * Uso da API de captura nativa do Android Q+ (`AudioPlaybackCaptureConfiguration`).
* **Servidor HTTP Embarcado:**
  * Servidor web leve rodando em porta local (8080) distribuindo o player web autônomo em HTML5 com visualizadores e controles de áudio dinâmicos.
* **Geração de QR Code:**
  * QRCode interativo para pareamento rápido de dispositivos na mesma Wi-Fi.
