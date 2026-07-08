# PROBLEMS.md

Registro dos problemas encontrados durante a geração/instalação de APK e o status atual.

---

## 1) `gradlew.bat` ausente no repositório

**Sintoma**
- `.\build.bat` falhava com erro informando que `gradlew.bat` e Gradle global não estavam disponíveis.

**Correção aplicada**
- `build.bat` passou a baixar automaticamente Gradle compatível para `.tools\gradle\` quando wrapper não existe.

**Status**
- ✅ Resolvido.

---

## 2) APK antigo/corrompido sendo instalado por engano

**Sintoma**
- Arquivo em `apks\app-debug.apk` estava inválido (`not a ZIP archive`) e gerava erro ao instalar.

**Correção aplicada**
- `build.bat` agora sempre copia o APK recém-gerado para `apks\` (sobrescrevendo versões antigas).

**Status**
- ✅ Resolvido.

---

## 3) Erro na Android TV: "Ocorreu um problema ao analisar o pacote."

**Dispositivo reportado**
- Modelo: LEAP-S1
- SoC: Amlogic S905X2 (Quad-core ARM Cortex-A53, 64-bit)
- RAM: 2GB DDR4
- Android TV OS: 14
- Build: UKG3.240613.001.01.3.1_20251211
- Kernel: 5.15.170-android14-11-maybe-dirty

**Comportamento**
- APK instala e executa normalmente em smartphone Android.
- Na Android TV, a instalação falha com erro de parse ("Ocorreu um problema ao analisar o pacote"), independente da variante de build ou das correções aplicadas.

**Tentativas de correção já aplicadas (todas sem sucesso)**

1. **Features opcionais para TV no Manifest (v1.4.0+):**
   - `android.hardware.touchscreen` (`required=false`)
   - `android.hardware.faketouch` (`required=false`)
   - `android.hardware.microphone` (`required=false`)
   - `android.software.leanback` (`required=false`)

2. **Ajuste de `targetSdk` para 34** (mantendo `compileSdk` compatível).

3. **Geração de APK com assinatura v1+v2+v3** (`apks\app-debug-tv.apk`).

4. **`applicationIdSuffix` no debug** (`.debug`) para evitar conflito de pacote pré-instalado.

5. **Downgrade de `compileSdk` de 36 para 34 (v1.5.1):**
   - Reduziu `compileSdk` para coincidir com o Android TV OS 14 (API 34).
   - Downgrade de dependências (`coreKtx` 1.18.0 → 1.13.1, `activityCompose` 1.10.1 → 1.9.3) para suportar `compileSdk = 34`.

6. **Remoção do flag `testOnly` (v1.5.2):**
   - Adicionado `android.injected.testOnly=false` em `gradle.properties` para impedir que o AGP injete `android:testOnly="true"` no manifest de debug.

7. **Extração de bibliotecas nativas (v1.5.2):**
   - Adicionado `packaging { jniLibs { useLegacyPackaging = true } }` no `build.gradle.kts` para forçar a extração de `.so` na instalação.

8. **Mudança completa para build de Release (v1.6.0):**
   - Migração do `build.bat` para gerar `assembleRelease` por padrão em vez de `assembleDebug`.
   - Eliminação do flag `android:debuggable="true"` (que era injetado automaticamente pelo Gradle em builds debug).
   - Remoção do `applicationIdSuffix = ".debug"` e `versionNameSuffix = "-debug"`.
   - Signing de release com fallback automático para `debug.keystore`.
   - APK unificado: um único arquivo `apks/ShareAudioLite.apk`.

9. **Ajuste de `minSdk` de 23 para 29 (v1.6.0):**
   - O app requer `AudioPlaybackCaptureConfiguration` (Android 10 / API 29). O `minSdk = 23` anterior era inconsistente.

10. **Desativação de lint vital no release (v1.6.0):**
    - Adicionado `lint { checkReleaseBuilds = false }` para evitar falsos-positivos bloqueando o build de release.

**Verificação do manifest compilado no APK de release (v1.6.0)**
```
package="com.sevenleo.shareaudiolite"
android:debuggable         → AUSENTE (false)
android:testOnly           → AUSENTE (false)
android:versionName="1.6.0"
android:minSdkVersion=29
android:targetSdkVersion=34
android:compileSdkVersion=34
platformBuildVersionCode=34
```

**Conteúdo do APK (arquiteturas nativas)**
```
lib/arm64-v8a/   (ARM 64-bit)  ✅
lib/armeabi-v7a/ (ARM 32-bit)  ✅
lib/x86/         (Intel 32-bit) ✅
lib/x86_64/      (Intel 64-bit) ✅
```
O APK é universal e contém bibliotecas para todas as arquiteturas.

**Hipóteses restantes a investigar**
- Firmware customizado da LEAP-S1 pode ter restrições proprietárias adicionais no Package Installer que impedem a instalação de APKs sideloaded não baixados da Play Store.
- O firmware da TV pode rodar Android em modo 32-bit apesar do SoC 64-bit, e pode ter incompatibilidades específicas com a tabela de recursos compilada pelo AGP 9.1.1.
- Possível restrição de política de segurança do fabricante (OEM lock) que bloqueia qualquer APK não assinado com chave de produção da Google Play Store.
- Possível necessidade de usar `adb install` via cabo USB/rede para contornar restrições do instalador on-device.

**Status**
- ⚠️ Ainda em aberto. Todas as correções de manifest, signing, SDK e build type foram aplicadas sem sucesso.

**Arquivos relacionados**
- `app\src\main\AndroidManifest.xml`
- `app\build.gradle.kts`
- `build.bat`
- `gradle.properties`
- `gradle\libs.versions.toml`
- `docs\BUILD.md`
- `docs\CHANGELOG.md`
