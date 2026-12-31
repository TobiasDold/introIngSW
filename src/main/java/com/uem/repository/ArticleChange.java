package com.uem.repository;

/**
 * Nuevos valores editables de un artículo existente (caso de uso "Editar pedido").
 * Solo se pueden modificar la cantidad y el descuento; nombre y precio no cambian.
 *
 * @param quantity unidades (>= 1)
 * @param discount porcentaje de descuento (0 - 100)
 */
public record ArticleChange(int quantity, double discount) {
}
