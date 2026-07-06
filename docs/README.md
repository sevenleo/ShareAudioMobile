# ShareAudioLite - Transmissão de Áudio em Tempo Real via Rede Local

O **ShareAudioLite** é um aplicativo Android inovador projetado para capturar e transmitir o áudio do sistema (músicas, jogos, players de mídia) em tempo real para qualquer navegador na mesma rede local, com o mínimo absoluto de latência.

---

## 🚀 Como Funciona?

O aplicativo inicializa um servidor HTTP e WebSocket de alto desempenho diretamente no celular Android. Ao acessar o endereço disponibilizado (ou escanear o QR Code) em qualquer outro dispositivo conectado à mesma rede Wi-Fi, o usuário pode escutar o áudio do celular de forma instantânea, limpa e sincronizada.

---

## ⚡ Modos de Latência e Qualidade

O aplicativo oferece 3 modos de sintonia refinada de áudio, permitindo que você adapte a transmissão ao seu ambiente de rede e preferência de uso:

### 1. 🎨 Modo Qualidade (Opus Codec)
* **Tecnologia:** Compressão inteligente via codec de áudio industrial **Opus** (MediaCodec nativo a 128kbps, estéreo, 48kHz).
* **Buffer de Reprodução Web:** ~15ms (latência total de ponta a ponta ~40ms).
* **Tamanho do Bloco de Captura:** 4096 bytes (21.3ms).
* **Uso Recomendado:** Ouvir músicas, assistir a vídeos e transmissões de alta fidelidade onde a qualidade sonora cristalina é prioritária. O consumo de banda é extremamente reduzido e é virtualmente imune a oscilações normais de redes Wi-Fi.

### 2. ⚖️ Modo Equilibrado (PCM Direct)
* **Tecnologia:** Transmissão de áudio digital bruto de 16 bits PCM (estéreo, 48kHz) em pedaços de tamanho médio.
* **Buffer de Reprodução Web:** ~10ms (latência total de ponta a ponta ~20ms).
* **Tamanho do Bloco de Captura:** 2048 bytes (10.6ms).
* **Uso Recomendado:** O ponto de equilíbrio ideal. Oferece uma latência notavelmente reduzida sem introduzir chiados ou cortes comuns de conexões móveis instáveis. Perfeito para uso diário em notebooks ou TVs.

### 3. ⚡ Modo Ultrafast (PCM Direct Micro-Buffer)
* **Tecnologia:** Transmissão de áudio puro PCM (16 bits, estéreo, 48kHz) sem nenhum processamento intermediário e com micro-buffers adaptativos extremistas.
* **Buffer de Reprodução Web:** ~3ms (latência total de ponta a ponta sub-10ms).
* **Tamanho do Bloco de Captura:** 1024 bytes (5.3ms).
* **Uso Recomendado:** Atividades de precisão absoluta, como jogos competitivos e monitoramento de áudio ao vivo. Devido ao buffer quase inexistente, este modo exige uma conexão Wi-Fi de alta estabilidade e sinal forte para evitar estalos na reprodução.

---

## 🛠️ Requisitos e Recursos Técnicos

* **Versão Mínima do Android:** Android 10 (API 29+) para suporte à API de Captura de Reprodução de Áudio (`AudioPlaybackCapture`).
* **Formatos Suportados:** Áudios não protegidos por DRM (streams do Chrome, YouTube, jogos, Spotify, etc.). Áudios protegidos por políticas restritivas do aplicativo de origem podem ser silenciados pelo próprio sistema Android.
* **Segurança:** A captura requer consentimento explícito em tempo real do usuário por meio do prompt de gravação de tela/áudio nativo do Android.
* **Interface:** Totalmente projetada seguindo as diretrizes do **Material Design 3 (M3)**, com suporte a cores dinâmicas e transições visuais fluidas.
