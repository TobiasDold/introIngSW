package com.uem.service;

/**
 * Tipo de cambio EUR/USD obtenido de un servicio externo.
 *
 * @param rate   dólares por 1 euro (p. ej. 1.08 → 1 EUR = 1.08 USD)
 * @param date   fecha de publicación del tipo según el proveedor (yyyy-MM-dd), puede ser null
 * @param source URL del servicio que proporcionó el dato
 */
public record ExchangeRate(double rate, String date, String source) {

    public ExchangeRate {
        if (!(rate > 0) || Double.isInfinite(rate)) {
            throw new IllegalArgumentException("Exchange rate must be a positive finite number: " + rate);
        }
    }

    /** Convierte un importe en euros a dólares. */
    public double toUsd(double eurAmount) {
        return eurAmount * rate;
    }
}
