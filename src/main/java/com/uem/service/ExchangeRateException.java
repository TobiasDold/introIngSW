package com.uem.service;

/** Error al obtener o interpretar el tipo de cambio del servicio externo. */
public class ExchangeRateException extends Exception {

    public ExchangeRateException(String message) {
        super(message);
    }

    public ExchangeRateException(String message, Throwable cause) {
        super(message, cause);
    }
}
