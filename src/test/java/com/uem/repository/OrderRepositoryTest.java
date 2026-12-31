package com.uem.repository;

import com.uem.model.Article;
import com.uem.model.Order;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Prueba la persistencia real en disco: cada test trabaja sobre una copia en un directorio temporal
 * y "reinicia la aplicación" volviendo a abrir el fichero con {@link OrderRepository#open(Path)}.
 */
class OrderRepositoryTest {

    private static final double DELTA = 0.0001;
    private static final String SAMPLE = """
            [
              { "id": "O001", "articles": [
                  { "name": "Keyboard", "quantity": 2, "unitPrice": 50, "discount": 10 },
                  { "name": "Mouse", "quantity": 1, "unitPrice": 30, "discount": 0 } ] },
              { "id": "O002", "articles": [
                  { "name": "Monitor", "quantity": 1, "unitPrice": 200, "discount": 5 } ] }
            ]
            """;

    @TempDir
    Path tempDir;

    private Path file;
    private OrderRepository repository;

    @BeforeEach
    void setUp() throws Exception {
        file = tempDir.resolve("orders.json");
        Files.writeString(file, SAMPLE);
        repository = OrderRepository.open(file);
    }

    private OrderRepository reopen() throws OrderRepositoryException {
        return OrderRepository.open(file);
    }

    private static Order newOrder(String id) {
        return new Order(id, List.of(new Article("Webcam", 2, 45.5, 10)));
    }

    // ------------------------------------------------------------------ listar

    @Test
    void testFindAllIdsKeepsFileOrder() {
        assertEquals(List.of("O001", "O002"), repository.findAllIds());
        assertEquals(100.0, repository.findById("O001").getArticles().get(0).getGrossAmount(), DELTA);
    }

    @Test
    void testMissingFileStartsEmpty() throws Exception {
        OrderRepository empty = OrderRepository.open(tempDir.resolve("does-not-exist.json"));
        assertTrue(empty.findAllIds().isEmpty());
        assertEquals("O001", empty.nextId());
    }

    @Test
    void testCorruptFileIsReportedNotOverwritten() throws Exception {
        Files.writeString(file, "{ not json");
        assertThrows(OrderRepositoryException.class, () -> OrderRepository.open(file));
        assertEquals("{ not json", Files.readString(file));
    }

    @Test
    void testNextIdSuggestsFollowingNumber() {
        assertEquals("O003", repository.nextId());
    }

    // ------------------------------------------------------------------ crear

    @Test
    void testAddPersistsAndIsVisibleAfterRestart() throws Exception {
        repository.add(newOrder("O003"));

        assertEquals(List.of("O001", "O002", "O003"), repository.findAllIds());
        OrderRepository restarted = reopen();
        Order saved = restarted.findById("O003");
        assertNotNull(saved);
        assertEquals("Webcam", saved.getArticles().get(0).getName());
        assertEquals(2, saved.getArticles().get(0).getQuantity());
        assertEquals(45.5, saved.getArticles().get(0).getPrice(), DELTA);
        assertEquals(10.0, saved.getArticles().get(0).getDiscount(), DELTA);
    }

    @Test
    void testSavedJsonKeepsOriginalFormat() throws Exception {
        repository.add(newOrder("O003"));
        String json = Files.readString(file);

        assertTrue(json.contains("\"unitPrice\""));
        assertFalse(json.contains("\"price\""));
        // Los totales son calculados: no deben persistirse
        assertFalse(json.contains("grossTotal"));
        assertFalse(json.contains("discountedAmount"));
    }

    @Test
    void testAddRejectsDuplicateId() throws Exception {
        String before = Files.readString(file);

        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> repository.add(newOrder("O001")));
        assertTrue(e.getMessage().contains("already exists"));
        // También sin distinguir mayúsculas
        assertThrows(IllegalArgumentException.class, () -> repository.add(newOrder("o002")));

        assertEquals(2, repository.findAll().size());
        assertEquals(before, Files.readString(file));
    }

    @Test
    void testAddRejectsInvalidOrders() {
        assertThrows(IllegalArgumentException.class, () -> repository.add(newOrder("")));
        assertThrows(IllegalArgumentException.class, () -> repository.add(newOrder("O 9")));
        assertThrows(IllegalArgumentException.class, () -> repository.add(new Order("O010", List.of())));
        assertThrows(IllegalArgumentException.class, () -> repository.add(
                new Order("O011", List.of(new Article(" ", 1, 1.0, 0)))));
        assertThrows(IllegalArgumentException.class, () -> repository.add(
                new Order("O012", List.of(new Article("Pen", 0, 1.0, 0)))));
        assertThrows(IllegalArgumentException.class, () -> repository.add(
                new Order("O013", List.of(new Article("Pen", 1, -1.0, 0)))));
        assertThrows(IllegalArgumentException.class, () -> repository.add(
                new Order("O014", List.of(new Article("Pen", 1, 1.0, 101)))));

        assertEquals(2, repository.findAll().size());
    }

    @Test
    void testAddedOrderIsIndependentOfFormObject() throws Exception {
        Order form = newOrder("O003");
        repository.add(form);
        form.getArticles().get(0).setQuantity(99);

        assertEquals(2, repository.findById("O003").getArticles().get(0).getQuantity());
    }

    // ------------------------------------------------------------------ borrar

    @Test
    void testDeletePersistsAfterRestart() throws Exception {
        assertTrue(repository.delete("O001"));

        assertNull(repository.findById("O001"));
        assertEquals(List.of("O002"), repository.findAllIds());
        assertNull(reopen().findById("O001"));
        assertEquals(List.of("O002"), reopen().findAllIds());
    }

    @Test
    void testDeleteUnknownIdReturnsFalse() throws Exception {
        assertFalse(repository.delete("O999"));
        assertEquals(2, reopen().findAll().size());
    }

    @Test
    void testDeletedIdCanBeReused() throws Exception {
        repository.delete("O002");
        repository.add(newOrder("O002"));
        assertEquals("Webcam", reopen().findById("O002").getArticles().get(0).getName());
    }

    // ------------------------------------------------------------------ editar

    @Test
    void testUpdateArticlesPersistsQuantityAndDiscount() throws Exception {
        repository.updateArticles("O001", List.of(new ArticleChange(5, 20), new ArticleChange(3, 50)));

        Article keyboard = reopen().findById("O001").getArticles().get(0);
        Article mouse = reopen().findById("O001").getArticles().get(1);
        assertEquals(5, keyboard.getQuantity());
        assertEquals(20.0, keyboard.getDiscount(), DELTA);
        assertEquals("Keyboard", keyboard.getName());       // no editable
        assertEquals(50.0, keyboard.getPrice(), DELTA);     // no editable
        assertEquals(3, mouse.getQuantity());
        assertEquals(50.0, mouse.getDiscount(), DELTA);
        // 5*50*0.8 + 3*30*0.5 = 200 + 45
        assertEquals(245.0, reopen().findById("O001").getDiscountedTotal(), DELTA);
    }

    @Test
    void testUpdateArticlesRejectsInvalidValuesWithoutChanges() throws Exception {
        String before = Files.readString(file);

        assertThrows(IllegalArgumentException.class, () -> repository.updateArticles("O001",
                List.of(new ArticleChange(5, 20), new ArticleChange(0, 0))));
        assertThrows(IllegalArgumentException.class, () -> repository.updateArticles("O001",
                List.of(new ArticleChange(5, -1), new ArticleChange(1, 0))));
        assertThrows(IllegalArgumentException.class, () -> repository.updateArticles("O001",
                List.of(new ArticleChange(5, 20))));
        assertThrows(IllegalArgumentException.class, () -> repository.updateArticles("O999",
                List.of(new ArticleChange(1, 0))));

        // Ni memoria ni fichero cambian (el primer artículo válido tampoco se aplicó)
        assertEquals(2, repository.findById("O001").getArticles().get(0).getQuantity());
        assertEquals(before, Files.readString(file));
    }

    // ------------------------------------------------------------------ fallos de escritura

    @Test
    void testFailedWriteRollsBackMemory() throws Exception {
        // Sustituir el fichero por un directorio no vacío hace que el guardado falle
        Files.delete(file);
        Files.createDirectory(file);
        Files.writeString(file.resolve("blocker"), "x");

        assertThrows(OrderRepositoryException.class, () -> repository.add(newOrder("O003")));
        assertEquals(List.of("O001", "O002"), repository.findAllIds());

        assertThrows(OrderRepositoryException.class, () -> repository.delete("O001"));
        assertEquals(List.of("O001", "O002"), repository.findAllIds());

        assertThrows(OrderRepositoryException.class, () -> repository.updateArticles("O002",
                List.of(new ArticleChange(9, 9))));
        assertEquals(1, repository.findById("O002").getArticles().get(0).getQuantity());
        assertEquals(5.0, repository.findById("O002").getArticles().get(0).getDiscount(), DELTA);
    }
}
