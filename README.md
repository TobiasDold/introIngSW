# Proyecto Java Maven - introIngSW

Este proyecto es una plantilla base para comenzar a trabajar con aplicaciones Java utilizando Maven. Asegúrate de seguir las instrucciones para configurar tu entorno correctamente y entender cómo contribuir al proyecto.

## Tabla de Contenidos

- [Introducción](#introducción)
- [Requisitos](#requisitos)
- [Configuración del Entorno](#configuración-del-entorno)
- [Estructura del Proyecto](#estructura-del-proyecto)
- [Compilación y Ejecución](#compilación-y-ejecución)
- [Contribución](#contribución)
- [Licencia](#licencia)

---

## Introducción

Este es un proyecto base para aprender sobre el uso de **Java** y **Maven**. El objetivo familiarizarse con las buenas prácticas de desarrollo y gestionar dependencias utilizando Maven.

## Requisitos

Antes de comenzar, asegúrate de tener instalado lo siguiente en tu sistema:

- **Java 8+** (JDK) - Puedes descargarlo desde [Oracle](https://www.oracle.com/java/technologies/javase-jdk11-downloads.html) o [OpenJDK](https://openjdk.java.net/)
- **Maven** - Puedes instalar Maven siguiendo las instrucciones en su sitio oficial: [https://maven.apache.org/install.html](https://maven.apache.org/install.html)
- **IDE recomendada:** Visual Studio Code o cualquier editor de tu preferencia con soporte para Java.

## Configuración del Entorno

### 1. Instalar Java
Asegúrate de que tienes **Java 8** o una versión superior instalada. Puedes verificarlo con el siguiente comando:

```bash
java -version
```

### 2. Instalar Maven
Una vez que tengas Java instalado, puedes proceder con la instalación de Maven. Para verificar que Maven esté instalado correctamente, ejecuta el siguiente comando:

mvn -version

### 3. Configurar el IDE
Para trabajar con este proyecto, puedes usar cualquier IDE que soporte Java, como Visual Studio Code, IntelliJ IDEA, Eclipse, etc. Si estás usando Visual Studio Code, asegúrate de instalar las siguientes extensiones:

Java Extension Pack (de Microsoft)
Maven for Java

## Estructura del proyecto

```plaintext
[NombreDelProyecto]/
├── src/
│   └── main/
│       └── java/
│           └── com/
│               └── ejemplo/
│                   └── App.java
├── pom.xml
├── target/
└── README.md
```

## Compilación y ejecución

Para compilar y ejecutar el proyecto, sigue estos pasos:

Abre una terminal en la raíz del proyecto.

Ejecuta el siguiente comando para compilar el proyecto:
```bash
mvn clean install
```
Para ejecutar la aplicación, usa el siguiente comando:
```bash
mvn exec:java
```

### Ejecutable con doble clic

`mvn clean package` genera `target/OrderManagement-<versión>.jar`, un *fat jar* (incluye Jackson y Logback)
con `Main-Class` en el `MANIFEST.MF` gracias a `maven-shade-plugin`. En Windows, con Java 17+ instalado,
basta con hacer doble clic sobre él (o `java -jar OrderManagement-2.0.0.jar`). Es el fichero que se
adjunta a cada release de GitHub.

### Publicar una release

El workflow `.github/workflows/release.yml` compila, pasa los tests y crea la release con el `.jar`
adjunto automáticamente al subir un tag que empiece por `v`:

```bash
git tag v2.0.0
git push origin v2.0.0
```

## Icono de la aplicación

El icono está en `src/main/resources/app.png`. `OrderView` lo carga desde el classpath
(`getResourceAsStream`, por lo que también funciona dentro del `.jar`) y lo aplica con
`setIconImage(...)` a la ventana y a la barra de tareas.

## Tipo de cambio EUR/USD

La información del pedido muestra los totales (bruto y con descuento) en **euros y dólares**. El tipo
EUR/USD cambia continuamente, así que **no se guarda en una constante**: se consulta a un servicio
externo en el momento de visualizar el pedido.

**Servicio elegido: [Frankfurter](https://frankfurter.dev)** (`https://api.frankfurter.dev/v2/rate/EUR/USD`)

| Criterio | Motivo |
|---|---|
| Fuente | Tipos de referencia oficiales del Banco Central Europeo (BCE) |
| Coste / registro | Gratuito y **sin API key** → no hay secretos que subir al repositorio |
| Formato | REST + JSON, se parsea con Jackson (ya era dependencia del proyecto) |
| Respaldo | Si `/v2` falla se usa `/v1/latest?base=EUR&symbols=USD` (deprecado pero mantenido) |

Respuesta de ejemplo:

```json
{"date":"2026-12-04","base":"EUR","quote":"USD","rate":1.0842}
```

**Implementación** (paquete `com.uem.service`):

```
OrderController ──(SwingWorker, fuera del EDT)──> ExchangeRateService ──HTTP GET──> api.frankfurter.dev
       │                                                │ caché 30 min
       └──── OrderView.displayOrder(order, ExchangeRate) <┘
```

- `ExchangeRateService`: usa `java.net.http.HttpClient` (JDK 11+, sin dependencias nuevas) con timeouts
  de 5 s. Guarda el tipo en memoria 30 minutos, porque el BCE solo lo publica una vez por día laborable;
  así no se llama a la API en cada búsqueda. Si la API no responde y hay un valor anterior, se reutiliza.
- `ExchangeRate`: `record` con el tipo, la fecha de publicación y la URL de origen; `toUsd(eur)` hace la conversión.
- `OrderController`: hace la llamada en un `SwingWorker` para que la ventana no se congele mientras espera la red.
- `OrderView`: muestra los totales en EUR y USD y la línea `1 EUR = x USD (ECB, fecha)`. **Sin conexión**
  muestra solo euros y el aviso `USD not available`.
- Tests: `ExchangeRateServiceTest` levanta un servidor HTTP local para probar el parseo, el endpoint de
  respaldo y la caducidad de la caché sin depender de Internet.

Los importes de `orders.json` se consideran en euros.

## Contribución

Si deseas contribuir a este proyecto, por favor sigue estos pasos:
- Haz un fork del repositorio.
- Crea una nueva rama (git checkout -b feature-nueva-funcionalidad).
- Realiza tus cambios y haz commit (git commit -am 'Agregué nueva funcionalidad').
- Empuja los cambios a tu fork (git push origin feature-nueva-funcionalidad).
- Crea un pull request.

## Licencia

Este proyecto está bajo la Licencia MIT - consulta el archivo LICENSE para más detalles.

