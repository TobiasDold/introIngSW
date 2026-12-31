package com.uem.repository;

/** Error de lectura o escritura del fichero JSON de pedidos (la "base de datos" del sistema). */
public class OrderRepositoryException extends Exception {

    public OrderRepositoryException(String message, Throwable cause) {
        super(message, cause);
    }
}
