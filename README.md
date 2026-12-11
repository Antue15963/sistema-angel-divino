# Ángel Divino Bus S.A.C.

Sistema web para programar viajes, reservar asientos y vender pasajes. El pasajero consulta salidas, registra una reserva, paga y descarga su pasaje. El personal administra los viajes, atiende en agencia y consulta los resultados de la operación según su rol.

SQL Server mantiene el historial de ocupación, cobros y pasajes. La pasarela de demostración permite aprobar, rechazar o programar una aprobación después del vencimiento.

## Dónde encontrar cada parte

| Ubicación | Contenido |
|---|---|
| `src/main/java/angel/Main.java` | Punto de entrada y comandos de la aplicación |
| `src/main/java/angel/config/` | Lectura de la configuración |
| `src/main/java/angel/domain/` | Validación de datos, estados y fechas |
| `src/main/java/angel/service/` | Reglas de viajes, reservas, pagos, cuentas y reportes |
| `src/main/java/angel/web/` | Portal, panel, API, sesión y pasarela. Las vistas se dividen en `PortalPages.java`, `StaffPages.java` y `CheckoutPage.java`. |
| `src/main/java/angel/data/` | Conexiones JDBC, transacciones y consultas a SQL Server |
| `src/main/java/angel/export/` | Pasajes y reportes PDF con OpenPDF y reportes Excel con Apache POI |
| `src/main/java/angel/operations/` | Datos de demostración y comandos de respaldo y recuperación |
| `src/main/resources/static/` | Estilos, JavaScript e imágenes del navegador |
| `src/test/java/angel/` | Pruebas de reglas, SQL, navegador y concurrencia |
| `sql/` | Creación de base, esquema, catálogos y migraciones |
| `scripts/` | Lanzadores de demostración y respaldo |

## Levantar el sistema en Windows paso a paso

Estos pasos inician el portal, el panel y la pasarela de demostración en la misma PC. Ejecuta los comandos en PowerShell desde la carpeta del proyecto, donde está `pom.xml`.

### 1. Instalar los requisitos

Instala JDK 21 o superior, Maven y el motor de SQL Server. Para preparar la base necesitas `sqlcmd` o SQL Server Management Studio (SSMS). Inicia el servicio de SQL Server y habilita TCP/IP. El ejemplo usa la instancia local en el puerto `1433`.

~~~powershell
java -version
mvn -v
~~~

### 2. Preparar la base de datos

Para una instalación nueva, crea `AngelDivinoBus` con el siguiente comando o ejecuta [000_database.sql](sql/000_database.sql) desde SSMS sobre `master`.

~~~powershell
sqlcmd -S tcp:localhost,1433 -E -C -b -d master -i .\sql\000_database.sql
~~~

Si vas a trasladar los datos de otra PC, restaura el archivo `.bak` en SSMS con el nombre `AngelDivinoBus`. Usa una versión de SQL Server igual o posterior a la de origen. Si la base ya está disponible en esta instancia, pasa al siguiente paso.

### 3. Compilar el proyecto

~~~powershell
mvn -B -DskipTests package
~~~

El ejecutable queda en `target/angel-divino.jar`. En Windows x64, Maven también copia la biblioteca JDBC de autenticación integrada a `target/native/`.

### 4. Configurar el archivo `.env`

Crea `.env` desde el ejemplo si todavía no existe.

~~~powershell
if (!(Test-Path -LiteralPath .env)) { Copy-Item -LiteralPath .env.example -Destination .env }
~~~

Para una configuración nueva, ejecuta el generador dos veces. Guarda cada resultado en una variable distinta de `.env`.

~~~powershell
java -jar target/angel-divino.jar generar-clave
java -jar target/angel-divino.jar generar-clave
~~~

Abre `.env` y ajusta estas variables. Sustituye los dos textos de ejemplo por las claves generadas o conserva las claves que ya tengas configuradas.

~~~dotenv
APP_ENV=demo
SQL_JDBC_URL="jdbc:sqlserver://localhost:1433;databaseName=AngelDivinoBus;integratedSecurity=true;encrypt=true;trustServerCertificate=true"
SECRET_KEY=PEGA_LA_PRIMERA_CLAVE
PAYMENT_MODE=demo
PAYMENT_WEBHOOK_SECRET=PEGA_LA_SEGUNDA_CLAVE
DEMO_PASSWORD=AngelDemo-2026!
~~~

La URL del ejemplo usa la autenticación de Windows. Si usas otro servidor o puerto, ajusta `SQL_JDBC_URL` y comprueba que la cuenta con la que ejecutas Java tenga acceso a la base.

### 5. Iniciar el sistema

En una instalación de demostración nueva, ejecuta el lanzador con `-ActualizarDatos` para cargar las cuentas y los viajes de ejemplo.

~~~powershell
.\scripts\iniciar-demo.ps1 -ActualizarDatos
~~~

Para arrancar con los datos de una base restaurada o con los datos que ya tienes, ejecuta `.\scripts\iniciar-demo.ps1`. El lanzador aplica las migraciones pendientes e inicia ambos servicios. Mantén PowerShell abierto durante el uso y presiona `Ctrl+C` para detenerlos.

### 6. Comprobar el arranque

Abre el portal y entra al panel con `admin.demo` y la contraseña configurada al crear esa cuenta. Puedes comprobar la conexión desde otra terminal con los siguientes comandos. Ambos deben responder con el estado `operativo`. [Portal](http://127.0.0.1:5000/) · [Acceso del personal](http://127.0.0.1:5000/personal/acceso)

~~~powershell
Invoke-RestMethod http://127.0.0.1:5000/salud
Invoke-RestMethod http://127.0.0.1:5011/salud
~~~

### Referencia de configuración

| Variable | Uso |
|---|---|
| `APP_ENV` | `development`, `demo` o `production` |
| `SQL_JDBC_URL` | URL JDBC de la base `AngelDivinoBus`. Con autenticación de SQL Server, configura `user` y `password` en lugar de `integratedSecurity`. |
| `SECRET_KEY` | Clave de cookies de al menos 32 caracteres |
| `RESERVATION_MINUTES` | Retención configurable. La demostración usa **10 minutos**, con la hora de salida como límite máximo. |
| `PAYMENT_MODE` | `demo` o `disabled` |
| `PAYMENT_WEBHOOK_SECRET` | Clave HMAC de al menos 32 caracteres compartida por ambos servicios |
| `DEMO_PROVIDER_URL` | Dirección local de pago, por defecto `http://127.0.0.1:5011` |
| `DEMO_PROVIDER_SQL_JDBC_URL` | Base opcional de la pasarela. Por defecto usa la conexión principal. |
| `APP_PUBLIC_URL` | Dirección del portal para navegación y notificaciones de pago |
| `BIND_HOST`, `PORT` | Interfaz y puerto del portal, por defecto `127.0.0.1:5000` |
| `TRUST_PROXY` | `1` detrás de un único proxy HTTPS de confianza |
| `EXPIRE_EVERY_SECONDS` | Intervalo de procesamiento de vencimientos |
| `DEMO_PASSWORD` | Contraseña común para crear las cuentas de demostración |

### Arranque manual

Para ejecutar el portal y la pasarela por separado, usa las mismas opciones de Java en ambas terminales. Ejecuta `cargar-demo` cuando quieras cargar o actualizar los datos ficticios.

~~~powershell
$angelJava = @('--enable-native-access=ALL-UNNAMED', '-Djava.library.path=target/native', '-jar', 'target/angel-divino.jar')
java @angelJava migrate
java @angelJava cargar-demo
java @angelJava portal
# En otra terminal, define $angelJava con las mismas opciones y ejecuta:
java @angelJava proveedor
~~~

### Cuentas y flujos de demostración

| Cuenta ficticia | Rol |
|---|---|
| `admin.demo` | Administrador |
| `programacion.demo` | Responsable de programación |
| `agente.demo` | Agente de ventas |
| `caja.demo` | Responsable de caja |
| `reportes.demo` | Responsable de ventas |

La contraseña inicial de las cinco cuentas ficticias es **`AngelDemo-2026!`**. La carga crea rutas, salidas desde mañana en hora de Perú, vehículos, asientos, reservas y un pasaje. El comando imprime los códigos de reserva y documentos para **Mis reservas**. Si la reserva temporal de ejemplo ya venció, `-ActualizarDatos` genera otra en un asiento libre y conserva el registro vencido. Al recargar de nuevo mientras la reserva siga vigente, se conserva su código. Las cuentas existentes conservan su contraseña.

- **Web.** Busca Lima–Huaraz para mañana, elige un asiento y registra la reserva. Continúa al pago, elige un resultado y vuelve al portal. La aprobación tardía se envía al pasar el vencimiento y el intento queda en conciliación.
- **Agencia.** En el acceso del personal, usa **Abrir agente** y **Abrir caja** para mantener ambos perfiles en dos pestañas del mismo navegador. Entra como `agente.demo` y `caja.demo` respectivamente. Deja caja en su lista de reservas y crea la reserva desde **Nueva reserva** en la pestaña del agente. La nueva fila aparece en caja automáticamente. Abre la reserva y registra el efectivo con su referencia. El agente verá la confirmación en el detalle abierto y podrá emitir el pasaje.
- **Administración y reportes.** Programa salidas, registra rutas y vehículos, administra cuentas y filtra reportes por fecha de salida y ruta. En modo demo, el reporte abierto actualiza ventas, ingresos y ocupación cada cuatro segundos con los filtros elegidos.

### Guion de comprobación local

| Flujo | Acción | Resultado esperado |
|---|---|---|
| Arranque | Ejecuta el lanzador y abre `/salud` en la dirección del portal y en la de la pasarela. | Ambos responden con `{"estado":"operativo"}`. |
| Programación | Con `programacion.demo`, crea una ruta, un vehículo y una salida. Edita la tarifa y busca la ruta en el portal. | El portal muestra la tarifa guardada y el mapa ofrece el número de asientos configurado. |
| Agencia y reportes | Abre **Agente**, **Caja** y **Reportes** en tres pestañas. Filtra el reporte por la ruta y fecha de salida. Crea la reserva con el agente y cóbrala en caja. | Caja muestra la nueva fila. El agente ve **Confirmada** y puede emitir el pasaje. Reportes incrementa ventas e ingresos con el mismo filtro. |
| Portal y pasarela | Haz reservas web separadas para aprobar, rechazar y aprobar después del vencimiento. | La aprobada permite emitir PDF. El rechazo libera el asiento. La aprobación tardía deja la reserva **Vencida** y el cobro **En conciliación**. |
| Acceso y exportaciones | Con administración, bloquea una cuenta ficticia de prueba que tenga una sesión abierta. En Reportes exporta Excel y PDF con los filtros elegidos. | La sesión bloqueada vuelve al acceso. El Excel y el PDF corresponden a los datos filtrados. |
| Persistencia | Guarda un código y documento ficticios, reinicia los servicios locales y vuelve a **Mis reservas**. | La reserva y su pasaje conservan sus códigos. |

## Pruebas

Ejecuta las pruebas de reglas, contraseñas y configuración con `mvn test`. Para incluir la integración HTTP y SQL, crea una base exclusiva y configura su URL JDBC.

~~~powershell
sqlcmd -S lpc:. -E -C -b -d master -Q "IF DB_ID(N'AngelDivinoBus_QA') IS NULL CREATE DATABASE AngelDivinoBus_QA;"
$env:ANGEL_TEST_SQL_JDBC_URL = 'jdbc:sqlserver://localhost:1433;databaseName=AngelDivinoBus_QA;integratedSecurity=true;encrypt=true;trustServerCertificate=true'
mvn -B test
~~~

Para probar en navegador, ejecuta la demostración con los datos ficticios y apunta la prueba a esa instalación. Utiliza una base dedicada a QA porque el recorrido crea rutas, cuentas y reservas.

~~~powershell
$env:ANGEL_BROWSER_URL = 'http://127.0.0.1:5000'
$env:ANGEL_BROWSER_PATH = 'C:\Program Files\Google\Chrome\Application\chrome.exe'
mvn -B '-Dtest=BrowserFlowTest' test
~~~

Las pruebas de navegador guardan las capturas y exportaciones en `target/browser/`. `ANGEL_BROWSER_ARTIFACTS` cambia esa ruta y `ANGEL_BROWSER_PASSWORD` define la contraseña de las cuentas de prueba. Para comprobar la entrega tardía en navegador, inicia la demostración de pruebas con `RESERVATION_MINUTES=1` y ejecuta la prueba con `ANGEL_BROWSER_LATE_TIMEOUT_MS=90000`.

## Respaldo y recuperación

El directorio debe ser visible y escribible para el servicio de SQL Server. Programa `scripts/respaldo-diario.ps1 -Directorio <ruta>` a diario con el Programador de tareas de Windows. También puedes ejecutar el comando directamente con las opciones de Java del arranque manual.

~~~powershell
java @angelJava respaldar "D:\Respaldos\AngelDivinoBus_20261206.bak"
java @angelJava restaurar-prueba "D:\Respaldos\AngelDivinoBus_20261206.bak" AngelDivinoBus_Restore_Verificacion
~~~

El respaldo usa checksum y se verifica tras su creación. La restauración crea una base nueva, ejecuta `DBCC CHECKDB` y consulta las salidas recuperadas. Usa `--posicion` si el archivo tiene varias copias.

## Despliegue

1. Configura SQL Server con un certificado validado y `encrypt=true;trustServerCertificate=false`. Usa cuentas separadas para migraciones, aplicación y respaldo cuando sea posible.
2. Configura `APP_ENV=production`, `SECRET_KEY`, `APP_PUBLIC_URL=https://...` y `PAYMENT_MODE=disabled`. Tras migrar, crea la cuenta inicial con `java @angelJava crear-admin --usuario admin`.
3. Ejecuta `java @angelJava portal` como servicio supervisado. Publica HTTPS mediante un proxy de confianza y habilita `TRUST_PROXY=1` si corresponde. El proxy debe controlar las cabeceras reenviadas.
4. Supervisa `GET /salud`, registra disponibilidad mensual, programa los respaldos y verifica la recuperación. Mide p95 con 50 sesiones en el entorno que se quiere validar.

El canal electrónico disponible se destina a la demostración universitaria. El cobro comercial requiere una integración y credenciales del proveedor elegido. La meta de disponibilidad del 99 % requiere un mes de operación observada.

## Solución de problemas

| Síntoma | Acción |
|---|---|
| SQL rechaza la conexión | Revisa servicio, instancia, driver, certificado y credenciales. En una instancia local de desarrollo con certificado autofirmado, usa la opción `trustServerCertificate=true` del ejemplo. |
| Error de esquema | Ejecuta `java @angelJava migrate` con la cuenta de migraciones. |
| Sin viajes disponibles | Actualiza la muestra o registra una salida futura con ruta y unidad activas. |
| El cobro sigue pendiente | Revisa que ambos servicios compartan la clave de pasarela. Usa **Volver a la pasarela** para recuperar el intento o **Actualizar pago** para consultar el resultado. |
| Los puertos de la demo están ocupados | Cierra la instancia anterior o configura `PORT`, `APP_PUBLIC_URL` y `DEMO_PROVIDER_URL` con dos puertos locales libres. Usa las direcciones que imprime el lanzador. |
| La sesión del formulario expiró | Vuelve a abrir el formulario. En el panel, inicia sesión de nuevo. |
| El respaldo falla por acceso | Elige una carpeta del servidor SQL con permiso de escritura para su servicio. |

## API REST

Las rutas de la API empiezan en `/api/v1`. Consulta `GET /api/v1/sesion` para abrir una sesión y obtener el token. Envía la cookie junto con el encabezado `X-CSRF-Token` en las solicitudes que modifican datos. Usa el token actualizado que devuelve el inicio de sesión.

| Área | Rutas principales |
|---|---|
| Sesión | `GET /sesion`, `POST /sesion`, `DELETE /sesion` |
| Consulta pública | `GET /rutas`, `GET /viajes`, `GET /viajes/{id}/asientos` |
| Reservas y pasajes | `POST /reservas`, `POST /reservas/verificacion`, `GET /reservas/{codigo}`, `POST /reservas/{codigo}/cancelacion`, `POST /reservas/{codigo}/pasaje`, `GET /reservas/{codigo}/pasaje.pdf` |
| Pagos | `POST /reservas/{codigo}/pago-web`, `POST /reservas/{codigo}/actualizar-pago`, `POST /reservas/{codigo}/efectivo` |
| Programación | `/programacion/viajes`, `/programacion/rutas`, `/programacion/vehiculos`, `/programacion/catalogos` |
| Panel | `/personal/reservas`, `/personal/usuarios`, `/personal/reportes`, `/personal/reportes/pdf`, `/personal/reportes/xlsx` |

Los cuerpos JSON pueden enviar importes como cadenas decimales. Usa `AAAA-MM-DD` para los filtros de fechas y la hora de Perú para programar salidas. La API devuelve errores en el campo `error`. Los dos servicios publican `GET /salud` en su puerto respectivo.

`POST /api/v1/pagos/resultados` recibe las notificaciones de la pasarela. Acepta `operacion`, `estado`, `referencia`, `monto` y `fecha_pago` con zona horaria. Una aprobación requiere `monto`. La firma se calcula con HMAC-SHA256 sobre `resultado.<tiempo>.<cuerpo>`, usando los bytes del cuerpo tal como se enviaron. Los encabezados son `X-Angel-Time` en segundos Unix y `X-Angel-Signature` en hexadecimal. La ventana de validación es de cinco minutos y la misma operación conserva su resultado al reenviarse.
