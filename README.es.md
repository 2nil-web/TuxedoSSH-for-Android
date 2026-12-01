# TuxedoSSH

**Give your SSH session a smart and fancy look !**

[English](README.md) · [Français](README.fr.md) · **Español**

*Si quieres la versión para PC, Windows o Linux, [ve allí](https://github.com/2nil-web/TuxedoSSH).*

![](SmartTuxSSH.png "TuxedoSSH")

## El punto de partida

La idea inicial era crear una aplicación para Android que permitiera ejecutar comandos a través de una sesión SSH e interactuar con los resultados mediante una interfaz gráfica configurable y personalizable.

Primero probé varias aplicaciones que parecían ajustarse a mi idea, como "SSH Button" o "SSH Command Widget"... Pero ninguna me convenció del todo, o eran de pago, lo cual viene a ser lo mismo para mí., ya que no estoy dispuesto a pagar por ellas.

Así que decidí pedirle a una IA que desarrollara este tipo de aplicación ... Y tras varias iteraciones, logré obtener algo que, al menos para mí, satisface las necesidades.

El resultado es una aplicación que interpreta la salida de una serie de comandos del servidor SSH, que pueden estar integrados en scripts o programas de cualquier tipo. Esta salida debe estar en formato JSON.

Asi que se puede considerar como un navegador web (muy limitado), pero a través de una sesión SSH y con datos JSON como lenguaje para definir y estructurar su interfaz del lado del cliente, la elección del lenguaje del lado del servidor permanece completamente abierta.

Tras esta breve digresión, comencemos con...

## La presentación formal

Un cliente SSH para Android que interpreta bloques JSON emitidos por el servidor para construir una interfaz interactiva (botones, campos de entrada, tablas, listas, casillas de verificación, barras de progreso), con una vista «Sin procesar» para el terminal clásico.

- Especificación normativa: [TuxedoUI protocol versión 1](https://github.com/2nil-web/TuxedoUIProtocol/blob/master/PROTOCOL.es.md) (`"spec": "tuxedo-ui/1"`; copia local: `../00-TuxedoUIProtocol/PROTOCOL.es.md`). El [PROTOCOL.md](PROTOCOL.md) de este repositorio es un **perfil de implementación no normativo**: enumera el subconjunto admitido y, para cada punto, la sección de la referencia en la que se basa ([perfil en francés](PROTOCOL.fr.md)). [TuxedoSSH for PC](https://github.com/2nil-web/TuxedoSSH) implementa el mismo subconjunto de TuxedoUI protocol versión 1.
- **JSON estricto es el formato de datos base y el predeterminado** para documentos y respuestas (referencia §1.3). La entrada JSON5 se activa en **Ajustes** o solo para una conexión (`Use general setting` / `Enable JSON5` / `Strict JSON`). La gramática aceptada es JSON5 (ECMAScript 5.1): comentarios, comas finales, claves sin comillas, comillas simples, números hexadecimales, escapes `\uXXXX` y espacios/terminadores de línea JSON5; no se aceptan escapes ES6 `\u{...}`. HJSON no está implementado. Las respuestas son líneas JSON estricto; no se anuncia `replyFormat`, lo que la referencia define como valor predeterminado (§§1.3, 7). Véase [PROTOCOL.md](PROTOCOL.md) §§1–4.
- Ejemplos de servidor en **bash, Python y Node.js**: [server/](server/README.md) (biblioteca de emisión, `salut`, `monitor` y `demo_complete`, que ilustra todos los casos de este perfil de implementación)
- Idiomas de la aplicación: inglés, francés, español, alemán, italiano, portugués, árabe y chino simplificado, con un selector en la aplicación (inmediato y persistente) y también el ajuste por aplicación de Android 13+
- Licencia: MIT

## Compilar e instalar (Windows 11)

Requisitos: Android Studio (incluye el JDK 17, el SDK y `adb`).

1. En el SDK Manager, instale **Android SDK Platform 36** y **Build-Tools 36.0.0** (el proyecto usa `compileSdk = 36`). Si falta una licencia, Gradle lo indica: acéptela.
2. Abra la carpeta `TuxedoSSH` en Android Studio (*Open*) y espere a la sincronización de Gradle.
3. Conecte el teléfono (depuración USB activada) y pulse *Run*. O desde la línea de comandos:
   ```
   gradlew.bat assembleDebug
   adb install -r app\build\outputs\apk\debug\app-debug.apk
   ```
   Se incluye el wrapper de Gradle (8.14.3); descarga Gradle en la primera ejecución.

Compatibilidad: `minSdk = 24` (Android 7.0) hasta `targetSdk = 36` (Android 16).

### Si falla la sincronización de Gradle

Las versiones de las dependencias están en `gradle/libs.versions.toml` (AGP 8.13.0, Kotlin 2.2.20, Compose BOM 2025.09.00, sshlib 2.2.52, AndroidSVG 1.4). No pudieron resolverse en Maven desde el entorno donde se escribió el proyecto, así que es posible un error de versión o de API en la primera compilación. Copie el mensaje de error completo para obtener la corrección. Casos previsibles:

- *«minSdkVersion 24 cannot be smaller than version XX declared in library»*: suba `minSdk` en `app/build.gradle.kts` al valor indicado.
- *Error de compilación en `ssh/SshTransport.kt`*: es el único archivo que toca la biblioteca SSH; la API puede haber cambiado entre versiones de sshlib.

## Uso

1. **+**: añada una conexión (host, puerto, usuario, contraseña **o** archivo de clave privada). Se aceptan claves PEM/OpenSSH; `.ppk` (PuTTY) no: convierta con `puttygen clave.ppk -O private-openssh -o id_rsa`.
2. Toque la conexión. Con contraseña, se pide; con clave, la frase de contraseña se pide **solo si la clave la tiene** (detección automática del cifrado de claves OpenSSH, PEM y PKCS#8, sin descifrarlas): una clave sin frase de contraseña conecta directamente. Nada de esto se guarda. Opción «Comando a ejecutar» (en la conexión): texto enviado al shell nada más conectar, como si se tecleara, por ejemplo `bash ~/salut.sh`. Con `exec bash ~/salut.sh`, la sesión se cierra al terminar el script.
3. En la primera conexión se muestra la huella de la clave del servidor: compárela con `ssh-keygen -lf /etc/ssh/ssh_host_ed25519_key.pub` y acéptela. Si cambia más adelante, la aplicación avisa y pide una nueva confirmación.
4. En el servidor, copie la carpeta `server/` y ejecute `bash bash/demo_complete.sh`, `python3 python/demo_complete.py` o `node node/demo_complete.js` (detalles en [server/README.md](server/README.md)). Para un inicio automático, ponga este comando en «Comando a ejecutar» de la conexión.
5. El servidor también puede **ordenar la salida** del cliente: un bloque `{"v":1,"exit":"session"}` (cierra la sesión y vuelve a la lista de conexiones) o `"app"` (cierra también la aplicación), véase `PROTOCOL.md`. Cuando la sesión se cierra (script terminado, corte de red, servidor reiniciado…), un aviso propone **Reconectar**: la conexión se reinicia con un toque, con el mismo comando de inicio. La contraseña (o frase de contraseña) ya escrita se reutiliza **sin guardarse**: solo permanece en memoria mientras esta página de sesión está abierta y se borra con *Cerrar* / *Atrás*. Solo se vuelve a pedir si la conexión nunca llegó a establecerse (contraseña probablemente incorrecta).
6. **Reiniciar desde el principio**: tire de la pantalla de la sesión hacia abajo, esté abierta, cerrada o conectándose. Solo se pide confirmación si la sesión está **abierta y muestra una interfaz JSON** (reiniciar interrumpe los programas que se ejecutan en ella); en una sesión cerrada, o que no ha recibido ningún bloque JSON, el reinicio es inmediato.
7. **Lista de conexiones**: un toque conecta; una pulsación larga (o el botón ⋮ en los modos Lista, Detalles y Mosaicos) abre el menú **Conectar / Editar / Duplicar / Crear acceso directo / Eliminar**. La vista Sin procesar siempre está disponible; usa el botón *Modo depuración* / *Modo normal* durante la sesión para alternar entre la interfaz interpretada y el flujo sin procesar. *Crear un acceso directo* fija la conexión en la pantalla de inicio de Android (como «Añadir a la pantalla de inicio» de Chrome): tocar el icono lanza la conexión directamente, tras pedir la contraseña o la frase de contraseña si hace falta. En Xiaomi (HyperOS/MIUI): Ajustes > Aplicaciones > TuxedoSSH > Otros permisos > Accesos directos a la pantalla de inicio > Permitir siempre. Ahora aparece un mensaje con un botón *Ajustes* tras cada solicitud; las conexiones también se ofrecen al mantener pulsado el icono de la aplicación (arrastre una a la pantalla de inicio). *Duplicar* crea «X (copia)» justo después del original, con una copia de la clave privada importada. *Eliminar* pide confirmación y borra también la clave importada.
8. **Icono de una conexión**: al editar, elija un emoji o un carácter (o escriba el suyo) y un color; el icono aparece en todos los modos de visualización y en los accesos directos.
9. **Copia de seguridad**: Ajustes > *Exportar…* escribe las conexiones (y las huellas de host conocidas, con las claves privadas como opción, **en claro** en el archivo); *Importar…* las añade sin tocar las conexiones ya existentes. Desinstalar la aplicación borra sus datos: exporte antes, importe después. Actualizar una instalación existente de TuxedoSSH (`adb install -r` o *Run* de Android Studio) no pierde nada. Para recuperar sus conexiones desde la aplicación anterior, expórtelas allí e importe el archivo aquí. La copia de seguridad automática de Android (cuenta de Google) también está activada para las conexiones y los ajustes, **nunca para las claves privadas**; tras una restauración automática, reimporte la clave en cada conexión afectada.
10. Ajustes: **modo de visualización de las conexiones** (Lista, Detalles, Mosaicos, Iconos grandes, Iconos pequeños, como los modos de vista del Explorador de Windows), retardo antes de pasar a la vista Sin procesar, regreso automático a la vista interpretada, tamaño de fuente. El teclado en pantalla ya no tapa los campos de entrada: las pantallas suben y se desplazan.
11. **Idioma**: Ajustes ofrece un selector (Sistema / English / Français / Español / Deutsch / Italiano / Português / العربية / 中文), aplicado de inmediato y recordado. *Sistema* sigue el idioma del dispositivo, con inglés como reserva. En Android 13+ también funciona el ajuste por aplicación: Ajustes de Android > Aplicaciones > TuxedoSSH > Idioma.

## Versiones

TuxedoSSH sigue el [versionado semántico 2.0.0](https://semver.org/lang/es/): la API pública es el subconjunto admitido de **TuxedoUI protocol versión 1** (`"spec": "tuxedo-ui/1"`, `"v": 1`; véase [PROTOCOL.md](PROTOCOL.md) §8 para las lagunas actuales), las funciones de las bibliotecas de servidor (`server/`) y el comportamiento documentado arriba. Un cambio compatible del protocolo (un campo o elemento opcional nuevo, ignorado por las aplicaciones antiguas) incrementa la versión menor; un cambio que rompiera scripts de servidor existentes incrementa la versión mayor.

- **2.0.0**: cambio de nombre a **TuxedoSSH**, nuevo identificador `org.tuxssh` e icono `SmartTuxSSH`; ocho idiomas con selector integrado; conmutación Normal/Depuración de la vista y confirmación de copia.
- **1.1.0**: el **servidor puede ordenar la salida del cliente** (`{"v":1,"exit":"session"}` cierra la sesión, `"exit":"app"` cierra también la aplicación; funciones `sm_exit`, `exit_client`, `exitClient`); nuevo icono de la aplicación (fondo del icono adaptable `#FFCCFF`).
- **1.0.0**: primera versión estable, con la interfaz en **inglés, francés y español**. Reúne: conexión SSH por contraseña o clave (frase de contraseña pedida solo si la clave está cifrada); pestañas Interpretado / Sin procesar con cambio automático; el protocolo de bloques JSON `ESC ] 7770` (elementos, formularios, confirmaciones, **iconos PNG y SVG**); reinicio de la conexión tirando hacia abajo y botón Reconectar; lista de conexiones en cinco modos de visualización, con duplicación, eliminación confirmada, icono personalizado y acceso directo a la pantalla de inicio; copia de seguridad y restauración de las conexiones; ejemplos de servidor en bash, Python y Node.js.
- **0.1.0 a 0.4.0**: versiones de desarrollo anteriores a la 1.0.0.

## Limitaciones de esta versión

- Sin servicio en segundo plano: si Android suspende la aplicación durante mucho tiempo, la sesión puede cortarse.
- La vista Sin procesar no es un emulador completo: funcionan los colores, `\r`, el borrado de línea y los desplazamientos horizontales; las aplicaciones de pantalla completa (vim, htop, nano) no se muestran correctamente.
- Sin cambio de tamaño del pseudoterminal tras conectar (ancho ajustable en Ajustes).
- Sin reenvío de puertos, SFTP ni agente SSH.

## Icono

`SmartTuxSSH.svg` (en la raíz) es la fuente. Los iconos de Android (adaptable para Android 8+, clásicos cuadrado y redondo para Android 7) y `SmartTuxSSH.png` (512 px) se derivan de él con `bash tools/make_icons.sh` (rsvg-convert e ImageMagick); ya están en el proyecto, el script solo hace falta si modifica el SVG. El fondo del icono adaptable es el rosa claro `#FFCCFF` (`ic_launcher_background` en `colors.xml`, que debe coincidir con `BG` en el script).

`SmartTuxSSH.svg` es la variante TuxedoSSH de la mascota incluida con TuxedoUI protocol. Este se publica bajo licencia MIT y su logo (`SmartTux.png` y `SmartTux.svg`) es Copyright © Denis LALANNE; véase la [nota sobre recursos](https://github.com/2nil-web/TuxedoUIProtocol/blob/master/assets/README.md) de referencia.

## Idiomas

Los textos de la aplicación están en `app/src/main/res/values/strings.xml` (inglés, el idioma por defecto), `values-fr/` y `values-es/`. Para añadir un idioma: copie `values/strings.xml` en `values-xx/`, tradúzcalo, añada `<locale android:name="xx" />` en `res/xml/locales_config.xml` y ejecute `python3 tools/check_i18n.py`. Los mensajes detallados del analizador JSON («unexpected end»…) siguen en inglés: son diagnósticos para el autor del script de servidor. Los textos de ejemplo de los scripts de `server/` y `server/README.md` están en francés; la **especificación normativa trilingüe** (inglés, francés, español) se mantiene en el [repositorio TuxedoUIProtocol](https://github.com/2nil-web/TuxedoUIProtocol), mientras que [PROTOCOL.md](PROTOCOL.md) y [PROTOCOL.fr.md](PROTOCOL.fr.md) son aquí perfiles de implementación.

## Pruebas fuera de Android

El núcleo del protocolo (`app/src/main/kotlin/org/tuxssh/core/`, sin dependencia de Android) se prueba fuera de Android:

- `tools/CoreSelfTest.kt`: análisis JSON, división del flujo, terminal ANSI, elementos, recogida de los valores escritos, títulos, bloque demasiado grande, cambio de pestañas, detección de claves cifradas;
- `tools/Conformance.kt` + `tools/scenarios/*.steps`: reproduce escenarios de clics sobre un script de servidor **a través del núcleo real de la aplicación**, como haría el teléfono, y comprueba lo que se muestra;
- `tools/check_i18n.py`: comprueba que los ocho archivos de traducción tienen las mismas claves y parámetros, que el eslogan es idéntico en todos, que cada `R.string.xxx` del código existe y que ningún texto se ha quedado escrito a mano en la interfaz;
- `tools/check_imports.py`: detecta imports de Compose que faltan en el código Android (que no se puede compilar fuera de Android Studio);
- `tools/reflow_md.py`: elimina los saltos de línea innecesarios de los archivos Markdown;
- `tools/coverage.py`: mide, sobre la salida sin procesar de los tres `demo_complete`, que se emite **cada caso de este perfil de implementación** ([`PROTOCOL.md`](PROTOCOL.md) §7);
- `tools/run_demos.sh`: ejecuta los escenarios `demo_complete`, `monitor`, `send` y `salut` en bash, Python y Node.js, y luego la medición de cobertura;
- `tools/KeyCheck.kt` + `tools/gen_keys.py`: genera claves reales (OpenSSH, PEM, PKCS#8, con y sin frase de contraseña; módulos de Python `cryptography` y `bcrypt`) y comprueba la detección del cifrado;
- `tools/Replay.kt`, `tools/E2E.kt`: herramientas más sencillas (reproducir una salida, probar un clic).

```
bash tools/run_demos.sh        # con kotlinc en el PATH; si no, vea el encabezado del script
kotlinc app/src/main/kotlin/org/tuxssh/core/*.kt tools/CoreSelfTest.kt -d out && kotlin -cp out CoreSelfTestKt
```
Cada herramienta tiene su propio `main`: compílelas por separado, con las fuentes del núcleo. Estas pruebas no cubren la interfaz Compose ni la capa SSH, que solo se comprueban en un teléfono.
