# SmartTV Gamer Home

Launcher nativo, ultraleve (**~50 KB**, zero dependências externas, sem anúncios) para **Android TV / Google TV** — criado para extrair máxima fluidez em TVs com 2 GB de RAM, com detecção automática de **console de videogame (Xbox / PS5 / Switch)**, **canais abertos de antena** e **clima local em tempo real**.

![Tela Inicial — SmartTV Gamer Home](docs/screenshot-home.png)

## Principais Recursos

- **Detecção automática de Console + Porta HDMI:** consulta `TvInputManager` (rótulo customizado + HDMI-CEC) e adapta automaticamente a **logo vetorial oficial**, a cor do card e a entrada HDMI para **Xbox**, **PlayStation (PS5/PS4)** ou **Nintendo Switch**. Segure **OK** no card para escolher manualmente console ou porta HDMI.
- **Canais Abertos (Antena / DTV) automáticos em qualquer cidade:** detecta dinamicamente os canais sintonizados via `TvInputInfo.TYPE_TUNER` + `TvContract.Channels` (separando canais abertos de listas de streaming) e lista todas as entradas HDMI/AV no menu suspenso.
- **Clima ao vivo com detecção automática de cidade:** identifica sua cidade automaticamente por IP e busca temperatura atual, **previsão hora a hora** e **semana completa (7 dias)** pela API gratuita [Open-Meteo](https://open-meteo.com/) (sem API key). Pressione **OK** na faixa de clima para ver 12 horas detalhadas ou **trocar de cidade manualmente**.
- **Atalho direto para Instalar Apps:** abre a Google Play Store em 1 clique e atualiza automaticamente a grade de aplicativos sempre que um novo app é instalado.
- **Ultra-leve e otimizado para controle remoto (D-Pad):** APK de ~50 KB sem frameworks pesados, banners oficiais em alta definição, fixação de favoritos (**segure OK** em qualquer app), monitor de rede/RAM livre ao vivo e botão **⚡ Limpar RAM**.

![Menu Suspenso de Canais Abertos](docs/screenshot-channels.png)

## Como Instalar via ADB (Android TV / Google TV)

1. Ative **Opções do desenvolvedor → Depuração USB** na TV e anote o IP dela.
2. Compile ou baixe o `SmartTVGamerHome.apk` e instale via ADB:

```bash
adb connect <IP_DA_TV>:5555
adb install -r SmartTVGamerHome.apk
# Permissão oficial para listar os canais abertos (antena) no menu suspenso:
adb shell pm grant com.custom.tclhome android.permission.READ_TV_LISTINGS
```

3. *(Opcional)* Para definir como tela inicial nativa sem o launcher pesado padrão:

```bash
adb shell pm disable-user --user 0 com.google.android.tvlauncher
adb shell am start -a android.intent.action.MAIN -c android.intent.category.HOME
```

Para reverter ao launcher original do Google a qualquer momento:

```bash
adb shell pm enable com.google.android.tvlauncher
```

## Como Compilar do Zero

Requer **JDK 17** e **Android SDK** (`platforms;android-33` e `build-tools;33.0.2`):

```powershell
.\build.ps1 -SdkPath "C:\caminho\do\android-sdk"
# Ou compilando e instalando direto na TV:
.\build.ps1 -SdkPath "C:\caminho\do\android-sdk" -TvIp "192.168.0.17"
```

## Licença

Distribuído sob a licença **MIT**. Veja [LICENSE](LICENSE).
