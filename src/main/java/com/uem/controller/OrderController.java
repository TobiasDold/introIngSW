package com.uem.controller;

import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.function.Function;

import javax.swing.SwingWorker;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.uem.Searcher;
import com.uem.model.Order;
import com.uem.repository.ArticleChange;
import com.uem.repository.OrderRepository;
import com.uem.repository.OrderRepositoryException;
import com.uem.service.ExchangeRate;
import com.uem.service.ExchangeRateService;
import com.uem.view.OrderFormDialog;
import com.uem.view.OrderView;

public class OrderController {

    private static final Logger log = LoggerFactory.getLogger(OrderController.class);

    //Atributo de clase OrderView
    private final OrderView view;
    //Acceso a los pedidos (lista en memoria + fichero JSON)
    private final OrderRepository repository;
    //Atributo de clase Searcher
    private final Searcher searcher;
    //Servicio externo de tipo de cambio EUR/USD
    private final ExchangeRateService exchangeRateService;

    //Id del pedido que se está mostrando en el detalle (null si ninguno)
    private String currentOrderId;
    //Descarta respuestas de búsquedas antiguas si el usuario cambia de pedido rápidamente
    private int displayRequest;
    //Id del último pedido guardado desde un formulario (crear/editar)
    private String lastSavedId;

    public OrderController(OrderView view, OrderRepository repository) {
        this(view, repository, new ExchangeRateService());
    }

    public OrderController(OrderView view, OrderRepository repository, ExchangeRateService exchangeRateService) {
        //Initialize attributes
        this.view = view;
        this.repository = repository;
        this.searcher = new Searcher();
        this.exchangeRateService = exchangeRateService;

        //Primera pantalla: lista de ids disponibles
        this.view.setOrderIds(repository.findAllIds());

        //Listeners de la vista
        this.view.getSearchButton().addActionListener(e -> searchOrder());
        this.view.setOrderSelectedListener(this::selectOrder);
        this.view.getNewOrderButton().addActionListener(e -> createOrder());
        this.view.getEditButton().addActionListener(e -> editOrder());
        this.view.getDeleteButton().addActionListener(e -> deleteOrder());
    }

    // ------------------------------------------------------------------ consultar

    private void searchOrder() {
        showOrder(view.getSearchId());
    }

    /** Clic en la lista de ids: equivale a buscar ese id. */
    private void selectOrder(String id) {
        view.setSearchId(id);
        showOrder(id);
    }

    private void showOrder(String id) {
        //... display order if found, else display "Order not found."
        Order order = searcher.searchOrderById(id, repository.findAll());
        int request = ++displayRequest;
        if (order == null) {
            log.debug("Order not found: {}", id);
            currentOrderId = null;
            view.selectOrderId(null);
            view.displayOrder(null, null);
            return;
        }
        log.debug("Order found: {}", id);
        currentOrderId = order.getId();
        view.selectOrderId(order.getId());

        // La llamada HTTP se hace en segundo plano para no congelar la ventana (EDT)
        view.setLoading(true);
        new SwingWorker<ExchangeRate, Void>() {
            @Override
            protected ExchangeRate doInBackground() throws Exception {
                return exchangeRateService.getEurToUsd();
            }

            @Override
            protected void done() {
                ExchangeRate rate = null;
                try {
                    rate = get();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException e) {
                    log.error("Could not get EUR/USD rate", e.getCause());
                }
                if (request != displayRequest) {
                    return; // el usuario ya pidió otro pedido; esta respuesta está obsoleta
                }
                view.setLoading(false);
                // rate == null → la vista muestra solo EUR y avisa de que USD no está disponible
                view.displayOrder(order, rate);
            }
        }.execute();
    }

    // ------------------------------------------------------------------ crear

    private void createOrder() {
        boolean created = OrderFormDialog.showCreate(view, repository.nextId(), persist(order -> {
            repository.add(order);
            return order.getId();
        }));
        if (created) {
            refreshAfterChange(lastSavedId);
        }
    }

    // ------------------------------------------------------------------ borrar

    private void deleteOrder() {
        String id = currentOrderId;
        if (id == null || !view.confirmDelete(id)) {
            return;
        }
        try {
            if (!repository.delete(id)) {
                view.showError("Order " + id + " no longer exists.");
            }
        } catch (OrderRepositoryException e) {
            log.error("Delete failed", e);
            view.showError(e.getMessage() + "\nThe order was not deleted.");
            return;
        }
        currentOrderId = null;
        displayRequest++; // ignora cualquier búsqueda en curso
        view.setOrderIds(repository.findAllIds());
        view.selectOrderId(null);
        view.setSearchId("");
        view.showMessage("Order " + id + " deleted.");
    }

    // ------------------------------------------------------------------ editar

    private void editOrder() {
        Order order = repository.findById(currentOrderId);
        if (order == null) {
            return;
        }
        boolean updated = OrderFormDialog.showEdit(view, order, persist(edited -> {
            List<ArticleChange> changes = edited.getArticles().stream()
                    .map(a -> new ArticleChange(a.getQuantity(), a.getDiscount()))
                    .toList();
            repository.updateArticles(order.getId(), changes);
            return order.getId();
        }));
        if (updated) {
            refreshAfterChange(lastSavedId);
        }
    }

    // ------------------------------------------------------------------ utilidades

    /** Acción de guardado que puede fallar; devuelve el id del pedido guardado. */
    @FunctionalInterface
    private interface SaveAction {
        String save(Order order) throws OrderRepositoryException;
    }

    /**
     * Adapta una acción del repositorio al callback del formulario: null si se guardó,
     * o el mensaje de error que el formulario mostrará sin cerrarse.
     */
    private Function<Order, String> persist(SaveAction action) {
        return order -> {
            try {
                lastSavedId = action.save(order);
                return null;
            } catch (IllegalArgumentException e) { // reglas de negocio (id duplicado, cantidad < 1...)
                return e.getMessage();
            } catch (OrderRepositoryException e) {  // error de disco: no se ha guardado nada
                log.error("Save failed", e);
                return e.getMessage() + "\n" + e.getCause().getMessage();
            }
        };
    }

    private void refreshAfterChange(String id) {
        view.setOrderIds(repository.findAllIds());
        view.setSearchId(id);
        showOrder(id);
    }
}
