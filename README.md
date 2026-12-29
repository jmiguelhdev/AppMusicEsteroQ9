# 🎵 Q9 BT Music (`AppMusicEstero`)

Reproductor de música Bluetooth moderno para **estéreos Android Q9 / NWD (K2401P)**, diseñado con interfaz oscura automotriz de alto contraste, carátulas HD dinámicas, **gráfica de ondas animada sin conexión**, **letra sincronizada tipo karaoke** e integración directa con el servicio Bluetooth nativo del estéreo (`com.bt.BTFeature`).

---

## ✨ Características principales

- **Integración nativa NWD / K2401P (sin root ni ADB)**
  - Enlace Binder directo con `com.bt.ACTION_START_SERVICE` (`com.bt.BTFeature`) y escucha de broadcasts `BTDefine` (`com.bt.ACTION_AVRCP_MUSIC_ID3`, `com.bt.ACTION_BT_MUSIC_PLAY`, `com.bt.ACTION_BT_MUSIC_PAUSE`, `com.nwd.ACTION_A2DP_INFO_SINK`, etc.).
  - Compatible también con `MediaSessionManager`, `BluetoothMediaBrowserService` (AVRCP Controller), notificaciones multimedia y teclas media estándar en otros dispositivos Android.
- **Interfaz automotriz en Jetpack Compose**
  - Tema oscuro pensado para conducción nocturna, controles grandes y navegación superior con reloj en vivo y chip del teléfono conectado (`iPhone` / `Android`).
  - **Paleta ambiental dinámica** extraída automáticamente de los colores de la carátula (`ColorExtractor`, sin librerías externas).
- **Carátula HD + modo offline con ondas**
  - Si el estéreo no transmite la carátula por Bluetooth y hay internet, obtiene automáticamente **carátula 600×600 HD**, álbum, género, año y duración desde la API pública de **iTunes** (con caché en memoria y validación de artista).
  - Cuando **no hay internet** (o no hay carátula), cambia automáticamente a un **visualizador de ondas armónicas y barras de espectro animadas**.
- **Letra sincronizada tipo karaoke**
  - Obtiene letras en formato LRC desde **LRCLIB** (`lrclib.net`), resalta la línea activa y hace *auto-scroll* suave sincronizado con la reproducción.
  - Respaldo automático a letra plana cuando no existe versión sincronizada.
- **Controles completos**
  - **Play / Pause**, **Anterior**, **Siguiente**, **Detener**, **Aleatorio**, **Repetir**.
  - **Volumen y silencio reales del estéreo** vía `BTFeature.setSpeakerVolume` / `setBtMusicMute` (con respaldo a `AudioManager.STREAM_MUSIC`).
  - Ocultación automática de `-10s / +10s` cuando la fuente es NWD (que no expone *seek*).
- **Herramientas integradas de diagnóstico**
  - **Cola BT**: cola de reproducción y navegación AVRCP.
  - **Datos BT**: dispositivos emparejados, escáner Bluetooth, sonda RFCOMM/SPP, metadatos completos recibidos, capacidades, apps BT detectadas, **inspector NWD** y registro de eventos en vivo.
  - **Ajustes**: estado de permisos, pantalla siempre encendida, bloqueo horizontal, **Modo demo** y exportación de APKs NWD a `Descargas`.

---

## 🛠️ Protocolo NWD (`com.bt.BTFeature`) documentado

Durante el desarrollo se probó sobre una unidad **Q9 / NWD K2401P** (`K2401P_JYT_S217101`, chip `8800_BT5.4_WIFI6`, `BC8-Android`), identificando la interfaz AIDL y broadcasts usados por `com.nwd.bt.music`:

| Transacción / Broadcast | Valor / ID | Uso |
|---|---|---|
| Service Intent | `com.bt.ACTION_START_SERVICE` | Enlace al servicio `com.bt.BTFeature` |
| `playControl(int)` | TX `23` (`0=PLAY, 1=PAUSE, 2=NEXT, 3=PREV, 4=FORCE_PLAY`) | Control de reproducción |
| `isBTMusicPlaying()` | TX `24` | Estado real de reproducción |
| `isConnectHFP/A2DP/AVRCP` | TX `35` / `36` / `37` | Estado de perfiles BT |
| `getConnectDevice()` | TX `38` | `Parcel` de `com.bt.BTDevice` (nombre y MAC) |
| `setBtMusicMute(bool)` / `isBtMusicMute()` | TX `39` / `59` | Silencio BT |
| `connectA2dp(String)` / `disconnectA2dp()` | TX `53` / `54` | Conexión A2DP |
| `setSpeakerVolume(int)` / `getMax/getSpeakerVolume` | TX `55` / `56` / `57` | Volumen del estéreo |
| `queryA2dpId3Info()` | TX `60` | Solicita ID3 actual |
| `com.bt.ACTION_AVRCP_MUSIC_ID3` | Broadcast | `extra_avrcp_id3_title`, `extra_avrcp_id3_artist`, `extra_avrcp_album_artist_uri` |
| `com.bt.ACTION_BT_MUSIC_PLAY` / `PAUSE` | Broadcast | Cambio de estado |

---

## 🏗️ Arquitectura del proyecto

```text
app/src/main/java/com/jmhsg/appmusicestero/
├── MainActivity.kt                        # Permisos, edge-to-edge, pantalla encendida y rotación
├── data/
│   ├── BluetoothMediaRepository.kt        # Orquestador unificado (NWD + MediaSession + BT + Demo)
│   ├── NwdBtBridge.kt                     # Cliente Binder directo para com.bt.BTFeature
│   ├── BluetoothSppProbe.kt               # Sonda RFCOMM/SPP de diagnóstico (3 estrategias)
│   └── OnlineArtworkFetcher.kt            # Carátulas HD (iTunes) + letras karaoke LRC (LRCLIB)
├── model/
│   └── MediaModels.kt                     # Modelos de estado, metadatos, dispositivos y letras
├── service/
│   └── MediaNotificationListenerService.kt# Lector de MediaSession y notificaciones multimedia
├── ui/
│   ├── StereoApp.kt                       # Barra superior, navegación y fondo ambiental dinámico
│   ├── components/PlayerComponents.kt     # Carátula, ondas de audio, karaoke, seek y controles
│   ├── screens/                           # Player, Browse/Cola, Datos BT y Ajustes
│   └── theme/                             # Paleta oscura automotriz y tipografía
├── util/                                  # Extractor de paleta de color y formato de tiempo
└── viewmodel/StereoViewModel.kt           # StateFlow y ticker de progreso (500 ms)
```

---

## 🚀 Requisitos y compilación

- **Android Studio** reciente (AGP `9.5.3`, Kotlin `2.2.10`, Compose BOM `2025.12.00`)
- **JDK 21** (o JDK 17+)
- **Android 10+** (`minSdk = 29`, `targetSdk = 37`)

```bash
./gradlew assembleDebug
```

El APK generado queda en:

```text
app/build/outputs/apk/debug/app-debug.apk
```

---

## ⚙️ Puesta en marcha en el estéreo

1. Instala el APK en tu estéreo Android Q9 / NWD.
2. En **Ajustes**, concede:
   - **Permiso Bluetooth (Dispositivos cercanos)** (en Android 12+).
   - **Acceso a notificaciones (MediaSession)** si también usas apps estándar de Android.
3. Empareja y reproduce música desde tu **iPhone** o **Android** en el estéreo; **Q9 BT Music** se enlazará automáticamente con `com.bt.BTFeature` y mostrará canción, artista, carátula (o ondas offline), letra karaoke y controles.

---

## ⚠️ Aviso

- Las integraciones con `com.bt.BTFeature` fueron probadas en un estéreo **NWD / JYT K2401P**; en otras variantes de firmware (FYT, Topway, TS10, etc.) puede variar el servicio BT.
- **No subas APKs propietarios de fábrica** (`com.nwd.*.apk`) al repositorio público.
- Las carátulas y letras online se obtienen de APIs públicas de terceros (**iTunes Search API** y **LRCLIB**) cuando el dispositivo tiene conexión a internet.
