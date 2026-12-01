# Contribuir a Personal Limits

Gracias por echar una mano. Unas pocas reglas para que el proyecto siga compilando igual en el
Xcode de todo el mundo.

## Preparar el entorno

1. Xcode 26 (o 16+). Opcional: `brew install xcodegen`.
2. `scripts/configure.sh` para crear `Config/Local.xcconfig` con tu Team ID y tu prefijo de
   identificadores (ver [Compilar en tu Xcode](README.md#compilar-en-tu-xcode)). En el simulador
   no hace falta.

## Antes de abrir un pull request

- **Firma:** no elijas el equipo en *Signing & Capabilities* ni subas `DEVELOPMENT_TEAM` o bundle
  IDs propios: van en `Config/Local.xcconfig`, que está en `.gitignore`.
- **Archivos nuevos:** el proyecto se genera con XcodeGen. Si añades, mueves o borras archivos,
  ejecuta `xcodegen generate` y sube también el `.pbxproj` resultante.
- **Textos:** escribe los textos de la interfaz en español dentro de `Text("…")`, `Label`,
  `Button`… o con `String(localized:)`, y añádelos a `Shared/Localizable.xcstrings` con su
  traducción al inglés.
- **Compila los cuatro targets** con el esquema **PersonalLimits** (incluye widget, app del reloj
  y complicaciones) sin errores ni avisos nuevos.
- **Datos de los usuarios:** los tokens solo viajan a la API de cada proveedor. No añadas
  analítica, anuncios ni servidores intermedios.

## Proveedores

Cada proveedor es un `UsageProvider` en `Shared/Providers/`. Los endpoints no son oficiales y
cambian: si uno deja de funcionar, abre un issue con la respuesta que devuelve (sin tokens).

## Licencia

Al contribuir aceptas que tu código se publique bajo la [licencia MIT](LICENSE) del proyecto.
