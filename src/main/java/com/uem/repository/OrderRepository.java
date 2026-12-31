package com.uem.repository;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.core.util.DefaultIndenter;
import com.fasterxml.jackson.core.util.DefaultPrettyPrinter;
import com.fasterxml.jackson.core.util.Separators;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.uem.Searcher;
import com.uem.model.Article;
import com.uem.model.Order;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Acceso a los pedidos guardados en un fichero JSON (la "base de datos" del sistema).
 *
 * <ul>
 *   <li>Al abrirse carga el fichero en memoria; las búsquedas trabajan sobre esa lista.</li>
 *   <li>Cada alta, baja o modificación actualiza la lista en memoria y <b>sobrescribe el fichero</b>
 *       completo, de modo que al volver a ejecutar la aplicación se ven los cambios.</li>
 *   <li>Si la escritura falla, el cambio en memoria se deshace: memoria y fichero nunca divergen.</li>
 *   <li>La escritura es atómica (fichero temporal + rename): un corte a mitad no corrompe el JSON.</li>
 * </ul>
 */
public class OrderRepository {

    private static final Logger log = LoggerFactory.getLogger(OrderRepository.class);

    /** Propiedad de sistema para indicar otra ruta: {@code java -Dorders.file=... -jar ...}. */
    public static final String FILE_PROPERTY = "orders.file";
    public static final String DEFAULT_FILE_NAME = "orders.json";
    /** Ubicación del fichero dentro del proyecto cuando se ejecuta desde el IDE o con Maven. */
    static final Path DEV_FILE = Path.of("src", "main", "resources", DEFAULT_FILE_NAME);

    /** Formato de salida legible: {@code "id": "O001"} y cada elemento de un array en su línea. */
    private static final DefaultPrettyPrinter PRETTY_PRINTER = new DefaultPrettyPrinter()
            .withSeparators(Separators.createDefaultInstance()
                    .withObjectFieldValueSpacing(Separators.Spacing.AFTER))
            .withArrayIndenter(new DefaultIndenter("  ", "\n"))
            .withObjectIndenter(new DefaultIndenter("  ", "\n"));

    private static final Pattern ID_PATTERN = Pattern.compile("^O(\\d+)$");

    private final Path file;
    private final ObjectMapper mapper;
    private final Searcher searcher = new Searcher();
    private final List<Order> orders;

    private OrderRepository(Path file, List<Order> orders) {
        this.file = file;
        this.orders = orders;
        this.mapper = createMapper();
    }

    /**
     * Carga los pedidos del fichero indicado. Si el fichero no existe se empieza con una lista vacía
     * y se creará al guardar el primer pedido.
     *
     * @throws OrderRepositoryException si el fichero existe pero no se puede leer o no es JSON válido
     */
    public static OrderRepository open(Path file) throws OrderRepositoryException {
        List<Order> loaded = new ArrayList<>();
        if (Files.exists(file)) {
            try (InputStream is = Files.newInputStream(file)) {
                List<Order> fromFile = createMapper().readValue(is, new TypeReference<List<Order>>() {});
                if (fromFile != null) {
                    loaded.addAll(fromFile);
                }
            } catch (IOException e) {
                throw new OrderRepositoryException("Could not read " + file.toAbsolutePath(), e);
            }
        } else {
            log.warn("Orders file {} not found: starting with an empty list", file.toAbsolutePath());
        }
        log.info("Loaded {} orders from {}", loaded.size(), file.toAbsolutePath());
        return new OrderRepository(file, loaded);
    }

    /**
     * Decide qué fichero usar como base de datos:
     * <ol>
     *   <li>La propiedad de sistema {@value #FILE_PROPERTY}, si está definida.</li>
     *   <li>{@code src/main/resources/orders.json} si existe (ejecución desde el IDE / {@code mvn exec:java}).</li>
     *   <li>{@code orders.json} en el directorio de trabajo (junto al .jar). Si no existe, se crea
     *       copiando los pedidos de ejemplo que van empaquetados en el classpath.</li>
     * </ol>
     * No se escribe nunca dentro del classpath: dentro de un .jar es de solo lectura y en
     * {@code target/classes} se perdería al recompilar.
     */
    public static Path resolveDefaultFile() {
        String configured = System.getProperty(FILE_PROPERTY);
        if (configured != null && !configured.isBlank()) {
            return Path.of(configured);
        }
        if (Files.isRegularFile(DEV_FILE)) {
            return DEV_FILE;
        }
        Path local = Path.of(DEFAULT_FILE_NAME);
        if (!Files.exists(local)) {
            try (InputStream seed = OrderRepository.class.getClassLoader().getResourceAsStream(DEFAULT_FILE_NAME)) {
                if (seed != null) {
                    Files.copy(seed, local);
                    log.info("Created {} from bundled sample orders", local.toAbsolutePath());
                }
            } catch (IOException e) {
                log.error("Could not create {}", local.toAbsolutePath(), e);
            }
        }
        return local;
    }

    private static ObjectMapper createMapper() {
        return new ObjectMapper()
                // Tolerar campos desconocidos en el fichero (p. ej. añadidos a mano)
                .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
    }

    // ------------------------------------------------------------------ consultas

    /** Ruta del fichero JSON que actúa como base de datos. */
    public Path getFile() {
        return file;
    }

    /** Vista de solo lectura de todos los pedidos, en el orden del fichero. */
    public List<Order> findAll() {
        return Collections.unmodifiableList(orders);
    }

    /** Ids de todos los pedidos, en el orden del fichero. */
    public List<String> findAllIds() {
        return orders.stream().map(Order::getId).toList();
    }

    /** @return el pedido con ese id exacto, o null si no existe */
    public Order findById(String id) {
        return searcher.searchOrderById(id, orders);
    }

    /**
     * Sugerencia de id para un pedido nuevo siguiendo el patrón del fichero (O001, O002...):
     * el mayor número existente + 1. Es solo una propuesta; el usuario puede cambiarla.
     */
    public String nextId() {
        int max = 0;
        for (Order order : orders) {
            Matcher m = ID_PATTERN.matcher(order.getId() == null ? "" : order.getId());
            if (m.matches()) {
                try {
                    max = Math.max(max, Integer.parseInt(m.group(1)));
                } catch (NumberFormatException ignored) {
                    // número demasiado grande: se ignora para la sugerencia
                }
            }
        }
        String candidate;
        int next = max + 1;
        do { // garantiza que la sugerencia no colisiona con ningún id existente
            candidate = String.format("O%03d", next++);
        } while (existsIgnoreCase(candidate));
        return candidate;
    }

    private boolean existsIgnoreCase(String id) {
        return orders.stream().anyMatch(o -> id.equalsIgnoreCase(o.getId()));
    }

    // ------------------------------------------------------------------ altas, bajas y cambios

    /**
     * Añade un pedido nuevo y sobrescribe el fichero.
     *
     * @throws IllegalArgumentException si el pedido no es válido o su id ya existe
     * @throws OrderRepositoryException si no se pudo guardar (el pedido no se añade)
     */
    public synchronized void add(Order order) throws OrderRepositoryException {
        OrderValidator.validateNewOrder(order, findAllIds());
        // Copia defensiva: cambios posteriores del objeto del formulario no afectan a la "BD"
        Order copy = new Order(order.getId(), copyArticles(order.getArticles()));
        orders.add(copy);
        try {
            save();
        } catch (OrderRepositoryException e) {
            orders.remove(orders.size() - 1); // rollback
            throw e;
        }
        log.info("Order {} created", copy.getId());
    }

    /**
     * Borra un pedido y sobrescribe el fichero.
     *
     * @return true si se borró; false si no existía ningún pedido con ese id
     * @throws OrderRepositoryException si no se pudo guardar (el pedido no se borra)
     */
    public synchronized boolean delete(String id) throws OrderRepositoryException {
        int index = indexOf(id);
        if (index < 0) {
            return false;
        }
        Order removed = orders.remove(index);
        try {
            save();
        } catch (OrderRepositoryException e) {
            orders.add(index, removed); // rollback en la misma posición
            throw e;
        }
        log.info("Order {} deleted", id);
        return true;
    }

    /**
     * Modifica cantidad y descuento de los artículos de un pedido y sobrescribe el fichero.
     *
     * @param changes un cambio por artículo, en el mismo orden que {@link Order#getArticles()}
     * @throws IllegalArgumentException si el pedido no existe o algún valor no es válido
     * @throws OrderRepositoryException si no se pudo guardar (el pedido queda como estaba)
     */
    public synchronized void updateArticles(String id, List<ArticleChange> changes) throws OrderRepositoryException {
        Order order = findById(id);
        if (order == null) {
            throw new IllegalArgumentException("Order '" + id + "' does not exist.");
        }
        List<Article> articles = order.getArticles();
        if (changes == null || changes.size() != articles.size()) {
            throw new IllegalArgumentException("Expected " + articles.size() + " article changes.");
        }
        // Validar todo antes de tocar nada
        for (int i = 0; i < changes.size(); i++) {
            ArticleChange c = changes.get(i);
            if (c == null) {
                throw new IllegalArgumentException("Article " + (i + 1) + ": missing values.");
            }
            OrderValidator.validateQuantityAndDiscount(c.quantity(), c.discount(), i + 1);
        }

        List<ArticleChange> previous = articles.stream()
                .map(a -> new ArticleChange(a.getQuantity(), a.getDiscount()))
                .toList();
        apply(articles, changes);
        try {
            save();
        } catch (OrderRepositoryException e) {
            apply(articles, previous); // rollback
            throw e;
        }
        log.info("Order {} updated", id);
    }

    private static void apply(List<Article> articles, List<ArticleChange> changes) {
        for (int i = 0; i < articles.size(); i++) {
            articles.get(i).setQuantity(changes.get(i).quantity());
            articles.get(i).setDiscount(changes.get(i).discount());
        }
    }

    private int indexOf(String id) {
        for (int i = 0; i < orders.size(); i++) {
            if (orders.get(i).getId() != null && orders.get(i).getId().equals(id)) {
                return i;
            }
        }
        return -1;
    }

    private static List<Article> copyArticles(List<Article> source) {
        List<Article> copy = new ArrayList<>();
        for (Article a : source) {
            copy.add(new Article(a.getName().trim(), a.getQuantity(), a.getPrice(), a.getDiscount()));
        }
        return copy;
    }

    /**
     * Sobrescribe el fichero con la lista completa en memoria.
     * Se escribe primero un temporal en la misma carpeta y luego se renombra sobre el original.
     */
    private void save() throws OrderRepositoryException {
        Path absolute = file.toAbsolutePath();
        Path dir = absolute.getParent();
        Path tmp = null;
        try {
            if (dir != null) {
                Files.createDirectories(dir);
            }
            tmp = Files.createTempFile(dir, DEFAULT_FILE_NAME, ".tmp");
            mapper.writer(PRETTY_PRINTER).writeValue(tmp.toFile(), orders);
            try {
                Files.move(tmp, absolute, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, absolute, StandardCopyOption.REPLACE_EXISTING);
            }
            tmp = null; // movido con éxito
        } catch (IOException e) {
            throw new OrderRepositoryException("Could not save orders to " + absolute, e);
        } finally {
            if (tmp != null) {
                try {
                    Files.deleteIfExists(tmp);
                } catch (IOException ignored) {
                    // el temporal huérfano no afecta a los datos
                }
            }
        }
    }
}
