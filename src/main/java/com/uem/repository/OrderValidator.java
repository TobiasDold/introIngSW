package com.uem.repository;

import com.uem.model.Article;
import com.uem.model.Order;

import java.util.List;

/**
 * Reglas de negocio que debe cumplir un pedido antes de guardarse.
 * Cada método lanza {@link IllegalArgumentException} con un mensaje apto para mostrar al usuario.
 */
public final class OrderValidator {

    public static final int MAX_ID_LENGTH = 20;

    private OrderValidator() {
    }

    /**
     * Valida un pedido nuevo: id obligatorio y único, y al menos un artículo válido.
     *
     * @param order       pedido a validar
     * @param existingIds ids ya presentes en la lista de pedidos
     */
    public static void validateNewOrder(Order order, List<String> existingIds) {
        if (order == null) {
            throw new IllegalArgumentException("Order is required.");
        }
        validateId(order.getId());
        // Unicidad sin distinguir mayúsculas: "o001" y "O001" serían confusos para el usuario
        for (String existing : existingIds) {
            if (existing != null && existing.equalsIgnoreCase(order.getId())) {
                throw new IllegalArgumentException("Order ID '" + order.getId() + "' already exists.");
            }
        }
        List<Article> articles = order.getArticles();
        if (articles == null || articles.isEmpty()) {
            throw new IllegalArgumentException("The order must contain at least one article.");
        }
        for (int i = 0; i < articles.size(); i++) {
            validateArticle(articles.get(i), i + 1);
        }
    }

    static void validateId(String id) {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("Order ID is required.");
        }
        if (!id.equals(id.trim()) || id.chars().anyMatch(Character::isWhitespace)) {
            throw new IllegalArgumentException("Order ID cannot contain spaces.");
        }
        if (id.length() > MAX_ID_LENGTH) {
            throw new IllegalArgumentException("Order ID cannot exceed " + MAX_ID_LENGTH + " characters.");
        }
    }

    static void validateArticle(Article article, int position) {
        if (article == null) {
            throw new IllegalArgumentException("Article " + position + " is empty.");
        }
        if (article.getName() == null || article.getName().isBlank()) {
            throw new IllegalArgumentException("Article " + position + ": name is required.");
        }
        if (!(article.getPrice() >= 0) || Double.isInfinite(article.getPrice())) {
            throw new IllegalArgumentException("Article " + position + ": unit price must be >= 0.");
        }
        validateQuantityAndDiscount(article.getQuantity(), article.getDiscount(), position);
    }

    /** Reglas comunes a crear y editar: cantidad >= 1 y descuento entre 0 y 100. */
    static void validateQuantityAndDiscount(int quantity, double discount, int position) {
        if (quantity < 1) {
            throw new IllegalArgumentException("Article " + position + ": quantity must be at least 1.");
        }
        if (!(discount >= 0 && discount <= 100)) { // también rechaza NaN
            throw new IllegalArgumentException("Article " + position + ": discount must be between 0 and 100.");
        }
    }
}
