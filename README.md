# Personal Limits

App para iPhone, iPad y Apple Watch (SwiftUI) que muestra los límites de uso de
**Claude** (Pro/Max, el mismo dato que `/usage` en Claude Code), **Codex** (ChatGPT Plus/Pro),
**Cursor**, **GitHub Copilot** y **Grok**, en **español e inglés**, con:

- **Widgets** de pantalla de inicio (pequeño, mediano, grande, extragrande en iPad) y de
  pantalla bloqueada (circular, rectangular, inline) con cuenta atrás hasta el reinicio.
- **Apple Watch**: app y complicaciones (circular, esquina, rectangular, inline)
  sincronizadas desde el iPhone por WatchConnectivity.
- **Actualización en segundo plano** (`BGAppRefreshTask`) y refresco propio del widget
  cada 15–30 min, con renovación de tokens serializada entre app y widget.
- **Varias cuentas por proveedor** (p. ej. dos de Claude, personal y trabajo), cada una con su
  tarjeta, su historial, su apodo opcional y su propio widget si se elige en la configuración.
- **Historial de uso** con gráficos (24 h, 7, 30 y 90 días o todo): consumo contando reinicios,
  cambio neto, pico, ritmo medio, consumo por hora/día, lista de cambios, proyección de la sesión
  actual ("a este ritmo llegarás al límite a las…") y exportación a CSV. Solo en el dispositivo.
- **Envío a un ESP32** por Wi‑Fi para reflejar el uso con NeoPixels (firmware en `firmware/`)
  y sección para pedir el módulo ya montado en Etsy.
- **Sin anuncios** ni SDK de terceros.
- **Sitio web** para GitHub Pages en `docs/` (landing, privacidad, términos, soporte).

Usa endpoints no documentados de Claude Code y Codex CLI que pueden cambiar sin aviso.

El repositorio incluye además una segunda app —**Android e iPhone/iPad**— en Kotlin
Multiplatform (`composeApp/`), con el mismo panel, historial y proveedores, y renovación de
tokens con `refresh_token`. La app Swift se conserva intacta; los detalles están más abajo.

## Estructura

```
project.yml                 Especificación XcodeGen (el .xcodeproj generado también está en el repo)
App/                        App iOS/iPadOS (vistas, OAuth en Safari, anuncios, puente con el Watch)
  Store/StoreLinks.swift    URLs públicas: web, privacidad, soporte, Etsy, App Store
  Watch/WatchBridge.swift   Envía las lecturas al reloj y atiende sus peticiones
  Views/History/            Pantalla de historial (gráficos, cifras, cambios, exportar CSV)
Widget/                     Extensión WidgetKit iOS (configurable: Todos / Claude / Codex)
Watch/                      App watchOS (SwiftUI) + WatchSessionManager
WatchWidget/                Complicaciones watchOS (WidgetKit)
Shared/                     Código común (proveedores, OAuth, llavero, caché, cliente ESP32)
  History/                  Historial en disco (App Group) y su análisis: reinicios, consumo, proyección
firmware/esp32_limits/      Sketch Arduino para ESP32 + NeoPixels
docs/                       Sitio web estático para GitHub Pages
composeApp/                 App Android/iOS en Kotlin Multiplatform + Compose
iosApp/                     Host SwiftUI mínimo y .xcodeproj de la app KMP
gradle/, gradlew, *.gradle.kts, settings.gradle.kts, gradle.properties  Build del proyecto KMP
```

## Requisitos (app Swift)

- Xcode 26 (o 16+), iPhone con iOS 17+, Apple Watch con watchOS 10+ (opcional).
- Para probar: un Apple ID (cuenta gratuita). Para publicar: Apple Developer Program (99 $/año).
- Opcional: [XcodeGen](https://github.com/yonaskolb/XcodeGen) (`brew install xcodegen`) si editas `project.yml`.

## Instalar en el iPhone (cuenta gratuita)

1. Abre `PersonalLimits.xcodeproj` en Xcode.
2. En **Xcode → Settings → Accounts** añade tu Apple ID si no está.
3. En cada target (**PersonalLimits**, **PersonalLimitsWidget**, **PersonalLimitsWatch**,
   **PersonalLimitsWatchWidget**) → *Signing & Capabilities* → *Team*: tu equipo.
   - Si otro Apple ID ya usa el bundle ID, cambia `com.ericmargay.personallimits` (y los sufijos
     `.widget`, `.watchkitapp`, `.watchkitapp.widget`) en `project.yml`, el App Group
     `group.com.ericmargay.personallimits` en los cuatro `.entitlements` y en `Shared/AppConfig.swift`,
     y `WKCompanionAppBundleIdentifier` en `Watch/Info.plist`. Regenera con `xcodegen generate`.
4. Conecta el iPhone, elige el dispositivo y pulsa **Run** (⌘R).
5. En el iPhone: **Ajustes → General → VPN y gestión de dispositivos → confía** en tu Apple ID.
6. Activa **Ajustes → General → Actualización en segundo plano** para Personal Limits.

Con cuenta gratuita la firma caduca a los **7 días** (vuelve a pulsar Run) y hay un máximo de
10 App IDs nuevos por semana (esta app usa 4: app, widget, watch app, watch widget).

## Conectar proveedores

En **Ajustes → Proveedores → Conectar**:

- **Claude**: se abre Safari con el inicio de sesión de Claude. La app pide únicamente el scope
  de lectura (`user:profile`): el token puede leer el uso pero **no** enviar prompts ni gastar cuota.
  Se muestran sesión (5 h), semana y, solo en planes Max/Team, las ventanas semanales por modelo
  (Fable, Opus…) que Anthropic devuelve en la lista `model_scoped` con su `display_name`, igual que
  hace `/usage` en Claude Code. En planes Pro esos modelos se pagan con créditos y aparecen en la fila
  "Uso extra" (saldo `spend`). Las claves experimentales desconocidas se ignoran, como en Claude Code.
  En el ESP32 puedes mapear la ventana por modelo con el índice 2 en `LED_SEGMENTS`.
- **Codex**: inicio de sesión de OpenAI. El token se renueva solo cuando caduca.
- **Cursor**: se abre la página de aprobación de Cursor ("Yes, Log In") y la app sondea hasta
  recibir el token, igual que el CLI de Cursor. Muestra el uso del plan del ciclo actual y el gasto
  bajo demanda.
- **GitHub Copilot**: flujo de código de dispositivo. La app muestra un código, lo copias en
  github.com/login/device y la conexión se completa sola. Muestra peticiones premium del mes (o chat
  y autocompletado en el plan gratuito).
- **Grok**: OAuth de xAI con el cliente público de grok-cli; muestra los créditos del periodo.

Los endpoints de Cursor, Copilot y Grok tampoco están documentados; su parseo es tolerante pero
puede necesitar ajustes cuando se prueben con cuentas reales.

Los tokens se guardan en el llavero (compartido con el widget mediante el App Group) y nunca
salen del dispositivo salvo hacia la API del proveedor.

**Alternativa**: *Pegar credenciales de otro equipo…* acepta el contenido de
`~/.claude/.credentials.json`, de `~/.codex/auth.json` o un token suelto. Estos tokens no se
renuevan desde el iPhone (para no invalidar los del Mac); el de Claude caduca en unas 8 h.

### Varias cuentas del mismo proveedor

Con un proveedor ya conectado, **Ajustes → Proveedores → Añadir cuenta** inicia sesión otra vez en
una ventana privada del navegador (sin las cookies de Safari), para poder entrar con otra cuenta.
En Copilot hay que cambiar de cuenta en github.com antes de introducir el código. Cada cuenta tiene
un menú para cambiarle el nombre ("Trabajo"), volver a iniciar sesión o desconectarla.

Cada cuenta se guarda con una clave `AccountKey` (`Shared/Models/AccountKey.swift`): la primera de
cada proveedor usa la clave de siempre (`claude`, `codex`…), así que las instalaciones anteriores
no necesitan migrar nada; las siguientes usan `claude.0abc123`. Tras iniciar sesión,
`App/Auth/AccountResolver.swift` decide a qué cuenta pertenece el token: si ya estaba conectada
(mismo id o correo) la actualiza en vez de duplicarla, y si es una cuenta desconectada que dejó
historial reutiliza su clave para que el historial continúe.

## App Android e iOS en Kotlin Multiplatform (`composeApp/`)

Port de la app Swift a **Kotlin Multiplatform + Compose Multiplatform**, con el mismo dominio
(modelos, proveedores, historial, alertas) y una interfaz propia en español, solo en tema oscuro
("instrumento nocturno": fondo casi negro, superficies de cristal, diales y cifras tabulares).
Paquete `com.ericmargay.personallimits`, nombre visible **Límites**.

Qué incluye hoy:

- **Panel**: dial grande con la ventana más exigida, filtros por proveedor, una tarjeta por cuenta
  con micro-diales, cuenta atrás, tendencia de 24 h y fila de créditos con importes.
- **Historial**: gráfico de área, consumo por hora/día, lista de cambios y proyección de la sesión
  actual. Se guarda solo en el dispositivo.
- **Ajustes**: cuentas (añadir, apodo, reconectar, desconectar), historial y datos de ejemplo.
- Proveedores: **Claude, Codex, Cursor, GitHub Copilot** (código de dispositivo real) y **Grok**.
- Varias cuentas por proveedor con la misma regla de claves que la app Swift (`claude`,
  `claude.0abc123`) y varias ventanas (`model_scoped`) en Claude.
- **Renovación de tokens** con `refresh_token` (siguiente apartado).

### Renovación de tokens

Cuando el token caduca —o el proveedor responde 401 al pedir el uso— la app pide uno nuevo a
`platform.claude.com/v1/oauth/token`, `auth.openai.com/oauth/token` o `auth.x.ai/oauth2/token`
con el cliente público de cada CLI (sin client secret): JSON para Claude y Codex, formulario para
Grok, repitiendo el `scope` **concedido**. El par nuevo se guarda; si la respuesta no trae
`refresh_token` se conserva el usado y, si llega un `id_token` (Codex), se actualizan correo e id
de cuenta de ChatGPT que necesita la API de uso. Las renovaciones se serializan con un `Mutex` y
se relee el almacén dentro de la sección crítica: así no se gasta dos veces un refresh token que
rota. `invalid_grant`, `invalid_scope` y los 401 se tratan como sesión caducada.

Esto cubre también los tokens importados de `~/.claude/.credentials.json` y `~/.codex/auth.json`:
al renovarlos, **el refresh token rota** y la copia del ordenador puede quedar invalidada (la app
Swift no los renueva justo por eso). Si prefieres no rotarlos, pega solo el access token.

### Estructura

```
composeApp/src/commonMain/kotlin/…/core/   modelos, proveedores, refresh, historial, alertas, estado
composeApp/src/commonMain/kotlin/…/ui/     tema, componentes y pantallas Compose
composeApp/src/androidMain/                MainActivity y actuales (SharedPreferences, Ktor CIO)
composeApp/src/iosMain/                    MainViewController y actuales (NSUserDefaults, Ktor Darwin)
composeApp/src/desktopMain/                harness de escritorio y `renderShots` para capturas
composeApp/src/desktopTest/                pruebas de renovación con Ktor MockEngine
iosApp/                                    host SwiftUI mínimo con el .xcodeproj
```

### Compilar y probar

Requisitos: JDK 17+, Android SDK 36 (`platforms;android-36`, `build-tools;36.0.0`) y Xcode para
iOS. `local.properties` debe apuntar al SDK (`sdk.dir=…`).

```bash
./gradlew :composeApp:assembleDebug                  # APK de depuración
./gradlew :composeApp:desktopTest                    # pruebas de refresh (sin red)
./gradlew :composeApp:compileKotlinIosSimulatorArm64 # Kotlin/Native para el simulador
./gradlew :composeApp:renderShots                    # capturas en composeApp/build/screens/
```

APK: `composeApp/build/outputs/apk/debug/composeApp-debug.apk`. Si `~/.gradle` no es escribible,
usa `export GRADLE_USER_HOME="$PWD/.gradle-home"`.

Para iOS: abre `iosApp/LimitsApp.xcodeproj` en Xcode, elige un simulador y **Run**; el host
SwiftUI arranca `MainViewController()` de Compose. El `.xcodeproj` se escribió a mano y aún no se
ha podido enlazar en un equipo con Xcode, así que trátalo como provisional.

Versiones: Kotlin 2.4.21, Compose Multiplatform 1.11.1, AGP 8.13.2, minSdk 26, compile/target 36.

### Límites conocidos (KMP)

- Verificado: compilación Android (APK), Kotlin/Native para el simulador, pruebas de renovación y
  capturas generadas con el harness de escritorio. **No se ha ejecutado en emulador ni en iPhone**,
  ni se han probado llamadas reales a los proveedores.
- El almacén local es `SharedPreferences` (Android) y `NSUserDefaults` (iOS): **no está cifrado**
  como el llavero de la app Swift. Migrarlo a Keystore/Keychain está pendiente.
- Sin widgets, Apple Watch ni envío al ESP32; el historial se guarda en ese mismo almacén local.

## Widget y Apple Watch

Mantén pulsada la pantalla de inicio → **+** → *Personal Limits*. Al editarlo puedes elegir
*Todos* o un proveedor, y opcionalmente una **Cuenta** concreta (útil para tener un widget por
cuenta). El widget pide a WidgetKit una recarga cada 15 min y en cada recarga
consulta los proveedores (renovando el token si hace falta); iOS concede unas 40–70 recargas al
día, así que en la práctica se actualiza cada 15–30 min sin abrir la app.

El **Apple Watch** no tiene los tokens (su llavero es independiente): recibe las lecturas del
iPhone por WatchConnectivity cada vez que la app o la actualización en segundo plano leen datos,
y puede pedir una lectura nueva con *Actualizar desde iPhone*. Las complicaciones se añaden desde
la esfera como cualquier otra.

## Historial

Cada lectura correcta (de la app, del widget o de la actualización en segundo plano) se añade a
`usage-history.v1.json` en el App Group (`Shared/History/UsageHistory.swift`). Para que ocupe poco:

- si una lectura repite los valores de las dos anteriores se alarga ese tramo en vez de añadir otra;
- las lecturas de más de 7 días se reducen a una por hora, conservando las de justo antes y después
  de cada reinicio (el consumo calculado no cambia);
- se borra lo que supera el plazo elegido en Ajustes (30/90/365 días, 90 por defecto).

En la práctica son unos 100 bytes por lectura: ~110 kB para 9 días de dos proveedores.

Un **reinicio** se detecta cuando el porcentaje baja o cuando ya pasó la hora de reinicio anunciada
y la nueva es posterior. El **consumo** de un periodo suma solo las subidas y, tras un reinicio,
cuenta desde 0, por eso puede superar el 100 % si hubo varias sesiones. La pantalla está en
`App/Views/History/`; se abre desde el icono de gráfico del panel, el enlace *Historial* de cada
tarjeta o *Ajustes › Historial*. Las tarjetas muestran además cuánto subió cada ventana en 24 h.

## ESP32 / NeoPixels

Hay dos versiones del módulo. La de este repositorio (`firmware/`) recibe los datos desde
el iPhone. La versión **independiente**, con portal Wi-Fi y panel web propios que consultan
las APIs directamente, está en el repositorio hermano
[ESP32-Usage](https://github.com/ericmargay/ESP32-Usage).


1. Flashea el firmware siguiendo [`firmware/README.md`](firmware/README.md).
2. En la app: **Ajustes → ESP32 / NeoPixels**, activa *Enviar uso al ESP32* y elige el dispositivo
   en *Encontrados en la red* (Bonjour) o escribe `limits.local` / su IP.
3. *Probar conexión* muestra el estado del ESP32; *Enviar datos ahora* fuerza un envío.

La sección *Módulo listo para usar* enlaza a la tienda Etsy (`StoreLinks.etsyShop`): cambia la
URL por la de tu tienda cuando la crees.

## Publicar en la App Store

Lo que ya está hecho: iPad, Apple Watch, icono sin alfa, `PrivacyInfo.xcprivacy` sin seguimiento,
sitio con privacidad, términos, soporte y estado, localización español/inglés (String Catalog en
`Shared/Localizable.xcstrings` e `InfoPlist.xcstrings` por target; el inglés es el idioma de reserva).

Pendiente: Apple Developer Program y Team en los cuatro targets; GitHub Pages (Settings → Pages →
master `/docs`) y cambiar `CAMBIA-ESTE-CORREO@ejemplo.com` en las páginas legales; URL real de Etsy
en `StoreLinks.etsyShop`; decidir el modelo de negocio. En *App Privacy* de App Store Connect: sin
datos recogidos.

**Riesgo legal**: la política de Anthropic para Claude Code (*Authentication and credential use*)
no permite a terceros ofrecer inicio de sesión con Claude.ai ni almacenar sus tokens. Los demás
proveedores también pueden cerrar sus endpoints sin aviso. No uses sus nombres o logos en el nombre
o el icono de la app.

## Localización

Al añadir textos, escríbelos en español dentro de `Text("…")`, `Label`, `Button`… o con
`String(localized:)` si son `String`. Para actualizar el catálogo: compila, y en Xcode abre
`Shared/Localizable.xcstrings` (las claves nuevas aparecen solas) y añade la traducción al inglés.

Idiomas: español e inglés en iPhone, widget, Apple Watch y complicaciones (un único catálogo
compartido). En el iPhone el usuario elige idioma en Ajustes → Idioma, que abre el selector por
app de iOS; el reloj sigue el idioma del sistema. Las etiquetas de las ventanas ("Sesión",
"Semana"…) se guardan traducidas al leer, así que al cambiar de idioma la app vuelve a leer
al abrirse. Para añadir un idioma: agrégalo en el catálogo, en `CFBundleLocalizations` de los
cuatro `Info.plist` y en `InfoPlist.xcstrings`.

## Avisar a los usuarios si un proveedor cambia (status.json)

La app, el widget y el Apple Watch muestran los avisos de dos fuentes:

- **Locales**: si una lectura falla con sesión caducada o respuesta no reconocida, la caché
  compartida guarda el tipo de error y todos los targets lo pintan ("Claude: vuelve a iniciar
  sesión", con botón *Volver a conectar* en la app).
- **Remotos**: `docs/status.json`, publicado en GitHub Pages. La app y el widget lo descargan en
  cada actualización (sin caché) y el iPhone lo reenvía al reloj. Esto permite avisar en minutos
  sin pasar por la revisión de la App Store.

Para avisar, edita `docs/status.json` y haz push:

```json
{
  "version": 1,
  "updatedAt": "2026-10-01T09:00:00Z",
  "global": { "state": "ok" },
  "providers": {
    "claude": {
      "state": "blocked",
      "title": { "es": "Claude no disponible temporalmente", "en": "Claude temporarily unavailable" },
      "message": {
        "es": "Anthropic ha restringido el endpoint de límites. Estamos evaluando alternativas.",
        "en": "Anthropic has restricted the limits endpoint. We are looking into alternatives."
      },
      "url": "https://ericmargay.github.io/Personal_Limits/status.html"
    },
    "codex": { "state": "ok" }
  }
}
```

Estados: `ok`, `info` (aviso sin impacto), `degraded` (datos poco fiables), `reauth` (hay que
volver a iniciar sesión), `blocked` (acceso cerrado; no se pide reconectar). `title`, `message` y
`url` son opcionales; sin ellos se usan textos por defecto (ya traducidos). `title` y `message`
aceptan un texto o un diccionario por idioma; se usa el del dispositivo, luego inglés, luego español. El estado remoto tiene prioridad
sobre el error local. La página `docs/status.html` muestra el mismo fichero a los usuarios.

Cada aviso nuevo llega además como **notificación local** en el iPhone (y en el reloj, que las
replica), una sola vez por aviso (`Shared/Status/AlertNotifier.swift`). Los errores de lectura
sueltos solo se notifican si siguen ahí pasados 30 minutos. Se desactiva en Ajustes →
Disponibilidad; el permiso se pide al conectar el primer proveedor.

### Monitor de endpoints (aviso al desarrollador)

`.github/workflows/endpoint-monitor.yml` ejecuta `scripts/endpoint_monitor.py` cada 6 horas (y a
mano desde la pestaña Actions). Sin credenciales comprueba que cada endpoint sigue vivo (401/403/429
= vivo; 404/410 = eliminado o movido). Si existe el secreto `<PROVEEDOR>_TOKEN` (`CLAUDE_TOKEN`,
`CODEX_TOKEN` + `CODEX_ACCOUNT_ID`, `CURSOR_TOKEN` + `CURSOR_USER_ID`, `COPILOT_TOKEN`,
`GROK_TOKEN`) también comprueba que la respuesta tiene las claves que leen los parsers, que es lo
que detecta cambios de formato. Los tokens de Copilot y Cursor duran mucho; los OAuth de Claude,
Codex y Grok caducan en horas, y el monitor abre una issue "token caducado" cuando pasa.

Si algo se rompe, abre una issue con la etiqueta `endpoint-monitor` mencionando al dueño del repo
(llega por correo y a la app de GitHub) y marca la ejecución como fallida. Se cierra sola cuando
vuelve a funcionar. Probarlo en local: `python3 scripts/endpoint_monitor.py` (en macOS con el
Python de python.org, antepón `SSL_CERT_FILE=/etc/ssl/cert.pem`). GitHub desactiva los workflows
programados tras 60 días sin actividad en el repo; si te llega ese correo, reactívalo.

El aviso de transparencia se muestra en el primer arranque (`DisclosureView`) y queda accesible
en Ajustes → Disponibilidad; el sitio lo repite en la FAQ, en los términos y en la página de estado.

## Limitaciones conocidas (app Swift)

- iOS decide cuándo ejecutar la actualización en segundo plano (típicamente cada 15–60 min si
  usas la app con regularidad).
- Los endpoints (`api.anthropic.com/api/oauth/usage`, `chatgpt.com/backend-api/wham/usage`) no
  son públicos; si cambian, el parseo está en `Shared/Providers/`.
- Claude limita las peticiones al endpoint de uso; la app no consulta más de una vez cada 3 min
  al abrirse.

## Regenerar el proyecto

```bash
brew install xcodegen
xcodegen generate
```

Al regenerar se pierde el Team elegido en Xcode; vuelve a seleccionarlo o escribe tu
`DEVELOPMENT_TEAM` en `project.yml`.

## Créditos

Flujo OAuth y endpoints contrastados con el proyecto de código abierto
[stavrop/ai-usage-limits](https://github.com/stavrop/ai-usage-limits) (Apache 2.0).
