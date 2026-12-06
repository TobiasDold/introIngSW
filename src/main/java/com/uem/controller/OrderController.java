package com.uem.controller;

import java.util.List;
import java.util.concurrent.ExecutionException;

import javax.swing.SwingWorker;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.uem.Searcher;
import com.uem.model.Order;
import com.uem.service.ExchangeRate;
import com.uem.service.ExchangeRateService;
import com.uem.view.OrderView;

public class OrderController {

    private static final Logger log = LoggerFactory.getLogger(OrderController.class);

    //Atributo de clase OrderView
    private final OrderView view;
    //Lista de orders
    private final List<Order> orders;
    //Atributo de clase Searcher
    private final Searcher searcher;
    //Servicio externo de tipo de cambio EUR/USD
    private final ExchangeRateService exchangeRateService;

    public OrderController(OrderView view, List<Order> orders) {
        this(view, orders, new ExchangeRateService());
    }

    public OrderController(OrderView view, List<Order> orders, ExchangeRateService exchangeRateService) {
        //Initialize attributes
        this.view = view;
        this.orders = orders;
        this.searcher = new Searcher();
        this.exchangeRateService = exchangeRateService;

        //Adding action listener to the search button, call searchOrder on click
        this.view.getSearchButton().addActionListener(e -> searchOrder());
    }

    private void searchOrder() {
        String id = view.getSearchId();

        //... display order if found, else display "Order not found."
        Order order = searcher.searchOrderById(id, orders);
        if (order == null) {
            log.debug("Order not found: {}", id);
            view.displayOrder(null, null);
            return;
        }
        log.debug("Order found: {}", id);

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
                view.setLoading(false);
                // rate == null → la vista muestra solo EUR y avisa de que USD no está disponible
                view.displayOrder(order, rate);
            }
        }.execute();
    }
}
