package com.uem;

import com.uem.controller.OrderController;
import com.uem.repository.OrderRepository;
import com.uem.repository.OrderRepositoryException;
import com.uem.view.OrderView;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import java.nio.file.Path;

public class Main {

    private static final Logger log = LoggerFactory.getLogger(Main.class);

    public static void main(String[] args) {
        Path ordersFile = OrderRepository.resolveDefaultFile();

        OrderRepository repository;
        try {
            repository = OrderRepository.open(ordersFile);
        } catch (OrderRepositoryException e) {
            // No se arranca con una lista vacía: el primer guardado sobrescribiría el fichero dañado
            log.error("Cannot load orders", e);
            JOptionPane.showMessageDialog(null,
                    e.getMessage() + "\n" + e.getCause().getMessage(),
                    "Order Management", JOptionPane.ERROR_MESSAGE);
            System.exit(1);
            return;
        }

        // Initialize MVC en el hilo de Swing (EDT)
        SwingUtilities.invokeLater(() -> {
            OrderView view = new OrderView();
            new OrderController(view, repository);
        });
    }
}
