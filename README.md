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

## Gestión de pedidos (listar, crear, borrar, editar)

```
+-----------+-----------------------------------------------+
| Orders(5) | Order ID: [____] [Search]         [New order] |
|  O001     +-----------------------------------------------+
|  O002     |  detalle del pedido (EUR / USD)               |
|  ...      |                                               |
|           |                   [Edit order] [Delete order] |
+-----------+-----------------------------------------------+
```

| Caso de uso | Cómo se usa | Implementación |
|---|---|---|
| **Listar ids** | La primera pantalla muestra a la izquierda todos los ids. Un clic en un id muestra su detalle (equivale a buscarlo). La búsqueda por texto sigue funcionando. | `OrderView` (`JList`) + `OrderController.selectOrder` |
| **Crear pedido** | *New order* abre un formulario con el id (se sugiere el siguiente, p. ej. `O006`) y una tabla de artículos (*Add/Remove article*). | `OrderFormDialog.showCreate` → `OrderRepository.add` |
| **Borrar pedido** | Con un pedido en el detalle, *Delete order* pide confirmación y lo elimina. | `OrderRepository.delete` |
| **Editar pedido** *(opcional)* | *Edit order* abre el mismo formulario en modo edición: solo son editables **cantidad** y **descuento**. | `OrderFormDialog.showEdit` → `OrderRepository.updateArticles` |

### Persistencia: `OrderRepository`

`orders.json` es la base de datos del sistema. `OrderRepository` lo carga en memoria al arrancar y,
en cada alta, baja o edición, actualiza la lista en memoria y **sobrescribe el fichero completo**, de
modo que al volver a ejecutar la aplicación los cambios siguen ahí.

- **Escritura segura:** se escribe un temporal en la misma carpeta y se renombra sobre `orders.json`
  (un corte a mitad no deja el JSON corrupto).
- **Coherencia memoria ↔ fichero:** si el guardado falla, el cambio en memoria se deshace y se muestra
  el error; el formulario queda abierto para reintentar.
- **Formato:** se mantiene el del fichero original (`unitPrice`, sin totales calculados), gracias a
  `@JsonProperty("unitPrice")` en `Article` y `@JsonIgnore` en los importes calculados.
- **Fichero dañado:** si `orders.json` no es JSON válido la app muestra el error y no arranca, para no
  sobrescribirlo con una lista vacía.

**¿Qué fichero se usa?** No se puede escribir dentro del classpath (en el `.jar` es de solo lectura y
`target/classes` se regenera al compilar), así que `OrderRepository.resolveDefaultFile()` elige:

1. `-Dorders.file=<ruta>` si se indica.
2. `src/main/resources/orders.json` si existe → al ejecutar desde el IDE o con `mvn exec:java` en la raíz del proyecto.
3. `orders.json` en el directorio de trabajo (junto al `.jar`). Si no existe se crea con los pedidos de ejemplo.

### Reglas de validación (`OrderValidator`)

| Campo | Regla |
|---|---|
| Id | Obligatorio, sin espacios, máx. 20 caracteres y **único** (sin distinguir mayúsculas: `o001` choca con `O001`) |
| Artículos | Al menos uno |
| Nombre | Obligatorio |
| Cantidad | Entero ≥ 1 |
| Precio unitario | ≥ 0 |
| Descuento | Entre 0 y 100 |

Los errores se muestran en el formulario sin cerrarlo, para poder corregirlos.

### Tests

`OrderRepositoryTest` trabaja sobre una copia en un directorio temporal (`@TempDir`) y simula reiniciar la
aplicación reabriendo el fichero: comprueba que lo creado, borrado y editado persiste, que se rechazan ids
duplicados y valores inválidos sin tocar el fichero, y que un fallo de escritura deshace el cambio en memoria.

## Contribución

Si deseas contribuir a este proyecto, por favor sigue estos pasos:
- Haz un fork del repositorio.
- Crea una nueva rama (git checkout -b feature-nueva-funcionalidad).
- Realiza tus cambios y haz commit (git commit -am 'Agregué nueva funcionalidad').
- Empuja los cambios a tu fork (git push origin feature-nueva-funcionalidad).
- Crea un pull request.

## Licencia

Este proyecto está bajo la Licencia MIT - consulta el archivo LICENSE para más detalles.

